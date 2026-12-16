"use strict";
const test = require("node:test");
const { randomUUID } = require("node:crypto");
const assert = require("node:assert/strict");
const { initializeApp, deleteApp } = require("firebase-admin/app");
const { getFirestore } = require("firebase-admin/firestore");
const { vipService, addMonths } = require("../vip");

test("Firestore grants concurrent deliveries once and serializes renewals", {
  skip: !/^127\.0\.0\.1:\d+$/.test(process.env.FIRESTORE_EMULATOR_HOST || ""),
  timeout: 90000
}, async t => {
  const app = initializeApp({ projectId: "demo-no-project" }, "vip-test");
  const db = getFirestore(app, "demo-vip-db");
  t.after(async () => { await db.terminate(); await deleteApp(app); });
  const uid = randomUUID();
  const ref = db.collection("users").doc(uid);
  await ref.create({ role: "user", vip_status: false, vip_expiration: 0, available_boost_votes: 0 });
  let now = Date.UTC(2027, 0, 15);
  const config = { kofi: { page: "kuotex", verificationToken: "test", currency: "USD", monthlyMinor: 250 } };
  const service = vipService(db, config, undefined, () => now);
  async function donation() {
    now += 10000;
    const order = await service.checkout(uid, { provider: "kofi", months: 1, key: randomUUID().replaceAll("-", "") });
    return { orderId: order.id, external: order.id, receipt: randomUUID(), amount: 250, currency: "USD" };
  }
  const a = await donation(), b = await donation();
  await Promise.all([a, b, a, b].map(p => service.settle("kofi", p)));
  const user = (await ref.get()).data();
  assert.equal(user.vip_status, true);
  assert.equal(user.role, "user");
  assert.equal(user.vip_expiration, addMonths(now, 2));
  assert.equal(user.available_boost_votes, 8);
  assert.equal((await service.status(uid, a.orderId)).status, "paid");
});
