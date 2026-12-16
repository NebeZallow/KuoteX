"use strict";

const { initializeApp } = require("firebase-admin/app");
const { getAuth } = require("firebase-admin/auth");
const { getFirestore } = require("firebase-admin/firestore");
const { getMessaging } = require("firebase-admin/messaging");
const { onRequest } = require("firebase-functions/v2/https");
const { onDocumentCreated } = require("firebase-functions/v2/firestore");
const { defineJsonSecret } = require("firebase-functions/params");
const { createPhoneChange, PhoneError } = require("./phone-change");
const { createDelivery } = require("./delivery");
const { createMessagePushHandler } = require("./push");

const app = initializeApp();
const config = defineJsonSecret("KUOTEX_PHONE");
const vipConfig = defineJsonSecret("KUOTEX_VIP");
const database = "ai-studio-android-kuotexne-2602edcf-873f-4150-9c2a-8359a18eeca8";

async function handle(req, res) {
  res.set("Cache-Control", "no-store");
  if (req.method !== "POST" || !req.is("application/json") || req.rawBody?.length > 2048) {
    return res.status(400).json({ error: "INVALID_REQUEST" });
  }
  const auth = getAuth(app);
  const token = req.get("authorization")?.match(/^Bearer ([^\s]+)$/i)?.[1];
  let identity;
  try {
    if (token) identity = await auth.verifyIdToken(token, true);
  } catch {
    // Avoid returning Firebase diagnostics or token contents.
  }
  if (!identity?.uid || identity.firebase?.sign_in_provider === "anonymous") {
    return res.status(401).json({ error: "AUTH_REQUIRED" });
  }
  try {
    const settings = config.value();
    const change = createPhoneChange({
      auth, db: getFirestore(app, database), key: settings.otpKey,
      deliver: createDelivery(settings)
    });
    return res.json(await change(identity.uid, req.body));
  } catch (error) {
    if (error instanceof PhoneError) {
      const status = { RATE_LIMITED: 429, DELIVERY_FAILED: 502, METHOD_UNAVAILABLE: 503, AUTH_REQUIRED: 401 };
      return res.status(status[error.code] || 400).json({ error: error.code, retrySeconds: error.retrySeconds });
    }
    return res.status(503).json({ error: "UNAVAILABLE" });
  }
}

exports.phoneChange = onRequest({
  region: "europe-west1",
  secrets: [config],
  maxInstances: 3,
  timeoutSeconds: 45,
  invoker: "public"
}, handle);

const pushHandler = createMessagePushHandler({
  db: getFirestore(app, database),
  messaging: getMessaging(app)
});

exports.sendMessagePush = onDocumentCreated({
  document: "chats/{chatId}/messages/{messageId}",
  database,
  region: "europe-west1",
  maxInstances: 10
}, pushHandler);

exports.vip = onRequest({
  region: "europe-west1", secrets: [vipConfig], maxInstances: 5,
  timeoutSeconds: 45, invoker: "public"
}, require("./vip").handler(getFirestore(app, database), getAuth(app), vipConfig));
