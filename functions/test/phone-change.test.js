"use strict";

const { test } = require("node:test");
const assert = require("node:assert/strict");
const { createPhoneChange } = require("../phone-change");

const current = "+14155550122";
const number = "+14155550123";
const email = "member@example.com";

// Serialize the fake transactions and commit only when the callback succeeds.
function database() {
  let next = Promise.resolve();
  const records = new Map();
  return {
    records,
    collection: name => ({ doc: key => name + "/" + key }),
    runTransaction(callback) {
      const task = next.then(async () => {
        const writes = new Map();
        const result = await callback({
          get: async ref => ({ data: () => records.get(ref) }),
          set: (ref, value) => writes.set(ref, value),
          update: (ref, patch) => writes.set(ref, { ...records.get(ref), ...patch })
        });
        for (const [ref, data] of writes) records.set(ref, data);
        return result;
      });
      next = task.catch(() => {});
      return task;
    }
  };
}

function setup(fields = {}) {
  const db = database();
  const user = { uid: "alice", phoneNumber: current, email, ...fields };
  const sent = [], writes = [];
  let time = Date.now();
  const auth = {
    getUser: async uid => ({ ...user, uid }),
    updateUser: async (uid, changes) => {
      writes.push({ uid, changes });
      Object.assign(user, changes);
    }
  };
  const change = createPhoneChange({
    db, auth, now: () => time, key: "k".repeat(32),
    deliver: async (method, destination, code) => {
      const actual = method === "call" ? "0012" : code;
      sent.push({ method, destination, code: actual });
      return actual;
    }
  });
  const send = (method, proof, extra = {}) =>
    change(user.uid, { action: "send", number, method, proof, ...extra });
  const confirm = (result, code = sent.at(-1).code, overrides = {}) =>
    change(user.uid, { action: "confirm", number, challenge: result.challenge, code, ...overrides });
  return { auth, db, user, sent, writes, change, send, confirm, tick: ms => { time += ms; } };
}

test("email proves account ownership, only verification of the new number changes the same UID", async () => {
  const { send, confirm, sent, writes, db } = setup({ phoneNumber: undefined });
  const first = await send("email", "", { email: "other@example.com", uid: "other" });
  assert.equal(sent[0].destination, email);
  assert.deepEqual(Object.keys(first).sort(), ["challenge", "retrySeconds"]);
  const { proof } = await confirm(first);
  assert.deepEqual(writes, []);
  await assert.rejects(send("email", proof), { code: "METHOD_UNAVAILABLE" });
  const second = await send("sms", proof);
  assert.equal(sent[1].destination, number);
  const stored = JSON.stringify([...db.records]);
  for (const value of [number, email, proof, '"code":', '"phoneNumber":']) assert.ok(!stored.includes(value));
  assert.deepEqual(await confirm(second), { changed: true });
  assert.deepEqual(writes, [{ uid: "alice", changes: { phoneNumber: number } }]);
  await assert.rejects(confirm(second));
  assert.equal(writes.length, 1);
});

test("call code keeps leading zeros and is tied to both numbers and the account", async () => {
  const { send, confirm, sent, user, writes } = setup();
  const first = await send("call");
  assert.equal(sent[0].destination, current);
  const { proof } = await confirm(first, "0012");
  await assert.rejects(send("sms", proof, { number: "+14155550125" }), { code: "PROOF_EXPIRED" });
  const second = await send("call", proof);
  assert.equal(sent[1].destination, number);
  user.phoneNumber = "+14155550126";
  await assert.rejects(confirm(second), { code: "ACCOUNT_CHANGED" });
  assert.deepEqual(writes, []);
});

test("invalid attempts persist, lock the challenge and cannot trigger an update", async () => {
  const { send, confirm, writes } = setup();
  const first = await send("call");
  for (let i = 0; i < 5; i++) {
    await assert.rejects(confirm(first, "9999"), { code: i === 4 ? "LOCKED" : "INVALID_CODE" });
  }
  await assert.rejects(confirm(first), { code: "LOCKED" });
  assert.deepEqual(writes, []);
});

test("resending is throttled and replaces the previous challenge", async () => {
  const { send, confirm, tick, sent } = setup();
  const first = await send("sms");
  await assert.rejects(send("call"), { code: "RATE_LIMITED", retrySeconds: 60 });
  assert.equal(sent.length, 1);
  tick(60000);
  const second = await send("call");
  await assert.rejects(confirm(first), { code: "EXPIRED" });
  tick(300000);
  await assert.rejects(confirm(second), { code: "EXPIRED" });
});

test("one account proof is consumed once and expires even with a fresh second code", async () => {
  const { send, confirm, tick } = setup();
  const first = await send("sms");
  const { proof } = await confirm(first);
  await assert.rejects(confirm(first), { code: "EXPIRED" });
  tick(14 * 60000);
  const second = await send("sms", proof);
  tick(60000);
  await assert.rejects(confirm(second), { code: "PROOF_EXPIRED" });
});

test("a concurrent confirmation can apply the number only once", async () => {
  const { send, confirm, writes } = setup();
  const { proof } = await confirm(await send("email"));
  const second = await send("sms", proof);
  const outcomes = await Promise.allSettled([confirm(second), confirm(second)]);
  assert.equal(outcomes.filter(r => r.status === "fulfilled").length, 1);
  assert.equal(writes.length, 1);
});

test("invalid phone, missing current method and disabled account never send", async () => {
  const { user, send, sent } = setup({ phoneNumber: undefined });
  await assert.rejects(send("sms"), { code: "METHOD_UNAVAILABLE" });
  await assert.rejects(send("email", "", { number: "+7" }), { code: "INVALID_NUMBER" });
  user.disabled = true;
  await assert.rejects(send("email"), { code: "AUTH_REQUIRED" });
  assert.deepEqual(sent, []);
});

test("Auth rejects a number belonging to another UID, so no profiles get merged", async () => {
  const { auth, send, confirm, user } = setup();
  const { proof } = await confirm(await send("email"));
  auth.updateUser = async () => { throw { code: "auth/phone-number-already-exists" }; };
  const second = await send("sms", proof);
  await assert.rejects(confirm(second), { code: "PHONE_IN_USE" });
  assert.equal(user.phoneNumber, current);
});
