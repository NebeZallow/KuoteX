"use strict";

const test = require("node:test");
const assert = require("node:assert/strict");
const { randomUUID } = require("node:crypto");
const { initializeApp, deleteApp } = require("firebase-admin/app");
const { getFirestore } = require("firebase-admin/firestore");
const { vipService, handler } = require("../vip");
const { quote, createInvoice, starPrice, validStars } = require("../vip-providers");
const table = require("../catalog/stars.json");

const config = {
  crypto: { token: "test", test: true },
  yookassa: { shopId: "test", secret: "test", returnUrl: "https://example.org" },
  stripe: { secret: "test", webhookSecret: "test", returnUrl: "https://example.org", currency: "USD" },
  kofi: { verificationToken: "test", page: "test", currency: "USD", monthlyMinor: 250 }
};
const key = () => randomUUID().replaceAll("-", "");
const params = () => ({ stars: 500, key: key(), provider: "kofi" });
const invoice = (order, receipt = key()) => ({
  orderId: order.id, receipt, external: order.external, amount: order.amount, currency: order.currency
});

test("Stars prices are in minor units, monotone and bounded even for a custom amount", () => {
  assert.deepEqual(quote("crypto", config, undefined, 100), { amount: 18199, currency: "RUB" });
  assert.equal(quote("stripe", config, undefined, 500).amount, 849);
  assert.equal(quote("yookassa", config, undefined, 500).amount, 84900);
  assert.equal(quote("kofi", config, undefined, 500).amount, 849);
  assert.equal(quote("kofi", config, 1).amount, 250);
  assert.equal(starPrice(101, "RUB"), 18365);
  assert.throws(() => starPrice(100, "EUR"));
  assert.equal(starPrice(222, "EUR", 185), 411);
  for (const n of [-1, 0, 1, 49, 10001, 500.5, "500", null, Infinity, NaN, {}, true]) {
    assert.equal(validStars(n), false);
    assert.throws(() => starPrice(n, "RUB"));
  }
  for (const currency of ["RUB", "USD"]) {
    for (const row of table) assert.equal(starPrice(row.stars, currency), row[currency]);
    for (let n = 51; n <= 10000; n++) assert.ok(starPrice(n, currency) >= starPrice(n - 1, currency));
  }
});

test("Stars provider invoice describes the selected amount and shares the VIP webhook format", async () => {
  for (const [provider, settings] of Object.entries(config)) {
    const order = { id: key(), provider, product: "stars", stars: 500, ...quote(provider, config, undefined, 500) };
    const created = await createInvoice(order, settings, async (_url, headers, body) => {
      if (provider === "stripe") {
        assert.match(body.get("line_items[0][price_data][product_data][name]"), /Звёзды × 500/);
        assert.equal(body.get("line_items[0][price_data][unit_amount]"), "849");
        assert.equal(body.get("client_reference_id"), order.id);
        return { id: "s1", url: "https://example.org" };
      }
      assert.equal(body.description, "KuoteX · Звёзды × 500");
      if (provider === "crypto") {
        assert.equal(body.payload, order.id);
        assert.equal(body.amount, "849.00");
        return { ok: true, result: { invoice_id: 23, bot_invoice_url: "https://t.me/test" } };
      }
      assert.equal(body.amount.value, "849.00");
      assert.equal(body.metadata.order, order.id);
      return { id: "y1", confirmation: { confirmation_url: "https://example.org" } };
    });
    if (provider === "kofi") assert.equal(created.url, "https://ko-fi.com/test?amount=8.49");
    assert.ok(created.external);
  }
});

const emulator = { skip: !/^127\.0\.0\.1:\d+$/.test(process.env.FIRESTORE_EMULATOR_HOST || ""), timeout: 90000 };
async function setup(t) {
  const app = initializeApp({ projectId: "demo-no-project" }, key());
  const db = getFirestore(app, "demo-stars-db");
  t.after(async () => { await db.terminate(); await deleteApp(app); });
  const uid = key(), target = key();
  const doc = id => db.collection("users").doc(id);
  const initial = { balance: 53, vip_status: true, vip_expiration: 0, role: "user", available_boost_votes: 6 };
  await Promise.all([doc(uid).create(initial), doc(target).create(initial)]);
  let now = Date.now();
  const service = vipService(db, config, undefined, () => now);
  return { uid, target, db, doc, initial, service, tick: () => { now += 10000; } };
}

test("Authenticated Stars HTTP flow rejects mixed products, binds the payer and handles repeated webhooks", emulator, async t => {
  const { db, doc, uid, target, initial } = await setup(t);
  const serve = handler(db, { verifyIdToken: async token => ({ uid: token, firebase: { sign_in_provider: "password" } }) },
    { value: () => config });
  const post = async (path, body, who = uid, rawBody = Buffer.from(JSON.stringify(body))) => {
    const res = { code: 200, set() {}, status(code) { this.code = code; return this; }, json(value) { return { code: this.code, ...value }; } };
    return serve({ path, method: "POST", is: () => true, body, rawBody, get: () => "Bearer " + who }, res);
  };
  const path = "/stars/checkout", p = { ...params(), uid: target, amount: 1, currency: "RUB" };
  assert.equal((await post("/checkout", p)).code, 400);
  assert.equal((await post(path, { ...p, months: 1 })).code, 400);
  assert.equal((await post(path, { ...p, stars: "500" })).code, 400);
  assert.equal((await post(path, { ...p, recipient: "unknown" })).code, 409);
  const order = await post(path, p);
  assert.equal(order.code, 200);
  assert.equal(order.amount, 849);
  assert.equal(order.currency, "USD");
  assert.equal(order.giftTo, null);
  assert.equal(order.status, "pending");
  assert.equal((await post(path, p)).id, order.id);
  assert.equal((await post(path, { ...p, stars: 200 })).error, "REQUEST_CONFLICT");
  assert.equal((await post("/status", { id: order.id })).code, 404);
  assert.equal((await post("/stars/status", { id: order.id }, target)).code, 404);
  assert.equal((await doc(uid).get()).get("balance"), 53);
  const pending = doc(uid).collection("starInvoices").doc(order.id);
  assert.equal((await pending.get()).get("stars"), 500);
  const event = { type: "Donation", is_subscription_payment: false, verification_token: "test",
    message: "KX-" + order.id, amount: "8.49", currency: "USD", kofi_transaction_id: key() };
  const hook = data => post("/webhook/kofi", {}, uid, Buffer.from(new URLSearchParams({ data: JSON.stringify(data) }).toString()));
  assert.equal((await hook({ ...event, amount: "8.48" })).code, 409);
  assert.equal((await hook({ ...event, currency: "EUR" })).code, 409);
  assert.equal((await hook({ ...event, verification_token: "wrong" })).code, 401);
  assert.equal((await doc(uid).get()).get("balance"), 53);
  const results = await Promise.all([hook(event), hook(event), hook(event)]);
  assert.ok(results.every(x => x.ok));
  assert.equal((await hook({ ...event, kofi_transaction_id: key() })).code, 409);
  const user = (await doc(uid).get()).data();
  assert.deepEqual(user, { ...initial, balance: 553, updated_at: user.updated_at });
  assert.equal((await doc(target).get()).get("balance"), 53);
  assert.equal((await pending.get()).exists, false);
  assert.equal((await post("/stars/status", { id: order.id })).status, "paid");
  const history = await db.collection("ledger_transactions").where("to_user_id", "==", uid).get();
  assert.equal(history.size, 1);
  assert.equal(history.docs[0].get("amount"), 500);
  assert.equal(history.docs[0].get("metadata.paid_minor"), 849);
});

test("Gift receipts and concurrent purchases never increase the payer's balance or duplicate a credit", emulator, async t => {
  const { uid, target, doc, service, tick, db } = await setup(t);
  const gift = async stars => service.checkout(uid, { ...params(), recipient: target, stars }, "stars");
  const first = await gift(123);
  tick();
  const next = await gift(10000);
  const a = invoice(first), b = invoice(next);
  await assert.rejects(service.settle("crypto", a));
  await assert.rejects(service.settle("kofi", { ...a, external: next.id }));
  await service.settle("kofi", a);
  await assert.rejects(service.settle("kofi", { ...b, receipt: a.receipt }));
  await Promise.all([b, a, b].map(p => service.settle("kofi", p)));
  assert.equal((await doc(uid).get()).get("balance"), 53);
  assert.equal((await doc(target).get()).get("balance"), 10176);
  const row = await db.collection("ledger_transactions").doc("stars_" + next.id).get();
  assert.deepEqual(row.get("metadata"), { gift: true, order_id: next.id });
  assert.equal(row.get("from_user_id"), uid);
  assert.equal(row.get("to_user_id"), target);
  await assert.rejects(service.status(target, next.id, "stars"));
  await doc(target).update({ balance: 99999999 });
  tick();
  await assert.rejects(gift(50), /RECIPIENT_UNAVAILABLE/);
  await doc(uid).update({ balance: 99999999 });
  await assert.rejects(service.checkout(uid, params(), "stars"), /BALANCE_LIMIT/);
});

test("Crypto Pay reconciliation after a missed callback credits once and preserves the VIP account", emulator, async t => {
  const { db, uid, doc } = await setup(t);
  let current, paid = false;
  const service = vipService(db, config, async (url, _headers, body) => {
    if (url.endsWith("createInvoice")) {
      current = body;
      return { ok: true, result: { invoice_id: 12, bot_invoice_url: "https://t.me/test" } };
    }
    assert.equal(body.invoice_ids, "12");
    return { ok: true, result: { items: [{ ...current, invoice_id: 12, status: paid ? "paid" : "active" }] } };
  });
  const order = await service.checkout(uid, { ...params(), provider: "crypto", stars: 101 }, "stars");
  assert.equal((await service.status(uid, order.id, "stars")).status, "pending");
  paid = true;
  await Promise.all([service.status(uid, order.id, "stars"), service.settle("crypto", invoice(order, "12"))]);
  assert.equal((await doc(uid).get()).get("balance"), 154);
  assert.equal((await doc(uid).get()).get("vip_expiration"), 0);
});

test("Unconfigured providers, lost requests and provider failures never reserve a balance", emulator, async t => {
  const { db, uid, doc, initial } = await setup(t);
  let now = Date.now();
  const body = { ...params(), stars: 50, provider: "stripe" };
  const failed = vipService(db, config, async () => { throw new Error("provider unreachable"); }, () => now);
  await assert.rejects(failed.checkout(uid, { ...body, provider: "unknown" }, "stars"), /NOT_CONFIGURED/);
  await assert.rejects(failed.checkout(uid, body, "stars"), /provider unreachable/);
  assert.deepEqual((await doc(uid).get()).data(), initial);
  assert.equal((await doc(uid).collection("starInvoices").get()).size, 0);
  const service = vipService(db, config, async () => ({ id: key(), url: "https://checkout.stripe.com/test" }), () => now);
  await assert.rejects(service.checkout(uid, body, "stars"), /RATE_LIMITED/);
  now += 5000;
  const pending = await service.checkout(uid, body, "stars");
  assert.equal(pending.status, "pending");
  assert.equal((await service.checkout(uid, body, "stars")).id, pending.id);
  now += 3600001;
  await assert.rejects(service.checkout(uid, body, "stars"), /EXPIRED/);
  // A delayed provider callback still credits a real payment made before expiry.
  await service.settle("stripe", invoice(pending));
  assert.equal((await doc(uid).get()).get("balance"), initial.balance + body.stars);
  assert.equal((await doc(uid).collection("starInvoices").get()).size, 0);
});

for (const provider of ["stripe", "yookassa"]) {
  test("Resuming a custom Stars purchase with " + provider + " uses the stored invoice and credits once", emulator, async t => {
    const { db, doc, uid, initial } = await setup(t);
    const external = key();
    let paid = false, creates = 0, orderId;
    const buy = { ...params(), provider, stars: 375 };
    const price = starPrice(buy.stars, provider === "stripe" ? "USD" : "RUB");
    const service = vipService(db, config, async (url, _headers, body) => {
      if (body) {
        creates++;
        if (provider === "stripe") {
          orderId = body.get("client_reference_id");
          assert.equal(body.get("line_items[0][price_data][unit_amount]"), String(price));
          return { id: external, url: "https://checkout.stripe.com/test" };
        }
        orderId = body.metadata.order;
        assert.equal(body.amount.value, (price / 100).toFixed(2));
        return { id: external, confirmation: { confirmation_url: "https://example.org/checkout" } };
      }
      assert.ok(url.endsWith("/" + external));
      if (provider === "stripe") {
        return { id: external, client_reference_id: orderId, mode: "payment", payment_intent: "pi_" + external,
          payment_status: paid ? "paid" : "unpaid", amount_total: price, currency: "usd" };
      }
      return { id: external, metadata: { order: orderId }, status: paid ? "succeeded" : "pending",
        paid, amount: { value: (price / 100).toFixed(2), currency: "RUB" } };
    });
    const original = await service.checkout(uid, buy, "stars");
    assert.equal(original.id, orderId);
    assert.equal((await service.checkout(uid, buy, "stars")).id, orderId);
    const open = doc(uid).collection("starInvoices").doc(orderId);
    assert.equal((await open.get()).get("stars"), 375);
    const refresh = () => service.status(uid, orderId, "stars");
    assert.equal((await refresh()).status, "pending");
    assert.deepEqual((await doc(uid).get()).data(), initial);
    paid = true;
    assert.equal((await refresh()).status, "paid");
    assert.equal((await refresh()).status, "paid");
    assert.equal((await service.checkout(uid, buy, "stars")).status, "paid");
    assert.equal(creates, 1);
    assert.equal((await open.get()).exists, false);
    const user = (await doc(uid).get()).data();
    assert.equal(user.balance, initial.balance + 375);
    assert.equal(user.available_boost_votes, initial.available_boost_votes);
    const entry = await db.doc("ledger_transactions/stars_" + orderId).get();
    assert.equal(entry.get("amount"), 375);
    assert.equal(entry.get("metadata.paid_minor"), price);
    assert.equal(entry.get("metadata.provider"), provider);
  });
}
