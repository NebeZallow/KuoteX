"use strict";

const { installPhotos, bucketStore } = require("./photos");
const express = require("express");
const { cert, initializeApp } = require("firebase-admin/app");
const { getAuth } = require("firebase-admin/auth");
const { getFirestore } = require("firebase-admin/firestore");
const { createPhoneHandler } = require("./phone-handler");
const { handler: createVipHandler } = require("./vip");
const { createGeminiHandler } = require("./gemini");

function readObject(env, key) {
  if (!env[key]?.trim()) return null;
  let value;
  try { value = JSON.parse(env[key]); } catch { /* never print raw configuration */ }
  if (!value || typeof value !== "object" || Array.isArray(value)) throw new Error("Invalid " + key);
  return value;
}

function settings(env) {
  const port = Number(env.PORT ?? 8080);
  if (!Number.isInteger(port) || port < 1 || port > 65535) throw new Error("Invalid PORT");
  const database = env.FIRESTORE_DATABASE_ID?.trim();
  if (!database || database.includes("/")) throw new Error("Missing or invalid FIRESTORE_DATABASE_ID");
  const account = readObject(env, "FIREBASE_SERVICE_ACCOUNT_JSON");
  if (!account?.project_id || !account.client_email || !account.private_key) {
    throw new Error("Missing or incomplete FIREBASE_SERVICE_ACCOUNT_JSON");
  }
  const phone = readObject(env, "KUOTEX_PHONE");
  const vip = readObject(env, "KUOTEX_VIP");
  const key = env.GEMINI_API_KEY?.trim();
  const model = env.GEMINI_MODEL?.trim() || "gemini-2.5-flash";
  if (key && !/^gemini-[a-z0-9.-]{1,80}$/.test(model)) throw new Error("Invalid GEMINI_MODEL");
  const gemini = key ? { key, model } : null;
  if (!phone && !vip && !gemini) throw new Error("Configure KUOTEX_PHONE, KUOTEX_VIP or GEMINI_API_KEY");
  if (phone && (typeof phone.otpKey !== "string" || phone.otpKey.length < 32)) {
    throw new Error("Invalid KUOTEX_PHONE.otpKey");
  }
  return { port, database, account, phone, vip, gemini };
}

function createApp({ db, auth, phone, vip, gemini, photos, origin, bridgeReady = () => true }) {
  const app = express();
  app.disable("x-powered-by");
  app.use((req, res, next) => {
    res.set("Cache-Control", "no-store");
    next();
  });
  app.get("/healthz", (req, res) => bridgeReady()
    ? res.json({ ok: true }) : res.status(503).json({ ok: false }));
  installPhotos(app, { db, auth, store: photos, origin });
  const disabled = (req, res) => res.status(503).json({ error: "NOT_CONFIGURED" });
  const json = express.json({
    limit: 2048, inflate: false,
    verify(req, res, buffer) { req.rawBody = buffer; }
  });
  app.post("/phoneChange", json, phone ? createPhoneHandler(db, auth, () => phone) : disabled);
  app.post(["/ai/translate", "/ai/rewrite"], express.json({ limit: "128kb", inflate: false }),
    gemini ? createGeminiHandler(db, auth, gemini) : disabled);

  // Express strips /vip when mounting the router, as onRequest does in Firebase.
  const payments = express.Router();
  if (vip) {
    const pay = createVipHandler(db, auth, { value: () => vip });
    payments.post("/webhook/:provider", express.raw({
      type: () => true, limit: 511999, inflate: false
    }), (req, res) => {
      req.rawBody = req.body;
      return pay(req, res);
    });
    payments.post(["/checkout", "/status", "/stars/checkout", "/stars/status"], json, pay);
  }
  app.use("/vip", vip ? payments : disabled);
  app.use((req, res) => res.status(404).json({ error: "NOT_FOUND" }));
  app.use((error, req, res, next) => {
    if (res.headersSent) return next(error);
    const status = [400, 413, 415].includes(error.status) ? error.status : 503;
    res.status(status).json({ error: status === 503 ? "UNAVAILABLE" : "INVALID_REQUEST" });
  });
  return app;
}

function start(env) {
  const { port, database, account, phone, vip, gemini } = settings(env);
  const firebase = initializeApp({ credential: cert(account), projectId: account.project_id });
  const db = getFirestore(firebase, database);
  const stopStories = env.STORY_PUSH_ENABLED === "true"
    ? require("./story-push").watchStories(db, require("firebase-admin/messaging").getMessaging(firebase))
    : null;
  const config = readObject(env, "KUOTEX_PHOTOS");
  const photos = config ? bucketStore(config) : null;
  const origin = env.KUOTEX_PHOTO_ORIGIN || "https://" + env.RAILWAY_PUBLIC_DOMAIN;
  let bridge;
  const app = createApp({ db, auth: getAuth(firebase), phone, vip, gemini, photos, origin,
    bridgeReady: () => !bridge || bridge.ready });
  const server = app.listen(port, "0.0.0.0", () => console.log("KuoteX API listening on port", port));
  if (env.KUOTEX_MTP_BRIDGE === "1") bridge = require("./mtproto-bridge").attachBridge(server);
  server.requestTimeout = 540000;
  server.headersTimeout = 15000;
  const stop = () => {
    bridge?.stop();
    stopStories?.();
    server.close(() => process.exit(0));
    setTimeout(() => process.exit(1), 30000).unref();
  };
  process.once("SIGTERM", stop);
  process.once("SIGINT", stop);
}

if (require.main === module) {
  try { start(process.env); }
  catch (error) {
    const safe = /^(Invalid |Missing |Configure )/.test(error.message);
    console.error(safe ? error.message : "Unable to initialize Firebase Admin");
    process.exitCode = 1;
  }
}

module.exports = { createApp, settings };
