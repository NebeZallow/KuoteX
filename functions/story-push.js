"use strict";

const { Timestamp } = require("firebase-admin/firestore");

function eligible(story, uid, now) {
  if (!uid || uid === story.owner || uid === story.publisherId) return false;
  if (!(story.expiresAt?.toMillis() > now && story.archiveAt?.toMillis() > now)) return false;
  return story.privacy === "everyone" ||
    (["contacts", "close_friends", "selected"].includes(story.privacy) &&
     Array.isArray(story.audienceUserIds) && story.audienceUserIds.includes(uid));
}

// FCM carries opaque IDs only. Android re-reads the story under the recipient's
// credentials so a revoked audience, deletion or account switch wins over a late push.
async function sendStory(db, messaging, doc) {
  const story = doc.data();
  if (!story || !["profile", "channel"].includes(story.ownerType)) return;
  const subscriptions = await db.collection("storySubscriptions")
    .where("owners", "array-contains", story.ownerType + ":" + story.owner).get();
  const seen = new Set();
  const targets = subscriptions.docs.filter(s => eligible(story, s.id, Date.now()));
  for (let i = 0; i < targets.length; i += 40) {
    const devices = await Promise.all(targets.slice(i, i + 40).map(async ({ id }) => {
      const tokens = await db.collection("users").doc(id).collection("fcm_tokens")
        .where("enabled", "==", true).get();
      return tokens.docs.map(t => ({ uid: id, token: t.data().token }));
    }));
    const messages = [];
    for (const { uid, token } of devices.flat()) {
      if (typeof token !== "string" || !token.trim() || seen.has(uid + ":" + token)) continue;
      seen.add(uid + ":" + token);
      messages.push({
        token,
        data: { type: "story", story_id: doc.id, recipient_id: uid },
        android: { priority: "high", ttl: Math.max(0, Math.min(3600000, story.expiresAt.toMillis() - Date.now())) }
      });
    }
    for (let j = 0; j < messages.length; j += 500) {
      const response = await messaging.sendEach(messages.slice(j, j + 500));
      if (response.failureCount) console.warn("Story push failures", response.failureCount);
    }
  }
}

async function sendReaction(db, messaging, doc) {
  const reaction = doc.data();
  const match = /^stories\/([^/]+)\/reactions\/([^/]+)$/.exec(doc.ref.path);
  if (!match || !reaction || reaction.uid !== match[2]) return;
  const story = (await db.collection("stories").doc(match[1]).get()).data();
  if (!story || story.ownerType !== "profile" || !eligible(story, reaction.uid, Date.now())) return;
  const devices = await db.collection("users").doc(story.owner).collection("fcm_tokens")
    .where("enabled", "==", true).get();
  const tokens = [...new Set(devices.docs.map(device => device.data().token)
    .filter(token => typeof token === "string" && token.trim()))];
  for (let i = 0; i < tokens.length; i += 500) {
    await messaging.sendEachForMulticast({
      tokens: tokens.slice(i, i + 500),
      data: { type: "story_reaction", story_id: match[1], recipient_id: story.owner, actor_id: reaction.uid },
      android: { priority: "high", ttl: 300000 }
    });
  }
}

// One worker per Railway service. The lease also covers rolling deploys.
function watchStories(db, messaging) {
  let closed = false;
  let stop;
  let retry;
  let stopReactions;
  async function deliver(doc, reaction = false) {
    const key = reaction ? "reaction." + require("node:crypto").createHash("sha256")
      .update(doc.ref.path + ":" + doc.updateTime.toMillis()).digest("hex") : doc.id;
    const lease = db.collection("storyDeliveries").doc(key);
    try {
      await lease.create({
        expiresAt: reaction ? Timestamp.fromMillis(Date.now() + 3600000) : doc.data().expiresAt
      });
    } catch (error) {
      if (error.code === 6) return; // ALREADY_EXISTS
      throw error;
    }
    try {
      const current = await doc.ref.get();
      if (!current.exists) return;
      if (reaction) await sendReaction(db, messaging, current);
      else await sendStory(db, messaging, current);
    } catch (error) {
      await lease.delete();
      throw error;
    }
  }
  function listen() {
    if (closed) return;
    stop?.();
    stopReactions?.();
    stopReactions = db.collectionGroup("reactions").where("updatedAt", ">=", Timestamp.fromMillis(Date.now() - 300000))
      .onSnapshot(snapshot => {
        for (const change of snapshot.docChanges()) {
          if (change.type === "removed" || !change.doc.ref.path.startsWith("stories/")) continue;
          deliver(change.doc, true).catch(error => {
            console.warn("Reaction delivery failed", error.code);
            schedule();
          });
        }
      }, error => {
        console.warn("Story reaction listener unavailable", error.code);
        schedule();
      });
    stop = db.collection("stories").where("createdAt", ">=", Timestamp.fromMillis(Date.now() - 300000))
      .onSnapshot(snapshot => {
        for (const change of snapshot.docChanges()) {
          if (change.type !== "added") continue;
          deliver(change.doc).catch(error => {
            console.warn("Story delivery failed", error.code);
            schedule();
          });
        }
      }, error => {
        console.warn("Story listener unavailable", error.code);
        schedule();
      });
  }
  function schedule() {
    if (!closed && !retry) retry = setTimeout(() => { retry = null; listen(); }, 30000);
  }
  listen();
  const refresh = setInterval(listen, 3600000);
  return () => { closed = true; clearInterval(refresh); clearTimeout(retry); stop?.(); stopReactions?.(); };
}

module.exports = { eligible, sendStory, sendReaction, watchStories };
