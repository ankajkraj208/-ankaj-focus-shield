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

const past = (ms = 2000) => new Date(Date.now() - ms);

test("Unauthenticated user cannot read or write any Ankaj collection", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("users").doc(ALICE_UID).get());
  await assertFails(unauth.collection("studyRooms").where("visibility", "==", "PUBLIC").get());
  await assertFails(unauth.collection("roomInvites").doc("ABC123").get());
});

test("UserProfile create, partial update, and cross-user isolation", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = past(5000);

  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Ankaj",
      language: "hinglish",
      dailyGoalMinutes: 120,
      currentStreak: 3,
      longestStreak: 7,
      totalFocusMinutes: 360,
      strictModeDefault: false,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Partial update allowed
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).update({
      language: "hi",
      dailyGoalMinutes: 180,
      updatedAt: past(1000),
    })
  );

  // Cross-user read/write blocked
  await assertFails(bob.collection("users").doc(ALICE_UID).get());
  await assertFails(bob.collection("users").doc(ALICE_UID).update({ displayName: "Hacked", updatedAt: past(1000) }));

  // Immutable createdAt mutation blocked
  await assertFails(
    alice.collection("users").doc(ALICE_UID).update({
      createdAt: past(500),
      updatedAt: past(500),
    })
  );

  // Ghost field blocked
  await assertFails(
    bob.collection("users").doc(BOB_UID).set({
      userId: BOB_UID,
      displayName: "Bob",
      language: "en",
      dailyGoalMinutes: 60,
      currentStreak: 0,
      longestStreak: 0,
      totalFocusMinutes: 0,
      strictModeDefault: false,
      isAdmin: true,
      createdAt: created,
      updatedAt: created,
    })
  );
});

test("FocusSession create, active update, terminal lock, and list isolation", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const started = past(10000);

  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("sessions").doc("s1").set({
      userId: ALICE_UID,
      subject: "Physics",
      mode: "POMODORO",
      plannedMinutes: 25,
      completedMinutes: 0,
      status: "ACTIVE",
      distractionsBlocked: 0,
      startedAt: started,
      createdAt: started,
      updatedAt: started,
    })
  );

  await assertSucceeds(alice.collection("users").doc(ALICE_UID).collection("sessions").get());
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("sessions").get());

  // Complete session
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("sessions").doc("s1").update({
      completedMinutes: 25,
      status: "COMPLETED",
      distractionsBlocked: 2,
      endedAt: past(1000),
      updatedAt: past(1000),
    })
  );

  // Terminal state lock prevents editing completed session
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("sessions").doc("s1").update({
      completedMinutes: 99,
      updatedAt: past(500),
    })
  );
});

test("AppRule, DailyStat, and CoachMessage CRUD bounds", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = past(3000);

  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("appRules").doc("com_instagram_android").set({
      userId: ALICE_UID,
      packageName: "com.instagram.android",
      appLabel: "Instagram",
      dailyLimitMinutes: 20,
      blockMode: "SOFT_PAUSE",
      blockShorts: true,
      ruleEnabled: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("dailyStats").doc("2026-12-26").set({
      userId: ALICE_UID,
      dateKey: "2026-12-26",
      focusMinutes: 90,
      sessionsCompleted: 3,
      distractionsBlocked: 5,
      screenTimeMinutes: 140,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("coachMessages").doc("m1").set({
      userId: ALICE_UID,
      role: "user",
      content: "How do I stop scrolling Shorts?",
      language: "en",
      createdAt: now,
    })
  );

  // Reject future timestamp
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("coachMessages").doc("m2").set({
      userId: ALICE_UID,
      role: "model",
      content: "Bad timestamp",
      language: "en",
      createdAt: new Date(Date.now() + 60000),
    })
  );

  // Reject update on immutable coach message
  await assertFails(
    alice.collection("users").doc(ALICE_UID).collection("coachMessages").doc("m1").update({
      content: "Edited",
    })
  );
});

test("StudyRoom create, public query, join/leave, invite lookup, member & pulse", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = past(5000);

  await assertSucceeds(
    alice.collection("studyRooms").doc("room_jee1").set({
      title: "Late Night Grinders",
      subject: "JEE Physics",
      inviteCode: "JEE123",
      hostUid: ALICE_UID,
      visibility: "PUBLIC",
      roomActive: true,
      memberUids: [ALICE_UID],
      memberCount: 1,
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    alice.collection("roomInvites").doc("JEE123").set({
      roomId: "room_jee1",
      hostUid: ALICE_UID,
      title: "Late Night Grinders",
      subject: "JEE Physics",
      createdAt: created,
    })
  );

  // Public filtered query succeeds; unfiltered query fails
  await assertSucceeds(alice.collection("studyRooms").where("visibility", "==", "PUBLIC").get());
  await assertSucceeds(bob.collection("studyRooms").where("visibility", "==", "PUBLIC").get());
  await assertFails(bob.collection("studyRooms").get());

  // Bob looks up invite code and joins room
  await assertSucceeds(bob.collection("roomInvites").doc("JEE123").get());
  await assertFails(bob.collection("roomInvites").get());

  await assertSucceeds(
    bob.collection("studyRooms").doc("room_jee1").update({
      memberUids: [ALICE_UID, BOB_UID],
      memberCount: 2,
      updatedAt: past(1000),
    })
  );

  // Bob cannot kick host or spoof count
  await assertFails(
    bob.collection("studyRooms").doc("room_jee1").update({
      title: "Hijacked",
      updatedAt: past(500),
    })
  );

  // Member status & pulse
  await assertSucceeds(
    bob.collection("studyRooms").doc("room_jee1").collection("members").doc(BOB_UID).set({
      memberUid: BOB_UID,
      displayName: "Bob",
      status: "FOCUSING",
      activeSubject: "Calculus",
      todayFocusMinutes: 50,
      streakCount: 4,
      roomVisibility: "PUBLIC",
      memberUids: [ALICE_UID, BOB_UID],
      lastPulseAt: past(1000),
    })
  );

  await assertSucceeds(
    bob.collection("studyRooms").doc("room_jee1").collection("pulses").doc("p1").set({
      roomId: "room_jee1",
      senderUid: BOB_UID,
      senderName: "Bob",
      message: "Stay locked in!",
      roomVisibility: "PUBLIC",
      memberUids: [ALICE_UID, BOB_UID],
      createdAt: past(1000),
    })
  );

  // Bob leaves room
  await assertSucceeds(
    bob.collection("studyRooms").doc("room_jee1").update({
      memberUids: [ALICE_UID],
      memberCount: 1,
      updatedAt: past(500),
    })
  );
});
