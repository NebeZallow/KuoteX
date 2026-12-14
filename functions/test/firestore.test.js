"use strict";

const { test } = require("node:test");
const assert = require("node:assert/strict");
const { randomUUID } = require("node:crypto");
const { initializeApp, deleteApp } = require("firebase-admin/app");
const { getFirestore } = require("firebase-admin/firestore");
const { createPhoneChange } = require("../phone-change");

test("Firestore emulator commits verification attempts and handles concurrent confirmation", {
  skip: !/^127\.0\.0\.1:\d+$/.test(process.env.FIRESTORE_EMULATOR_HOST || ""),
  timeout: 30000
}, async t => {
  const app = initializeApp({ projectId: "demo-kuotex-phone" }, "phone-change-test");
  const db = getFirestore(app, "demo-phone-db");
  t.after(async () => { await db.terminate(); await deleteApp(app); });
  const user = { uid: randomUUID(), email: "test@example.com" };
  const number = "+14155550123";
  const deliveries = [];
  const writes = [];
  const change = createPhoneChange({
    db, key: randomUUID(),
    auth: {
      getUser: async () => user,
      updateUser: async (uid, fields) => writes.push([uid, fields])
    },
    deliver: async (method, destination, code) => {
      deliveries.push([method, destination, code]);
      return method === "call" ? "0021" : code;
    }
  });
  const first = await change(user.uid, { action: "send", number, method: "email" });
  const { proof } = await change(user.uid, {
    action: "confirm", number, challenge: first.challenge, code: deliveries[0][2]
  });
  const { challenge } = await change(user.uid, { action: "send", number, method: "call", proof });
  const confirm = code => change(user.uid, { action: "confirm", number, challenge, code });
  await assert.rejects(confirm("1234"), { code: "INVALID_CODE" });
  const pending = await db.collection("_phone_changes").where("challenge", "==", challenge).get();
  assert.equal(pending.docs[0].get("remaining"), 4);
  assert.equal(pending.docs[0].get("code"), undefined);
  assert.equal(writes.length, 0);
  const results = await Promise.allSettled([confirm("0021"), confirm("0021")]);
  assert.equal(results.filter(r => r.status === "fulfilled").length, 1);
  assert.deepEqual(writes, [[user.uid, { phoneNumber: number }]]);
  assert.equal(deliveries.length, 2);
});
