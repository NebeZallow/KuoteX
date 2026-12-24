"use strict";

const { randomBytes, randomUUID } = require("node:crypto");
const { pipeline } = require("node:stream/promises");
const { FieldValue } = require("firebase-admin/firestore");
const { imageSize } = require("image-size");
const multer = require("multer");
const { S3Client, HeadObjectCommand, GetObjectCommand, PutObjectCommand, DeleteObjectCommand } = require("@aws-sdk/client-s3");

const fs = require("node:fs");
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
    put: (id, bytes, type, uid, length) => client.send(new PutObjectCommand({
      ...key(id), Body: bytes, ContentType: type, ContentLength: length, Metadata: uid ? { uploader: uid } : undefined
    })),
    stat: id => client.send(new HeadObjectCommand(key(id))),
    get: (id, Range) => client.send(new GetObjectCommand({ ...key(id), Range })),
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
      const range = req.get("range");
      if (range && !/^bytes=(?:[0-9]+-[0-9]*|-[0-9]+)$/.test(range)) return res.sendStatus(416);
      const object = await store.get(id, range);
      res.set("Accept-Ranges", "bytes");
      if (object.ContentRange) res.status(206).set("Content-Range", object.ContentRange);
      if (!/^(image|video|audio)\//.test(object.ContentType)) res.attachment();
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
      if (error.$metadata?.httpStatusCode === 416) return res.sendStatus(416);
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
    if (Number(req.get("content-length")) > (req.path === route + "/media" ? 201 : 31) * MB) return res.sendStatus(413);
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
    const videos = Object.fromEntries(docs.docs.filter(d => d.get("videoUrl") && d.get("url"))
      .map(d => [d.get("url"), d.get("videoUrl")]));
    res.json({ urls: docs.docs.map(d => d.get("url")).filter(Boolean),
      ...(Object.keys(videos).length ? { videos } : {}) });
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
      timestamp, expiresAt, replyToMessageId, replyToMessageText,
      isForwarded, forwardOriginalSenderId, forwardOriginalSenderName, senderAvatarUrl } = req.body || {};
    const direct = validId(receiverId) && receiverId !== uid &&
      chatId === "direct_" + [uid, receiverId].sort().join("_");
    const group = validId(chatId) && chatId.startsWith("group_") && receiverId === "";
    const bounded = (s, max) => typeof s === "string" && s.length <= max;
    const prefix = origin + route + "/";
    if (!validId(chatId) || !(direct || group) || !validId(id) ||
        !bounded(text, 16000) || !["photo", "image", "gif", "file", "video", "video_note", "audio", "voice", "voice_note"].includes(mediaType) ||
        !bounded(mediaPath, 500) || !mediaPath.startsWith(prefix) ||
        !/^[0-9a-f]{64}$/.test(mediaPath.slice(prefix.length)) ||
        !Number.isSafeInteger(timestamp) || timestamp <= 0 || timestamp > Date.now() + 600000 ||
        (expiresAt != null && (!Number.isSafeInteger(expiresAt) || expiresAt <= timestamp)) ||
        (replyToMessageId != null && !validId(replyToMessageId)) ||
        (replyToMessageText != null && !bounded(replyToMessageText, 500)) ||
        (isForwarded != null && typeof isForwarded !== "boolean") ||
        (forwardOriginalSenderId != null && !bounded(forwardOriginalSenderId, 128)) ||
        (forwardOriginalSenderName != null && !bounded(forwardOriginalSenderName, 100)) ||
        (senderAvatarUrl != null && !bounded(senderAvatarUrl, 500)) ||
        (documentData != null && !bounded(documentData, 6000))) return res.sendStatus(400);

    const ref = db.collection("chats").doc(chatId);
    const message = ref.collection("messages").doc(id);
    const payload = { id, chatId, senderId: uid, receiverId, text, mediaPath, mediaType,
      timestamp, isDelivered: true, isRead: false, createdAt: FieldValue.serverTimestamp() };
    if (expiresAt != null) payload.expiresAt = expiresAt;
    if (replyToMessageId != null) payload.replyToMessageId = replyToMessageId;
    if (replyToMessageText != null) payload.replyToMessageText = replyToMessageText;
    if (isForwarded === true) payload.isForwarded = true;
    if (forwardOriginalSenderId != null) payload.forwardOriginalSenderId = forwardOriginalSenderId;
    if (forwardOriginalSenderName != null) payload.forwardOriginalSenderName = forwardOriginalSenderName;
    if (senderAvatarUrl != null) payload.senderAvatarUrl = senderAvatarUrl;
    let meta;
    try { meta = JSON.parse(documentData || "{}"); } catch { return res.sendStatus(400); }
    if (!meta || typeof meta !== "object" || Array.isArray(meta)) return res.sendStatus(400);
    const info = { uri: mediaPath };
    for (const key of ["name", "groupId", "thumbBase64", "duration", "title", "artist", "fileName", "forwardSenderAvatarUrl"]) {
      if (bounded(meta[key], key === "thumbBase64" ? 5000 : key === "forwardSenderAvatarUrl" ? 500 : 256)) info[key] = meta[key];
    }
    for (const key of ["width", "height", "originalSize", "savedBytes", "compressionRatio", "durationMs", "durationSeconds", "durationSec", "trimStartMs", "trimEndMs", "videoQualityLevel"]) {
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
    const kind = { video: "video", video_note: "video", audio: "audio", voice: "audio", voice_note: "audio" }[mediaType];
    if (mediaType !== "file" && !file.ContentType.startsWith((kind || "image") + "/")) return res.sendStatus(415);
    if (kind === "audio") payload.audioPath = mediaPath;
    if (mediaType === "video_note") Object.assign(info, { type: mediaType, isRound: true });
    if (kind === "video") Object.assign(info, { videoMuted: meta.videoMuted === true, isHd: meta.isHd === true });
    if (kind === "audio") info.type = mediaType;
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
        Object.assign(preview, { lastMessage: text.trim().slice(0, 200) || (mediaType === "video_note" ? "📹 Видеосообщение" : (mediaType === "voice" || mediaType === "voice_note") ? "🎤 Голосовое сообщение" : kind === "video" ? "Видео" : kind === "audio" ? "🎵 Аудио" : mediaType === "file" ? "Файл" : "Фото"),
          lastMessageTimestamp: timestamp, lastSenderId: uid });
      }
      if (direct) preview.unreadCounts = { [receiverId]: FieldValue.increment(1) };
      if (Object.keys(preview).length) tx.set(ref, preview, { merge: true });
      return 200;
    });
    if (status !== 200) return res.sendStatus(status);
    res.json({ ok: true });
  });

  // Spool bounded uploads to a random temporary file instead of buffering videos in RAM.
  const receive = multer({ dest: require("node:os").tmpdir(), limits: {
    fileSize: 200 * MB + 1, files: 1, fields: 0, parts: 2
  } }).single("photo");
  app.post(route + "/media", authorize, (req, res, next) => receive(req, res, err => {
    if (err) return res.sendStatus(err.code === "LIMIT_FILE_SIZE" ? 413 : 400);
    next();
  }), async (req, res) => {
    const file = req.file;
    if (!file) return res.sendStatus(400);
    try {
      if (!file.size) return res.sendStatus(400);
      const { fileTypeFromFile } = await import("file-type");
      const detected = await fileTypeFromFile(file.path).catch(() => null);
      let mime = detected?.mime || "application/octet-stream";
      if (mime === "application/ogg") mime = "audio/ogg";
      if (mime === "audio/x-m4a") mime = "audio/mp4";
      if (mime === "video/mp4" && file.mimetype === "audio/mp4") mime = "audio/mp4";
      if (mime === "video/webm" && file.mimetype === "audio/webm") mime = "audio/webm";
      if (!/^(video|audio)\//.test(mime)) {
        if (/^(video|audio)\//.test(file.mimetype)) return res.sendStatus(415);
        mime = "application/octet-stream";
      }
      const id = randomBytes(32).toString("hex");
      const input = fs.createReadStream(file.path);
      try { await store.put(id, input, mime, req.uid, file.size); }
      finally { input.destroy(); }
      res.status(201).json({ urls: [origin + route + "/" + id] });
    } finally { await fs.promises.unlink(file.path).catch(() => {}); }
  });

  async function owns(url, uid, kind) {
    const prefix = origin + route + "/";
    if (typeof url !== "string" || !url.startsWith(prefix) ||
        !/^[0-9a-f]{64}$/.test(url.slice(prefix.length))) return false;
    try {
      const object = await store.stat(url.slice(prefix.length));
      return object.Metadata?.uploader === uid && object.ContentType.startsWith(kind + "/");
    } catch (e) {
      if (e.$metadata?.httpStatusCode === 404) return false;
      throw e;
    }
  }

  // A single-field query avoids depending on client-side composite indexes.
  // Always apply audience rules before returning any data, including media links.
  app.get(route + "/stories/:scope", authorize, async (req, res) => {
    const { scope } = req.params;
    const { owner, type } = req.query;
    const { uid } = req;
    if (!["feed", "archive", "pinned"].includes(scope) ||
        (scope === "pinned" && (!validId(owner) || !["profile", "channel"].includes(type)))) {
      return res.sendStatus(400);
    }
    const stories = db.collection("stories");
    const now = Date.now();
    const query = scope === "feed"
      ? stories.where("expiresAt", ">", new Date(now)).orderBy("expiresAt", "desc").limit(300)
      : stories.where("owner", "==", scope === "archive" ? uid : owner).limit(500);
    const rows = (await query.get()).docs.map(d => d.data());
    const results = [];
    for (const row of rows) {
      const mine = row.ownerType === "profile" && row.owner === uid;
      if (scope === "archive" && !mine) continue;
      if (scope === "pinned" && (row.ownerType !== type || row.owner !== owner || row.showOnProfile !== true)) continue;
      if (scope === "feed" && !(row.expiresAt?.toMillis?.() > now)) continue;
      if (!mine && row.privacy !== "everyone" && !(
        ["contacts", "selected", "close_friends"].includes(row.privacy) &&
        Array.isArray(row.audienceUserIds) && row.audienceUserIds.includes(uid))) continue;
      const data = {};
      for (const k of ["id", "owner", "ownerType", "publisherId", "ownerName", "ownerAvatar", "mediaType",
        "mediaUrl", "musicUrl", "privacy", "caption", "durationHours", "stickers", "oneView", "showOnProfile",
        "album", "allowScreenshots", "viewersCount", "reactionsCount", "reactionEmoji"]) data[k] = row[k];
      if (mine) data.audienceUserIds = row.audienceUserIds;
      for (const k of ["expiresAt", "archiveAt", "createdAt", "editedAt"]) data[k] = row[k]?.toMillis?.() || 0;
      results.push(data);
    }
    res.set("Cache-Control", "private, no-store").json({
      stories: results.sort((a, b) => b.createdAt - a.createdAt).slice(0, scope === "archive" ? 200 : 100)
    });
  });

  app.put(route + "/stories", authorize, json, async (req, res) => {
    const { uid } = req;
    const { id, owner, ownerType, ownerName, ownerAvatar, mediaType, mediaUrl, caption, durationHours,
      privacy, audienceUserIds, stickers, musicUrl, oneView, allowScreenshots,
      showOnProfile = false, album = "" } = req.body || {};
    const str = (value, n) => typeof value === "string" && value.length <= n;
    if (!validId(id) || !validId(owner) || !["profile", "channel"].includes(ownerType) ||
        !str(ownerName, 100) || !ownerName.trim() || !str(ownerAvatar, 2000) ||
        !str(caption, 2048) || !["text", "photo", "video"].includes(mediaType) ||
        ![6, 12, 24, 48].includes(durationHours) || !str(musicUrl, 2000) ||
        !["everyone", "contacts", "close_friends", "selected"].includes(privacy) ||
        !validList(audienceUserIds, 500) || (privacy !== "everyone" && !audienceUserIds.length) ||
        !Array.isArray(stickers) || stickers.length > 16 || !stickers.every(v => str(v, 4096)) ||
        ![oneView, allowScreenshots, showOnProfile].every(v => typeof v === "boolean") ||
        !str(album, 48) || (oneView && showOnProfile) ||
        (mediaType === "text" && (mediaUrl !== "" || !caption.trim()))) return res.sendStatus(400);
    if (ownerType === "profile" && owner !== uid) return res.sendStatus(403);
    if (mediaType !== "text" && !await owns(mediaUrl, uid, mediaType === "photo" ? "image" : "video"))
      return res.sendStatus(403);
    if (musicUrl && !await owns(musicUrl, uid, "audio")) return res.sendStatus(403);
    const ref = db.collection("stories").doc(id);
    const status = await db.runTransaction(async tx => {
      if (ownerType === "channel") {
        const user = await tx.get(db.collection("users").doc(uid));
        if (user.get("vip_status") !== true ||
            !(user.get("vip_expiration") === 0 || user.get("vip_expiration") > Date.now())) return 403;
        const records = await Promise.all(["channels", "chats", "chat_photos"].map(c =>
          tx.get(db.collection(c).doc(owner))));
        if (!records.some((d, i) => {
          const admins = d.get(i === 2 ? "editors" : "adminIds");
          return d.exists && (d.get("ownerId") === uid || (i !== 2 && d.get("creatorId") === uid) ||
            (Array.isArray(admins) && admins.includes(uid)));
        })) return 403;
      }
      const found = await tx.get(ref);
      if (found.exists) return found.get("publisherId") === uid && found.get("mediaUrl") === mediaUrl ? 200 : 409;
      const expiresAt = new Date(Date.now() + durationHours * 3600000);
      tx.create(ref, { id, owner, ownerType, ownerName, ownerAvatar, mediaType, mediaUrl, caption, durationHours,
        privacy, audienceUserIds: privacy === "everyone" ? [] : audienceUserIds, stickers, musicUrl, oneView,
        allowScreenshots: allowScreenshots && !oneView, ...(showOnProfile ? { showOnProfile, album } : {}),
        expiresAt, archiveAt: expiresAt, publisherId: uid, createdAt: FieldValue.serverTimestamp(),
        editedAt: FieldValue.serverTimestamp(), reactionsCount: 0, viewersCount: 0, reactionEmoji: "" });
      return 201;
    });
    if (status >= 400) return res.sendStatus(status);
    res.status(status).json({ id });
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

    const videos = new Map();
    if (folder === "avatars") {
      for (const [i] of files.entries()) {
        const key = req.query["video" + i];
        if (key === undefined) continue;
        if (typeof key !== "string" || !/^[0-9a-f]{64}$/.test(key)) return res.sendStatus(400);
        const url = origin + route + "/" + key;
        if (!await owns(url, uid, "video")) return res.sendStatus(403);
        videos.set(i, url);
      }
    }
    const ids = files.map(() => randomBytes(32).toString("hex"));
    const urls = ids.map(id => origin + route + "/" + id);
    let committing = false;
    try {
      for (const [i, file] of files.entries()) await store.put(ids[i], file.buffer, mime[i], uid);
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
          { url, ...(videos.has(index) ? { videoUrl: videos.get(index) } : {}), createdAt: FieldValue.serverTimestamp() }));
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
