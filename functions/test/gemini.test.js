"use strict";
const test = require("node:test");
const assert = require("node:assert/strict");
const { EventEmitter } = require("node:events");
const { createGeminiHandler } = require("../gemini");

function fixture() {
  const state = { user: { vip_status: true, vip_expiration: 0 }, calls: [] };
  const db = {
    collection: name => ({ doc: uid => name + "/" + uid }),
    runTransaction: work => work({
      get: path => ({ data: () => path === "users/test" ? state.user : state.usage }),
      set(path, data) { assert.equal(path, "geminiUsage/test"); state.usage = data; }
    })
  };
  const auth = { async verifyIdToken(token, checkRevoked) {
    assert.equal(token, "session");
    assert.equal(checkRevoked, true);
    return { uid: "test", firebase: { sign_in_provider: "google.com" } };
  } };
  const handler = createGeminiHandler(db, auth, { key: "demo-key", model: "gemini-test" }, async (url, opts) => {
    state.calls.push({ url, opts });
    return state.response ?? Response.json({ candidates: [{ finishReason: "STOP",
      content: { parts: [{ text: state.answer }] } }] });
  });
  state.send = async (path, body) => {
    const res = Object.assign(new EventEmitter(), {
      code: 200, status(code) { this.code = code; return this; }, json(data) { this.data = data; }
    });
    await handler({ path, body, get: () => "Bearer session" }, res);
    return res;
  };
  return state;
}

const translation = { language: "Русский", messages: { 0: "Hello", 1: "Bye" } };
const draft = { style: "Кратко", text: "Мой черновик" };

test("Gemini receives only selected text and the server credential stays in a header", async () => {
  const f = fixture();
  f.answer = JSON.stringify({ 0: "Привет", 1: "Пока" });
  const result = await f.send("/ai/translate", { ...translation, chatId: "private-id" });
  assert.deepEqual(result.data, { text: f.answer });
  const { url, opts } = f.calls[0];
  assert.equal(url, "https://generativelanguage.googleapis.com/v1beta/models/gemini-test:generateContent");
  assert.equal(opts.headers["x-goog-api-key"], "demo-key");
  assert.equal(opts.redirect, "error");
  assert.equal(JSON.parse(opts.body).contents[0].parts[0].text, JSON.stringify(translation.messages));
  assert.deepEqual(Object.keys(f.usage).sort(), ["count", "minute"]);
  f.answer = "Черновик";
  assert.deepEqual((await f.send("/ai/rewrite", draft)).data, { text: "Черновик" });
  assert.equal(JSON.parse(f.calls[1].opts.body).contents[0].parts[0].text, draft.text);
});

test("Gemini rejects malformed input, expired VIP and exhausted quota before contacting Google", async () => {
  const f = fixture();
  assert.equal((await f.send("/ai/translate", { ...translation, messages: { 1: "a" } })).code, 400);
  assert.equal((await f.send("/ai/rewrite", { ...draft, text: "x".repeat(4097) })).code, 400);
  f.user.vip_expiration = 1;
  assert.equal((await f.send("/ai/rewrite", draft)).code, 403);
  f.user.vip_expiration = 0;
  f.usage = { minute: Math.floor(Date.now() / 60000), count: 30 };
  assert.equal((await f.send("/ai/rewrite", draft)).code, 429);
  assert.equal(f.calls.length, 0);
});

test("Gemini does not pass through provider errors or mismatched translations", async () => {
  const f = fixture();
  f.answer = '{"0":"missing line"}';
  assert.equal((await f.send("/ai/translate", translation)).code, 502);
  f.response = new Response("private details", { status: 403 });
  assert.deepEqual((await f.send("/ai/rewrite", draft)).data, { error: "AI_UNAVAILABLE" });
  f.response = new Response("private details", { status: 429 });
  assert.equal((await f.send("/ai/rewrite", draft)).code, 429);
});
