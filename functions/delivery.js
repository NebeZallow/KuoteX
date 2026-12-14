"use strict";

const TIMEOUT_MS = 10_000;
const MAILBOX = /^[^\s,;<>@]+@[^\s,;<>@]+$/u;

function deliveryError(code = "DELIVERY_FAILED") {
  return Object.assign(new Error(code), { code });
}

function validSender(from) {
  if (typeof from !== "string" || /[\r\n]/.test(from)) return false;
  const display = /^[^,;<>@]+<([^<>]+)>$/u.exec(from);
  return MAILBOX.test(display ? display[1] : from);
}

function smtpOptions(smtpUrl) {
  try {
    if (!smtpUrl || /[\r\n]/.test(smtpUrl)) return null;
    const url = new URL(smtpUrl);
    const secure = url.protocol === "smtps:";
    if ((!secure && url.protocol !== "smtp:") || !url.hostname ||
        !url.username || !url.password || url.port === "0" ||
        (url.pathname && url.pathname !== "/") || url.search || url.hash) return null;

    // Only use the connection details from the URL. TLS policy stays local.
    return {
      host: url.hostname,
      port: Number(url.port) || (secure ? 465 : 587),
      auth: { user: decodeURIComponent(url.username), pass: decodeURIComponent(url.password) },
      secure,
      requireTLS: !secure,
      tls: { rejectUnauthorized: true, minVersion: "TLSv1.2" },
      dnsTimeout: TIMEOUT_MS,
      connectionTimeout: TIMEOUT_MS,
      greetingTimeout: TIMEOUT_MS,
      socketTimeout: TIMEOUT_MS,
      disableFileAccess: true,
      disableUrlAccess: true,
    };
  } catch {
    return null;
  }
}

async function sendGreenSms(fetchImpl, greenToken, smsFrom, method, destination, code) {
  const body = new URLSearchParams({ to: destination.slice(1) });
  if (method === "sms") {
    body.set("txt", `Код KuoteX — ${code}. Действует 5 минут. Никому не сообщайте код.`);
    if (smsFrom) body.set("from", smsFrom);
  } else {
    body.set("voice", "true");
    body.set("lang", "ru");
  }

  const response = await fetchImpl(`https://api3.greensms.ru/${method}/send`, {
    method: "POST",
    headers: {
      Authorization: `Bearer ${greenToken}`,
      "Content-Type": "application/x-www-form-urlencoded",
    },
    body,
    redirect: "error",
    signal: AbortSignal.timeout(TIMEOUT_MS),
  });
  if (!response.ok || response.redirected) throw deliveryError();
  const result = await response.json();
  if (result.error || result.error_code ||
      typeof result.request_id !== "string" || !result.request_id.trim()) throw deliveryError();
  if (method === "sms") return code;
  if (typeof result.code !== "string" || !/^\d{4}$/.test(result.code)) throw deliveryError();
  return result.code;
}

function createDelivery({
  greenToken, smtpUrl, mailFrom, smsFrom, fetchImpl = globalThis.fetch, createTransport,
} = {}) {
  const smtp = smtpOptions(smtpUrl);
  const sender = smsFrom?.trim();

  const available = method => method === "email"
    ? !!smtp && validSender(mailFrom)
    : ["sms", "call"].includes(method) && !!greenToken?.trim() && !/[\r\n]/.test(greenToken);
  async function deliver(method, destination, code) {
    const email = method === "email";
    const phone = method === "sms" || method === "call";
    if (!available(method)) {
      throw deliveryError("METHOD_UNAVAILABLE");
    }
    if (typeof destination !== "string" ||
        !(email ? MAILBOX : /^\+[1-9]\d{1,14}$/).test(destination) ||
        (method !== "call" && (typeof code !== "string" || !/^\d{6}$/.test(code)))) {
      throw deliveryError();
    }

    try {
      if (phone) return await sendGreenSms(fetchImpl, greenToken.trim(), sender, method, destination, code);
      const transport = (createTransport ?? require("nodemailer").createTransport)(smtp);
      const result = await transport.sendMail({
        from: mailFrom,
        to: destination,
        subject: "Подтверждение номера телефона в KuoteX",
        text: `Код для привязки или смены номера телефона в KuoteX — ${code}.\n\n` +
          "Код действует 5 минут. Никому не сообщайте его.\n\n" +
          "Если вы не запрашивали код, проигнорируйте это письмо.",
      });
      if (result.accepted?.length !== 1 || result.rejected?.length) throw deliveryError();
      return code;
    } catch {
      // SMTP and HTTP failures can contain credentials, destinations or OTPs.
      throw deliveryError();
    }
  }
  deliver.available = available;
  return deliver;
}

module.exports = { createDelivery };
