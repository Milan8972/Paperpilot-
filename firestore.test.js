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
