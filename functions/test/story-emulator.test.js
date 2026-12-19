"use strict";
const { test } = require("node:test");
const assert = require("node:assert/strict");
const { once, EventEmitter } = require("node:events");
const { setTimeout: wait } = require("node:timers/promises");

test("story worker delivers once across two replicas and isolates reactions", {
  skip: !/^127\.0\.0\.1:\d+$/.test(process.env.FIRESTORE_EMULATOR_HOST || "")
}, async () => {
  const { initializeApp, deleteApp } = require("firebase-admin/app");
  const { getFirestore, FieldValue, Timestamp } = require("firebase-admin/firestore");
  const { watchStories } = require("../story-push");
  const app = initializeApp({ projectId: "demo-kuotex-story" }, "story-test");
  const db = getFirestore(app);
  const messages = [];
  const events = new EventEmitter();
  const receive = data => {
    messages.push(data);
    events.emit(data.data.type, data);
    return { failureCount: 0 };
  };
  const messaging = {
    sendEach: async batch => { batch.forEach(receive); return { failureCount: 0 }; },
    sendEachForMulticast: async msg => receive(msg)
  };
  const stop = [];
  try {
    for (const uid of ["author", "friend", "excluded"]) {
      await db.doc("storySubscriptions/" + uid).set({ owners: ["profile:author"] });
      await db.doc("users/" + uid + "/fcm_tokens/phone").set({ enabled: true, token: uid + "-device" });
    }
    stop.push(watchStories(db, messaging), watchStories(db, messaging));
    const doc = db.collection("stories").doc();
    const expiry = Timestamp.fromMillis(Date.now() + 3600000);
    const post = once(events, "story", { signal: AbortSignal.timeout(45000) });
    await doc.set({ owner: "author", ownerType: "profile", publisherId: "author", privacy: "selected",
      audienceUserIds: ["friend"], createdAt: FieldValue.serverTimestamp(), archiveAt: expiry, expiresAt: expiry });
    assert.equal((await post)[0].token, "friend-device");
    const response = once(events, "story_reaction", { signal: AbortSignal.timeout(45000) });
    await doc.collection("reactions").doc("friend").set({
      uid: "friend", emoji: "❤️", updatedAt: FieldValue.serverTimestamp()
    });
    assert.deepEqual((await response)[0].tokens, ["author-device"]);
    await doc.update({ viewersCount: 1 });
    await wait(1200);
    assert.equal(messages.length, 2);
  } finally {
    stop.forEach(fn => fn());
    await db.terminate();
    await deleteApp(app);
  }
});
