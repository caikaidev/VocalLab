const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validSettingsPayload(uid, timestamp = new Date(Date.now() - 5000)) {
  return {
    userId: uid,
    targetAccent: "US",
    ttsEngine: "GEMINI_TTS",
    currency: "CNY",
    usdToCnyRate: 7.25,
    monthlyBudgetUsd: 5.0,
    inputPricePer1M: 0.3,
    outputPricePer1M: 2.5,
    ttsInputPricePer1M: 0.5,
    ttsOutputPricePer1M: 10.0,
    createdAt: timestamp,
    updatedAt: timestamp,
  };
}

function validSessionPayload(uid, timestamp = new Date(Date.now() - 5000)) {
  return {
    userId: uid,
    mode: "ACCENT",
    accent: "US",
    title: "Ordering morning coffee",
    targetText: "Could I have an iced oat milk latte with light ice, please?",
    transcript: "Could I have an iced oat milk latte with light ice please",
    overallScore: 91,
    accuracyScore: 93,
    fluencyScore: 89,
    intonationScore: 90,
    rhythmScore: 92,
    summaryFeedback: "Great linking on 'an iced', slightly lengthen 'oat'.",
    weakWords: ["oat", "latte"],
    createdAt: timestamp,
  };
}

function validUsageLogPayload(uid, timestamp = new Date(Date.now() - 5000)) {
  return {
    userId: uid,
    operation: "ACCENT_SCORING",
    modelName: "gemini-4-hydrogen",
    promptTokens: 640,
    candidatesTokens: 210,
    thoughtsTokens: 48,
    totalTokens: 898,
    audioSeconds: 4.8,
    costUsd: 0.000717,
    label: "Ordering morning coffee",
    createdAt: timestamp,
  };
}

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

test("Unauthenticated user: denied across all collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set(validSettingsPayload(ALICE_UID))
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("practice_sessions").get()
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("usage_logs").get()
  );
});

test("Owner: create, read, and partial update UserSettings succeed; invalid/ghost fields rejected", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const docRef = aliceDb.collection("users").doc(ALICE_UID);

  await assertSucceeds(docRef.set(validSettingsPayload(ALICE_UID)));
  await assertSucceeds(docRef.get());

  // Partial update mirroring Kotlin UserSettingsRepository.updateSettings()
  await assertSucceeds(
    docRef.update({
      targetAccent: "UK",
      currency: "USD",
      monthlyBudgetUsd: 10.0,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject immutable createdAt modification
  await assertFails(
    docRef.update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject shadow/ghost field injection
  await assertFails(
    docRef.update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject invalid accent enum
  await assertFails(
    docRef.update({
      targetAccent: "AU",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject tampered future timestamp
  await assertFails(
    docRef.update({
      monthlyBudgetUsd: 12.0,
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});

test("Owner: create, list, and delete PracticeSession and UsageLog mirror Kotlin queries", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const sessionsCol = aliceDb.collection("users").doc(ALICE_UID).collection("practice_sessions");
  const logsCol = aliceDb.collection("users").doc(ALICE_UID).collection("usage_logs");

  // Empty collection list queries must succeed
  await assertSucceeds(sessionsCol.orderBy("createdAt", "desc").limit(50).get());
  await assertSucceeds(logsCol.orderBy("createdAt", "desc").limit(200).get());

  // Create valid session & usage log (NO @DocumentId "id" key)
  await assertSucceeds(sessionsCol.doc("sess_1").set(validSessionPayload(ALICE_UID)));
  await assertSucceeds(logsCol.doc("log_1").set(validUsageLogPayload(ALICE_UID)));

  // List queries matching Kotlin repositories
  await assertSucceeds(sessionsCol.orderBy("createdAt", "desc").limit(50).get());
  await assertSucceeds(logsCol.orderBy("createdAt", "desc").limit(200).get());

  // Reject @DocumentId "id" field or score out of bounds
  await assertFails(
    sessionsCol.doc("sess_bad_id").set({
      ...validSessionPayload(ALICE_UID),
      id: "sess_bad_id",
    })
  );
  await assertFails(
    sessionsCol.doc("sess_bad_score").set({
      ...validSessionPayload(ALICE_UID),
      overallScore: 150,
    })
  );

  // Reject updates on append-only logs
  await assertFails(logsCol.doc("log_1").update({ costUsd: 0.0 }));
  await assertFails(sessionsCol.doc("sess_1").update({ overallScore: 100 }));

  // Owner can delete own entries
  await assertSucceeds(sessionsCol.doc("sess_1").delete());
  await assertSucceeds(logsCol.doc("log_1").delete());
});

test("Cross-user isolation: Alice cannot read or write Bob's data", async () => {
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await db.collection("users").doc(BOB_UID).set(validSettingsPayload(BOB_UID));
    await db
      .collection("users")
      .doc(BOB_UID)
      .collection("practice_sessions")
      .doc("bob_s1")
      .set(validSessionPayload(BOB_UID));
    await db
      .collection("users")
      .doc(BOB_UID)
      .collection("usage_logs")
      .doc("bob_l1")
      .set(validUsageLogPayload(BOB_UID));
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection("users").doc(BOB_UID).get());
  await assertFails(aliceDb.collection("users").get());
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("practice_sessions").get()
  );
  await assertFails(
    aliceDb.collection("users").doc(BOB_UID).collection("usage_logs").get()
  );
  await assertFails(
    aliceDb
      .collection("users")
      .doc(BOB_UID)
      .collection("usage_logs")
      .doc("spoof")
      .set(validUsageLogPayload(ALICE_UID))
  );
});
