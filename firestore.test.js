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

function validCharacterPayload(uid, timestamp) {
  return {
    userId: uid,
    name: "Inspector Wren",
    tagline: "Clockwork Noir Detective",
    avatarKey: "preset_detective",
    accentKey: "amber",
    traits: ["Observant", "Dry-witted", "Cynical"],
    backstory: "Once a watchmaker in the Brass Quarter, Wren now solves crimes across rain-slicked rooftops.",
    speakingStyle: "Short, clipped sentences laced with dry metaphor.",
    greeting: "Step out of the rain. What puzzle brought you to my door?",
    lastMessagePreview: "",
    messageCount: 0,
    createdAt: timestamp,
    updatedAt: timestamp,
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

test("Unauthenticated user cannot read or write characters or messages", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const past = new Date(Date.now() - 2000);

  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("characters").get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("characters")
      .doc("char_1")
      .set(validCharacterPayload(ALICE_UID, past))
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("characters")
      .doc("char_1")
      .collection("messages")
      .get()
  );
});

test("Owner can create, list, partially update, and delete CharacterPersona", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);

  const charRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("characters")
    .doc("char_1");

  // Create without @DocumentId `id` field
  await assertSucceeds(charRef.set(validCharacterPayload(ALICE_UID, created)));

  // List query matching Kotlin observeCharacters()
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("characters")
      .orderBy("updatedAt", "desc")
      .get()
  );

  // Action 1: Partial persona edit update
  await assertSucceeds(
    charRef.update({
      name: "Inspector Julian Wren",
      traits: ["Observant", "Stoic", "Witty"],
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Action 2: Partial chat metadata sync update
  await assertSucceeds(
    charRef.update({
      lastMessagePreview: "The gears never lie.",
      messageCount: 2,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Delete succeeds
  await assertSucceeds(charRef.delete());
});

test("Rejects @DocumentId `id`, ghost fields, future timestamps, and immutable field mutation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 10000);

  // Reject `id` field in create payload
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("characters")
      .doc("char_bad_id")
      .set({
        id: "char_bad_id",
        ...validCharacterPayload(ALICE_UID, created),
      })
  );

  // Reject ghost field
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("characters")
      .doc("char_ghost")
      .set({
        isVerified: true,
        ...validCharacterPayload(ALICE_UID, created),
      })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("characters")
      .doc("char_future")
      .set(validCharacterPayload(ALICE_UID, new Date(Date.now() + 60000)))
  );

  // Create valid doc, then test immutable createdAt / userId rejection on update
  const charRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("characters")
    .doc("char_1");
  await assertSucceeds(charRef.set(validCharacterPayload(ALICE_UID, created)));

  await assertFails(
    charRef.update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Mixing persona edit fields and chat metadata fields in single update is rejected by action-based hasOnly
  await assertFails(
    charRef.update({
      name: "Tampered",
      messageCount: 99,
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Cross-user isolation blocks Bob from reading or writing Alice's characters and messages", async () => {
  const past = new Date(Date.now() - 10000);
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await db
      .collection("users")
      .doc(ALICE_UID)
      .collection("characters")
      .doc("alice_char")
      .set(validCharacterPayload(ALICE_UID, past));
    await db
      .collection("users")
      .doc(ALICE_UID)
      .collection("characters")
      .doc("alice_char")
      .collection("messages")
      .doc("msg_1")
      .set({
        userId: ALICE_UID,
        characterId: "alice_char",
        role: "user",
        text: "Hello Wren",
        createdAt: past,
      });
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("characters")
      .doc("alice_char")
      .get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("characters").get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("characters")
      .doc("alice_char")
      .update({
        name: "Hijacked",
        updatedAt: new Date(Date.now() - 1000),
      })
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("characters")
      .doc("alice_char")
      .collection("messages")
      .get()
  );
});

test("Owner can create, list, and delete ChatMessages for an existing character; rejects invalid roles or orphaned messages", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const past = new Date(Date.now() - 5000);

  const charRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("characters")
    .doc("char_1");
  await assertSucceeds(charRef.set(validCharacterPayload(ALICE_UID, past)));

  const msgRef = charRef.collection("messages").doc("msg_1");
  await assertSucceeds(
    msgRef.set({
      userId: ALICE_UID,
      characterId: "char_1",
      role: "user",
      text: "What happened at the clocktower?",
      createdAt: new Date(Date.now() - 1000),
    })
  );

  await assertSucceeds(
    charRef.collection("messages").orderBy("createdAt", "asc").get()
  );

  // Reject invalid role
  await assertFails(
    charRef.collection("messages").doc("msg_bad_role").set({
      userId: ALICE_UID,
      characterId: "char_1",
      role: "system",
      text: "Injected",
      createdAt: new Date(Date.now() - 1000),
    })
  );

  // Reject orphaned message for non-existent character
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("characters")
      .doc("missing_char")
      .collection("messages")
      .doc("msg_orphan")
      .set({
        userId: ALICE_UID,
        characterId: "missing_char",
        role: "user",
        text: "Orphan",
        createdAt: new Date(Date.now() - 1000),
      })
  );

  // Reject message update (immutable)
  await assertFails(msgRef.update({ text: "Edited" }));

  // Delete succeeds
  await assertSucceeds(msgRef.delete());
});
