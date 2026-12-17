"use strict";

const { test } = require("node:test");
const assert = require("node:assert/strict");
const { createHmac } = require("node:crypto");
const { once } = require("node:events");
const { createApp, settings } = require("../railway");

const vip = { stripe: { webhookSecret: "test-only" }, kofi: { verificationToken: "test-only" } };
const phone = { otpKey: "x".repeat(32) };

async function listen(t, overrides = {}) {
  const app = createApp({
    vip, phone,
    auth: { async verifyIdToken() { return { uid: "guest", firebase: { sign_in_provider: "anonymous" } }; } },
    db: { collection() { return {}; } },
    ...overrides
  });
  const server = app.listen(0, "127.0.0.1");
  await once(server, "listening");
  t.after(() => new Promise(resolve => server.close(resolve)));
  const url = "http://127.0.0.1:" + server.address().port;
  return (path, body, headers = {}) => fetch(url + path, body === undefined ? {} : {
    method: "POST", body, headers: { "content-type": "application/json", ...headers }
  });
}

test("Railway configuration uses an explicit database and rejects incomplete secrets", () => {
  const env = {
    PORT: "4321", FIRESTORE_DATABASE_ID: "demo-db",
    FIREBASE_SERVICE_ACCOUNT_JSON: JSON.stringify({ project_id: "demo", private_key: "test", client_email: "demo@example.test" }),
    KUOTEX_PHONE: JSON.stringify(phone)
  };
  assert.equal(settings(env).port, 4321);
  assert.equal(settings(env).database, "demo-db");
  assert.throws(() => settings({ ...env, PORT: "zero" }), /PORT/);
  assert.throws(() => settings({ ...env, FIRESTORE_DATABASE_ID: "" }), /FIRESTORE_DATABASE_ID/);
  assert.throws(() => settings({ ...env, KUOTEX_PHONE: "not json" }), /Invalid KUOTEX_PHONE/);
  assert.throws(() => settings({ ...env, KUOTEX_PHONE: "{}" }), /otpKey/);
  assert.throws(() => settings({ ...env, KUOTEX_PHONE: "" }), /Configure/);
  const aiOnly = { ...env, KUOTEX_PHONE: "", GEMINI_API_KEY: "test-key" };
  assert.equal(settings(aiOnly).gemini.model, "gemini-2.5-flash");
  assert.throws(() => settings({ ...aiOnly, GEMINI_MODEL: "gemini-../x" }), /GEMINI_MODEL/);
});

test("AI endpoints require configuration and a non-anonymous Firebase session", async t => {
  const disabled = await listen(t);
  const enabled = await listen(t, { gemini: { model: "gemini-test", key: "test-key" } });
  for (const path of ["/ai/translate", "/ai/rewrite"]) {
    assert.equal((await disabled(path, "{}")).status, 503);
    assert.equal((await enabled(path, "{}")).status, 401);
    assert.equal((await enabled(path, "{}", { authorization: "Bearer guest" })).status, 401);
  }
});

test("health check and Android API routes work without exposing configuration", async t => {
  const send = await listen(t);
  assert.deepEqual(await (await send("/healthz")).json(), { ok: true });
  for (const path of ["/phoneChange", "/vip/status", "/vip/checkout", "/vip/stars/status", "/vip/stars/checkout"]) {
    const response = await send(path, "{}", { authorization: "Bearer test" });
    assert.equal(response.status, 401, path);
    assert.deepEqual(await response.json(), { error: "AUTH_REQUIRED" });
    assert.equal(response.headers.get("cache-control"), "no-store");
  }
  assert.equal((await send("/phoneChange", "{")).status, 400);
  assert.equal((await send("/vip/status", " ".repeat(2049))).status, 413);
  assert.equal((await send("/unknown")).status, 404);
  const limited = await listen(t, { vip: null });
  assert.equal((await limited("/vip/status", "{}")).status, 503);
});

test("Railway preserves signed Stripe bytes and Ko-fi form encoding", async t => {
  const send = await listen(t);
  const body = '{ "type": "ping" }';
  const time = Math.floor(Date.now() / 1000);
  const mac = createHmac("sha256", vip.stripe.webhookSecret).update(time + "." + body).digest("hex");
  const headers = { "stripe-signature": "t=" + time + ",v1=" + mac };
  assert.equal((await send("/vip/webhook/stripe", body, headers)).status, 200);
  assert.equal((await send("/vip/webhook/stripe", body + " ", headers)).status, 401);
  const form = new URLSearchParams({ data: JSON.stringify({ verification_token: "test-only", type: "Ping" }) });
  assert.equal((await send("/vip/webhook/kofi", form.toString(), {
    "content-type": "application/x-www-form-urlencoded"
  })).status, 200);
});
