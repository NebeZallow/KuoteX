"use strict";

const { randomBytes, randomUUID } = require("node:crypto");
const { pipeline } = require("node:stream/promises");
const { FieldValue } = require("firebase-admin/firestore");
const { imageSize } = require("image-size");
const multer = require("multer");
const { S3Client, HeadObjectCommand, GetObjectCommand, PutObjectCommand, DeleteObjectCommand } = require("@aws-sdk/client-s3");

const MB = 1024 * 1024;
const types = new Map([["jpg", "image/jpeg"], ["png", "image/png"], ["webp", "image/webp"],
  ["gif", "image/gif"], ["bmp", "image/bmp"], ["heif", "image/heif"], ["heic", "image/heic"],
  ["avif", "image/avif"]]);

function bucketStore(config) {
  const { endpoint, region, bucketName, accessKeyId, secretAccessKey, urlStyle } = config;
  if (!endpoint?.startsWith("https://") || !region || !bucketName || !accessKeyId || !secretAccessKey) {
    throw new Error("Invalid KUOTEX_PHOTOS");
  }
  const client = new S3Client({
    endpoint, region, forcePathStyle: urlStyle === "path",
    credentials: { accessKeyId, secretAccessKey },
    requestChecksumCalculation: "WHEN_REQUIRED", responseChecksumValidation: "WHEN_REQUIRED",
    requestHandler: { connectionTimeout: 5000, requestTimeout: 45000 }
  });
  const key = id => ({ Bucket: bucketName, Key: "photos/" + id });
  return {
    put: (id, bytes, type) => client.send(new PutObjectCommand({
      ...key(id), Body: bytes, ContentType: type
    })),
    stat: id => client.send(new HeadObjectCommand(key(id))),
    get: id => client.send(new GetObjectCommand(key(id))),
    remove: id => client.send(new DeleteObjectCommand(key(id)))
  };
}

function imageType(file, album) {
  try {
    const { type, width, height } = imageSize(file.buffer);
    if (!(width > 0 && height > 0 && width * height <= 160000000)) return null;
    if (album && (type !== "jpg" || width > 1280 || height > 1280)) return null;
    return types.get(type);
  } catch { return null; }
}

function reader(files, fileSize) {
  const parse = multer({ storage: multer.memoryStorage(), limits: {
    files, fileSize, fields: 0, parts: files + 1, fieldNameSize: 32
  } }).array("photo", files);
  return (req, res, next) => parse(req, res, error => {
    if (!error) return next();
    res.status(error.code === "LIMIT_FILE_SIZE" ? 413 : 400).json({ error: "INVALID_UPLOAD" });
  });
}

function installPhotos(app, { auth, db, store, origin }) {
  const route = "/v1/photos";
  if (!store) {
    app.use(route, (req, res) => res.status(503).json({ error: "NOT_CONFIGURED" }));
    return;
  }
  if (!/^https:\/\/[a-z0-9.-]+$/i.test(origin)) throw new Error("Invalid photo origin");

  // Downloads use an unguessable bearer URL, like legacy Firebase download tokens.
  // Neither a user id nor a file name is sufficient to reconstruct a URL.
  app.get(route + "/:id", async (req, res) => {
    const id = req.params.id;
    if (!/^[a-f0-9]{64}$/.test(id)) return res.sendStatus(404);
    try {
      const object = await store.get(id);
      res.set({
        "Content-Type": object.ContentType,
        "Content-Length": String(object.ContentLength),
        "Cache-Control": "private, max-age=86400, immutable",
        "X-Content-Type-Options": "nosniff",
        "Content-Security-Policy": "default-src 'none'; sandbox",
        "Referrer-Policy": "no-referrer"
      });
      await pipeline(object.Body, res);
    } catch (error) {
      if (res.destroyed || res.headersSent) return;
      if (error.name === "NoSuchKey" || error.$metadata?.httpStatusCode === 404) return res.sendStatus(404);
      res.sendStatus(503);
    }
  });

  const rate = new Map();
  let active = 0;
  async function authorize(req, res, next) {
    const token = /^Bearer (\S+)$/i.exec(req.get("authorization") || "")?.[1];
    if (!token) return res.sendStatus(401);
    let user;
    try { user = await auth.verifyIdToken(token); }
    catch { return res.sendStatus(401); }
    if (!/^[a-zA-Z0-9_-]{1,128}$/.test(user.uid || "") ||
        user.firebase?.sign_in_provider === "anonymous") return res.sendStatus(401);
    if (req.method === "GET") { req.uid = user.uid; return next(); }
    if (req.method === "POST" && !req.is("multipart/form-data")) return res.sendStatus(415);
    if (Number(req.get("content-length")) > 31 * MB) return res.sendStatus(413);
    const now = Date.now();
    for (const [uid, entry] of rate) if (entry.until <= now) rate.delete(uid);
    const entry = rate.get(user.uid) || { count: 0, until: now + 60000 };
    if (++entry.count > 120 || active >= 4) return res.sendStatus(429);
    rate.set(user.uid, entry);
    active++;
    res.once("close", () => { active--; });
    req.uid = user.uid;
    next();
  }

  // Preserve the existing audience rules when a client cannot read the named
  // Firestore database directly. Never return the exception lists to visitors.
  const validId = value => typeof value === "string" && /^[a-zA-Z0-9_-]{1,128}$/.test(value);
  const validList = (list, limit) => Array.isArray(list) && list.length <= limit && list.every(validId);
  const audience = uid => db.collection("users").doc(uid).collection("audiences").doc("profile_photos");
  const json = require("express").json({ limit: "1400kb", inflate: false });
  app.put(route + "/privacy", authorize, json, async (req, res) => {
    const data = req.body;
    if (!data || !validList(data.allow, 5000) || !validList(data.deny, 5000) ||
        !["allowVip", "denyVip", "open", "hideRead"].every(k => typeof data[k] === "boolean")) {
      return res.sendStatus(400);
    }
    const { open, allow, deny, allowVip, denyVip, hideRead } = data;
    await audience(req.uid).set({ open, allow, deny, allowVip, denyVip, hideRead });
    res.json({ ok: true });
  });
  app.get(route + "/privacy/status", authorize, async (req, res) => {
    res.json({ synced: (await audience(req.uid).get()).exists });
  });

  app.get(route + "/albums/:owner/:folder", authorize, async (req, res) => {
    const { owner, folder } = req.params;
    if (!validId(owner) || !["avatars", "publications"].includes(folder)) return res.sendStatus(400);
    if (req.uid !== owner) {
      const rule = (await audience(owner).get()).data();
      if (rule) {
        if (!Array.isArray(rule.deny) || !Array.isArray(rule.allow) || rule.deny.includes(req.uid)) {
          return res.sendStatus(403);
        }
        let vip = false;
        if (rule.allowVip || rule.denyVip) {
          const visitor = (await db.collection("users").doc(req.uid).get()).data();
          vip = visitor?.vip_status === true &&
            (visitor.vip_expiration === 0 || visitor.vip_expiration > Date.now());
        }
        if ((vip && rule.denyVip) || !(rule.open === true || rule.allow.includes(req.uid) || (vip && rule.allowVip))) {
          return res.sendStatus(403);
        }
      }
    }
    const docs = await db.collection("users").doc(owner).collection(folder)
      .orderBy("createdAt", "desc").limit(req.query.limit === "1" ? 1 : 30).get();
    res.json({ urls: docs.docs.map(d => d.get("url")).filter(Boolean) });
  });

  app.get(route + "/chat/:chatId", authorize, async (req, res) => {
    const { chatId } = req.params;
    if (!validId(chatId)) return res.sendStatus(400);
    const chat = await db.collection("chats").doc(chatId).get();
    const participants = chat.get("participants");
    if (participants !== undefined && (!Array.isArray(participants) || !participants.includes(req.uid))) {
      return res.sendStatus(403);
    }
    const photo = await db.collection("chat_photos").doc(chatId).get();
    res.json({ urls: photo.get("url") ? [photo.get("url")] : [] });
  });

  app.put(route + "/chat/:chatId/editors", authorize, json, async (req, res) => {
    const { chatId } = req.params;
    const { ownerId, editors, register } = req.body || {};
    if (!validId(chatId) || !validId(ownerId) || !validList(editors, 100)) return res.sendStatus(400);
    const ref = db.collection("chat_photos").doc(chatId);
    const ok = await db.runTransaction(async tx => {
      const current = await tx.get(ref);
      if (current.exists) {
        if (current.get("ownerId") !== req.uid) return false;
        if (register) return true;
      } else {
        if (ownerId !== req.uid) return false;
        const chat = await tx.get(db.collection("chats").doc(chatId));
        const channel = await tx.get(db.collection("channels").doc(chatId));
        if ([chat, channel].some(d => d.exists && d.get("ownerId") !== req.uid)) return false;
        if (!chat.exists && !channel.exists &&
            !/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/.test(chatId)) return false;
      }
      tx.set(ref, { ownerId, editors }, { merge: true });
      return true;
    });
    if (!ok) return res.sendStatus(403);
    res.json({ ok: true });
  });

  // Only the normal photo transport is supported. Text-only messages, arbitrary
  // document payloads and secret chats cannot be submitted via this endpoint.
  app.put(route + "/messages", authorize, require("express").json({ limit: "96kb" }), async (req, res) => {
    const { uid } = req;
    const { id, chatId, receiverId, text, mediaPath, mediaType, documentData,
      timestamp, expiresAt, replyToMessageId, replyToMessageText } = req.body || {};
    const direct = validId(receiverId) && receiverId !== uid &&
      chatId === "direct_" + [uid, receiverId].sort().join("_");
    const group = validId(chatId) && chatId.startsWith("group_") && receiverId === "";
    const bounded = (s, max) => typeof s === "string" && s.length <= max;
    const prefix = origin + route + "/";
    if (!validId(chatId) || !(direct || group) || !validId(id) ||
        !bounded(text, 16000) || !["photo", "image", "gif", "file"].includes(mediaType) ||
        !bounded(mediaPath, 500) || !mediaPath.startsWith(prefix) ||
        !/^[0-9a-f]{64}$/.test(mediaPath.slice(prefix.length)) ||
        !Number.isSafeInteger(timestamp) || timestamp <= 0 || timestamp > Date.now() + 600000 ||
        (expiresAt != null && (!Number.isSafeInteger(expiresAt) || expiresAt <= timestamp)) ||
        (replyToMessageId != null && !validId(replyToMessageId)) ||
        (replyToMessageText != null && !bounded(replyToMessageText, 500)) ||
        (documentData != null && !bounded(documentData, 6000))) return res.sendStatus(400);

    const ref = db.collection("chats").doc(chatId);
    const message = ref.collection("messages").doc(id);
    const payload = { id, chatId, senderId: uid, receiverId, text, mediaPath, mediaType,
      timestamp, isDelivered: true, isRead: false, createdAt: FieldValue.serverTimestamp() };
    if (expiresAt != null) payload.expiresAt = expiresAt;
    if (replyToMessageId != null) payload.replyToMessageId = replyToMessageId;
    if (replyToMessageText != null) payload.replyToMessageText = replyToMessageText;
    let meta;
    try { meta = JSON.parse(documentData || "{}"); } catch { return res.sendStatus(400); }
    if (!meta || typeof meta !== "object" || Array.isArray(meta)) return res.sendStatus(400);
    const info = { uri: mediaPath };
    for (const key of ["name", "groupId", "thumbBase64"]) {
      if (bounded(meta[key], key === "thumbBase64" ? 5000 : 256)) info[key] = meta[key];
    }
    for (const key of ["width", "height", "originalSize", "savedBytes", "compressionRatio"]) {
      if (Number.isFinite(meta[key]) && meta[key] >= 0) info[key] = meta[key];
    }
    info.isCompressed = meta.isCompressed === true;
    info.isSpoiler = meta.isSpoiler === true;
    let file;
    try { file = await store.stat(mediaPath.slice(prefix.length)); }
    catch (e) {
      if (e.$metadata?.httpStatusCode === 404) return res.sendStatus(404);
      throw e;
    }
    info.mimeType = file.ContentType;
    info.size = file.ContentLength;
    payload.documentData = JSON.stringify(info);
    if (payload.documentData.length > 6000) return res.sendStatus(400);

    const status = await db.runTransaction(async tx => {
      const chat = await tx.get(ref);
      const members = chat.get("participants");
      if (!chat.exists || !Array.isArray(members) || !members.includes(uid) ||
          chat.get("isChannel") || chat.get("isSecret") ||
          (direct && (members.length !== 2 || !members.includes(receiverId))) ||
          (group && chat.get("isGroup") !== true) ||
          chat.get("blockedUsers")?.includes?.(uid) || chat.get("isBlocked") === true) return 403;
      const existing = await tx.get(message);
      if (existing.exists) {
        return existing.get("senderId") === uid && existing.get("mediaPath") === mediaPath ? 200 : 409;
      }
      tx.create(message, payload);
      const preview = {};
      if ((chat.get("lastMessageTimestamp") || 0) <= timestamp) {
        Object.assign(preview, { lastMessage: text.trim().slice(0, 200) || "Фото",
          lastMessageTimestamp: timestamp, lastSenderId: uid });
      }
      if (direct) preview.unreadCounts = { [receiverId]: FieldValue.increment(1) };
      if (Object.keys(preview).length) tx.set(ref, preview, { merge: true });
      return 200;
    });
    if (status !== 200) return res.sendStatus(status);
    res.json({ ok: true });
  });

  async function publish(req, res) {
    const { files, uid, params: { chatId } } = req;
    const folder = req.path.split("/")[3];
    if (!files?.length) return res.sendStatus(400);
    if (folder === "chat" && !/^[a-zA-Z0-9_-]{1,128}$/.test(chatId || "")) return res.sendStatus(400);
    const mime = files.map(file => imageType(file, folder !== "image"));
    if (mime.some(v => !v)) return res.sendStatus(415);
    const chat = chatId && db.collection("chat_photos").doc(chatId);
    const allowed = snap => snap.exists && (snap.get("ownerId") === uid ||
      (Array.isArray(snap.get("editors")) && snap.get("editors").includes(uid)));
    if (chat && !allowed(await chat.get())) return res.sendStatus(403);

    const ids = files.map(() => randomBytes(32).toString("hex"));
    const urls = ids.map(id => origin + route + "/" + id);
    let committing = false;
    try {
      for (const [i, file] of files.entries()) await store.put(ids[i], file.buffer, mime[i]);
      if (chat) {
        committing = true;
        await db.runTransaction(async tx => {
          if (!allowed(await tx.get(chat))) throw new Error("PHOTO_FORBIDDEN");
          tx.update(chat, { url: urls[0] });
        });
      } else if (folder === "avatars" || folder === "publications") {
        const batch = db.batch();
        const album = db.collection("users").doc(uid).collection(folder);
        urls.forEach((url, index) => batch.create(album.doc((9 - index) + "_" + randomUUID()),
          { url, createdAt: FieldValue.serverTimestamp() }));
        committing = true;
        await batch.commit();
      }
      res.status(201).json({ urls });
    } catch (error) {
      const forbidden = error.message === "PHOTO_FORBIDDEN";
      // An ambiguous commit timeout must not break an already published URL.
      if (!committing || forbidden || [3, 5, 6, 7, 9, 10, 16].includes(error.code)) {
        await Promise.allSettled(ids.map(id => store.remove(id)));
      }
      console.warn("Photo publish failed", committing ? "metadata" : "bucket", error.name);
      res.sendStatus(forbidden ? 403 : 503);
    }
  }
  app.post(route + "/image", authorize, reader(1, 20 * MB), publish);
  app.post(route + "/chat/:chatId", authorize, reader(1, 3 * MB), publish);
  app.post([route + "/avatars", route + "/publications"], authorize, reader(10, 3 * MB), publish);
}

module.exports = { bucketStore, installPhotos };
