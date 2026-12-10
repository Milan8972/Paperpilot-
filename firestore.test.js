const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_pilot_1";
const BOB_UID = "bob_pilot_2";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Unauthenticated users are denied across all PaperPilot collections", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("shared_documents").get());
  await assertFails(unauth.collection("signature_requests").get());
  await assertFails(unauth.collection("workspaces").get());
  await assertFails(
    unauth.collection("shared_documents").doc("doc_1").set({
      ownerId: ALICE_UID,
      title: "Unauth",
      shareToken: "pp_12345678",
      accessMode: "LINK_VIEW",
      reviewStatus: "OPEN",
      pageCount: 2,
      summaryExcerpt: "",
      memberUids: [ALICE_UID],
      createdAt: new Date(Date.now() - 2000),
      updatedAt: new Date(Date.now() - 2000),
    })
  );
});

test("Shared documents: Kotlin create, update, filtered query, comment, and terminal ARCHIVED lock", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("shared_documents").doc("doc_alpha").set({
      ownerId: ALICE_UID,
      title: "Q1 Architecture Spec.pdf",
      shareToken: "pp_abcdef123456",
      accessMode: "LINK_COMMENT",
      reviewStatus: "OPEN",
      pageCount: 5,
      summaryExcerpt: "Executive architecture overview",
      memberUids: [ALICE_UID],
      createdAt: now,
      updatedAt: now,
    })
  );

  // Ghost field rejected (Shadow Update / Create test)
  await assertFails(
    aliceDb.collection("shared_documents").doc("doc_ghost").set({
      id: "doc_ghost",
      ownerId: ALICE_UID,
      title: "Ghost",
      shareToken: "pp_abcdef999999",
      accessMode: "LINK_VIEW",
      reviewStatus: "OPEN",
      pageCount: 1,
      summaryExcerpt: "",
      memberUids: [ALICE_UID],
      createdAt: now,
      updatedAt: now,
    })
  );

  // Filtered Kotlin query succeeds; unfiltered list fails
  await assertSucceeds(
    aliceDb.collection("shared_documents").where("memberUids", "array-contains", ALICE_UID).get()
  );
  await assertFails(aliceDb.collection("shared_documents").get());

  // Cross-user Bob denied
  await assertFails(bobDb.collection("shared_documents").doc("doc_alpha").get());

  // Add comment under shared_documents/doc_alpha/comments
  await assertSucceeds(
    aliceDb
      .collection("shared_documents")
      .doc("doc_alpha")
      .collection("comments")
      .doc("c_1")
      .set({
        ownerId: ALICE_UID,
        authorId: ALICE_UID,
        authorName: "Alice",
        pageNumber: 2,
        body: "Please verify section 2.4 figures.",
        resolved: false,
        memberUids: [ALICE_UID],
        createdAt: now,
        updatedAt: now,
      })
  );

  await assertSucceeds(
    aliceDb
      .collection("shared_documents")
      .doc("doc_alpha")
      .collection("comments")
      .where("memberUids", "array-contains", ALICE_UID)
      .get()
  );

  // Transition to ARCHIVED terminal state, then ensure further updates fail
  await assertSucceeds(
    aliceDb.collection("shared_documents").doc("doc_alpha").update({
      reviewStatus: "ARCHIVED",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    aliceDb.collection("shared_documents").doc("doc_alpha").update({
      reviewStatus: "OPEN",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Signature requests: Kotlin create, progress update, terminal COMPLETED lock, and cross-user denial", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("signature_requests").doc("req_1").set({
      ownerId: ALICE_UID,
      documentTitle: "Mutual NDA.pdf",
      recipientEmails: ["partner@example.com"],
      signedCount: 0,
      totalRecipients: 1,
      status: "PENDING",
      auditSummary: "Created e-signature request",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("signature_requests").where("ownerId", "==", ALICE_UID).get()
  );
  await assertFails(bobDb.collection("signature_requests").doc("req_1").get());

  // Complete signature request
  await assertSucceeds(
    aliceDb.collection("signature_requests").doc("req_1").update({
      signedCount: 1,
      status: "COMPLETED",
      auditSummary: "Recorded signature 1/1.",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Terminal COMPLETED state prevents further mutation
  await assertFails(
    aliceDb.collection("signature_requests").doc("req_1").update({
      status: "PENDING",
      signedCount: 0,
      auditSummary: "Reverted",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Team workspaces: owner create, filtered query, and future timestamp rejection", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 3000);

  await assertSucceeds(
    aliceDb.collection("workspaces").doc("ws_legal").set({
      ownerId: ALICE_UID,
      name: "Legal Review Team",
      description: "Contracts and compliance PDFs",
      memberUids: [ALICE_UID],
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("workspaces").where("memberUids", "array-contains", ALICE_UID).get()
  );

  // Future timestamp rejected
  await assertFails(
    aliceDb.collection("workspaces").doc("ws_future").set({
      ownerId: ALICE_UID,
      name: "Tampered Time",
      description: "",
      memberUids: [ALICE_UID],
      createdAt: new Date(Date.now() + 120000),
      updatedAt: new Date(Date.now() + 120000),
    })
  );
});

test("Memberships: owner read-only allowed; cross-user read, list, and client Pro spoofing denied", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("memberships").doc(ALICE_UID).set({
      userId: ALICE_UID,
      purchaseTokenHash: "sha256_hash_abc123",
      productId: "paperpilot_pro_subscription",
      basePlanId: "yearly-base",
      status: "PRO_ACTIVE",
      purchaseTimeMillis: Date.now() - 86400000,
      expirationTimeMillis: Date.now() + 86400000 * 364,
      autoRenewing: true,
      inFreeTrial: false,
      verifiedAtMillis: Date.now(),
      lastSyncedAtMillis: Date.now(),
    });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();

  // Owner can read own server-verified membership
  await assertSucceeds(aliceDb.collection("memberships").doc(ALICE_UID).get());

  // Cross-user read, collection list, and unauth read denied
  await assertFails(bobDb.collection("memberships").doc(ALICE_UID).get());
  await assertFails(aliceDb.collection("memberships").get());
  await assertFails(unauthDb.collection("memberships").doc(ALICE_UID).get());

  // Client MUST NEVER be allowed to spoof or mutate PRO_ACTIVE directly
  await assertFails(
    bobDb.collection("memberships").doc(BOB_UID).set({
      userId: BOB_UID,
      status: "PRO_ACTIVE",
      expirationTimeMillis: Date.now() + 86400000 * 365,
      verifiedAtMillis: Date.now(),
      lastSyncedAtMillis: Date.now(),
    })
  );
  await assertFails(
    aliceDb.collection("memberships").doc(ALICE_UID).update({
      expirationTimeMillis: Date.now() + 86400000 * 999,
    })
  );
  await assertFails(aliceDb.collection("memberships").doc(ALICE_UID).delete());
});

test("Support tickets & feature requests: owner create/query allowed; cross-user, unauth, and response tampering denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 2000);

  // Support ticket create succeeds for owner
  await assertSucceeds(
    aliceDb.collection("support_tickets").doc("tk_1001").set({
      ownerId: ALICE_UID,
      subject: "OCR output spacing",
      category: "PDF_TOOLS",
      description: "Scanned receipt OCR misses line breaks on narrow receipts.",
      includeDiagnostics: true,
      diagnosticSummary: "PaperPilot v1.0 (SDK 36)",
      attachmentName: "receipt_sample.png",
      status: "OPEN",
      latestResponse: "",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Scoped owner list succeeds; unfiltered list and cross-user get fail
  await assertSucceeds(
    aliceDb.collection("support_tickets").where("ownerId", "==", ALICE_UID).get()
  );
  await assertFails(aliceDb.collection("support_tickets").get());
  await assertFails(bobDb.collection("support_tickets").doc("tk_1001").get());
  await assertFails(unauthDb.collection("support_tickets").doc("tk_1001").get());

  // Client cannot forge support staff response
  await assertFails(
    aliceDb.collection("support_tickets").doc("tk_1001").update({
      latestResponse: "Forged staff reply",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Owner can close own ticket
  await assertSucceeds(
    aliceDb.collection("support_tickets").doc("tk_1001").update({
      status: "CLOSED",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Feature request create succeeds for owner; update/delete and cross-user denied
  await assertSucceeds(
    aliceDb.collection("feature_requests").doc("fr_abcdef123456").set({
      ownerId: ALICE_UID,
      title: "Dark sepia reading theme",
      category: "PREFERENCES",
      description: "Add a warm sepia paper tint option inside the PDF reader.",
      attachmentName: "",
      fingerprint: "abcdef1234567890",
      status: "SUBMITTED",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("feature_requests").where("ownerId", "==", ALICE_UID).get()
  );
  await assertFails(bobDb.collection("feature_requests").doc("fr_abcdef123456").get());
  await assertFails(
    aliceDb.collection("feature_requests").doc("fr_abcdef123456").update({
      status: "SHIPPED",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Private user profile & subcollections (settings, documents, activity): owner CRUD/list allowed; cross-user, unauth, and tampering denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const created = new Date(Date.now() - 5000);
  const updated = new Date(Date.now() - 1000);

  // 1. User profile create (exact UserCloudRepository.syncUserProfileOnLogin payload)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice Pilot",
      email: "alice@example.com",
      photoUrl: "https://example.com/alice.png",
      provider: "google.com",
      createdAt: created,
      lastLoginAt: created,
      updatedAt: created,
    })
  );

  // Owner read succeeds; collection list, cross-user read, and unauth read denied
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).get());
  await assertFails(aliceDb.collection("users").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());

  // Ghost field / planTier spoofing rejected on create
  await assertFails(
    bobDb.collection("users").doc(BOB_UID).set({
      userId: BOB_UID,
      displayName: "Bob",
      email: "bob@example.com",
      provider: "google.com",
      role: "admin",
      createdAt: created,
      lastLoginAt: created,
      updatedAt: created,
    })
  );

  // Owner update displayName & lastLoginAt succeeds; immutable createdAt/provider tamper denied
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      displayName: "Alice Updated",
      lastLoginAt: updated,
      updatedAt: updated,
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      provider: "spoofed",
      updatedAt: updated,
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: updated,
      updatedAt: updated,
    })
  );

  // 2. Private settings subcollection (users/{uid}/settings/preferences)
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("settings").doc("preferences").set({
      themeMode: "LIGHT",
      appLanguage: "English",
      defaultReaderMode: "CONTINUOUS",
      ocrLanguage: "Latin / English",
      scanQuality: "High",
      compressionQuality: "Medium",
      updatedAt: updated,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("settings").doc("preferences").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("settings").doc("preferences").get()
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("settings").doc("preferences").get()
  );

  // 3. Private document metadata subcollection (users/{uid}/documents/{docId})
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("documents").doc("doc_a1b2c3d4e5f6").set({
      title: "Signed_Contract.pdf",
      pageCount: 4,
      fileSizeBytes: 245760,
      starred: true,
      encrypted: false,
      ocrProcessed: true,
      lastOpenedAt: updated,
      updatedAt: updated,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("documents").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("documents").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("documents").doc("doc_a1b2c3d4e5f6").delete()
  );
  // Future timestamp rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("documents").doc("doc_future").set({
      title: "Future.pdf",
      pageCount: 1,
      fileSizeBytes: 1024,
      starred: false,
      encrypted: false,
      ocrProcessed: false,
      lastOpenedAt: new Date(Date.now() + 120000),
      updatedAt: new Date(Date.now() + 120000),
    })
  );

  // 4. Private activity subcollection (users/{uid}/activity/{activityId})
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("activity").doc("act_123456789abc").set({
      toolId: "MERGE_PDF",
      documentName: "Merged_Report.pdf",
      succeeded: true,
      createdAt: updated,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("activity").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("activity").get()
  );
  // Activity records are append-only (update denied)
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("activity").doc("act_123456789abc").update({
      succeeded: false,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("activity").doc("act_123456789abc").delete()
  );
});


