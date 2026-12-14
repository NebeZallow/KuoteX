"use strict";

const test = require("node:test");
const assert = require("node:assert/strict");
const { createDelivery } = require("../delivery");

const phone = "+12025550123";
const email = "user@example.test";
const code = "001234";
const mailFrom = "KuoteX <noreply@example.test>";
const smtpUrl = "smtp://user%40example.test:p%40ss%2Bword@smtp.example.test";
const greenToken = "test-only";
const accepted = { request_id: "test-request" };

function greenStub(payload, smsFrom) {
  const requests = [];
  const deliver = createDelivery({
    greenToken,
    smsFrom,
    async fetchImpl(url, options) {
      requests.push({ url, ...options });
      return { ok: true, json: async () => payload };
    },
  });
  return { requests, deliver };
}

function failed(promise, expected = "DELIVERY_FAILED") {
  return assert.rejects(promise, (error) => {
    assert.equal(error.code, expected);
    assert.equal(error.message, expected);
    assert.equal(error.cause, undefined);
    return true;
  });
}

test("SMS sends the caller's six digits only through GreenSMS and preserves leading zeros", async () => {
  for (const smsFrom of [undefined, "  ", "KuoteX"]) {
    const { requests, deliver } = greenStub(accepted, smsFrom);
    assert.equal(await deliver("sms", phone, code), code);
    assert.equal(requests.length, 1);
    const [request] = requests;
    assert.equal(request.url, "https://api3.greensms.ru/sms/send");
    assert.equal(request.method, "POST");
    assert.equal(request.headers.Authorization, "Bearer test-only");
    assert.equal(request.headers["Content-Type"], "application/x-www-form-urlencoded");
    assert.equal(request.redirect, "error");
    assert.ok(request.signal instanceof AbortSignal);
    const form = new URLSearchParams(request.body);
    assert.equal(form.get("to"), phone.slice(1));
    assert.match(form.get("txt"), /001234.*5 минут/);
    assert.equal(form.get("from"), smsFrom?.trim() || null);
    assert.equal(form.has("token"), false);
  }
});

test("voice call uses the provider's four digits and no user-supplied code", async () => {
  const { requests, deliver } = greenStub({ ...accepted, code: "0005" }, "KuoteX");
  assert.equal(await deliver("call", phone, code), "0005");
  assert.equal(requests[0].url, "https://api3.greensms.ru/call/send");
  assert.deepEqual(Object.fromEntries(new URLSearchParams(requests[0].body)), {
    to: phone.slice(1), voice: "true", lang: "ru",
  });
});

test("GreenSMS rejects invalid acknowledgements and invalid caller ID codes", async () => {
  for (const payload of [null, {}, { request_id: " " }, { ...accepted, error: "failed" },
    { ...accepted, error_code: 403 }]) {
    await failed(greenStub(payload).deliver("sms", phone, code));
  }
  for (const payload of [{ code: "1234" }, accepted, { ...accepted, code: 1234 },
    { ...accepted, code: "123" }, { ...accepted, code: "12345" }, { ...accepted, code: "1a34" }]) {
    await failed(greenStub(payload).deliver("call", phone));
  }
});

test("GreenSMS rejects redirects, HTTP errors, malformed JSON, timeouts and network errors", async () => {
  for (const fetchImpl of [
    async () => ({ redirected: true, ok: true, json: async () => accepted }),
    async () => ({ ok: false, json: async () => accepted }),
    async () => new Response("malformed"),
    async () => { throw new DOMException("timeout", "TimeoutError"); },
    async () => { throw new Error([phone, code, greenToken].join(" ")); },
  ]) {
    await failed(createDelivery({ greenToken, fetchImpl })("sms", phone, code));
  }
});

test("email requires STARTTLS or implicit TLS and sends a Russian plain-text code", async () => {
  for (const secure of [true, false]) {
    let options;
    let mail;
    const deliver = createDelivery({
      mailFrom, smtpUrl: secure ? smtpUrl.replace("smtp:", "smtps:") : smtpUrl,
      createTransport(config) {
        options = config;
        return { async sendMail(message) {
          mail = message;
          return { accepted: [email], rejected: [] };
        } };
      },
    });
    assert.equal(await deliver("email", email, code), code);
    assert.equal(options.host, "smtp.example.test");
    assert.equal(options.port, secure ? 465 : 587);
    assert.equal(options.secure, secure);
    assert.equal(options.requireTLS, !secure);
    assert.equal(options.tls.rejectUnauthorized, true);
    assert.deepEqual(options.auth, { user: "user@example.test", pass: "p@ss+word" });
    assert.ok(options.connectionTimeout > 0 && options.socketTimeout > 0);
    assert.equal(mail.from, mailFrom);
    assert.equal(mail.to, email);
    assert.match(mail.text, /001234/);
    assert.match(mail.text, /5 минут/);
    assert.doesNotMatch(mail.text, /https?:\/\//);
    assert.equal(mail.html, undefined);
  }
});

test("SMTP failure and recipient rejection never expose provider or recipient details", async () => {
  for (const sendMail of [
    async () => ({ accepted: [], rejected: [email] }),
    async () => { throw new Error([email, smtpUrl, code].join(" ")); },
  ]) {
    const deliver = createDelivery({ smtpUrl, mailFrom, createTransport: () => ({ sendMail }) });
    await failed(deliver("email", email, code));
  }
});

test("missing credentials, unsafe mail settings and unsupported methods are unavailable", async () => {
  const unavailable = "METHOD_UNAVAILABLE";
  const deliver = createDelivery();
  await failed(deliver("call", phone), unavailable);
  await failed(deliver("sms", phone, code), unavailable);
  await failed(deliver("other", phone, code), unavailable);
  for (const settings of [
    { smtpUrl }, { mailFrom }, { mailFrom, smtpUrl: "mailto:invalid" },
    { mailFrom, smtpUrl: smtpUrl + "?ignoreTLS=true" },
    { mailFrom: mailFrom + "\r\nBcc: attacker@example.test", smtpUrl },
  ]) {
    await failed(createDelivery(settings)("email", email, code), unavailable);
  }
});

test("malformed recipients and codes are rejected before any network request", async () => {
  let contacted = false;
  const unexpected = () => { contacted = true; };
  const deliver = createDelivery({
    mailFrom, smtpUrl, greenToken, createTransport: unexpected, fetchImpl: unexpected,
  });
  await failed(deliver("email", email + "\r\nBcc: other@example.test", code));
  await failed(deliver("email", email + ",other@example.test", code));
  await failed(deliver("email", email, "12345"));
  await failed(deliver("sms", phone, "1234a5"));
  await failed(deliver("sms", phone.slice(1), code));
  await failed(deliver("call", phone + "&to=1"));
  assert.equal(contacted, false);
});
