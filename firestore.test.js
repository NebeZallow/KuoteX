const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const assert = require("node:assert/strict");
const { EventEmitter, once } = require("node:events");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";
const CHARLIE_UID = "charlie_789";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function directChatId(a, b) {
  return a < b ? `direct_${a}_${b}` : `direct_${b}_${a}`;
}

function validUserPayload(overrides = {}) {
  const now = Date.now() - 1000;
  return {
    username: "alice",
    display_name: "Alice KuoteX",
    balance: 0,
    role: "user",
    vip_status: false,
    vip_expiration: 0,
    available_boost_votes: 0,
    allocated_boosts: [],
    pinned_gifts_count: 0,
    created_at: now,
    updated_at: now,
    ...overrides,
  };
}

function validChatPayload(overrides = {}) {
  return {
    id: directChatId(ALICE_UID, BOB_UID),
    participants: [ALICE_UID, BOB_UID],
    participantNames: {
      [ALICE_UID]: "Alice",
      [BOB_UID]: "Bob",
    },
    lastMessage: "",
    lastMessageTimestamp: Date.now() - 1000,
    lastSenderId: "",
    unreadCounts: {
      [ALICE_UID]: 0,
      [BOB_UID]: 0,
    },
    createdAt: new Date(Date.now() - 2000),
    isDirect: true,
    ...overrides,
  };
}

function validMessagePayload(chatId, senderId, overrides = {}) {
  return {
    id: "msg_1",
    chatId,
    senderId,
    receiverId: BOB_UID,
    text: "Hello KuoteX!",
    timestamp: Date.now() - 1000,
    isDelivered: true,
    isRead: false,
    createdAt: new Date(Date.now() - 1000),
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

// =========================================================================
// 1. UNAUTHENTICATED DENIALS ACROSS ALL COLLECTIONS
// =========================================================================

test("Unauthenticated user: denied across all collections and subcollections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const chatId = directChatId(ALICE_UID, BOB_UID);

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).set(validUserPayload()));
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("presence").doc("status").get()
  );
  await assertFails(
    unauthDb.collection("chats").where("participants", "array-contains", ALICE_UID).get()
  );
  await assertFails(unauthDb.collection("chats").doc(chatId).set(validChatPayload()));
  await assertFails(
    unauthDb.collection("chats").doc(chatId).collection("messages").doc("msg_1").get()
  );
  await assertFails(unauthDb.collection("channels").doc("chan_1").get());
  await assertFails(unauthDb.collection("gifts_catalog").doc("gift_1").get());
  await assertFails(
    unauthDb
      .collection("user_gifts")
      .where("receiver_id", "==", ALICE_UID)
      .where("is_pinned_to_header", "==", true)
      .get()
  );
  await assertFails(
    unauthDb.collection("ledger_transactions").where("from_user_id", "==", ALICE_UID).get()
  );
  await assertFails(unauthDb.collection("idempotency_keys").doc("key_1").get());
  await assertFails(
    unauthDb.collection("poll_votes").where("user_id", "==", ALICE_UID).get()
  );
});

// =========================================================================
// 2. USER PROFILES (/users/{userId}) & PRESENCE (/users/{userId}/presence/status)
// =========================================================================

test("Users collection: owner create, partial updates, privilege guard & cross-user isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  // Create mirrors KuoteXUserDoc (@DocumentId userId stripped on write)
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).set(validUserPayload()));
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).get());

  await assertFails(aliceDb.collection("users").doc(ALICE_UID).update({ vip_status: true }));
  await assertFails(aliceDb.collection("users").doc(ALICE_UID).update({ vip_expiration: Date.now() }));
  await assertFails(aliceDb.collection("users").doc(ALICE_UID).update({ available_boost_votes: 4 }));
  await assertFails(aliceDb.collection("vipOrders").doc("fake").set({ status: "paid" }));
  await assertFails(bobDb.collection("users").doc(BOB_UID).set({ ...validUserPayload(), vip_status: true }));
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      balance: 700,
      vip_status: true,
      vip_expiration: Date.now() + 2592000000,
      available_boost_votes: 4,
      updated_at: Date.now(),
    })
  );
  await testEnv.withSecurityRulesDisabled(async context => {
    await context.firestore().collection("users").doc(ALICE_UID).update({
      vip_status: true, vip_expiration: Date.now() + 2592000000, available_boost_votes: 4
    });
  });
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      allocated_boosts: [{ channel_id: "chan_1", votes_count: 1, boosted_at: Date.now() }],
      available_boost_votes: 3,
      updated_at: Date.now(),
    })
  );

  // Reject role escalation
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      role: "admin",
      updated_at: Date.now(),
    })
  );

  // Reject creating initial account with role != 'user' or a client-funded balance
  await assertFails(
    bobDb.collection("users").doc(BOB_UID).set(validUserPayload({ role: "developer" }))
  );
  await assertFails(
    bobDb.collection("users").doc(BOB_UID).set(validUserPayload({ balance: 50000 }))
  );

  // Reject immutable created_at mutation and unexpected fields
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      created_at: 123456,
      updated_at: Date.now(),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      user_id: ALICE_UID,
      updated_at: Date.now(),
    })
  );

  // Cross-user read & write isolation
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).update({ balance: 0 }));
});

function directoryEntry(username, displayName) {
  return {
    username: username.toLowerCase(),
    display_name: displayName,
    display_name_lower: displayName.toLowerCase(),
  };
}

function publishProfile(db, uid, username, displayName) {
  const batch = db.batch();
  batch.set(db.collection("users").doc(uid), validUserPayload({ username, display_name: displayName }));
  batch.set(db.collection("user_directory").doc(uid), directoryEntry(username, displayName));
  return batch.commit();
}

test("Directory: password and Google users can search without access to private profiles", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID, { firebase: { sign_in_provider: "password" } }).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID, { firebase: { sign_in_provider: "google.com" } }).firestore();
  const custom = testEnv.authenticatedContext(CHARLIE_UID, { firebase: {} }).firestore();
  await assertSucceeds(publishProfile(alice, ALICE_UID, "@XeRoliks", "Дмитрий"));
  await assertSucceeds(publishProfile(bob, BOB_UID, "@bob.1+test_2-3", "Bob"));
  const directory = bob.collection("user_directory");
  const byUsername = await assertSucceeds(
    directory.orderBy("username").startAt("@xer").endAt("@xer\uf8ff").limit(50).get()
  );
  assert.deepEqual(byUsername.docs.map(d => d.id), [ALICE_UID]);
  assert.deepEqual(byUsername.docs[0].data(), directoryEntry("@xeroliks", "Дмитрий"));
  const byName = await assertSucceeds(
    directory.orderBy("display_name_lower").startAt("дми").endAt("дми\uf8ff").limit(50).get()
  );
  assert.deepEqual(byName.docs.map(d => d.id), [ALICE_UID]);
  await assertSucceeds(alice.collection("user_directory").doc(BOB_UID).get());
  await assertSucceeds(custom.collection("user_directory").limit(1).get());
  await assertFails(directory.get());
  await assertFails(directory.limit(51).get());
  await assertFails(bob.collection("users").doc(ALICE_UID).get());
  await assertFails(bob.collection("users").limit(50).get());
  await assertFails(directory.doc(ALICE_UID).set(directoryEntry("@xeroliks", "Дмитрий")));
  await assertFails(directory.doc(ALICE_UID).delete());
  const ownEntry = alice.collection("user_directory").doc(ALICE_UID);
  for (const key of ["Дмитрий", "другой", ".*", "\\E.*\\Q"]) {
    await assertFails(ownEntry.update({ display_name_lower: key }));
  }
  await assertSucceeds(ownEntry.delete());
});

test("Directory: deny signed-out and anonymous reads and writes", async () => {
  const anon = testEnv.authenticatedContext(ALICE_UID, { firebase: { sign_in_provider: "anonymous" } }).firestore();
  await assertSucceeds(anon.collection("users").doc(ALICE_UID).set(validUserPayload({ username: "@alice" })));
  for (const db of [testEnv.unauthenticatedContext().firestore(), anon]) {
    const directory = db.collection("user_directory");
    await assertFails(directory.doc(ALICE_UID).get());
    await assertFails(directory.limit(1).get());
    await assertFails(directory.doc(ALICE_UID).set(directoryEntry("@alice", "Alice KuoteX")));
    await assertFails(directory.doc(ALICE_UID).delete());
  }
});

test("Directory: require exact public fields and reject mismatched or unsafe profiles", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const doc = alice.collection("user_directory").doc(ALICE_UID);
  const entry = directoryEntry("@alice", "Alice KuoteX");
  await assertFails(doc.set(entry));
  for (const username of ["alice", "@", "@a@b", "@a b", "@User/Name"]) {
    await assertFails(publishProfile(alice, ALICE_UID, username, "Alice KuoteX"));
  }
  for (const name of ["   ", "Alice <alice@example.org>", "+1 (202) 555-0123"]) {
    await assertFails(publishProfile(alice, ALICE_UID, "@alice", name));
  }
  await assertSucceeds(alice.collection("users").doc(ALICE_UID).set(validUserPayload({ username: "@Alice" })));
  await assertFails(doc.set({ ...entry, email: "private@example.org" }));
  await assertFails(doc.set({ ...entry, balance: 1000 }));
  await assertFails(doc.set({ ...entry, username: "@Alice" }));
  await assertFails(doc.set({ ...entry, username: "@bob" }));
  await assertFails(doc.set(directoryEntry("@alice", "Bob")));
  await assertFails(doc.set({ ...entry, display_name_lower: "different" }));
  await assertFails(doc.set({ username: "@alice", display_name: "Alice KuoteX" }));
  await assertSucceeds(doc.set(entry));
});

test("Directory: a live search reflects registration and atomic username changes", { timeout: 20000 }, async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const query = bob.collection("user_directory").orderBy("username").startAt("@xe").endAt("@xe\uf8ff").limit(50);
  const events = new EventEmitter();
  const nextIds = async () => (await once(events, "change"))[0];
  const initial = nextIds();
  const unsubscribe = query.onSnapshot(
    snapshot => events.emit("change", snapshot.docs.map(d => d.id)),
    error => events.emit("error", error)
  );
  try {
    assert.deepEqual(await initial, []);
    const added = nextIds();
    await assertSucceeds(publishProfile(alice, ALICE_UID, "@XeRoliks", "Дмитрий"));
    assert.deepEqual(await added, [ALICE_UID]);
    const removed = nextIds();
    const batch = alice.batch();
    batch.update(alice.collection("users").doc(ALICE_UID), { username: "@new", display_name: "Новый" });
    batch.set(alice.collection("user_directory").doc(ALICE_UID), directoryEntry("@new", "Новый"));
    await assertSucceeds(batch.commit());
    assert.deepEqual(await removed, []);
  } finally {
    unsubscribe();
  }
});

test("Presence listener receives foreground and background transactions until the owner hides status", async () => {
  const { serverTimestamp } = require("firebase/firestore");
  const owner = testEnv.authenticatedContext(ALICE_UID).firestore();
  const viewer = testEnv.authenticatedContext(BOB_UID).firestore();
  const path = "users/" + ALICE_UID + "/presence/status";
  const doc = owner.doc(path);
  const changes = new EventEmitter();
  const publish = online => owner.runTransaction(async tx => {
    const prior = await tx.get(doc);
    if (!online) assert.equal(prior.get("isOnline"), true);
    tx.set(doc, { isOnline: online, lastActive: Date.now(), updatedAt: serverTimestamp() });
  });
  const stop = viewer.doc(path).onSnapshot({ includeMetadataChanges: true }, snapshot => {
    if (snapshot.exists && !snapshot.metadata.fromCache) {
      changes.emit(snapshot.get("isOnline") ? "online" : "offline", snapshot);
    }
  }, err => changes.emit("hidden", err.code));
  const wait = event => once(changes, event, { signal: AbortSignal.timeout(45000) });
  try {
    const online = wait("online");
    await publish(true);
    const [first] = await online;
    assert.ok(first.get("updatedAt").toMillis() > 0);
    const offline = wait("offline");
    await publish(false);
    const [last] = await offline;
    assert.ok(last.get("updatedAt").toMillis() >= first.get("updatedAt").toMillis());
    const denied = wait("hidden");
    await owner.doc("users/" + ALICE_UID + "/audiences/presence").set({
      open: false, allow: [], deny: [], allowVip: false, denyVip: false, hideRead: true
    });
    await publish(true);
    assert.deepEqual(await denied, ["permission-denied"]);
  } finally {
    stop();
  }
});

test("Presence subcollection: owner write, peer get, list denial, and future timestamp rejection", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  const alicePresenceRef = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("presence")
    .doc("status");

  // Mirrors the presence document written by PresenceManager
  await assertSucceeds(
    alicePresenceRef.set({
      isOnline: true,
      lastActive: Date.now() - 500,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Peer (Bob) can read Alice's presence status doc
  await assertSucceeds(
    bobDb.collection("users").doc(ALICE_UID).collection("presence").doc("status").get()
  );

  // Peer cannot list Alice's presence subcollection or overwrite it
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("presence").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("presence").doc("status").set({
      isOnline: false,
      lastActive: Date.now(),
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject future updatedAt timestamp
  await assertFails(
    alicePresenceRef.set({
      isOnline: false,
      lastActive: Date.now(),
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});

// =========================================================================
// 3. CHATS, MESSAGES & TYPING (/chats/{chatId}, messages, typing)
// =========================================================================

test("Direct chat: live inbox, message and read receipt across two accounts", { timeout: 30000 }, async () => {
  const { increment, serverTimestamp } = require("firebase/firestore");
  const sender = testEnv.authenticatedContext(ALICE_UID).firestore();
  const recipient = testEnv.authenticatedContext(BOB_UID).firestore();
  const id = directChatId(ALICE_UID, BOB_UID);
  const chat = sender.collection("chats").doc(id);
  const inbox = recipient.collection("chats").where("participants", "array-contains", BOB_UID);
  const peerChat = recipient.collection("chats").doc(id);
  const subscriptions = [];
  function nextMatching(query, predicate) {
    return new Promise((resolve, reject) => {
      subscriptions.push(query.onSnapshot(snapshot => {
        if (predicate(snapshot)) resolve(snapshot);
      }, reject));
    });
  }
  try {
    const appeared = nextMatching(inbox, snap => snap.docs.some(doc => doc.id === id));
    await chat.set(validChatPayload({ createdAt: serverTimestamp() }), { merge: true });
    assert.equal((await appeared).size, 1);

    const received = nextMatching(peerChat.collection("messages").orderBy("timestamp"),
      snap => snap.docs.some(doc => doc.id === "msg_1"));
    const unread = nextMatching(inbox, snap => snap.docs.some(doc => doc.data().unreadCounts[BOB_UID] === 1));
    const message = validMessagePayload(id, ALICE_UID, { createdAt: serverTimestamp() });
    const send = sender.batch();
    send.set(chat.collection("messages").doc(message.id), message);
    send.set(chat, {
      lastMessage: message.text, lastMessageTimestamp: message.timestamp, lastSenderId: ALICE_UID,
      unreadCounts: { [BOB_UID]: increment(1) },
    }, { merge: true });
    await send.commit();
    assert.equal((await received).docs[0].data().text, message.text);
    assert.equal((await unread).docs[0].data().lastMessage, message.text);

    const receipt = nextMatching(chat.collection("messages").doc(message.id), snap => snap.data()?.isRead);
    const pending = await peerChat.collection("messages")
      .where("senderId", "==", ALICE_UID).where("isRead", "==", false).get();
    assert.equal(pending.size, 1);
    const read = recipient.batch();
    read.update(pending.docs[0].ref, { isRead: true });
    read.update(peerChat, { [`unreadCounts.${BOB_UID}`]: 0 });
    await read.commit();
    await receipt;
    assert.deepEqual((await chat.get()).data().unreadCounts, { [ALICE_UID]: 0, [BOB_UID]: 0 });
  } finally {
    subscriptions.forEach(stop => stop());
  }
});

test("Direct attachments reach the peer and sender deletion clears the live conversation", { timeout: 60000 }, async () => {
  const sender = testEnv.authenticatedContext(ALICE_UID).firestore();
  const recipient = testEnv.authenticatedContext(BOB_UID).firestore();
  const id = directChatId(ALICE_UID, BOB_UID);
  const chat = sender.collection("chats").doc(id);
  const peer = recipient.collection("chats").doc(id);
  await chat.set(validChatPayload());
  for (const type of ["image", "gif", "file", "video", "audio", "video_note", "voice"]) {
    const url = "https://firebasestorage.googleapis.com/v0/b/demo/o/chat%2F" + type + "?alt=media&token=abc";
    const media = { uri: url, name: type };
    if (type === "video_note") Object.assign(media, {
      type, isRound: true, mimeType: "video/mp4", duration: "0:04", durationMs: 4000,
    });
    if (type === "voice") Object.assign(media, { type: "telegram_sound", mimeType: "audio/mp4", durationSec: 4 });
    const message = validMessagePayload(id, ALICE_UID, {
      id: "msg_" + type, text: "", mediaType: type, mediaPath: url,
      ...(type === "voice" ? { audioPath: url } : {}),
      documentData: JSON.stringify(media),
    });
    const ref = chat.collection("messages").doc(message.id);
    const received = peer.collection("messages").doc(message.id);
    const batch = sender.batch();
    batch.set(ref, message);
    batch.set(chat, {
      lastMessage: type, lastMessageTimestamp: message.timestamp, lastSenderId: ALICE_UID,
      unreadCounts: { [BOB_UID]: 1 },
    }, { merge: true });
    await batch.commit();
    const data = (await received.get()).data();
    assert.deepEqual(JSON.parse(data.documentData), media);
    assert.equal(data.mediaType, type);
    assert.equal(data.mediaPath, url);
    if (type === "voice") assert.equal(data.audioPath, url);
    await assertFails(received.delete());
    let stop;
    const removed = new Promise((resolve, reject) => {
      stop = received.onSnapshot(snap => {
        if (!snap.exists && !snap.metadata.hasPendingWrites && !snap.metadata.fromCache) resolve();
      }, reject);
    });
    try {
      await sender.runTransaction(async tx => {
        assert.equal((await tx.get(ref)).data().senderId, ALICE_UID);
        assert.equal((await tx.get(chat)).data().lastMessageTimestamp, message.timestamp);
        tx.set(chat, { lastMessage: "", lastMessageTimestamp: 0, lastSenderId: "",
          unreadCounts: { [BOB_UID]: 0 } }, { merge: true });
        tx.delete(ref);
      });
      await removed;
      assert.equal((await peer.get()).data().lastMessage, "");
      assert.equal((await peer.collection("messages").get()).size, 0);
    } finally {
      stop();
    }
  }
});

test("Chats & Messages: participant queries, batch create, reactions, read receipts, typing, and isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();

  const chatId = directChatId(ALICE_UID, BOB_UID);

  // 1. Direct chat creation (mirrors getOrCreateDirectChat)
  await assertSucceeds(
    aliceDb.collection("chats").doc(chatId).set(validChatPayload(), { merge: true })
  );

  // Outsider cannot create chat excluding themselves
  await assertFails(
    charlieDb
      .collection("chats")
      .doc(directChatId("u1", "u2"))
      .set(validChatPayload({ id: directChatId("u1", "u2"), participants: ["u1", "u2"] }))
  );

  // 2. Mirrors observeUserChatsRealtime query
  await assertSucceeds(
    aliceDb
      .collection("chats")
      .where("participants", "array-contains", ALICE_UID)
      .get()
  );
  // Unfiltered list on /chats must fail
  await assertFails(aliceDb.collection("chats").get());

  // 3. Batch create of chat + first message (mirrors sendMessage on fresh or existing chat)
  const freshChatId = directChatId(ALICE_UID, CHARLIE_UID);
  const batch = aliceDb.batch();
  batch.set(
    aliceDb.collection("chats").doc(freshChatId),
    validChatPayload({ id: freshChatId, participants: [ALICE_UID, CHARLIE_UID] }),
    { merge: true }
  );
  batch.set(
    aliceDb.collection("chats").doc(freshChatId).collection("messages").doc("msg_first"),
    validMessagePayload(freshChatId, ALICE_UID, { id: "msg_first", receiverId: CHARLIE_UID })
  );
  await assertSucceeds(batch.commit());

  // 4. Send a message and merge nested counters in the existing chat.
  const sendBatch = aliceDb.batch();
  sendBatch.set(
    aliceDb.collection("chats").doc(chatId).collection("messages").doc("msg_1"),
    validMessagePayload(chatId, ALICE_UID)
  );
  sendBatch.set(
    aliceDb.collection("chats").doc(chatId),
    {
      lastMessage: "Hello KuoteX!",
      lastMessageTimestamp: Date.now() - 500,
      lastSenderId: ALICE_UID,
      unreadCounts: { [ALICE_UID]: 0, [BOB_UID]: 1 },
    },
    { merge: true }
  );
  await assertSucceeds(sendBatch.commit());

  // Spoofed senderId rejected
  await assertFails(
    bobDb
      .collection("chats")
      .doc(chatId)
      .collection("messages")
      .doc("msg_spoof")
      .set(validMessagePayload(chatId, ALICE_UID, { id: "msg_spoof" }))
  );

  // Outsider cannot read messages or query them
  await assertFails(
    charlieDb
      .collection("chats")
      .doc(chatId)
      .collection("messages")
      .orderBy("timestamp", "asc")
      .get()
  );

  // 5. Mirrors observeMessagesRealtime query
  await assertSucceeds(
    bobDb
      .collection("chats")
      .doc(chatId)
      .collection("messages")
      .orderBy("timestamp", "asc")
      .get()
  );

  // 6. Participant updates: Bob marks message as read and adds reaction
  await assertSucceeds(
    bobDb
      .collection("chats")
      .doc(chatId)
      .collection("messages")
      .doc("msg_1")
      .update({ isRead: true })
  );
  await assertSucceeds(
    bobDb
      .collection("chats")
      .doc(chatId)
      .collection("messages")
      .doc("msg_1")
      .update({ reaction: "🔥" })
  );

  // Bob cannot rewrite Alice's message text
  await assertFails(
    bobDb
      .collection("chats")
      .doc(chatId)
      .collection("messages")
      .doc("msg_1")
      .update({ text: "Tampered by Bob" })
  );

  // Bob cannot delete Alice's message, Alice can delete her own message
  await assertFails(
    bobDb.collection("chats").doc(chatId).collection("messages").doc("msg_1").delete()
  );
  await assertSucceeds(
    aliceDb.collection("chats").doc(chatId).collection("messages").doc("msg_1").delete()
  );

  // 7. Typing status (mirrors setTypingStatus & observeTypingStatus)
  await assertSucceeds(
    aliceDb.collection("chats").doc(chatId).collection("typing").doc(ALICE_UID).set(
      {
        isTyping: true,
        timestamp: new Date(Date.now() - 500),
      },
      { merge: true }
    )
  );
  await assertSucceeds(
    bobDb.collection("chats").doc(chatId).collection("typing").doc(ALICE_UID).get()
  );
  await assertFails(
    charlieDb.collection("chats").doc(chatId).collection("typing").doc(ALICE_UID).get()
  );
  await assertFails(
    bobDb.collection("chats").doc(chatId).collection("typing").doc(ALICE_UID).set({
      isTyping: false,
      timestamp: new Date(Date.now() - 500),
    })
  );
});

// =========================================================================
// 4. CHANNELS, POSTS & COMMENTS (/channels/{channelId}/posts/{postId}/comments)
// =========================================================================

test("Channels, Posts & Comments: discussion sync, comments query, boost update & ownership", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const channelId = "chan_neon_1";
  const groupId = "grp_discuss_1";
  const postId = "post_101";

  // 1. Mirrors ChannelDiscussionFirestoreSync.syncChannelDiscussionLink
  const channelPayload = {
    id: channelId,
    title: "Neon Updates",
    isChannel: true,
    linked_discussion_group_id: groupId,
    linked_discussion_group_title: "Neon Chat",
    linkedDiscussionGroupId: groupId,
    linkedDiscussionGroupTitle: "Neon Chat",
    discussion_only_members_can_send: false,
    discussion_join_requests_required: false,
    updated_at: new Date(Date.now() - 1000),
  };

  await assertSucceeds(
    aliceDb.collection("channels").doc(channelId).set(channelPayload, { merge: true })
  );
  await assertSucceeds(
    aliceDb.collection("chats").doc(channelId).set(channelPayload, { merge: true })
  );
  await assertSucceeds(
    aliceDb.collection("chats").doc(groupId).set(
      {
        id: groupId,
        title: "Neon Chat",
        isGroup: true,
        isChannel: false,
        linkedChannelId: channelId,
        linkedChannelTitle: "Neon Updates",
        updated_at: new Date(Date.now() - 1000),
      },
      { merge: true }
    )
  );

  // A raw vote increment without a matching debit is forbidden.
  await assertFails(
    aliceDb.collection("channels").doc(channelId).set(
      {
        title: "Neon Updates",
        current_votes: 5,
        level: 1,
        next_level_required_votes: 10,
        custom_color_unlocked: true,
        status_emoji_unlocked: false,
        wallpaper_unlocked: false,
        stories_per_day_limit: 2,
        updated_at: Date.now(),
      },
      { merge: true }
    )
  );

  await testEnv.withSecurityRulesDisabled(async context => {
    await context.firestore().collection("users").doc(ALICE_UID).set({
      ...validUserPayload(), vip_status: true, vip_expiration: Date.now() + 86400000, available_boost_votes: 4
    });
  });
  const boost = aliceDb.batch();
  boost.update(aliceDb.collection("users").doc(ALICE_UID), { available_boost_votes: 3 });
  boost.update(aliceDb.collection("channels").doc(channelId), { current_votes: 1, updated_at: Date.now() });
  await assertSucceeds(boost.commit());

  // Unfiltered channel list denied
  await assertFails(aliceDb.collection("channels").get());

  // 3. Mirrors syncPostComment (post metadata + comment doc)
  const postRef = aliceDb
    .collection("channels")
    .doc(channelId)
    .collection("posts")
    .doc(postId);
  await assertSucceeds(
    postRef.set(
      {
        postId,
        channelId,
        commentCount: 1,
        mirroredGroupId: groupId,
        mirroredGroupMessageId: "gmsg_1",
        updatedAt: new Date(Date.now() - 1000),
      },
      { merge: true }
    )
  );

  await assertSucceeds(
    postRef.collection("comments").doc("c_1").set(
      {
        id: "c_1",
        channelId,
        postId,
        senderId: ALICE_UID,
        senderName: "Alice",
        isChannelIdentity: false,
        text: "First comment!",
        timestamp: Date.now() - 500,
        createdAt: new Date(Date.now() - 500),
      },
      { merge: true }
    )
  );

  // 4. Mirrors observePostComments query
  await assertSucceeds(
    bobDb
      .collection("channels")
      .doc(channelId)
      .collection("posts")
      .doc(postId)
      .collection("comments")
      .orderBy("timestamp", "asc")
      .get()
  );

  // Bob cannot spoof Alice's senderId or delete Alice's comment
  await assertFails(
    bobDb
      .collection("channels")
      .doc(channelId)
      .collection("posts")
      .doc(postId)
      .collection("comments")
      .doc("c_spoof")
      .set({
        id: "c_spoof",
        channelId,
        postId,
        senderId: ALICE_UID,
        senderName: "Alice",
        text: "Spoof",
        timestamp: Date.now(),
        createdAt: new Date(Date.now() - 500),
      })
  );
  await assertFails(
    bobDb
      .collection("channels")
      .doc(channelId)
      .collection("posts")
      .doc(postId)
      .collection("comments")
      .doc("c_1")
      .delete()
  );
});

// =========================================================================
// 5. GIFTS CATALOG, USER GIFTS, LEDGER, IDEMPOTENCY & POLL VOTES
// =========================================================================

test("Gifts catalog: create, supply decrement by 1, price lock, and list denial", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const giftRef = aliceDb.collection("gifts_catalog").doc("gift_cyber_dragon_001");

  await assertSucceeds(
    giftRef.set({
      title: "Cyber Dragon 2026",
      price: 250,
      total_supply: 1000,
      available_supply: 782,
      is_exclusive: true,
      lottie_asset_url: "cyber_dragon.json",
      backdrop_color_hex: "#1E1B4B",
      emoji_icon: "🐉",
      max_upgrade_level: 5,
      created_at: Date.now() - 5000,
    })
  );

  // Mirrors KuoteXCatalogGiftDoc.toFirestoreMap() for unlimited & empty-lottie gifts
  await assertSucceeds(
    aliceDb.collection("gifts_catalog").doc("gift_teddy_bear_007").set({
      title: "Плюшевый Мишка",
      price: 25,
      total_supply: -1,
      available_supply: -1,
      is_exclusive: false,
      lottie_asset_url: "",
      backdrop_color_hex: "#261E14",
      emoji_icon: "🧸",
      max_upgrade_level: 4,
      created_at: Date.now() - 5000,
    })
  );

  // Reject leaked @DocumentId getter key (catalog_gift_id)
  await assertFails(
    aliceDb.collection("gifts_catalog").doc("gift_bad").set({
      catalog_gift_id: "gift_bad",
      title: "Bad Gift",
      price: 50,
      total_supply: -1,
      available_supply: -1,
      created_at: Date.now() - 5000,
    })
  );

  // Valid atomic supply decrement by exactly 1
  await assertSucceeds(giftRef.update({ available_supply: 781 }));

  // Price tampering or invalid decrement rejected
  await assertFails(giftRef.update({ price: 1 }));
  await assertFails(giftRef.update({ available_supply: 500 }));
  await assertFails(aliceDb.collection("gifts_catalog").get());
});

test("User gifts: pinned header query, anonymous gift rules, receiver-only upgrade & unfiltered denial", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();

  // Alice buys a pinned gift for Bob (mirrors KuoteXUserGiftDoc)
  await assertSucceeds(
    aliceDb.collection("user_gifts").doc("ug_1").set({
      catalog_gift_id: "gift_cyber_dragon_001",
      sender_id: ALICE_UID,
      receiver_id: BOB_UID,
      is_pinned_to_header: true,
      pin_order_index: 0,
      upgrade_level: 1,
      transferable: false,
      message: "Happy Launch!",
      is_anonymous: false,
      acquired_at: Date.now() - 1000,
      cached_title: "Cyber Dragon 2026",
      cached_emoji: "🐉",
      cached_color_hex: "#1E1B4B",
    })
  );

  // Anonymous gift requires sender_id == 'anonymous'
  await assertSucceeds(
    aliceDb.collection("user_gifts").doc("ug_anon").set({
      catalog_gift_id: "gift_teddy_bear_007",
      sender_id: "anonymous",
      receiver_id: BOB_UID,
      is_pinned_to_header: false,
      pin_order_index: -1,
      upgrade_level: 1,
      transferable: false,
      message: "Secret",
      is_anonymous: true,
      acquired_at: Date.now() - 1000,
    })
  );

  // Unpinned private gift cannot be read by unrelated third party Charlie
  await assertFails(charlieDb.collection("user_gifts").doc("ug_anon").get());

  // Mirrors observePinnedGifts query
  await assertSucceeds(
    charlieDb
      .collection("user_gifts")
      .where("receiver_id", "==", BOB_UID)
      .where("is_pinned_to_header", "==", true)
      .get()
  );

  // Unfiltered list on user_gifts rejected
  await assertFails(charlieDb.collection("user_gifts").get());

  // Receiver (Bob) upgrades gift; sender (Alice) cannot modify Bob's gift
  await assertSucceeds(
    bobDb.collection("user_gifts").doc("ug_1").update({ upgrade_level: 2 })
  );
  await assertFails(
    aliceDb.collection("user_gifts").doc("ug_1").update({ upgrade_level: 5 })
  );
  await assertFails(bobDb.collection("user_gifts").doc("ug_1").delete());
});

test("Ledger transactions, Idempotency keys & Poll votes: immutability, ownership & deterministic ID", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  // 1. Ledger transaction create & immutability
  await assertSucceeds(
    aliceDb.collection("ledger_transactions").doc("tx_1").set({
      idempotency_key: "idem_1",
      type: "VIP_SUBSCRIPTION",
      from_user_id: ALICE_UID,
      to_user_id: "system_kuotex_vip",
      amount: 300,
      fee: 0,
      status: "COMMITTED",
      metadata: { months: 1 },
      created_at: Date.now() - 1000,
    })
  );

  await assertSucceeds(
    aliceDb.collection("ledger_transactions").where("from_user_id", "==", ALICE_UID).get()
  );
  await assertFails(aliceDb.collection("ledger_transactions").doc("tx_1").update({ amount: 0 }));
  await assertFails(aliceDb.collection("ledger_transactions").doc("tx_1").delete());
  await assertFails(bobDb.collection("ledger_transactions").doc("tx_1").get());

  // Reject invalid ledger type enum
  await assertFails(
    aliceDb.collection("ledger_transactions").doc("tx_bad").set({
      idempotency_key: "idem_bad",
      type: "HACK_MINT",
      from_user_id: ALICE_UID,
      to_user_id: ALICE_UID,
      amount: 99999,
      status: "COMMITTED",
      created_at: Date.now() - 1000,
    })
  );

  // 2. Idempotency key pre-create get, create, owner read, cross-user denial, immutability & list denial
  await assertSucceeds(aliceDb.collection("idempotency_keys").doc("idem_1").get());
  await assertSucceeds(
    aliceDb.collection("idempotency_keys").doc("idem_1").set({
      tx_id: "tx_1",
      user_id: ALICE_UID,
      created_at: Date.now() - 1000,
    })
  );
  await assertSucceeds(aliceDb.collection("idempotency_keys").doc("idem_1").get());
  await assertFails(bobDb.collection("idempotency_keys").doc("idem_1").get());
  await assertFails(aliceDb.collection("idempotency_keys").get());
  await assertFails(aliceDb.collection("idempotency_keys").doc("idem_1").delete());

  // 3. Poll vote pre-create get, deterministic doc ID (${poll_id}_${user_id}) & single-vote immutability
  const voteId = `poll_99_${ALICE_UID}`;
  await assertSucceeds(aliceDb.collection("poll_votes").doc(voteId).get());
  await assertSucceeds(
    aliceDb.collection("poll_votes").doc(voteId).set({
      poll_id: "poll_99",
      chat_id: "chan_neon_1",
      user_id: ALICE_UID,
      selected_option_ids: [1],
      timestamp: Date.now() - 1000,
    })
  );
  await assertFails(bobDb.collection("poll_votes").doc(voteId).get());
  await assertFails(bobDb.collection("poll_votes").get());
  // Non-deterministic vote ID rejected
  await assertFails(
    aliceDb.collection("poll_votes").doc("arbitrary_id").set({
      poll_id: "poll_99",
      chat_id: "chan_neon_1",
      user_id: ALICE_UID,
      selected_option_ids: [2],
      timestamp: Date.now() - 1000,
    })
  );
  // Vote overwrite/delete rejected
  await assertFails(
    aliceDb.collection("poll_votes").doc(voteId).update({ selected_option_ids: [0] })
  );
  await assertFails(aliceDb.collection("poll_votes").doc(voteId).delete());
});

test("Atomic gift purchase transaction parity: self-gift and cross-user gift succeed without cross-user /users writes", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = Date.now() - 1000;

  // Seed the existing balance as the server does after a confirmed purchase.
  await testEnv.withSecurityRulesDisabled(async context => {
    await context.firestore().collection("users").doc(ALICE_UID).set(validUserPayload({ balance: 1000 }));
  });
  await assertSucceeds(
    aliceDb.collection("gifts_catalog").doc("gift_cyber_dragon_001").set({
      title: "Cyber Dragon 2026",
      price: 250,
      total_supply: 1000,
      available_supply: 782,
      is_exclusive: true,
      lottie_asset_url: "cyber_dragon.json",
      backdrop_color_hex: "#1E1B4B",
      emoji_icon: "🐉",
      max_upgrade_level: 5,
      created_at: now - 5000,
    })
  );

  // Mirrors processGiftPurchaseAtomic pre-flight gets before writes
  await assertSucceeds(aliceDb.collection("idempotency_keys").doc("buy_self_1").get());
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).get());
  await assertSucceeds(aliceDb.collection("gifts_catalog").doc("gift_cyber_dragon_001").get());

  // 1. Self-gift batch (updates Alice's balance + pinned_gifts_count, decrements catalog supply, writes gift/ledger/idempotency)
  const selfBatch = aliceDb.batch();
  selfBatch.update(aliceDb.collection("users").doc(ALICE_UID), {
    balance: 750,
    pinned_gifts_count: 1,
    updated_at: now,
  });
  selfBatch.update(aliceDb.collection("gifts_catalog").doc("gift_cyber_dragon_001"), {
    available_supply: 781,
  });
  selfBatch.set(aliceDb.collection("user_gifts").doc("ug_b8fb78b8f0e244a6"), {
    catalog_gift_id: "gift_cyber_dragon_001",
    sender_id: ALICE_UID,
    receiver_id: ALICE_UID,
    is_pinned_to_header: true,
    pin_order_index: 0,
    upgrade_level: 1,
    transferable: false,
    message: "For myself",
    is_anonymous: false,
    acquired_at: now,
    cached_title: "Cyber Dragon 2026",
    cached_emoji: "🐉",
    cached_color_hex: "#1E1B4B",
  });
  selfBatch.set(aliceDb.collection("ledger_transactions").doc("tx_self_1"), {
    idempotency_key: "buy_self_1",
    type: "GIFT_PURCHASE",
    from_user_id: ALICE_UID,
    to_user_id: ALICE_UID,
    amount: 250,
    fee: 0,
    status: "COMMITTED",
    metadata: {
      catalog_gift_id: "gift_cyber_dragon_001",
      user_gift_id: "ug_b8fb78b8f0e244a6",
      is_pinned: true,
    },
    created_at: now,
  });
  selfBatch.set(aliceDb.collection("idempotency_keys").doc("buy_self_1"), {
    tx_id: "tx_self_1",
    user_id: ALICE_UID,
    created_at: now,
  });
  await assertSucceeds(selfBatch.commit());

  // 2. Cross-user gift batch (Alice -> Bob): updates ONLY Alice's /users doc, never touches Bob's /users doc
  await assertSucceeds(aliceDb.collection("idempotency_keys").doc("buy_bob_1").get());
  const bobBatch = aliceDb.batch();
  bobBatch.update(aliceDb.collection("users").doc(ALICE_UID), {
    balance: 500,
    updated_at: now + 100,
  });
  bobBatch.update(aliceDb.collection("gifts_catalog").doc("gift_cyber_dragon_001"), {
    available_supply: 780,
  });
  bobBatch.set(aliceDb.collection("user_gifts").doc("ug_c9fc89c9f1f355b7"), {
    catalog_gift_id: "gift_cyber_dragon_001",
    sender_id: ALICE_UID,
    receiver_id: BOB_UID,
    is_pinned_to_header: true,
    pin_order_index: 0,
    upgrade_level: 1,
    transferable: false,
    message: "Happy Gift!",
    is_anonymous: false,
    acquired_at: now + 100,
    cached_title: "Cyber Dragon 2026",
    cached_emoji: "🐉",
    cached_color_hex: "#1E1B4B",
  });
  bobBatch.set(aliceDb.collection("ledger_transactions").doc("tx_bob_1"), {
    idempotency_key: "buy_bob_1",
    type: "GIFT_PURCHASE",
    from_user_id: ALICE_UID,
    to_user_id: BOB_UID,
    amount: 250,
    fee: 0,
    status: "COMMITTED",
    metadata: {
      catalog_gift_id: "gift_cyber_dragon_001",
      user_gift_id: "ug_c9fc89c9f1f355b7",
      is_pinned: true,
    },
    created_at: now + 100,
  });
  bobBatch.set(aliceDb.collection("idempotency_keys").doc("buy_bob_1"), {
    tx_id: "tx_bob_1",
    user_id: ALICE_UID,
    created_at: now + 100,
  });
  await assertSucceeds(bobBatch.commit());

  // 3. Collectible skin gift with sender_name, sender_avatar_url, model_name, pattern_name, serial_number, premium_claimed
  await assertSucceeds(
    aliceDb.collection("user_gifts").doc("ug_skin_mirage_1").set({
      catalog_gift_id: "col_mirage_22660",
      sender_id: ALICE_UID,
      receiver_id: BOB_UID,
      is_pinned_to_header: true,
      pin_order_index: 1,
      upgrade_level: 1,
      transferable: true,
      message: "Shine bright!",
      is_anonymous: false,
      acquired_at: now + 200,
      cached_title: "Mirage Lamp #22,660",
      cached_emoji: "🪔",
      cached_color_hex: "#1F7A6E",
      sender_name: "Alice KuoteX",
      sender_avatar_url: "https://example.com/alice.jpg",
      gift_cost_stars: 471,
      is_collectible: true,
      serial_number: 22660,
      model_name: "Desert Jewel",
      pattern_name: "Cactus",
      accent_color_hex: "#10B981",
      lottie_asset_url: "gift_lamp_lottie.json",
    })
  );

  // Receiver (Bob) can mark premium_claimed = true; sender (Alice) cannot
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertSucceeds(
    bobDb.collection("user_gifts").doc("ug_skin_mirage_1").update({ premium_claimed: true })
  );
  await assertFails(
    aliceDb.collection("user_gifts").doc("ug_skin_mirage_1").update({ premium_claimed: true })
  );
});

// =========================================================================
// 9. WEBRTC CALL SIGNALING (/calls/{callId}, callerCandidates, calleeCandidates)
// =========================================================================

test("WebRTC Call Signaling: unauthenticated denial, participant isolation, offer/answer, ICE candidates & bounds", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();

  const callId = "call_alice_bob_001";
  const chatId = directChatId(ALICE_UID, BOB_UID);
  const created = new Date(Date.now() - 2000);

  const validOfferPayload = {
    callerId: ALICE_UID,
    calleeId: BOB_UID,
    chatId,
    participantIds: [ALICE_UID, BOB_UID],
    callerName: "Alice KuoteX",
    calleeName: "Bob",
    callerAvatarUrl: "https://example.com/alice.jpg",
    isVideo: true,
    status: "RINGING",
    offer: {
      type: "offer",
      sdp: "v=0\r\no=- 12345 2 IN IP4 127.0.0.1\r\ns=-\r\nt=0 0\r\n",
    },
    createdAt: created,
    updatedAt: created,
  };

  // 1. Unauthenticated cannot read, list, or create calls
  await assertFails(unauthDb.collection("calls").doc(callId).get());
  await assertFails(
    unauthDb.collection("calls").where("participantIds", "array-contains", ALICE_UID).get()
  );
  await assertFails(unauthDb.collection("calls").doc(callId).set(validOfferPayload));

  // 2. Spoofed callerId or invalid initial status fails
  await assertFails(
    bobDb.collection("calls").doc("call_spoof").set(validOfferPayload)
  );
  await assertFails(
    aliceDb.collection("calls").doc("call_bad_status").set({
      ...validOfferPayload,
      status: "ACTIVE",
    })
  );

  // 3. Future timestamp fails
  await assertFails(
    aliceDb.collection("calls").doc("call_future").set({
      ...validOfferPayload,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // 4. Caller (Alice) creates RINGING call with offer
  await assertSucceeds(aliceDb.collection("calls").doc(callId).set(validOfferPayload));

  // 5. Outsider (Charlie) cannot read, update, or post ICE candidates
  await assertFails(charlieDb.collection("calls").doc(callId).get());
  await assertFails(
    charlieDb.collection("calls").doc(callId).update({
      status: "DECLINED",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    charlieDb
      .collection("calls")
      .doc(callId)
      .collection("calleeCandidates")
      .doc("cand_c1")
      .set({
        senderId: CHARLIE_UID,
        sdpMid: "0",
        sdpMLineIndex: 0,
        candidate: "candidate:1 1 UDP 2122252543 192.168.1.2 5000 typ host",
        createdAt: new Date(Date.now() - 500),
      })
  );

  // 6. Callee (Bob) queries incoming calls (matches observeIncomingCalls) and reads call doc
  await assertSucceeds(
    bobDb
      .collection("calls")
      .where("participantIds", "array-contains", BOB_UID)
      .where("status", "==", "RINGING")
      .get()
  );
  // Unfiltered list on /calls fails
  await assertFails(bobDb.collection("calls").get());

  // 7. Caller writes ICE candidate; peer reads it; senderId spoofing fails
  await assertSucceeds(
    aliceDb
      .collection("calls")
      .doc(callId)
      .collection("callerCandidates")
      .doc("cand_a1")
      .set({
        senderId: ALICE_UID,
        sdpMid: "0",
        sdpMLineIndex: 0,
        candidate: "candidate:1 1 UDP 2122252543 192.168.1.10 54321 typ host",
        createdAt: new Date(Date.now() - 500),
      })
  );
  await assertSucceeds(
    bobDb.collection("calls").doc(callId).collection("callerCandidates").get()
  );
  await assertFails(
    bobDb
      .collection("calls")
      .doc(callId)
      .collection("calleeCandidates")
      .doc("cand_spoof")
      .set({
        senderId: ALICE_UID,
        sdpMid: "0",
        sdpMLineIndex: 0,
        candidate: "candidate:1 1 UDP 2122252543 192.168.1.11 54321 typ host",
        createdAt: new Date(Date.now() - 500),
      })
  );

  // 8. Callee (Bob) publishes SDP answer and marks call ACTIVE
  await assertSucceeds(
    bobDb.collection("calls").doc(callId).update({
      answer: {
        type: "answer",
        sdp: "v=0\r\no=- 67890 2 IN IP4 127.0.0.1\r\ns=-\r\nt=0 0\r\n",
      },
      status: "ACTIVE",
      updatedAt: new Date(Date.now() - 300),
    })
  );

  // 9. Callee writes ICE candidate; immutable field mutation fails
  await assertSucceeds(
    bobDb
      .collection("calls")
      .doc(callId)
      .collection("calleeCandidates")
      .doc("cand_b1")
      .set({
        senderId: BOB_UID,
        sdpMid: "1",
        sdpMLineIndex: 1,
        candidate: "candidate:2 1 UDP 1686052607 203.0.113.5 60000 typ srflx",
        createdAt: new Date(Date.now() - 200),
      })
  );
  await assertFails(
    bobDb.collection("calls").doc(callId).update({
      callerId: BOB_UID,
      updatedAt: new Date(Date.now() - 100),
    })
  );

  // 10. Participant ends call with endedAt timestamp
  await assertSucceeds(
    aliceDb.collection("calls").doc(callId).update({
      status: "ENDED",
      endedAt: new Date(Date.now() - 100),
      updatedAt: new Date(Date.now() - 100),
    })
  );
  await assertFails(aliceDb.collection("calls").doc(callId).delete());
});

// =========================================================================
// 10. SIGNAL E2E KEY BUNDLES (/e2e_key_bundles/{userId}, one_time_prekeys)
// =========================================================================

test("Signal E2E Key Bundles: owner publish, peer get/OTP consume, anti-poisoning, anti-scraping", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  const validBundle = {
    userId: ALICE_UID,
    registrationId: 12345,
    deviceId: 1,
    identityKey: "B" + "A".repeat(43),
    signedPreKeyId: 1,
    signedPreKeyPublic: "B" + "C".repeat(43),
    signedPreKeySignature: "S".repeat(88),
    kyberPreKeyId: 1,
    kyberPreKeyPublic: "K".repeat(300),
    kyberPreKeySignature: "Q".repeat(88),
    updatedAt: new Date(Date.now() - 1000),
  };

  // Unauthenticated cannot read or write bundles
  await assertFails(unauthDb.collection("e2e_key_bundles").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("e2e_key_bundles").doc(ALICE_UID).set(validBundle));

  // Owner Alice publishes public PreKeyBundle + OTP prekeys
  await assertSucceeds(aliceDb.collection("e2e_key_bundles").doc(ALICE_UID).set(validBundle));
  await assertSucceeds(
    aliceDb
      .collection("e2e_key_bundles")
      .doc(ALICE_UID)
      .collection("one_time_prekeys")
      .doc("1")
      .set({
        keyId: 1,
        publicKey: "P" + "X".repeat(43),
        createdAt: new Date(Date.now() - 1000),
      })
  );

  // Peer Bob can read Alice's bundle, list OTPs (limit 1), and claim (delete) an OTP
  await assertSucceeds(bobDb.collection("e2e_key_bundles").doc(ALICE_UID).get());
  await assertSucceeds(
    bobDb.collection("e2e_key_bundles").doc(ALICE_UID).collection("one_time_prekeys").limit(1).get()
  );
  await assertSucceeds(
    bobDb
      .collection("e2e_key_bundles")
      .doc(ALICE_UID)
      .collection("one_time_prekeys")
      .doc("1")
      .delete()
  );

  // Anti-scraping: cannot list all /e2e_key_bundles
  await assertFails(bobDb.collection("e2e_key_bundles").get());

  // Anti-poisoning: Bob cannot overwrite Alice's bundle or create mismatched/invalid bundle
  await assertFails(
    bobDb.collection("e2e_key_bundles").doc(ALICE_UID).set({
      ...validBundle,
      userId: BOB_UID,
    })
  );
  await assertFails(
    bobDb.collection("e2e_key_bundles").doc(BOB_UID).set({
      ...validBundle,
      userId: ALICE_UID,
    })
  );
  await assertFails(
    aliceDb.collection("e2e_key_bundles").doc(ALICE_UID).set({
      ...validBundle,
      identityKey: "short",
    })
  );
  await assertFails(
    aliceDb.collection("e2e_key_bundles").doc(ALICE_UID).set({
      ...validBundle,
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Bob cannot mutate Alice's OTP key or forge a new OTP key for Alice
  await assertFails(
    bobDb
      .collection("e2e_key_bundles")
      .doc(ALICE_UID)
      .collection("one_time_prekeys")
      .doc("2")
      .set({
        keyId: 2,
        publicKey: "P" + "Y".repeat(43),
        createdAt: new Date(Date.now() - 1000),
      })
  );
});

test("Serverless Waitlist & App Releases: owner-scoped registration, Mini App rebinding, activation, read-only releases", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 1000);

  const validWaitlistDoc = {
    userId: ALICE_UID,
    botId: "my_demo_bot",
    botName: "Demo Bot",
    miniAppKey: "main_app",
    miniAppTitle: "Main App",
    miniAppUrl: "https://example.com/app",
    status: "WAITLIST",
    createdAt: now,
    updatedAt: now,
  };

  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("serverless_waitlist").doc("my_demo_bot").set(validWaitlistDoc)
  );
  await assertFails(unauthDb.collection("app_releases").doc("serverless").get());

  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("serverless_waitlist").doc("my_demo_bot").set({
      ...validWaitlistDoc,
      userId: BOB_UID,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("serverless_waitlist").doc("my_demo_bot").set(validWaitlistDoc)
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("serverless_waitlist").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("serverless_waitlist").get()
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("serverless_waitlist").doc("my_demo_bot").update({
      miniAppKey: "shop",
      miniAppTitle: "Shop Mini App",
      miniAppUrl: "internal://my_demo_bot/shop",
      status: "ACTIVE",
      updatedAt: new Date(Date.now() - 500),
      activatedAt: new Date(Date.now() - 500),
    })
  );

  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("serverless_waitlist").doc("my_demo_bot").update({
      createdAt: new Date(Date.now() - 5000),
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("serverless_waitlist").doc("my_demo_bot").update({
      status: "INVALID_STATUS",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("serverless_waitlist").doc("my_demo_bot").delete()
  );

  await assertSucceeds(aliceDb.collection("app_releases").doc("serverless").get());
  await assertFails(aliceDb.collection("app_releases").get());
  await assertFails(
    aliceDb.collection("app_releases").doc("serverless").set({
      released: true,
      version: "1.0.0",
      releasedAt: now,
    })
  );
});

test("FCM tokens: owner CRUD allowed, cross-user access & invalid schemas denied", async () => {
  const { serverTimestamp } = require("firebase/firestore");
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  const tokenDocId = "a".repeat(64);
  const validTokenDoc = {
    userId: ALICE_UID,
    token: "fcm_device_token_abc_1234567890",
    platform: "android",
    enabled: true,
    mutedChatIds: ["chat_group_1", "bot_news"],
    updatedAt: serverTimestamp(),
  };

  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("fcm_tokens").doc(tokenDocId).set(validTokenDoc)
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("fcm_tokens").doc(tokenDocId).set({
      ...validTokenDoc,
      userId: BOB_UID,
    })
  );

  // Owner can register and read token
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("fcm_tokens").doc(tokenDocId).set(validTokenDoc)
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("fcm_tokens").get()
  );

  // Cross-user read / delete denied
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("fcm_tokens").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("fcm_tokens").doc(tokenDocId).delete()
  );

  // Invalid platform / tampered userId / oversized mutedChatIds denied
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("fcm_tokens").doc(tokenDocId).set({
      ...validTokenDoc,
      platform: "ios",
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("fcm_tokens").doc(tokenDocId).set({
      ...validTokenDoc,
      userId: BOB_UID,
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("fcm_tokens").doc(tokenDocId).set({
      ...validTokenDoc,
      mutedChatIds: Array.from({ length: 201 }, (_, i) => `c_${i}`),
    })
  );

  // Owner update (muting / disabling notifications) & delete succeed
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("fcm_tokens").doc(tokenDocId).set({
      ...validTokenDoc,
      enabled: false,
      mutedChatIds: ["chat_group_1"],
    })
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("fcm_tokens").doc(tokenDocId).delete()
  );
});





test("VIP profile, protection, wallpaper and shared tasks respect membership and expiry", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const other = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const expires = Date.now() + 86400000;
  const chat = directChatId(ALICE_UID, BOB_UID);
  const protection = 'chats/' + chat + '/vip/protection';
  const wallpaper = 'chats/' + chat + '/vip/wallpaper';
  const tasks = 'chats/' + chat + '/checklists/msg_1';
  const profile = 'vipProfiles/' + ALICE_UID;
  const value = { owner: ALICE_UID, value: 1, expires };
  const look = { color: 2, status: '⭐', badge: true, address: '', hours: '', motif: '', expires };
  await assertSucceeds(alice.doc('chats/' + chat).set(validChatPayload()));
  await assertSucceeds(alice.doc('users/' + ALICE_UID).set(validUserPayload()));
  await assertFails(alice.doc(protection).set(value));
  await assertFails(alice.doc(profile).set(look));
  await testEnv.withSecurityRulesDisabled(async ctx => {
    await ctx.firestore().doc('users/' + ALICE_UID).update({ vip_status: true, vip_expiration: expires });
  });
  await assertFails(alice.doc(profile).set({ ...look, expires: 0 }));
  await assertSucceeds(alice.doc(profile).set(look));
  await assertSucceeds(bob.doc(profile).get());
  await assertFails(bob.collection('vipProfiles').get());
  await assertSucceeds(alice.doc(protection).set(value));
  await assertSucceeds(alice.doc(wallpaper).set(value));
  await assertFails(alice.doc(wallpaper).set({ ...value, value: 6 }));
  await assertSucceeds(bob.doc(protection).get());
  await assertFails(bob.doc(protection).delete());
  await assertFails(other.doc(wallpaper).get());
  await assertFails(alice.doc(tasks).set({ mask: 1 }));
  await assertSucceeds(alice.doc('chats/' + chat + '/messages/msg_1').set(validMessagePayload(chat, ALICE_UID)));
  await assertSucceeds(bob.doc(tasks).set({ mask: 3 }));
  await assertSucceeds(alice.doc(tasks).get());
  await assertFails(other.doc(tasks).get());
  await assertFails(other.doc(tasks).set({ mask: 0 }));
  await assertFails(bob.doc(tasks).set({ mask: 1048576 }));
  await assertFails(bob.doc(tasks).set({ mask: 1, text: "no plaintext" }));
  await assertSucceeds(alice.doc(protection).delete());
  await testEnv.withSecurityRulesDisabled(async ctx => {
    await ctx.firestore().doc('users/' + ALICE_UID).update({ vip_expiration: 1 });
  });
  await assertFails(alice.doc(wallpaper).set(value));
  await assertFails(bob.doc(profile).get({ source: 'server' }));
});

test("VIP stories expire, stay accessible to the author and keep the viewer list private", async () => {
  const { serverTimestamp } = require('firebase/firestore');
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const path = "vipStories/one";
  const payload = { owner: ALICE_UID, name: "Alice", text: "Привет", color: 1, link: "",
    created: serverTimestamp(), until: Date.now() + 3600000 };
  await assertFails(alice.doc(path).set(payload));
  await testEnv.withSecurityRulesDisabled(async ctx => {
    await ctx.firestore().doc('users/' + ALICE_UID).set(validUserPayload({ vip_status: true, vip_expiration: 0 }));
  });
  await assertFails(alice.doc(path).set({ ...payload, until: Date.now() + 200000000 }));
  await assertFails(alice.doc(path).set({ ...payload, link: "file:///private" }));
  await assertSucceeds(alice.doc(path).set(payload));
  await assertSucceeds(bob.collection("vipStories").where("until", ">", Date.now() + 10000).orderBy("until","desc").limit(60).get());
  await assertSucceeds(bob.doc(path + "/views/" + BOB_UID).set({ name: "Bob", time: serverTimestamp() }));
  await assertFails(bob.doc(path + "/views/" + CHARLIE_UID).set({ name: "Bob", time: serverTimestamp() }));
  await assertFails(bob.collection(path + "/views").get());
  await assertSucceeds(alice.collection(path + "/views").get());
  await testEnv.withSecurityRulesDisabled(async ctx => {
    await ctx.firestore().doc(path).update({ until: Date.now() - 1000 });
  });
  await assertFails(bob.doc(path).get());
  await assertSucceeds(alice.collection("vipStories").where("owner","==",ALICE_UID).get());
  await assertFails(bob.doc(path).delete());
  await assertSucceeds(alice.doc(path).delete());
});

test("VIP audiences hide presence, read receipts and refuse new recordings without exposing contact IDs", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const root = 'users/' + ALICE_UID;
  const presence = root + '/presence/status';
  const voice = root + '/audiences/voice';
  const policy = root + '/audiences/presence';
  const closed = { open: false, allow: [], deny: [], allowVip: false, denyVip: false, hideRead: true };
  const id = directChatId(ALICE_UID, BOB_UID);
  const message = 'chats/' + id + '/messages/msg_1';
  const recording = validMessagePayload(id, BOB_UID, { receiverId: ALICE_UID, mediaType: 'voice' });
  await alice.doc('chats/' + id).set(validChatPayload());
  await alice.doc(root).set(validUserPayload());
  await assertFails(alice.doc(voice).set(closed));
  await assertSucceeds(alice.doc(policy).set(closed));
  await assertFails(bob.doc(policy).get());
  await assertFails(bob.doc(policy).delete());
  await assertFails(bob.doc(presence).get());
  await assertSucceeds(alice.doc(presence).get());
  await testEnv.withSecurityRulesDisabled(async ctx => {
    await ctx.firestore().doc(root).update({ vip_status: true, vip_expiration: 0 });
  });
  await assertSucceeds(alice.doc(voice).set(closed));
  await assertFails(bob.doc(message).set(recording));
  await assertFails(bob.doc(message).set({ ...recording, mediaType: 'video_note' }));
  await assertSucceeds(alice.doc(voice).set({ ...closed, allow: [BOB_UID] }));
  await assertFails(bob.doc(voice).get());
  await assertSucceeds(bob.doc(message).set(recording));
  await assertFails(alice.doc(message).update({ isRead: true }));
  await assertSucceeds(alice.doc(policy).set({ ...closed, allow: [BOB_UID] }));
  await assertSucceeds(bob.doc(presence).get({ source: 'server' }));
  await assertSucceeds(alice.doc(message).update({ isRead: true }));
  await assertSucceeds(alice.doc(policy).set({ ...closed, open: true, deny: [BOB_UID] }));
  await assertFails(bob.doc(presence).get({ source: 'server' }));
});

test("Stars wallet permits only server credits, private invoices and owner ledger queries", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const uid = 'users/' + ALICE_UID;
  const invoice = uid + '/starInvoices/abc';
  const record = 'ledger_transactions/stars_abc';
  const entry = {
    type: 'BALANCE_TOPUP', from_user_id: 'system_kuotex_stars', to_user_id: ALICE_UID,
    amount: 500, fee: 0, idempotency_key: 'abc', status: 'COMMITTED', created_at: Date.now()
  };
  await assertFails(alice.doc(uid).set(validUserPayload({balance: 1})));
  await assertSucceeds(alice.doc(uid).set(validUserPayload()));
  await assertFails(alice.doc(uid).update({balance: 1}));
  await assertFails(alice.doc(invoice).set({stars: 500}));
  await assertFails(alice.doc(record).set(entry));
  await assertFails(alice.doc('ledger_transactions/credit').set({ ...entry, from_user_id: ALICE_UID }));
  await assertFails(alice.doc('ledger_transactions/credit').set({ ...entry, type: 'REWARD', from_user_id: ALICE_UID }));
  await assertFails(alice.doc(record).set({ ...entry, type: 'GIFT_PURCHASE', from_user_id: ALICE_UID }));
  await assertFails(bob.doc('ledger_transactions/other').set({ ...entry, type: 'GIFT_PURCHASE', from_user_id: ALICE_UID, to_user_id: BOB_UID }));
  await testEnv.withSecurityRulesDisabled(async context => {
    const db = context.firestore();
    await db.doc(uid).update({balance: 500});
    await db.doc(invoice).set({stars: 500, createdAt: Date.now()});
    await db.doc(record).set(entry);
  });
  await assertSucceeds(alice.collection(uid + "/starInvoices").orderBy("createdAt", "desc").limit(5).get());
  await assertFails(bob.doc(invoice).get());
  await assertFails(alice.doc(invoice).delete());
  await assertFails(bob.doc(record).get());
  await assertFails(alice.doc(record).update({amount: 1000}));
  await assertFails(alice.doc(uid).update({balance: 501}));
  for (const field of ["from_user_id","to_user_id"]) {
    const query = db => db.collection("ledger_transactions").where(field, "==", ALICE_UID).orderBy("created_at", "desc").limit(50);
    await assertSucceeds(query(alice).get());
    await assertFails(query(bob).get());
  }
});
// Profile images use Storage download URLs. Only their metadata belongs in Firestore.
const photoChatId = "12345678-1234-1234-1234-1234567890ab";
const photoId = "9_" + photoChatId;
const photoUrl = (uid, album = "avatars", id = photoId) =>
  "https://firebasestorage.googleapis.com/v0/b/gen-lang-client-0641115461.firebasestorage.app/o/" +
  `users%2F${uid}%2F${album}%2F${id}.jpg?alt=media&token=12345678-1234-1234-1234-1234567890ab`;

test("Profile photos: own uploads, ordered live gallery and bounded reads", async () => {
  const { serverTimestamp } = require("firebase/firestore");
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const guest = testEnv.unauthenticatedContext().firestore();
  const path = "users/" + ALICE_UID + "/avatars";
  const query = bob.collection(path).orderBy("createdAt", "desc").limit(30);
  const events = new EventEmitter();
  const stop = query.onSnapshot(snapshot => {
    if (snapshot.size === 2) events.emit("photos", snapshot.docs.map(doc => doc.data().url));
  }, e => events.emit("error", e));
  try {
    const result = once(events, "photos", { signal: AbortSignal.timeout(20000) });
    const batch = alice.batch();
    const second = "8_" + photoChatId;
    for (const id of [photoId, second]) {
      batch.set(alice.doc(path + "/" + id), { url: photoUrl(ALICE_UID, "avatars", id), createdAt: serverTimestamp() });
    }
    await assertSucceeds(batch.commit());
    assert.deepEqual((await result)[0], [photoUrl(ALICE_UID), photoUrl(ALICE_UID, "avatars", second)]);
    await assertFails(guest.doc(path + "/" + photoId).get());
    await assertFails(bob.collection(path).limit(31).get());
    await assertFails(bob.doc("users/" + ALICE_UID).get());
    await assertFails(bob.doc(path + "/" + photoId).delete());
    const publication = "users/" + ALICE_UID + "/publications/" + photoId;
    const data = { url: photoUrl(ALICE_UID, "publications"), createdAt: serverTimestamp() };
    await assertFails(bob.doc(publication).set(data));
    await assertFails(alice.doc(publication).set({ ...data, url: "file:///data/avatar.jpg" }));
    await assertFails(alice.doc(publication).set({ ...data, url: photoUrl(BOB_UID, "publications") }));
    await assertFails(alice.doc(publication).set({ ...data, phoneNumber: "private" }));
    await assertSucceeds(alice.doc(publication).set(data));
    await assertSucceeds(bob.doc(publication).get());
    const audience = alice.doc("users/" + ALICE_UID + "/audiences/profile_photos");
    await assertSucceeds(audience.set({
      open: false, allow: [], deny: [], allowVip: false, denyVip: false, hideRead: true
    }));
    await assertFails(bob.doc(publication).get({ source: "server" }));
    await assertFails(bob.collection(path).limit(1).get({ source: "server" }));
    await assertSucceeds(alice.doc(publication).get({ source: "server" }));
    await assertSucceeds(audience.update({ allow: [BOB_UID] }));
    await assertSucceeds(bob.doc(publication).get({ source: "server" }));
  } finally {
    stop();
  }
});

test("Profile photos: channel and group editors cannot grant rights or replace ownership", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const viewer = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const path = "chat_photos/" + photoChatId;
  const owner = { ownerId: ALICE_UID, editors: [] };
  await assertFails(bob.doc(path).set(owner));
  await assertSucceeds(alice.doc(path).set(owner, { merge: true }));
  await assertFails(bob.doc(path).update({ url: photoUrl(BOB_UID) }));
  await assertSucceeds(alice.doc(path).update({ url: photoUrl(ALICE_UID) }));
  await assertSucceeds(alice.doc(path).set({ ...owner, editors: [BOB_UID] }, { merge: true }));
  await assertFails(bob.doc(path).update({ ownerId: BOB_UID }));
  await assertFails(bob.doc(path).update({ editors: [CHARLIE_UID] }));
  await assertFails(bob.doc(path).update({ url: "content://photos/1" }));
  await assertSucceeds(bob.doc(path).update({ url: photoUrl(BOB_UID) }));
  assert.equal((await viewer.doc(path).get()).data().url, photoUrl(BOB_UID));
  await assertFails(viewer.doc(path).update({ url: photoUrl(CHARLIE_UID) }));
  await assertFails(viewer.collection("chat_photos").get());
  await assertSucceeds(alice.doc(path).set(owner, { merge: true }));
  await assertFails(bob.doc(path).update({ url: photoUrl(BOB_UID) }));
  await assertSucceeds(alice.doc(path).update({ ownerId: BOB_UID }));
  await assertFails(alice.doc(path).update({ url: photoUrl(ALICE_UID) }));
  await assertSucceeds(bob.doc(path).update({ url: photoUrl(BOB_UID) }));
});

test("Profile photos: a legacy chat needs verified ownership and private chats keep their audience", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const path = "chat_photos/" + photoChatId;
  await testEnv.withSecurityRulesDisabled(async context => {
    await context.firestore().doc("chats/" + photoChatId).set({ participants: [ALICE_UID], isGroup: true });
  });
  await assertFails(bob.doc(path).set({ ownerId: BOB_UID, editors: [] }));
  await testEnv.withSecurityRulesDisabled(async context => {
    await context.firestore().doc(path).set({ ownerId: ALICE_UID, editors: [] });
  });
  await assertSucceeds(alice.doc(path).update({ url: photoUrl(ALICE_UID) }));
  await assertSucceeds(alice.doc(path).get());
  await assertFails(bob.doc(path).get());
});

test("Story subscriptions are private and limited to their recipient", async () => {
  const me = testEnv.authenticatedContext(ALICE_UID).firestore();
  const other = testEnv.authenticatedContext(BOB_UID).firestore();
  const path = "storySubscriptions/" + ALICE_UID;
  await assertSucceeds(me.doc(path).set({ owners: ["profile:" + BOB_UID, "channel:news"] }));
  await assertFails(other.doc(path).get());
  await assertFails(other.doc(path).set({ owners: [] }));
  await assertFails(me.doc(path).set({ owners: [], token: "invalid" }));
  await assertFails(me.collection("storySubscriptions").get());
  await assertFails(me.doc("storyDeliveries/fake").set({}));
});

test("Story feed author, public and audience queries enforce access without mutual contacts", async () => {
  const { serverTimestamp, Timestamp } = require("firebase/firestore");
  const me = testEnv.authenticatedContext(ALICE_UID).firestore();
  const other = testEnv.authenticatedContext(BOB_UID).firestore();
  const third = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const expiresAt = Timestamp.fromMillis(Date.now() + 3600000);
  const privateModes = ["selected", "close_friends", "contacts"];
  for (const privacy of [...privateModes, "everyone"]) {
    await assertSucceeds(me.doc("stories/" + privacy).set({
      id: privacy, owner: ALICE_UID, publisherId: ALICE_UID, ownerType: "profile", ownerAvatar: "",
      ownerName: "Alice", mediaUrl: "", mediaType: "text", caption: "Hello", privacy,
      audienceUserIds: privacy === "everyone" ? [] : [BOB_UID], stickers: [], musicUrl: "",
      durationHours: 6, expiresAt, archiveAt: expiresAt, createdAt: serverTimestamp(),
      editedAt: serverTimestamp(), oneView: false, allowScreenshots: true,
      reactionsCount: 0, reactionEmoji: "", viewersCount: 0
    }));
  }
  const from = Timestamp.fromMillis(Date.now() + 300000);
  const active = other.collection("stories").where("expiresAt", ">", from).orderBy("expiresAt", "desc").limit(100);
  const result = await assertSucceeds(active.where("privacy", "in", privateModes)
    .where("audienceUserIds", "array-contains", BOB_UID).get());
  assert.equal(result.size, 3);
  assert.equal((await assertSucceeds(active.where("privacy", "==", "everyone").get())).size, 1);
  await assertSucceeds(me.collection("stories").where("owner", "==", ALICE_UID)
    .where("ownerType", "==", "profile").orderBy("createdAt", "desc").limit(100).get());
  await assertFails(third.doc("stories/selected").get());
  const pinned = me.doc("stories/close_friends");
  await assertSucceeds(pinned.update({
    showOnProfile: true, album: "Travel", expiresAt: Timestamp.fromMillis(1000), archiveAt: Timestamp.fromMillis(1000),
    editedAt: serverTimestamp()
  }));
  await assertSucceeds(other.doc("stories/close_friends").get());
  await assertFails(third.doc("stories/close_friends").get());
  const profile = other.collection("stories").where("owner", "==", ALICE_UID)
    .where("ownerType", "==", "profile").where("showOnProfile", "==", true)
    .orderBy("createdAt", "desc").limit(100);
  const albums = await assertSucceeds(profile.where("privacy", "in", privateModes)
    .where("audienceUserIds", "array-contains", BOB_UID).get());
  assert.equal(albums.size, 1);
  await assertSucceeds(profile.where("privacy", "==", "everyone").get());
  await assertSucceeds(pinned.update({ showOnProfile: false, editedAt: serverTimestamp() }));
  const archived = (await pinned.get({ source: "server" })).data();
  assert.equal(archived.showOnProfile, false);
  assert.ok(archived.expiresAt.toMillis() <= Date.now(), String(archived.expiresAt.toMillis() - Date.now()));
  await assertFails(other.doc("stories/close_friends").get({ source: "server" }));
  await assertSucceeds(me.doc("stories/contacts").update({
    showOnProfile: false, expiresAt: Timestamp.fromMillis(0), archiveAt: serverTimestamp(), editedAt: serverTimestamp()
  }));
  const actual = (await me.doc("stories/contacts").get({ source: "server" })).data();
  assert.equal(actual.expiresAt.toMillis(), 0);
  assert.equal(actual.archiveAt.toMillis(), actual.editedAt.toMillis());
  assert.equal(actual.showOnProfile, false);
  await assertFails(other.doc("stories/contacts").get({ source: "server" }));
  await assertFails(active.get());
  await assertSucceeds(other.collection("storyReports").add({
    storyId: "selected", reporter: BOB_UID, reason: "Spam", createdAt: serverTimestamp()
  }));
  await assertFails(third.collection("storyReports").add({
    storyId: "selected", reporter: CHARLIE_UID, reason: "Spam", createdAt: serverTimestamp()
  }));
});
