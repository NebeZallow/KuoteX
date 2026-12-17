"use strict";

const { initializeApp } = require("firebase-admin/app");
const { getAuth } = require("firebase-admin/auth");
const { getFirestore } = require("firebase-admin/firestore");
const { getMessaging } = require("firebase-admin/messaging");
const { onRequest } = require("firebase-functions/v2/https");
const { onDocumentCreated } = require("firebase-functions/v2/firestore");
const { defineJsonSecret } = require("firebase-functions/params");
const { createPhoneHandler } = require("./phone-handler");
const { createMessagePushHandler } = require("./push");

const app = initializeApp();
const config = defineJsonSecret("KUOTEX_PHONE");
const vipConfig = defineJsonSecret("KUOTEX_VIP");
const database = "ai-studio-android-kuotexne-2602edcf-873f-4150-9c2a-8359a18eeca8";

exports.phoneChange = onRequest({
  region: "europe-west1",
  secrets: [config],
  maxInstances: 3,
  timeoutSeconds: 45,
  invoker: "public"
}, createPhoneHandler(getFirestore(app, database), getAuth(app), () => config.value()));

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
