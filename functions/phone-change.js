"use strict";

const { createHmac, randomBytes, randomInt, timingSafeEqual } = require("node:crypto");
const { isValidPhoneNumber } = require("libphonenumber-js/max");

const minute = 60_000;
const id = () => randomBytes(24).toString("hex");
const isId = value => typeof value === "string" && /^[0-9a-f]{48}$/.test(value);
const same = (a, b) => typeof b === "string" && b.length === a.length &&
  timingSafeEqual(Buffer.from(a, "utf8"), Buffer.from(b, "utf8"));

class PhoneError extends Error {
  constructor(code, retrySeconds = 0) {
    super(code);
    this.code = code;
    this.retrySeconds = retrySeconds;
  }
}

function checkQuota(previous, now, minimumGap, max) {
  const times = (previous || []).filter(t => t > now - 60 * minute);
  const next = Math.max((times.at(-1) || 0) + minimumGap, times.length >= max ? times[0] + 60 * minute : 0);
  if (now < next) throw new PhoneError("RATE_LIMITED", Math.ceil((next - now) / 1000));
  return [...times, now];
}

// Both record types are server-only. The client never receives the code, its digest,
// server delivery receipts or a choice of email address.
function createPhoneChange({ db, auth, deliver, key, now = Date.now }) {
  if (typeof key !== "string" || key.length < 32) throw new PhoneError("METHOD_UNAVAILABLE");
  const mac = (...parts) => createHmac("sha256", key).update(JSON.stringify(parts)).digest("hex");
  const accountKey = (user, number) => mac("account", user.uid, user.phoneNumber || "", user.email || "", number);

  async function send(user, ref, number, { method, proof = "" }) {
    const current = proof === "";
    if (!["call", "sms", "email"].includes(method) || (!current && !isId(proof))) {
      throw new PhoneError("INVALID_REQUEST");
    }
    if (!current && method === "email") throw new PhoneError("METHOD_UNAVAILABLE");
    const destination = current ? (method === "email" ? user.email : user.phoneNumber) : number;
    if (!destination || deliver.available?.(method) === false) throw new PhoneError("METHOD_UNAVAILABLE");

    const challenge = id();
    const binding = accountKey(user, number);
    const rateRef = db.collection("_phone_rate").doc(mac("destination", destination.toLowerCase()));
    await db.runTransaction(async tx => {
      const pending = (await tx.get(ref)).data() || {};
      const rate = (await tx.get(rateRef)).data() || {};
      const time = now();
      if (pending.applyingUntil > time) throw new PhoneError("RATE_LIMITED", 30);
      if (!current && (pending.binding !== binding || !(pending.proofUntil > time) ||
          !same(mac("proof", proof, binding), pending.proof))) throw new PhoneError("PROOF_EXPIRED");

      // Reserve before the external call. Retried Firestore transactions must never send twice.
      const attempts = checkQuota(pending.attempts, time, 0, 12);
      const sends = checkQuota(rate.sends, time, minute, 8);
      tx.set(rateRef, { sends, purgeAt: new Date(time + 60 * minute) });
      tx.set(ref, {
        binding, challenge, current, method, attempts, purgeAt: new Date(time + 60 * minute),
        ...(!current && { proof: pending.proof, proofUntil: pending.proofUntil })
      });
    });

    let code;
    try {
      code = await deliver(method, destination, String(randomInt(1_000_000)).padStart(6, "0"));
    } catch (error) {
      throw new PhoneError(error.code === "METHOD_UNAVAILABLE" ? error.code : "DELIVERY_FAILED", 60);
    }
    await db.runTransaction(async tx => {
      const pending = (await tx.get(ref)).data();
      if (pending?.challenge !== challenge) throw new PhoneError("EXPIRED");
      tx.update(ref, {
        digest: mac("code", challenge, binding, code),
        expires: now() + 5 * minute,
        remaining: 5
      });
    });
    return { challenge, retrySeconds: 60 };
  }

  async function confirm(user, ref, number, { challenge, code }) {
    if (!isId(challenge) || typeof code !== "string" || !/^(?:[0-9]{4}|[0-9]{6})$/.test(code)) {
      throw new PhoneError("INVALID_CODE");
    }
    const binding = accountKey(user, number);
    const proof = id();
    const outcome = await db.runTransaction(async tx => {
      const doc = (await tx.get(ref)).data();
      const time = now();
      if (!doc || doc.challenge !== challenge || !(doc.expires > time)) throw new PhoneError("EXPIRED");
      if (doc.binding !== binding) throw new PhoneError("ACCOUNT_CHANGED");
      if (!doc.current && !(doc.proofUntil > time)) throw new PhoneError("PROOF_EXPIRED");
      if (!doc.remaining) throw new PhoneError("LOCKED");
      if (!same(mac("code", challenge, binding, code), doc.digest)) {
        tx.update(ref, { remaining: doc.remaining - 1 });
        // Throwing inside the transaction would roll back the attempt counter.
        return { error: doc.remaining === 1 ? "LOCKED" : "INVALID_CODE" };
      }
      const keep = { binding, attempts: doc.attempts, purgeAt: doc.purgeAt };
      if (doc.current) {
        tx.set(ref, { ...keep, proof: mac("proof", proof, binding), proofUntil: time + 15 * minute });
        return { proof };
      }
      tx.set(ref, { ...keep, applyingUntil: time + minute, applying: challenge });
      return { apply: true };
    });
    if (outcome.error) throw new PhoneError(outcome.error);
    if (!outcome.apply) return outcome;
    // Firebase Auth owns the phone association and enforces uniqueness across UIDs.
    // This is outside the transaction, which may run its callback more than once.
    try {
      const fresh = await auth.getUser(user.uid);
      if (fresh.disabled || accountKey(fresh, number) !== binding) throw new PhoneError("ACCOUNT_CHANGED");
      await auth.updateUser(user.uid, { phoneNumber: number });
      return { changed: true };
    } catch (error) {
      if (error.code === "auth/phone-number-already-exists") throw new PhoneError("PHONE_IN_USE");
      if (error.code === "auth/invalid-phone-number") throw new PhoneError("INVALID_NUMBER");
      throw error;
    } finally {
      // A transient failure here must not make a successful Auth update look unsuccessful.
      await db.runTransaction(async tx => {
        const pending = (await tx.get(ref)).data();
        if (pending?.applying === challenge) {
          tx.set(ref, { attempts: pending.attempts, purgeAt: pending.purgeAt });
        }
      }).catch(() => {});
    }
  }

  return async function change(uid, input) {
    if (!input || !["send", "confirm"].includes(input.action)) throw new PhoneError("INVALID_REQUEST");
    const { number } = input;
    if (typeof number !== "string" || !/^\+[1-9]\d{7,14}$/.test(number) || !isValidPhoneNumber(number)) {
      throw new PhoneError("INVALID_NUMBER");
    }
    const user = await auth.getUser(uid);
    if (user.disabled) throw new PhoneError("AUTH_REQUIRED");
    if (number === user.phoneNumber) throw new PhoneError("INVALID_NUMBER");
    const ref = db.collection("_phone_changes").doc(mac("uid", uid));
    return input.action === "send" ? send(user, ref, number, input) : confirm(user, ref, number, input);
  };
}

module.exports = { createPhoneChange, PhoneError };
