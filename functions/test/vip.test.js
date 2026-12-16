"use strict";
const test = require("node:test");
const assert = require("node:assert/strict");
const crypto = require("node:crypto");
const { vipService, addMonths, handler } = require("../vip");
const { createInvoice, quote, webhook, lookup } = require("../vip-providers");

const now = Date.UTC(2028, 0, 31, 15);
const id = "ab".repeat(16);
const config = {
  crypto: { token: "test-token", test: true },
  stripe: { secret: "sk_test", webhookSecret: "whsec_test", returnUrl: "https://example.org/" },
  yookassa: { shopId: "123", secret: "test", returnUrl: "https://example.org/" },
  kofi: { page: "creator", verificationToken: "private", currency: "USD", monthlyMinor: 250 }
};
const invoice = { invoice_id: 42, payload: id, status: "paid", currency_type: "fiat", amount: "200.00", fiat: "RUB" };
const hmac = (key, body) => crypto.createHmac("sha256", key).update(body).digest("hex");
const raw = object => Buffer.from(JSON.stringify(object));

function database() {
  const data = new Map([["users/alice", { vip_status: false, vip_expiration: 0, available_boost_votes: 0, role: "user" }]]);
  const collection = name => ({ doc(key) {
    const path = name + "/" + key;
    return {
      get: () => ({ exists: data.has(path), data: () => data.get(path) }),
      update: patch => data.set(path, { ...data.get(path), ...patch }),
      set: value => data.set(path, value), delete: () => data.delete(path)
    };
  } });
  const tx = {
    get: ref => ref.get(), update: (ref, obj) => ref.update(obj),
    create(ref, obj) { assert.equal(ref.get().exists, false); ref.set(obj); },
    set: (ref, obj) => ref.set(obj)
  };
  return { collection, data, runTransaction: fn => fn(tx) };
}

test("calendar dates and fixed prices including leap years", () => {
  assert.equal(addMonths(now, 1), Date.UTC(2028, 1, 29, 15));
  assert.equal(addMonths(addMonths(now, 1), 12), Date.UTC(2029, 1, 28, 15));
  assert.deepEqual(quote("crypto", config, 24), { currency: "RUB", amount: 480000 });
  assert.equal(quote("kofi", config, 12).amount, 3000);
  assert.throws(() => quote("stripe", {}, 1));
  assert.throws(() => quote("__proto__", config, 1));
});

test("Crypto Pay signs exact bytes, rejects tampering and unpaid invoices", async () => {
  const key = crypto.createHash("sha256").update(config.crypto.token).digest();
  const body = raw({ update_type: "invoice_paid", payload: invoice });
  const headers = { "crypto-pay-api-signature": hmac(key, body) };
  assert.equal((await webhook("crypto", config.crypto, body, headers)).amount, 20000);
  await assert.rejects(webhook("crypto", config.crypto, Buffer.concat([body, Buffer.from(" ")]), headers));
  const bad = raw({ update_type: "invoice_paid", payload: { ...invoice, status: "active" } });
  await assert.rejects(webhook("crypto", config.crypto, bad, { "crypto-pay-api-signature": hmac(key, bad) }));
});

test("Stripe Checkout signature, timestamp, mode, order and amount", async () => {
  const c = config.stripe;
  await createInvoice({ id, provider: "stripe", months: 1, currency: "RUB", amount: 20000 }, c,
    (url, headers, params) => {
      assert.equal(params.get("client_reference_id"), id);
      assert.equal(params.get("line_items[0][price_data][unit_amount]"), "20000");
      assert.equal(headers["Idempotency-Key"], id);
      return { id: "cs", url: "https://example.org" };
    });
  const body = raw({ type: "checkout.session.completed", data: { object: { id: "cs", mode: "payment",
    payment_status: "paid", payment_intent: "pi", client_reference_id: id, amount_total: 20000, currency: "rub" } } });
  const t = now / 1000;
  const headers = { "stripe-signature": "t=" + t + ",v1=" + hmac(c.webhookSecret, t + "." + body) };
  assert.deepEqual(await webhook("stripe", c, body, headers, null, now),
    { external: "cs", orderId: id, currency: "RUB", amount: 20000, receipt: "pi" });
  await assert.rejects(webhook("stripe", c, body, headers, null, now + 301000));
  await assert.rejects(webhook("stripe", c, body, { "stripe-signature": "t=" + t + ",v1=bad" }, null, now));
});

test("YooKassa ignores notification claims and queries authenticated payments endpoint", async () => {
  const event = raw({ event: "payment.succeeded", object: { id: "1234-5678", paid: true } });
  await assert.rejects(webhook("yookassa", config.yookassa, event, {}, () => ({ status: "pending" })));
  const payment = await webhook("yookassa", config.yookassa, event, {}, (url, headers) => {
    assert.equal(url, "https://api.yookassa.ru/v3/payments/1234-5678");
    assert.match(headers.Authorization, /^Basic /);
    return { id: "1234-5678", status: "succeeded", paid: true, metadata: { order: id },
      amount: { value: "200.00", currency: "RUB" } };
  });
  assert.equal(payment.amount, 20000);
  const order = { provider: "yookassa", id, amount: 20000, currency: "RUB", months: 1 };
  await createInvoice(order, config.yookassa, (url, headers, data) => {
    assert.equal(data.metadata.order, id);
    assert.equal(data.amount.value, "200.00");
    assert.equal(headers["Idempotence-Key"], id);
    return { id: "1234-5678" };
  });
  assert.equal(await lookup({ ...order, external: "abc" }, config.yookassa, () => ({ status: "pending" })), null);
});

test("Ko-fi form uses exact donation code, token and transaction ID", async () => {
  const send = patch => webhook("kofi", config.kofi, Buffer.from(new URLSearchParams({ data: JSON.stringify({
    verification_token: "private", message: "KX-" + id, amount: "2.50", currency: "USD", type: "Donation",
    is_subscription_payment: false, kofi_transaction_id: "tx", ...patch
  }) }).toString()), {});
  assert.equal((await send({})).amount, 250);
  assert.equal(await send({ message: "unrelated" }), null);
  await assert.rejects(send({ verification_token: "bad" }));
  await assert.rejects(send({ amount: "2.501" }));
  await assert.rejects(send({ kofi_transaction_id: "" }));
});

test("order ownership, idempotency, payment binding, reconciliation and renewal", async () => {
  const db = database();
  let time = now, calls = 0, order;
  const service = vipService(db, config, (url, headers, data) => {
    assert.equal(headers["Crypto-Pay-API-Token"], config.crypto.token);
    if (url.endsWith("/createInvoice")) {
      calls++;
      assert.equal(data.amount, "200.00");
      return { ok: true, result: { invoice_id: 42, bot_invoice_url: "https://t.me/test" } };
    }
    assert.ok(url.endsWith("/getInvoices"));
    assert.equal(data.invoice_ids, "42");
    return { ok: true, result: { items: [{ ...invoice, payload: order.id }] } };
  }, () => time);
  const params = { key: id, provider: "crypto", months: 1, amount: 1, uid: "bob" };
  await assert.rejects(service.checkout("alice", { ...params, months: 2 }));
  order = await service.checkout("alice", params);
  assert.equal(order.uid, "alice");
  assert.equal(order.amount, 20000);
  assert.deepEqual(await service.checkout("alice", params), order);
  assert.equal(calls, 1);
  await assert.rejects(service.status("bob", order.id));
  const paid = { orderId: order.id, external: "42", amount: 20000, currency: "RUB", receipt: "42" };
  for (const patch of [{ amount: 1 }, { external: "43" }, { currency: "USD" }]) {
    await assert.rejects(service.settle("crypto", { ...paid, ...patch }));
  }
  await assert.rejects(service.settle("stripe", paid));
  assert.equal(db.data.get("users/alice").vip_status, false);
  assert.equal((await service.status("alice", order.id)).status, "paid");
  await service.settle("crypto", paid);
  const user = () => db.data.get("users/alice");
  assert.equal(user().available_boost_votes, 4);
  assert.equal(user().vip_expiration, addMonths(now, 1));
  assert.equal(user().role, "user");
  time += 5000;
  const next = await service.checkout("alice", { ...params, provider: "kofi", months: 12 });
  const donation = { orderId: next.id, external: next.id, amount: 3000, currency: "USD", receipt: "tx" };
  await service.settle("kofi", donation);
  assert.equal(user().vip_expiration, addMonths(addMonths(now, 1), 12));
  assert.equal(user().available_boost_votes, 52);
  time += 5000;
  const other = await service.checkout("alice", { ...params, provider: "kofi", months: 12, key: "cd".repeat(16) });
  await assert.rejects(service.settle("kofi", { ...donation, orderId: other.id, external: other.id }));
  assert.equal(user().available_boost_votes, 52);
});

test("HTTP handler rejects anonymous and missing tokens", async () => {
  const api = handler(database(), { verifyIdToken: async () => ({ uid: "alice", firebase: { sign_in_provider: "anonymous" } }) },
    { value: () => config });
  for (const token of [null, "Bearer anon"]) {
    const response = { set() {}, status(code) { this.code = code; return this; }, json: value => value };
    const result = await api({ method: "POST", path: "/status", rawBody: raw({}), is: () => true, get: () => token }, response);
    assert.equal(response.code, 401);
    assert.equal(result.error, "AUTH_REQUIRED");
  }
});


test("a gift credits the intended recipient once and keeps checkout private to the payer", async () => {
  const db = database();
  db.data.set("users/bob", { vip_status: false, vip_expiration: 0, available_boost_votes: 0 });
  const service = vipService(db, config, undefined, () => now);
  const params = { key: id, provider: "kofi", months: 3, recipient: "bob" };
  await assert.rejects(service.checkout("alice", { ...params, recipient: "no/user" }));
  await assert.rejects(service.checkout("alice", { ...params, recipient: "missing" }));
  const order = await service.checkout("alice", params);
  await assert.rejects(service.status("bob", order.id));
  const donation = { orderId: order.id, external: order.id, amount: 750, currency: "USD", receipt: "gift" };
  await service.settle("kofi", donation);
  await service.settle("kofi", donation);
  assert.equal(db.data.get("users/bob").vip_expiration, addMonths(now, 3));
  assert.equal(db.data.get("users/bob").available_boost_votes, 12);
  assert.equal(db.data.get("users/alice").vip_status, false);
});

test("expired term restarts at payment and lifetime accounts cannot buy again", async () => {
  const db = database();
  const user = db.data.get("users/alice");
  user.vip_status = true;
  const service = vipService(db, config, undefined, () => now);
  const params = { key: id, provider: "kofi", months: 1 };
  await assert.rejects(service.checkout("alice", params), /LIFETIME/);
  user.vip_expiration = now - 86400000;
  const order = await service.checkout("alice", params);
  const result = await service.settle("kofi", {
    orderId: order.id, external: order.id, amount: 250, currency: "USD", receipt: "tx"
  });
  assert.equal(result.expires, addMonths(now, 1));
});
