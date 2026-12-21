"use strict";
const { test } = require("node:test");
const assert = require("node:assert/strict");
const { once } = require("node:events");
const { Readable } = require("node:stream");
const { createApp } = require("../railway");

const png = Buffer.from("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+aGZkAAAAASUVORK5CYII=", "base64");
const jpg = Buffer.from("/9j/4AAQSkZJRgABAQAAAQABAAD/2wBDAP//////////////////////////////////////////////////////////////////////////////////////wAALCAABAAEBAREA/8QAFAABAAAAAAAAAAAAAAAAAAAAAAL/xAAUEAEAAAAAAAAAAAAAAAAAAAAA/9oACAEBAAA/AF//2Q==", "base64");

async function api(t, opts = {}) {
  const saved = new Map(), docs = [];
  const photos = {
    async stat(id) {
      const file = saved.get(id);
      if (!file) throw Object.assign(new Error(), { $metadata: { httpStatusCode: 404 } });
      return { ContentLength: file.bytes.length, ContentType: file.type, Metadata: { uploader: file.uid } };
    },
    async put(id, bytes, type, uid) {
      if (!Buffer.isBuffer(bytes)) bytes = await require("node:stream/consumers").buffer(bytes);
      if (opts.failSecond && saved.size) throw new Error("offline");
      saved.set(id, { bytes, type, uid });
    },
    async remove(id) { saved.delete(id); },
    async get(id) {
      const entry = saved.get(id);
      if (!entry) throw Object.assign(new Error(), { name: "NoSuchKey" });
      return { Body: Readable.from(entry.bytes), ContentLength: entry.bytes.length, ContentType: entry.type };
    }
  };
  const chat = { exists: true, get: k => ({ ownerId: "alice", editors: ["bob"] })[k] };
  const query = {
    orderBy: () => query, limit: () => query,
    get: async () => ({ docs: opts.rows.map(data => ({ data: () => data })) })
  };
  const path = name => ({
    where: () => query,
    orderBy: () => ({ limit: count => ({ get: async () => ({
      docs: docs.filter(([id]) => id.startsWith(name + "/")).slice(0, count)
        .map(([, data]) => ({get: key => data[key]}))
    }) }) }),
    name, collection: p => path(name + "/" + p), doc: p => path(name + "/" + p), get: async () => name.endsWith("/profile_photos") ? { data: () => opts.rule } :
      name.startsWith("users/") ? { data: () => opts.visitor } : chat
  });
  const db = {
    collection: path,
    batch: () => ({ create: (ref, data) => docs.push([ref.name, data]), commit: async () => {} }),
    runTransaction: cb => cb({
      get: async ref => {
        if (ref.name.startsWith("stories/")) {
          const data = docs.find(([name]) => name === ref.name)?.[1];
          return { exists: !!data, get: k => data?.[k] };
        }
        if (ref.name.startsWith("chats/")) {
          const data = ref.name.includes("/messages/") ? docs.find(([name]) => name === ref.name)?.[1] : opts.chat;
          return { exists: !!data, get: k => data?.[k] };
        }
        return opts.revoke ? { exists: false } : chat;
      },
      create: (ref, data) => docs.push([ref.name, data]),
      set: (ref, data) => docs.push([ref.name, data]),
      update: (ref, data) => docs.push([ref.name, data]) })
  };
  const auth = { async verifyIdToken(uid) {
    if (uid === "expired") throw new Error();
    return { uid, firebase: { sign_in_provider: uid === "guest" ? "anonymous" : "password" } };
  } };
  const app = createApp({ auth, db, photos, origin: "https://photos.example" });
  const server = app.listen(0, "127.0.0.1");
  await once(server, "listening");
  t.after(() => server.close());
  const host = "http://127.0.0.1:" + server.address().port;
  function send(kind, files, uid = "alice") {
    const body = new FormData();
    for (const bytes of files) body.append("photo", new Blob([bytes], { type: "image/jpeg" }), "test.jpg");
    return fetch(host + "/v1/photos/" + kind, { method: "POST", body,
      headers: uid ? { authorization: "Bearer " + uid } : {} });
  }
  return { send, saved, docs,
    get: (path, uid) => fetch(host + "/v1/photos/" + path, { headers: { authorization: "Bearer " + uid } }),
    put: (path, uid, data) => fetch(host + "/v1/photos/" + path, { method: "PUT", body: JSON.stringify(data),
      headers: { authorization: "Bearer " + uid, "content-type": "application/json" } }),
    read: url => fetch(host + new URL(url).pathname) };
}

test("photo upload verifies identity and image bytes before storage", async t => {
  const { send, saved } = await api(t);
  for (const uid of ["", "guest", "expired"]) assert.equal((await send("image", [png], uid)).status, 401);
  for (const data of ["not an image", "<svg width='1' height='1'/>"]) {
    assert.equal((await send("image", [data])).status, 415);
  }
  assert.equal((await send("image", [png, png])).status, 400);
  assert.equal((await send("avatars", [Buffer.alloc(3 * 1024 * 1024 + 1)])).status, 413);
  assert.equal(saved.size, 0);
});

test("chat photo message gets an immutable URL and exact original bytes", async t => {
  const { send, read, docs } = await api(t);
  const response = await send("image", [png]);
  assert.equal(response.status, 201);
  const [url] = (await response.json()).urls;
  assert.match(url, /^https:\/\/photos\.example\/v1\/photos\/[a-f0-9]{64}$/);
  const result = await read(url);
  assert.equal(result.headers.get("content-type"), "image/png");
  assert.deepEqual(Buffer.from(await result.arrayBuffer()), png);
  assert.equal((await read(url.replace(/[a-f0-9]{64}$/, "0".repeat(64)))).status, 404);
  assert.equal(docs.length, 0);
});

test("profile batch uses authenticated owner, newest first, unique refresh URLs", async t => {
  const { send, docs } = await api(t);
  for (const folder of ["avatars", "publications"]) {
    const result = await send(folder, [jpg, jpg]);
    assert.equal(result.status, 201);
    const { urls } = await result.json();
    assert.notEqual(urls[0], urls[1]);
    assert.deepEqual(docs.slice(-2).map((d, i) => [d[0].startsWith("users/alice/" + folder + "/" + (9-i) + "_"), d[1].url]), urls.map(url => [true, url]));
  }
});

test("group and channel photo updates check owner and editor", async t => {
  const { send, docs } = await api(t);
  assert.equal((await send("chat/group_1", [jpg], "other")).status, 403);
  for (const uid of ["alice", "bob"]) {
    const result = await send("chat/group_1", [jpg], uid);
    assert.equal(result.status, 201);
    assert.deepEqual(docs.at(-1), ["chat_photos/group_1", { url: (await result.json()).urls[0] }]);
  }
});

test("permission loss and interrupted batch clean up unpublished objects", async t => {
  const { send, docs, saved } = await api(t, { revoke: true, failSecond: true });
  assert.equal((await send("chat/group_1", [jpg])).status, 403);
  assert.equal(saved.size, 0);
  assert.equal((await send("avatars", [jpg, jpg])).status, 503);
  assert.equal(saved.size, 0);
  assert.equal(docs.length, 0);
});

test("album read keeps exceptions private and checks the owner, contacts and VIP access", async t => {
  const opts = { rule: { open: false, allow: ["bob"], deny: ["denied"], allowVip: true } };
  const { send, get } = await api(t, opts);
  const album = "albums/alice/avatars";
  const result = await send("avatars", [jpg, jpg]);
  const { urls } = await result.json();
  for (const viewer of ["alice", "bob"]) {
    assert.deepEqual(await (await get(album + "?limit=1", viewer)).json(), { urls: urls.slice(0,1) });
  }
  assert.equal((await get(album, "stranger")).status, 403);
  opts.visitor = { vip_status: true, vip_expiration: 0 };
  assert.equal((await get(album, "stranger")).status, 200);
  assert.equal((await get(album, "denied")).status, 403);
  opts.rule.denyVip = true;
  assert.equal((await get(album, "bob")).status, 403);
  assert.equal((await get("albums/alice/audiences", "alice")).status, 400);
  assert.equal((await get(album, "guest")).status, 401);
});

test("a photo editor cannot promote another editor or transfer ownership", async t => {
  const { put } = await api(t);
  assert.equal((await put("chat/group_1/editors", "bob", {ownerId:"bob",editors:["other"]})).status, 403);
  assert.equal((await put("privacy", "alice", { open:true, deny:"bad" })).status, 400);
});

test("only participants can send a Railway photo, retries do not duplicate unread counts", async t => {
  const opts = { chat: { participants: ["alice", "bob"] } };
  const { send, put, docs } = await api(t, opts);
  const [mediaPath] = (await (await send("image", [png])).json()).urls;
  const photo = { chatId:"direct_alice_bob", id:"test1", receiverId:"bob", text:"photo",
    senderId:"spoofed", mediaType:"image", mediaPath, timestamp:Date.now(),
    documentData:JSON.stringify({localUri:"file:///private",isSpoiler:true}) };
  const post = (changes = {}) => put("messages", "alice", { ...photo, ...changes });
  assert.equal((await post({ mediaPath:"https://example.org/image" })).status, 400);
  assert.equal((await post({ receiverId:"carol" })).status, 400);
  assert.equal((await post({ mediaPath:"https://photos.example/v1/photos/" + "1".repeat(64) })).status, 404);
  assert.equal((await post()).status, 200);
  assert.equal((await post()).status, 200);
  assert.equal(docs.length, 2);
  assert.equal(docs[0][1].senderId, "alice");
  const file = JSON.parse(docs[0][1].documentData);
  assert.equal(file.uri, mediaPath);
  assert.equal(file.localUri, undefined);
  assert.equal(file.mimeType, "image/png");
  assert.equal(file.isSpoiler, true);
  assert.ok(docs[1][1].unreadCounts.bob);
  opts.chat = { participants:["bob","carol"], isGroup:true };
  const group = { id:"test2", chatId:"group_1", receiverId:"" };
  assert.equal((await post(group)).status, 403);
  opts.chat.participants.push("alice");
  assert.equal((await post(group)).status, 200);
  opts.chat.isChannel = true;
  assert.equal((await post(group)).status, 403);
});

const movie = Buffer.concat([Buffer.from("000000186674797069736f6d0000020069736f6d69736f32", "hex"), Buffer.alloc(5000)]);
const story = { id: "story1", owner: "alice", ownerType: "profile", ownerName: "Alice", ownerAvatar: "",
  mediaType: "video", caption: "", durationHours: 24, privacy: "selected", audienceUserIds: ["bob"],
  stickers: [], musicUrl: "", oneView: false, allowScreenshots: true };

test("video messages preserve trim, duration and round playback without sender paths", async t => {
  const { send, put, docs } = await api(t, { chat: { participants: ["alice", "bob"] } });
  const [mediaPath] = (await (await send("media", [movie])).json()).urls;
  const data = { chatId: "direct_alice_bob", id: "round1", receiverId: "bob", text: "",
    timestamp: Date.now(), mediaType: "video_note", mediaPath,
    documentData: JSON.stringify({ trimStartMs: 20, durationMs: 1000, localUri: "bad" }) };
  assert.equal((await put("messages", "alice", data)).status, 200);
  const info = JSON.parse(docs[0][1].documentData);
  assert.equal(info.isRound, true);
  assert.equal(info.durationMs, 1000);
  assert.equal(info.trimStartMs, 20);
  assert.equal(info.localUri, undefined);
  assert.equal((await put("messages", "alice", { ...data, mediaType: "photo" })).status, 415);
});

test("story checks uploader, profile, audience and expiry and supports safe retries", async t => {
  const { send, put, docs } = await api(t);
  const [mediaUrl] = (await (await send("media", [movie])).json()).urls;
  const post = (changes = {}, uid = "alice") => put("stories", uid, { ...story, mediaUrl, ...changes });
  assert.equal((await post({ owner: "bob" })).status, 403);
  assert.equal((await post({ owner: "bob" }, "bob")).status, 403);
  assert.equal((await post({ ownerType: "channel" })).status, 403);
  assert.equal((await post({ audienceUserIds: [] })).status, 400);
  assert.equal((await post({ durationHours: 72 })).status, 400);
  assert.equal((await post({ oneView: true, showOnProfile: true })).status, 400);
  assert.equal((await post({ publisherId: "bob" })).status, 201);
  assert.equal((await post()).status, 200);
  assert.equal(docs.length, 1);
  assert.equal(docs[0][1].publisherId, "alice");
  assert.ok(Math.abs(docs[0][1].expiresAt - Date.now() - 86400000) < 5000);
  const [photo] = (await (await send("image", [png])).json()).urls;
  assert.equal((await post({ id: "second", mediaUrl: photo, mediaType: "photo" })).status, 201);
});

test("avatar video follows cover visibility and rejects another uploader", async t => {
  const { send, get } = await api(t, { rule: { open: false, allow: [], deny: [] } });
  const [video] = (await (await send("media", [movie])).json()).urls;
  const path = "avatars?video0=" + video.split("/").pop();
  assert.equal((await send(path, [jpg], "bob")).status, 403);
  const [cover] = (await (await send(path, [jpg])).json()).urls;
  const album = "albums/alice/avatars";
  assert.equal((await get(album, "bob")).status, 403);
  assert.equal((await (await get(album, "alice")).json()).videos[cover], video);
});

test("feed and pinned stories enforce audience before serializing links", async t => {
  const data = { ...story, expiresAt: { toMillis: () => Date.now() + 100000 }, showOnProfile: true };
  const { get } = await api(t, { rows: [data, { ...data, id: "other", audienceUserIds: ["carol"] }] });
  for (const endpoint of ["stories/feed", "stories/pinned?owner=alice&type=profile"]) {
    const result = (await (await get(endpoint, "bob")).json()).stories;
    assert.equal(result.length, 1);
    assert.equal(result[0].id, story.id);
    assert.equal(result[0].audienceUserIds, undefined);
    assert.deepEqual((await (await get(endpoint, "dan")).json()).stories, []);
  }
  assert.deepEqual((await (await get("stories/archive", "dan")).json()).stories, []);
  assert.equal((await (await get("stories/archive", "alice")).json()).stories.length, 2);
});
