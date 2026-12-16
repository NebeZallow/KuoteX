"use strict";

const crypto = require("node:crypto");
const catalog = require("./catalog/stars.json");

class VipError extends Error {
  constructor(code, status = 400) {
    super(code);
    this.status = status;
  }
}

function check(valid, code = "INVALID_PAYMENT", status = 400) {
  if (!valid) throw new VipError(code, status);
}

function equal(a, b) {
  if (!a || !b || typeof a !== "string" || typeof b !== "string") return false;
  const x = Buffer.from(a), y = Buffer.from(b);
  return x.length === y.length && crypto.timingSafeEqual(x, y);
}

function cents(value) {
  const match = /^(\d{1,9})(?:\.(\d{1,2})0*)?$/.exec(String(value));
  check(match);
  return Number(match[1]) * 100 + Number((match[2] || "").padEnd(2, "0"));
}

const mac = (key, bytes) => crypto.createHmac("sha256", key).update(bytes).digest("hex");
const basic = c => "Basic " + Buffer.from(c.shopId + ":" + c.secret).toString("base64");
const bearer = c => "Bearer " + c.secret;
const cryptoApi = c => c.test ? "https://testnet-pay.crypt.bot/api/" : "https://pay.crypt.bot/api/";
const cryptoHeaders = c => ({ "Crypto-Pay-API-Token": c.token });

async function request(url, headers, body) {
  const result = await fetch(url, {
    method: body ? "POST" : "GET", redirect: "error", signal: AbortSignal.timeout(12000),
    headers: { ...headers, "Content-Type": body instanceof URLSearchParams ?
      "application/x-www-form-urlencoded" : "application/json" },
    body: body instanceof URLSearchParams ? body : JSON.stringify(body)
  });
  check(result.ok, "PROVIDER_UNAVAILABLE", 502);
  return result.json();
}

// Ko-fi uses the creator's currency. Store the actual quote before sending the user away.
function validStars(quantity) {
  return Number.isSafeInteger(quantity) && quantity >= catalog[0].stars && quantity <= catalog.at(-1).stars;
}

// All amounts are minor currency units. Interpolate between published bundles,
// rounding a fractional minor unit up once for the whole purchase.
function starPrice(quantity, currency, perHundred) {
  check(validStars(quantity), "INVALID_QUANTITY");
  if (perHundred !== undefined && currency !== "RUB") {
    check(Number.isSafeInteger(perHundred) && perHundred > 0 && perHundred <= 999999, "NOT_CONFIGURED", 503);
    return Math.ceil(quantity * perHundred / 100);
  }
  check(currency === "RUB" || currency === "USD", "NOT_CONFIGURED", 503);
  const index = catalog.findIndex(it => it.stars >= quantity);
  const high = catalog[index];
  if (high.stars === quantity) return high[currency];
  const low = catalog[index - 1];
  return low[currency] + Math.ceil((quantity - low.stars) * (high[currency] - low[currency]) / (high.stars - low.stars));
}

function quote(provider, config, months, stars) {
  const c = config[provider];
  const ready = {
    yookassa: c?.shopId && c?.secret && c?.returnUrl,
    stripe: c?.secret && c?.webhookSecret && c?.returnUrl,
    crypto: c?.token,
    kofi: c?.verificationToken && /^[\w-]+$/.test(c?.page || "") && c?.page && c?.currency
  };
  check(Object.hasOwn(ready, provider) && ready[provider], "NOT_CONFIGURED", 503);
  const currency = provider === "yookassa" ? "RUB" : c.currency || "RUB";
  const amount = stars !== undefined ? starPrice(stars, currency, c.starsPerHundredMinor) :
    currency === "RUB" ? months * 20000 : months * c.monthlyMinor;
  check(["RUB", "USD", "EUR"].includes(currency) && Number.isSafeInteger(amount) && amount > 0,
    "NOT_CONFIGURED", 503);
  return { currency, amount };
}

async function createInvoice(order, c, call = request) {
  const { id, provider, months, amount, currency } = order;
  const description = order.product === "stars" ? "KuoteX · Звёзды × " + order.stars :
    "KuoteX VIP · " + months + " мес.";
  const value = (amount / 100).toFixed(2);
  switch (provider) {
    case "yookassa": {
      const p = await call("https://api.yookassa.ru/v3/payments",
        { Authorization: basic(c), "Idempotence-Key": id }, {
          amount: { value, currency }, capture: true, description, metadata: { order: id },
          confirmation: { type: "redirect", return_url: c.returnUrl }
        });
      return { external: p.id, url: p.confirmation?.confirmation_url };
    }
    case "stripe": {
      const p = await call("https://api.stripe.com/v1/checkout/sessions",
        { Authorization: bearer(c), "Idempotency-Key": id }, new URLSearchParams({
          mode: "payment", success_url: c.returnUrl, cancel_url: c.returnUrl,
          client_reference_id: id, "line_items[0][price_data][currency]": currency.toLowerCase(),
          "line_items[0][price_data][unit_amount]": String(amount),
          "line_items[0][price_data][product_data][name]": description, "line_items[0][quantity]": "1"
        }));
      return { external: p.id, url: p.url };
    }
    case "crypto": {
      const p = await call(cryptoApi(c) + "createInvoice", cryptoHeaders(c), {
        currency_type: "fiat", fiat: currency, amount: value, description, payload: id,
        expires_in: 3600, allow_comments: false, allow_anonymous: false
      });
      check(p.ok && p.result?.invoice_id, "PROVIDER_UNAVAILABLE", 502);
      return { external: String(p.result.invoice_id), url: p.result.bot_invoice_url };
    }
    case "kofi":
      return { external: id, url: "https://ko-fi.com/" + c.page + "?amount=" + value };
    default: throw new VipError("UNKNOWN_PROVIDER");
  }
}

function payment(orderId, external, amount, currency, receipt = external) {
  check(typeof orderId === "string" && /^[a-f0-9]{32}$/.test(orderId) && external && receipt);
  return { orderId, external: String(external), amount, currency, receipt: String(receipt) };
}

function yooPayment(p) {
  check(p.status === "succeeded" && p.paid === true);
  return payment(p.metadata?.order, p.id, cents(p.amount?.value), p.amount?.currency);
}

function stripePayment(p) {
  check(p.mode === "payment" && p.payment_status === "paid" && p.payment_intent);
  return payment(p.client_reference_id, p.id, p.amount_total, p.currency?.toUpperCase(), p.payment_intent);
}

function cryptoPayment(p) {
  check(p.status === "paid" && p.currency_type === "fiat");
  return payment(p.payload, p.invoice_id, cents(p.amount), p.fiat);
}

async function lookup(order, c, call = request) {
  const id = encodeURIComponent(order.external);
  switch (order.provider) {
    case "yookassa": {
      const p = await call("https://api.yookassa.ru/v3/payments/" + id, { Authorization: basic(c) });
      return p.status === "succeeded" ? yooPayment(p) : null;
    }
    case "stripe": {
      const p = await call("https://api.stripe.com/v1/checkout/sessions/" + id, { Authorization: bearer(c) });
      return p.payment_status === "paid" ? stripePayment(p) : null;
    }
    case "crypto": {
      const p = await call(cryptoApi(c) + "getInvoices", cryptoHeaders(c), { invoice_ids: id });
      check(p.ok && p.result?.items?.length === 1, "PROVIDER_UNAVAILABLE", 502);
      const invoice = p.result.items[0];
      return invoice.status === "paid" ? cryptoPayment(invoice) : null;
    }
    case "kofi": return null;
    default: throw new VipError("UNKNOWN_PROVIDER");
  }
}

async function webhook(provider, c, raw, headers, call = request, now = Date.now()) {
  check(c && Buffer.isBuffer(raw) && raw.length < 512000);
  if (provider === "kofi") {
    const data = JSON.parse(new URLSearchParams(raw.toString()).get("data") || "{}");
    check(equal(data.verification_token, c.verificationToken), "INVALID_TOKEN", 401);
    if (data.type !== "Donation" || data.is_subscription_payment !== false) return null;
    const id = /^KX-([a-f0-9]{32})$/.exec(data.message?.trim())?.[1];
    if (!id) return null;
    return payment(id, id, cents(data.amount), data.currency, data.kofi_transaction_id || null);
  }
  if (provider === "stripe") {
    const parts = (headers["stripe-signature"] || "").split(",");
    const t = parts.find(p => p.startsWith("t="))?.slice(2);
    check(/^\d+$/.test(t) && Math.abs(now / 1000 - Number(t)) <= 300, "STALE_EVENT", 401);
    const signature = mac(c.webhookSecret, Buffer.concat([Buffer.from(t + "."), raw]));
    check(parts.some(p => equal(p, "v1=" + signature)), "INVALID_SIGNATURE", 401);
    const event = JSON.parse(raw);
    if (!["checkout.session.completed", "checkout.session.async_payment_succeeded"].includes(event.type)
        || event.data.object.payment_status !== "paid") return null;
    return stripePayment(event.data.object);
  }
  if (provider === "crypto") {
    const key = crypto.createHash("sha256").update(c.token).digest();
    check(equal(headers["crypto-pay-api-signature"], mac(key, raw)), "INVALID_SIGNATURE", 401);
    const event = JSON.parse(raw);
    return event.update_type === "invoice_paid" ? cryptoPayment(event.payload) : null;
  }
  if (provider === "yookassa") {
    const event = JSON.parse(raw);
    if (event.event !== "payment.succeeded") return null;
    const external = event.object?.id;
    check(typeof external === "string" && /^[a-zA-Z0-9-]{8,64}$/.test(external));
    // YooKassa notifications are unsigned. Only trust a fresh authenticated API response.
    const result = await lookup({ provider, external }, c, call);
    check(result && result.external === external);
    return result;
  }
  throw new VipError("UNKNOWN_PROVIDER");
}

module.exports = { check, VipError, quote, createInvoice, webhook, lookup, validStars, starPrice };
