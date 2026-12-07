"use strict";

const crypto = require("node:crypto");
const express = require("express");
const admin = require("firebase-admin");
const { google } = require("googleapis");
const { OAuth2Client } = require("google-auth-library");

const PORT = Number(process.env.PORT || 8080);
const EXPECTED_PACKAGE_NAME =
  process.env.GOOGLE_PLAY_PACKAGE_NAME || "com.aistudio.paperpilot.vkmrqx";
const EXPECTED_PRODUCT_ID =
  process.env.GOOGLE_PLAY_PRODUCT_ID || "paperpilot_pro_subscription";
const FIRESTORE_DATABASE_ID =
  process.env.FIRESTORE_DATABASE_ID ||
  "ai-studio-android-paperpil-382a8b5e-b9ab-40ed-981b-063bc7324b3b";
const RTDN_PUBSUB_AUDIENCE = process.env.RTDN_PUBSUB_AUDIENCE || "";

// Initialize Firebase Admin SDK using server environment credentials (never stored in APK)
if (!admin.apps.length) {
  const credentialJson = process.env.GOOGLE_PLAY_SERVICE_ACCOUNT_JSON;
  if (credentialJson) {
    admin.initializeApp({
      credential: admin.credential.cert(JSON.parse(credentialJson)),
      projectId: process.env.FIREBASE_PROJECT_ID || undefined,
    });
  } else {
    admin.initializeApp({
      projectId: process.env.FIREBASE_PROJECT_ID || undefined,
    });
  }
}

const firestore = admin.firestore();
firestore.settings({ databaseId: FIRESTORE_DATABASE_ID, ignoreUndefinedProperties: true });

const oauth2Client = new OAuth2Client();

function createAndroidPublisherClient() {
  const credentialJson = process.env.GOOGLE_PLAY_SERVICE_ACCOUNT_JSON;
  const auth = credentialJson
    ? new google.auth.GoogleAuth({
        credentials: JSON.parse(credentialJson),
        scopes: ["https://www.googleapis.com/auth/androidpublisher"],
      })
    : new google.auth.GoogleAuth({
        scopes: ["https://www.googleapis.com/auth/androidpublisher"],
      });
  return google.androidpublisher({ version: "v3", auth });
}

function hashPurchaseToken(purchaseToken) {
  return crypto
    .createHash("sha256")
    .update(String(purchaseToken))
    .digest("hex")
    .slice(0, 32);
}

/**
 * Maps Google Play SubscriptionsV2 response into one of PaperPilot's 6 authoritative states:
 * FREE | PRO_ACTIVE | PRO_EXPIRED | PRO_CANCELLED | PAYMENT_PENDING | PAYMENT_FAILED
 */
function mapSubscriptionV2ToMembership(subV2, { userId, purchaseToken, fallbackProductId, fallbackBasePlanId }) {
  const now = Date.now();
  const lineItem = Array.isArray(subV2.lineItems) ? subV2.lineItems[0] : null;
  const productId = (lineItem && lineItem.productId) || fallbackProductId || EXPECTED_PRODUCT_ID;
  const basePlanId =
    (lineItem && lineItem.offerDetails && lineItem.offerDetails.basePlanId) ||
    fallbackBasePlanId ||
    "";
  const expiryTimeMs = lineItem && lineItem.expiryTime ? Date.parse(lineItem.expiryTime) : 0;
  const startTimeMs = subV2.startTime ? Date.parse(subV2.startTime) : now;
  const autoRenewing = Boolean(lineItem && lineItem.autoRenewingPlan && lineItem.autoRenewingPlan.autoRenewEnabled);
  const offerTags = (lineItem && lineItem.offerDetails && lineItem.offerDetails.offerTags) || [];
  const inFreeTrial = offerTags.some((t) => String(t).toLowerCase().includes("trial"));
  const subState = subV2.subscriptionState || "SUBSCRIPTION_STATE_UNSPECIFIED";
  const isUnexpired = expiryTimeMs > now;

  let status = "FREE";
  switch (subState) {
    case "SUBSCRIPTION_STATE_ACTIVE":
      status = isUnexpired ? (autoRenewing ? "PRO_ACTIVE" : "PRO_CANCELLED") : "PRO_EXPIRED";
      break;
    case "SUBSCRIPTION_STATE_IN_GRACE_PERIOD":
      status = isUnexpired ? "PRO_ACTIVE" : "PAYMENT_FAILED";
      break;
    case "SUBSCRIPTION_STATE_CANCELED":
      // Cancelled subscription remains active until paid expiration date
      status = isUnexpired ? "PRO_CANCELLED" : "PRO_EXPIRED";
      break;
    case "SUBSCRIPTION_STATE_PENDING":
      status = "PAYMENT_PENDING";
      break;
    case "SUBSCRIPTION_STATE_ON_HOLD":
    case "SUBSCRIPTION_STATE_PAUSED":
      status = "PAYMENT_FAILED";
      break;
    case "SUBSCRIPTION_STATE_EXPIRED":
      status = "PRO_EXPIRED";
      break;
    default:
      status = "FREE";
  }

  // Handle explicit revocation / refund immediately
  if (subV2.canceledStateContext && subV2.canceledStateContext.developerInitiatedCancellation && !isUnexpired) {
    status = "PRO_EXPIRED";
  }

  return {
    userId: userId || "",
    purchaseTokenHash: hashPurchaseToken(purchaseToken),
    productId,
    basePlanId,
    status,
    purchaseTimeMillis: Number.isFinite(startTimeMs) ? startTimeMs : now,
    expirationTimeMillis: Number.isFinite(expiryTimeMs) ? expiryTimeMs : 0,
    autoRenewing: status === "PRO_ACTIVE" ? autoRenewing : false,
    inFreeTrial: status === "PRO_ACTIVE" && inFreeTrial,
    verifiedAtMillis: now,
    lastSyncedAtMillis: now,
    lastErrorMessage: "",
  };
}

/**
 * Verifies a purchase token with Google Play Developer API (subscriptionsv2.get),
 * acknowledges unacknowledged active purchases, and updates Firestore.
 */
async function verifyTokenWithGooglePlay({ packageName, productId, basePlanId, purchaseToken, userId }) {
  if (packageName !== EXPECTED_PACKAGE_NAME) {
    throw new Error(`Invalid packageName '${packageName}'. Expected '${EXPECTED_PACKAGE_NAME}'.`);
  }
  if (!purchaseToken || typeof purchaseToken !== "string" || purchaseToken.length < 10) {
    throw new Error("Invalid Google Play purchaseToken.");
  }

  const publisher = createAndroidPublisherClient();
  const res = await publisher.purchases.subscriptionsv2.get({
    packageName,
    token: purchaseToken,
  });

  const subV2 = res.data;
  const lineItem = Array.isArray(subV2.lineItems) ? subV2.lineItems[0] : null;
  const verifiedProductId = (lineItem && lineItem.productId) || productId;
  if (verifiedProductId !== EXPECTED_PRODUCT_ID) {
    throw new Error(`Unexpected subscription productId '${verifiedProductId}'.`);
  }

  // Acknowledge unacknowledged active subscription (required by Google Play within 3 days)
  if (
    subV2.acknowledgementState === "ACKNOWLEDGEMENT_STATE_PENDING" &&
    (subV2.subscriptionState === "SUBSCRIPTION_STATE_ACTIVE" ||
      subV2.subscriptionState === "SUBSCRIPTION_STATE_IN_GRACE_PERIOD")
  ) {
    await publisher.purchases.subscriptions.acknowledge({
      packageName,
      subscriptionId: verifiedProductId,
      token: purchaseToken,
      requestBody: {},
    });
  }

  const membership = mapSubscriptionV2ToMembership(subV2, {
    userId,
    purchaseToken,
    fallbackProductId: verifiedProductId,
    fallbackBasePlanId: basePlanId,
  });

  // Persist purchase token hash -> userId index (server-only collection) + user membership record
  const tokenHash = membership.purchaseTokenHash;
  const batch = firestore.batch();
  batch.set(
    firestore.collection("purchase_token_index").doc(tokenHash),
    {
      userId: userId || "",
      productId: membership.productId,
      basePlanId: membership.basePlanId,
      status: membership.status,
      expirationTimeMillis: membership.expirationTimeMillis,
      updatedAtMillis: Date.now(),
    },
    { merge: true }
  );
  if (userId) {
    batch.set(firestore.collection("memberships").doc(userId), membership, { merge: true });
  }
  await batch.commit();

  return membership;
}

async function resolveOptionalFirebaseUid(req) {
  const authHeader = req.headers.authorization || "";
  if (!authHeader.startsWith("Bearer ")) return null;
  const idToken = authHeader.slice("Bearer ".length).trim();
  if (!idToken) return null;
  const decoded = await admin.auth().verifyIdToken(idToken);
  return decoded.uid;
}

const app = express();
app.use(express.json({ limit: "256kb" }));

app.get("/healthz", (_req, res) => {
  res.json({ ok: true, service: "paperpilot-subscription-verifier", packageName: EXPECTED_PACKAGE_NAME });
});

/**
 * POST /api/subscriptions/verify
 * Verifies a single Google Play subscription purchase token server-side.
 */
app.post("/api/subscriptions/verify", async (req, res) => {
  try {
    const uid = await resolveOptionalFirebaseUid(req);
    const { packageName, productId, basePlanId, purchaseToken } = req.body || {};
    if (!packageName || !productId || !purchaseToken) {
      return res.status(400).json({ error: "packageName, productId, and purchaseToken are required." });
    }
    const membership = await verifyTokenWithGooglePlay({
      packageName: String(packageName),
      productId: String(productId),
      basePlanId: String(basePlanId || ""),
      purchaseToken: String(purchaseToken),
      userId: uid || "",
    });
    return res.json({ verified: true, membership });
  } catch (err) {
    console.error("[verify] error:", err.message);
    return res.status(400).json({ error: err.message || "Purchase verification failed." });
  }
});

/**
 * POST /api/subscriptions/restore
 * Verifies all active Google Play purchase tokens submitted during Restore Purchases.
 */
app.post("/api/subscriptions/restore", async (req, res) => {
  try {
    const uid = await resolveOptionalFirebaseUid(req);
    const { packageName, purchases } = req.body || {};
    if (!packageName || !Array.isArray(purchases)) {
      return res.status(400).json({ error: "packageName and purchases[] are required." });
    }

    const verifiedList = [];
    for (const item of purchases.slice(0, 10)) {
      if (!item || !item.purchaseToken) continue;
      const membership = await verifyTokenWithGooglePlay({
        packageName: String(packageName),
        productId: String(item.productId || EXPECTED_PRODUCT_ID),
        basePlanId: String(item.basePlanId || ""),
        purchaseToken: String(item.purchaseToken),
        userId: uid || "",
      });
      verifiedList.push(membership);
    }

    const best =
      verifiedList.find((m) => m.status === "PRO_ACTIVE") ||
      verifiedList.find((m) => m.status === "PRO_CANCELLED") ||
      verifiedList[0] || {
        userId: uid || "",
        purchaseTokenHash: "",
        productId: "",
        basePlanId: "",
        status: "FREE",
        purchaseTimeMillis: 0,
        expirationTimeMillis: 0,
        autoRenewing: false,
        inFreeTrial: false,
        verifiedAtMillis: Date.now(),
        lastSyncedAtMillis: Date.now(),
        lastErrorMessage: "",
      };

    return res.json({ restored: true, membership: best });
  } catch (err) {
    console.error("[restore] error:", err.message);
    return res.status(400).json({ error: err.message || "Restore verification failed." });
  }
});

/**
 * GET /api/subscriptions/status
 * Returns authoritative membership status for the signed-in Firebase user across devices.
 */
app.get("/api/subscriptions/status", async (req, res) => {
  try {
    const uid = await resolveOptionalFirebaseUid(req);
    if (!uid) {
      return res.status(401).json({ error: "Valid Firebase Auth Bearer token is required." });
    }
    const snap = await firestore.collection("memberships").doc(uid).get();
    if (!snap.exists) {
      return res.json({
        membership: {
          userId: uid,
          status: "FREE",
          verifiedAtMillis: Date.now(),
          lastSyncedAtMillis: Date.now(),
        },
      });
    }
    const data = snap.data();
    const now = Date.now();
    if (
      (data.status === "PRO_ACTIVE" || data.status === "PRO_CANCELLED") &&
      data.expirationTimeMillis > 0 &&
      now >= data.expirationTimeMillis
    ) {
      data.status = "PRO_EXPIRED";
      data.autoRenewing = false;
      data.lastSyncedAtMillis = now;
      await snap.ref.set(data, { merge: true });
    }
    return res.json({ membership: data });
  } catch (err) {
    console.error("[status] error:", err.message);
    return res.status(401).json({ error: err.message || "Unable to fetch membership status." });
  }
});

/**
 * POST /api/subscriptions/rtdn
 * Google Cloud Pub/Sub Real-Time Developer Notifications endpoint.
 * Handles renewals, cancellations, revocations, refunds, grace periods, and expirations.
 */
app.post("/api/subscriptions/rtdn", async (req, res) => {
  try {
    // Verify Pub/Sub OIDC Bearer token when configured in production
    if (RTDN_PUBSUB_AUDIENCE) {
      const authHeader = req.headers.authorization || "";
      if (!authHeader.startsWith("Bearer ")) {
        return res.status(401).json({ error: "Missing Pub/Sub OIDC Bearer token." });
      }
      await oauth2Client.verifyIdToken({
        idToken: authHeader.slice("Bearer ".length),
        audience: RTDN_PUBSUB_AUDIENCE,
      });
    }

    const encodedData = req.body && req.body.message && req.body.message.data;
    if (!encodedData) {
      return res.status(400).json({ error: "Missing Pub/Sub message.data payload." });
    }

    const decoded = JSON.parse(Buffer.from(encodedData, "base64").toString("utf8"));
    const subNotification = decoded.subscriptionNotification;
    if (!subNotification || !subNotification.purchaseToken) {
      return res.status(200).json({ ignored: true });
    }

    const tokenHash = hashPurchaseToken(subNotification.purchaseToken);
    const indexSnap = await firestore.collection("purchase_token_index").doc(tokenHash).get();
    const mappedUid = indexSnap.exists ? indexSnap.data().userId || "" : "";

    // Notification Type 12 = SUBSCRIPTION_REVOKED (immediate refund/revocation)
    if (subNotification.notificationType === 12 && mappedUid) {
      const revoked = {
        userId: mappedUid,
        purchaseTokenHash: tokenHash,
        productId: subNotification.subscriptionId || EXPECTED_PRODUCT_ID,
        status: "PRO_EXPIRED",
        autoRenewing: false,
        expirationTimeMillis: Date.now(),
        verifiedAtMillis: Date.now(),
        lastSyncedAtMillis: Date.now(),
        lastErrorMessage: "Subscription revoked or refunded via Google Play.",
      };
      await firestore.collection("memberships").doc(mappedUid).set(revoked, { merge: true });
      return res.status(200).json({ processed: true, revoked: true });
    }

    await verifyTokenWithGooglePlay({
      packageName: decoded.packageName || EXPECTED_PACKAGE_NAME,
      productId: subNotification.subscriptionId || EXPECTED_PRODUCT_ID,
      basePlanId: indexSnap.exists ? indexSnap.data().basePlanId || "" : "",
      purchaseToken: subNotification.purchaseToken,
      userId: mappedUid,
    });

    return res.status(200).json({ processed: true });
  } catch (err) {
    console.error("[rtdn] error:", err.message);
    return res.status(500).json({ error: err.message });
  }
});

if (require.main === module) {
  app.listen(PORT, () => {
    console.log(`PaperPilot Subscription Verifier listening on port ${PORT}`);
  });
}

module.exports = { app, mapSubscriptionV2ToMembership, hashPurchaseToken };
