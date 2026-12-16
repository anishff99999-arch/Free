const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_123";
const BOB_UID = "bob_uid_456";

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
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated user cannot read or write profiles, sessions, or memories", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("sessions").get()
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("memories").doc("mem_1").set({
      userId: ALICE_UID,
      category: "preference",
      content: "Speak in Hindi",
      approved: true,
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Owner can create and partially update profile, session, message, and smart memory", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);
  const updated = new Date(Date.now() - 1000);

  // UserProfile
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Anish",
      preferredLanguage: "hi",
      aiProvider: "gemini",
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      preferredLanguage: "auto",
      updatedAt: updated,
    })
  );

  // ChatSession
  const sessionRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("sessions")
    .doc("session_1");
  await assertSucceeds(
    sessionRef.set({
      userId: ALICE_UID,
      title: "Kotlin Help",
      provider: "gemini",
      lastMessagePreview: "How does StateFlow work?",
      messageCount: 1,
      pinned: false,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    sessionRef.update({
      lastMessagePreview: "StateFlow emits state updates...",
      messageCount: 2,
      pinned: true,
      updatedAt: updated,
    })
  );

  // ChatMessage (must reference existing parent session)
  await assertSucceeds(
    sessionRef.collection("messages").doc("msg_1").set({
      userId: ALICE_UID,
      sessionId: "session_1",
      role: "assistant",
      content: "StateFlow is a state-holder observable flow.",
      provider: "gemini-4-hydrogen",
      sources: ["https://developer.android.com/kotlin/flow/stateflow-and-sharedflow"],
      createdAt: created,
    })
  );

  // SmartMemory
  const memRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("memories")
    .doc("mem_1");
  await assertSucceeds(
    memRef.set({
      userId: ALICE_UID,
      category: "preference",
      content: "User prefers concise Hindi + English explanations.",
      approved: true,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    memRef.update({
      approved: false,
      updatedAt: updated,
    })
  );

  // List queries succeed on owner's subcollections
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("sessions").get()
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("memories").get()
  );
});

test("Cross-user isolation blocks Bob from reading or writing Alice's data", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await db
      .collection("users")
      .doc(ALICE_UID)
      .collection("memories")
      .doc("mem_alice")
      .set({
        userId: ALICE_UID,
        category: "fact",
        content: "Private fact",
        approved: true,
        createdAt: new Date(Date.now() - 10000),
        updatedAt: new Date(Date.now() - 10000),
      });
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("memories").get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("memories")
      .doc("mem_alice")
      .update({ content: "Tampered", updatedAt: new Date(Date.now() - 1000) })
  );
});

test("Schema hardening rejects ghost fields, future timestamps, and immutable field tampering", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);

  // Reject ghost 'id' field (DocumentId trap)
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("memories")
      .doc("mem_bad_id")
      .set({
        id: "mem_bad_id",
        userId: ALICE_UID,
        category: "fact",
        content: "Should fail",
        approved: true,
        createdAt: created,
        updatedAt: created,
      })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("memories")
      .doc("mem_future")
      .set({
        userId: ALICE_UID,
        category: "fact",
        content: "Future timestamp",
        approved: true,
        createdAt: new Date(Date.now() + 60000),
        updatedAt: new Date(Date.now() + 60000),
      })
  );

  // Reject orphan message without parent session
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("sessions")
      .doc("missing_session")
      .collection("messages")
      .doc("msg_orphan")
      .set({
        userId: ALICE_UID,
        sessionId: "missing_session",
        role: "user",
        content: "Orphan",
        provider: "gemini",
        createdAt: created,
      })
  );

  // Reject immutable createdAt modification
  const memRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("memories")
    .doc("mem_immutable");
  await assertSucceeds(
    memRef.set({
      userId: ALICE_UID,
      category: "project",
      content: "Nova Flow AI",
      approved: true,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertFails(
    memRef.update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );
});
