"use strict";

const { test } = require("node:test");
const assert = require("node:assert/strict");
const { generateKeyPairSync, randomBytes, randomUUID } = require("node:crypto");
const { readFileSync } = require("node:fs");
const { resolve } = require("node:path");

const host = process.env.FIRESTORE_EMULATOR_HOST || "";
const project = "demo-kuotex-secret-tests";
const docs = `projects/${project}/databases/(default)/documents`;
const text = stringValue => ({ stringValue });
const key = () => text(generateKeyPairSync("ec", { namedCurve: "prime256v1" })
  .publicKey.export({ type: "spki", format: "der" }).toString("base64"));
const id = () => randomBytes(10).toString("hex");

// Exercise security rules with the Firebase client emulator's mock identities. The
// Admin SDK normally used for functions tests would bypass all access checks.
test("secret invitations, key pinning, encrypted messages and irreversible close", {
  skip: !/^127\.0\.0\.1:\d+$/.test(host),
  timeout: 90000
}, async () => {
  const { createMockUserToken } = require("@firebase/util");
  const alice = randomUUID(), bob = randomUUID(), outsider = randomUUID();
  const path = `secret_chats/${id()}`;
  const message = `${path}/messages/${id()}`;
  const rules = readFileSync(resolve(__dirname, "../../firestore.rules"), "utf8");
  const loaded = await fetch(`http://${host}/emulator/v1/projects/${project}:securityRules`, {
    method: "PUT", headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ rules: { files: [{ name: "firestore.rules", content: rules }] } })
  });
  assert.ok(loaded.ok, await loaded.text());

  async function request(uid, suffix, body, expected = 200) {
    const token = uid === "owner" ? "owner" : createMockUserToken({ sub: uid }, project);
    const response = await fetch(`http://${host}/v1/${docs}${suffix}`, {
      method: body ? "POST" : "GET",
      headers: { Authorization: `Bearer ${token}`, "Content-Type": "application/json" },
      body: body && JSON.stringify(body)
    });
    const result = await response.json();
    assert.equal(response.status, expected, JSON.stringify(result).slice(0, 400));
    return result;
  }
  const commit = (uid, writes, expected) => request(uid, ":commit", { writes }, expected);
  function write(name, fields, time, merge = false) {
    return {
      update: { name: `${docs}/${name}`, fields },
      updateMask: merge ? { fieldPaths: Object.keys(fields) } : undefined,
      updateTransforms: time ? [{ fieldPath: time, setToServerValue: "REQUEST_TIME" }] : undefined
    };
  }
  const pair = (a, b) => ({ arrayValue: { values: [text(a), text(b)] } });
  const invite = {
    participants: pair(alice, bob), initiatorKey: key(), recipientKey: text(""),
    status: text("pending"), lastSender: text(alice)
  };
  const change = (uid, fields = {}) => write(path, { lastSender: text(uid), ...fields }, "updatedAt", true);
  const accept = { status: text("active"), recipientKey: key() };
  const close = { status: text("closed") };
  const send = (uid, fields = {}) => write(message, {
    senderId: text(uid), ciphertext: text(randomBytes(60).toString("base64")), ...fields
  }, "sentAt");

  await commit(alice, [write(path, invite, "updatedAt")], 403); // recipient not registered
  await commit("owner", [write(`user_directory/${bob}`, { username: text("@bob") })]);
  await commit(alice, [write("secret_chats/short", invite, "updatedAt")], 403);
  await commit(bob, [write(path, {
    ...invite, participants: pair(bob, bob), lastSender: text(bob)
  }, "updatedAt")], 403);
  await commit(outsider, [write(path, { ...invite, lastSender: text(outsider) }, "updatedAt")], 403);
  await commit(alice, [write(path, { ...invite, ...accept }, "updatedAt")], 403);
  await commit(alice, [write(path, { ...invite, initiatorKey: text("malformed") }, "updatedAt")], 403);
  await commit(alice, [write(path, { ...invite, title: text("extra") }, "updatedAt")], 403);
  await commit(alice, [write(path, invite, "updatedAt")]);
  await request(bob, `/${path}`);
  await request(outsider, `/${path}`, null, 403);
  const query = { structuredQuery: {
    from: [{ collectionId: "secret_chats" }],
    where: { fieldFilter: { field: { fieldPath: "participants" }, op: "ARRAY_CONTAINS", value: text(bob) } }
  } };
  assert.equal((await request(bob, ":runQuery", query))[0].document.name, `${docs}/${path}`);
  await request(outsider, ":runQuery", query, 403);

  const cancelled = `secret_chats/${id()}`;
  await commit(alice, [write(cancelled, invite, "updatedAt")]);
  await commit(alice, [write(cancelled, { ...close, lastSender: text(alice) }, "updatedAt", true)]);
  await commit(bob, [write(cancelled, { ...accept, lastSender: text(bob) }, "updatedAt", true)], 403);

  await commit(alice, [change(alice), send(alice)], 403);
  await commit(alice, [change(alice, accept)], 403);
  await commit(bob, [change(bob, { ...accept, recipientKey: invite.initiatorKey })], 403);
  await commit(bob, [change(bob, accept), send(bob)], 403);
  await commit(bob, [change(bob, accept)]);
  await commit(alice, [change(bob)], 403);
  await commit(bob, [change(bob, { recipientKey: key() })], 403);
  await commit(alice, [change(alice, { initiatorKey: key() })], 403);
  await commit(alice, [change(alice, { participants: pair(alice, outsider) })], 403);
  await commit(outsider, [change(outsider, close)], 403);
  await commit(alice, [send(alice)], 403);
  await commit(alice, [change(alice), send(bob)], 403);
  await commit(alice, [change(alice), send(alice, { text: text("extra") })], 403);
  await commit(alice, [change(alice), send(alice, { ciphertext: text("not base64") })], 403);
  await commit(alice, [change(alice), send(alice, { ciphertext: text("A".repeat(24580)) })], 403);
  await commit(alice, [send(alice), change(alice)]);
  await request(bob, `/${message}`);
  await request(outsider, `/${message}`, null, 403);
  await commit(alice, [change(alice), send(alice)], 403); // overwrite
  await commit(alice, [{ delete: `${docs}/${message}` }], 403);
  const next = write(`${path}/messages/${id()}`, {
    senderId: text(bob), ciphertext: text(randomBytes(18432).toString("base64"))
  }, "sentAt");
  await commit(bob, [change(bob, close), next], 403);
  await commit(bob, [change(bob), next]);
  await commit(bob, [change(bob, close)]);
  await request(alice, `/${message}`, null, 403);
  await commit(bob, [change(bob, accept)], 403);
  await commit(alice, [change(alice), write(`${path}/messages/${id()}`, send(alice).update.fields, "sentAt")], 403);
  await commit(alice, [{ delete: `${docs}/${path}` }], 403);
});
