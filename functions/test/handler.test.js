"use strict";

const { test } = require("node:test");
const assert = require("node:assert/strict");
const { EventEmitter } = require("node:events");
const { getAuth } = require("firebase-admin/auth");
const { phoneChange } = require("../index");

async function request(method, token, size = 32) {
  const req = {
    method, headers: {}, rawBody: Buffer.alloc(size), is: () => true,
    get: name => name === "authorization" && token ? "Bearer " + token : undefined
  };
  const res = Object.assign(new EventEmitter(), {
    statusCode: 200, headers: {},
    set(name, value) { this.headers[name] = value; },
    status(status) { this.statusCode = status; return this; },
    json(body) { this.body = body; this.emit("finish"); }
  });
  await phoneChange(req, res);
  assert.equal(res.headers["Cache-Control"], "no-store");
  return { status: res.statusCode, ...res.body };
}

test("the HTTPS function is bound to the Android region and one server-only secret", () => {
  assert.deepEqual(phoneChange.__endpoint.region, ["europe-west1"]);
  assert.deepEqual(phoneChange.__endpoint.secretEnvironmentVariables.map(s => s.key), ["KUOTEX_PHONE"]);
});

test("unsupported requests and anonymous users cannot initiate a delivery", async t => {
  const verify = t.mock.method(getAuth(), "verifyIdToken", async (token, revoked) => {
    assert.equal(revoked, true);
    if (token === "invalid") throw new Error("internal diagnostic");
    return { uid: "anonymous", firebase: { sign_in_provider: "anonymous" } };
  });
  assert.equal((await request("GET")).status, 400);
  assert.equal((await request("POST", "", 2500)).status, 400);
  assert.equal((await request("POST")).status, 401);
  assert.equal(verify.mock.callCount(), 0);
  for (const token of ["invalid", "anonymous"]) {
    assert.deepEqual(await request("POST", token), { status: 401, error: "AUTH_REQUIRED" });
  }
  assert.equal(verify.mock.callCount(), 2);
});
