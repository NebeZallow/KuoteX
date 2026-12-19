"use strict";
const { test } = require("node:test");
const assert = require("node:assert/strict");
const { eligible, sendStory } = require("../story-push");

const future = { toMillis: () => Date.now() + 600000 };
const past = { toMillis: () => 1 };
const story = {
  owner: "news", ownerType: "channel", publisherId: "admin", privacy: "selected",
  audienceUserIds: ["friend", "admin", "news"], archiveAt: future, expiresAt: future,
  mediaUrl: "private", caption: "secret"
};

test("exclude publisher, self, expired posts, archives and unknown audiences", () => {
  const now = Date.now();
  for (const uid of ["admin", "news", "other"]) assert.equal(eligible(story, uid, now), false);
  for (const fields of [{ archiveAt: past }, { expiresAt: past }, { privacy: "bad" }, { audienceUserIds: [] }]) {
    assert.equal(eligible({ ...story, ...fields }, "friend", now), false);
  }
  for (const privacy of ["contacts", "close_friends", "selected", "everyone"]) {
    assert.equal(eligible({ ...story, privacy }, "friend", now), true);
    assert.equal(eligible({ ...story, privacy }, "other", now), privacy === "everyone");
  }
});

test("subscription filters, token deduplication and opaque push payload", async () => {
  const sent = [];
  const messaging = { sendEach: async batch => { sent.push(...batch); return { failureCount: 0 }; } };
  const db = { collection(name) {
    if (name === "storySubscriptions") return { where(...args) {
      assert.deepEqual(args, ["owners", "array-contains", "channel:news"]);
      return { get: async () => ({ docs: ["admin", "friend", "other"].map(id => ({ id })) }) };
    } };
    assert.equal(name, "users");
    return { doc(uid) {
      assert.equal(uid, "friend");
      return { collection(key) {
        assert.equal(key, "fcm_tokens");
        return { where(...args) {
          assert.deepEqual(args, ["enabled", "==", true]);
          return { get: async () => ({ docs: ["token", "token", ""].map(token => ({ data: () => ({ token }) })) }) };
        } };
      } };
    } };
  } };
  await sendStory(db, messaging, { id: "abc", data: () => story });
  assert.equal(sent.length, 1);
  assert.deepEqual(sent[0].data, { type: "story", recipient_id: "friend", story_id: "abc" });
  assert.equal(sent[0].token, "token");
});

test("reaction alerts only reach the profile owner and only for visible stories", async () => {
  const { sendReaction } = require("../story-push");
  const sent = [];
  const messaging = { sendEachForMulticast: async msg => sent.push(msg) };
  const db = { collection(name) {
    if (name === "stories") return { doc: () => ({ get: async () => ({
      data: () => ({ ...story, ownerType: "profile", owner: "author", publisherId: "author" })
    }) }) };
    return { doc(id) {
      assert.equal(id, "author");
      return { collection: () => ({ where: () => ({ get: async () => ({
        docs: [{ data: () => ({ token: "author-device" }) }]
      }) }) }) };
    } };
  } };
  for (const uid of ["author", "other", "friend"]) {
    await sendReaction(db, messaging, {
      ref: { path: "stories/abc/reactions/" + uid }, data: () => ({ uid, emoji: "❤️" })
    });
  }
  assert.equal(sent.length, 1);
  assert.deepEqual(sent[0].tokens, ["author-device"]);
  assert.deepEqual(sent[0].data, { type: "story_reaction", story_id: "abc", recipient_id: "author", actor_id: "friend" });
});
