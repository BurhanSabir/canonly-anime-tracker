const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { createRequire } = require("node:module");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

const rulesRequire = createRequire(require.resolve("@firebase/rules-unit-testing"));
const firebaseCompat = rulesRequire("firebase/compat/app");
rulesRequire("firebase/compat/firestore");
const { FieldValue, Timestamp } = firebaseCompat.firestore;

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validNarutoPayload(overrides = {}) {
  return {
    title: "Naruto",
    coverImageUrl: "https://s4.anilist.co/file/anilistcdn/media/anime/cover/medium/bx20-LxrQIb062k1L.jpg",
    accentColor: 4293622820,
    totalEpisodes: 220,
    status: "WATCHING",
    currentEpisode: 5,
    rating: 9,
    startedAt: 1730000000000,
    updatedAt: 1730000005000,
    serverUpdatedAt: FieldValue.serverTimestamp(),
    isDeleted: false,
    watchedEpisodes: [1, 2, 3, 4, 5],
    ...overrides,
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

test("Unauthenticated user cannot read, list, or write watchlist entries", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("list").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("list").doc("20").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("list").doc("20").set(validNarutoPayload()));
});

test("Authenticated user can create, update, list, tombstone, and delete own watchlist entries", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const docRef = aliceDb.collection("users").doc(ALICE_UID).collection("list").doc("20");

  await assertSucceeds(docRef.set(validNarutoPayload()));
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("list").get());
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("list")
      .where("serverUpdatedAt", ">", Timestamp.fromMillis(0))
      .orderBy("serverUpdatedAt", "asc")
      .get()
  );

  // Update progress & status
  await assertSucceeds(
    docRef.set(
      validNarutoPayload({
        status: "COMPLETED",
        currentEpisode: 220,
        completedAt: 1730001000000,
        updatedAt: 1730001000000,
        watchedEpisodes: [1, 2, 3, 4, 5, 220],
      })
    )
  );

  // Soft-delete tombstone
  await assertSucceeds(
    docRef.set(
      validNarutoPayload({
        isDeleted: true,
        updatedAt: 1730002000000,
        watchedEpisodes: [],
      })
    )
  );

  // Hard delete (account deletion)
  await assertSucceeds(docRef.delete());
});

test("Authenticated user cannot access or mutate another user's watchlist or root collections", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(BOB_UID).collection("list").doc("20").set(validNarutoPayload());
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("list").get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("list").doc("20").get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("list").doc("20").set(validNarutoPayload()));
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("list").doc("20").delete());

  // Arbitrary collections denied by global safety net
  await assertFails(aliceDb.collection("users").doc(ALICE_UID).set({ email: "alice@example.com" }));
  await assertFails(aliceDb.collection("users").doc(ALICE_UID).collection("episodes").doc("1").set({ ep: 1 }));
});

test("Rejects invalid doc IDs, invalid statuses, ghost fields, and out-of-range ratings", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();

  // Non-numeric doc ID rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("list").doc("naruto_bad").set(validNarutoPayload())
  );

  // Ghost field rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("list").doc("20").set(
      validNarutoPayload({ adminBypass: true })
    )
  );

  // Invalid status rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("list").doc("20").set(
      validNarutoPayload({ status: "INVALID" })
    )
  );

  // Rating out of 1..10 range rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("list").doc("20").set(
      validNarutoPayload({ rating: 11 })
    )
  );

  // Missing serverUpdatedAt rejected
  const missingServerTs = validNarutoPayload();
  delete missingServerTs.serverUpdatedAt;
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("list").doc("20").set(missingServerTs)
  );

  // Client-supplied serverUpdatedAt (not request.time) rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("list").doc("20").set(
      validNarutoPayload({ serverUpdatedAt: Timestamp.fromMillis(1730000005000) })
    )
  );

  // Legacy doc missing serverUpdatedAt can be backfilled on update with FieldValue.serverTimestamp()
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const legacy = validNarutoPayload();
    delete legacy.serverUpdatedAt;
    await ctx.firestore().collection("users").doc(ALICE_UID).collection("list").doc("269").set(legacy);
  });
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("list").doc("269").set(validNarutoPayload({ title: "Bleach" }))
  );
});

test("botUsage allows only users/{uid}/meta/botUsage for owner with strict schema", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  const aliceUsageRef = aliceDb.collection("users").doc(ALICE_UID).collection("meta").doc("botUsage");

  // Unauthenticated access denied
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("meta").doc("botUsage").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("meta").doc("botUsage").set({
      date: "2026-12-17",
      count: 1,
      updatedAt: FieldValue.serverTimestamp(),
    })
  );

  // List queries on meta collection are denied
  await assertFails(aliceDb.collection("users").doc(ALICE_UID).collection("meta").get());

  // Other document names in meta collection are denied
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("meta").doc("settings").set({
      date: "2026-12-17",
      count: 1,
      updatedAt: FieldValue.serverTimestamp(),
    })
  );

  // Owner create & update succeed with valid payload
  await assertSucceeds(
    aliceUsageRef.set({
      date: "2026-12-17",
      count: 1,
      updatedAt: FieldValue.serverTimestamp(),
    })
  );
  await assertSucceeds(aliceUsageRef.get());
  await assertSucceeds(
    aliceUsageRef.update({
      date: "2026-12-17",
      count: 2,
      updatedAt: FieldValue.serverTimestamp(),
    })
  );

  // Cross-user read/write/delete denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("meta").doc("botUsage").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("meta").doc("botUsage").set({
      date: "2026-12-17",
      count: 0,
      updatedAt: FieldValue.serverTimestamp(),
    })
  );

  // Invalid date format, negative count, extra field, and future timestamp rejected
  await assertFails(
    aliceUsageRef.set({
      date: "12-17-2026",
      count: 1,
      updatedAt: FieldValue.serverTimestamp(),
    })
  );
  await assertFails(
    aliceUsageRef.set({
      date: "2026-12-17",
      count: -1,
      updatedAt: FieldValue.serverTimestamp(),
    })
  );
  await assertFails(
    aliceUsageRef.set({
      date: "2026-12-17",
      count: 1,
      updatedAt: FieldValue.serverTimestamp(),
      adminOverride: true,
    })
  );
  await assertFails(
    aliceUsageRef.set({
      date: "2026-12-17",
      count: 1,
      updatedAt: Timestamp.fromMillis(Date.now() + 60000),
    })
  );

  // Owner delete succeeds (account deletion cleanup)
  await assertSucceeds(aliceUsageRef.delete());
});

test("botReports: signed-in users can only send a valid report, and nobody can read them", async () => {
  const report = (overrides = {}) => ({
    question: "Is episode 26 filler?",
    answer: "Yes, it is.",
    reason: "wrong",
    appVersion: "1.0.0",
    createdAt: FieldValue.serverTimestamp(),
    ...overrides,
  });
  const reports = testEnv.authenticatedContext(ALICE_UID).firestore().collection("botReports");
  const signedOut = testEnv.unauthenticatedContext().firestore().collection("botReports");

  await assertSucceeds(reports.doc("r1").set(report()));
  await assertFails(signedOut.doc("r2").set(report()));
  await assertFails(reports.doc("r1").get());
  await assertFails(reports.get());
  await assertFails(reports.doc("r1").update({ reason: "other" }));
  await assertFails(reports.doc("r1").delete());

  await assertFails(reports.doc("r3").set(report({ reason: "because" })));
  await assertFails(reports.doc("r3").set(report({ question: "" })));
  await assertFails(reports.doc("r3").set(report({ answer: "a".repeat(8001) })));
  await assertFails(reports.doc("r3").set(report({ userId: ALICE_UID })));
  await assertFails(reports.doc("r3").set(report({ createdAt: Timestamp.fromMillis(0) })));
});
