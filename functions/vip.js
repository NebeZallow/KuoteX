"use strict";

const { createHash, randomBytes } = require("node:crypto");
const { check, VipError, quote, createInvoice, webhook, lookup, validStars } = require("./vip-providers");

const hash = s => createHash("sha256").update(s).digest("hex");
const validId = id => typeof id === "string" && /^[a-f0-9]{32}$/.test(id);
const monthsAllowed = [1, 3, 6, 12, 24];
const maxBalance = 100000000;

function creditedBalance(user, quantity) {
  check(Number.isSafeInteger(user.balance) && user.balance >= 0, "BALANCE_INVALID", 409);
  check(user.balance + quantity <= maxBalance, "BALANCE_LIMIT", 409);
  return user.balance + quantity;
}

function addMonths(base, months) {
  const date = new Date(base);
  const day = date.getUTCDate();
  date.setUTCDate(1);
  date.setUTCMonth(date.getUTCMonth() + months);
  const end = new Date(date);
  end.setUTCMonth(end.getUTCMonth() + 1, 0);
  date.setUTCDate(Math.min(day, end.getUTCDate()));
  return date.getTime();
}

function vipService(db, config, call, clock = Date.now) {
  const orders = db.collection("vipOrders");
  const users = db.collection("users");

  async function settle(provider, payment) {
    const ref = orders.doc(payment.orderId);
    const receipt = db.collection("vipReceipts").doc(hash(provider + ":" + payment.receipt));
    return db.runTransaction(async tx => {
      const order = (await tx.get(ref)).data();
      const isStars = order?.product === "stars";
      check(order && order.provider === provider && order.external === payment.external &&
        order.currency === payment.currency && order.amount === payment.amount &&
        (isStars ? validStars(order.stars) && order.months === undefined :
          (order.product === undefined || order.product === "vip") && monthsAllowed.includes(order.months)),
        "ORDER_MISMATCH", 409);
      if (order.status === "paid") {
        check(order.receipt === payment.receipt, "DUPLICATE_PAYMENT", 409);
        return order;
      }
      check(order.status === "pending" && !(await tx.get(receipt)).exists, "DUPLICATE_PAYMENT", 409);
      const userRef = users.doc(order.recipient);
      const user = (await tx.get(userRef)).data();
      check(user, "PROFILE_MISSING", 409);
      const now = clock();
      const patch = { status: "paid", paidAt: now, receipt: payment.receipt };
      if (isStars) {
        const balance = creditedBalance(user, order.stars);
        tx.update(userRef, { balance, updated_at: now });
        tx.create(db.collection("ledger_transactions").doc("stars_" + order.id), {
          type: "BALANCE_TOPUP", status: "COMMITTED", amount: order.stars, fee: 0,
          idempotency_key: order.id, created_at: now,
          from_user_id: order.uid === order.recipient ? "system_kuotex_stars" : order.uid,
          to_user_id: order.recipient,
          // A recipient can read this document. Keep the payer's currency and payment method private.
          metadata: order.uid !== order.recipient ? { gift: true, order_id: order.id } :
            { provider, currency: order.currency, paid_minor: order.amount, order_id: order.id, gift: false }
        });
        tx.delete(users.doc(order.uid).collection("starInvoices").doc(order.id));
      } else {
        const lifetime = user.vip_status && user.vip_expiration === 0;
        const base = user.vip_status ? Math.max(now, user.vip_expiration || 0) : now;
        patch.expires = lifetime ? 0 : addMonths(base, order.months);
        const votes = Math.min(1000, (user.available_boost_votes || 0) + order.months * 4);
        tx.update(userRef, { vip_status: true, vip_expiration: patch.expires, available_boost_votes: votes, updated_at: now });
      }
      tx.create(receipt, { order: order.id, provider, paidAt: now });
      tx.update(ref, patch);
      return { ...order, ...patch };
    });
  }

  async function checkout(uid, body, product = "vip") {
    const { months, provider, key, stars } = body;
    const isStars = product === "stars";
    check(typeof provider === "string" && validId(key));
    if (isStars) check(validStars(stars) && months === undefined, "INVALID_QUANTITY");
    else check(product === "vip" && monthsAllowed.includes(months) && stars === undefined);
    const recipient = body.recipient ?? uid;
    check(typeof recipient === "string" && /^[a-zA-Z0-9_-]{1,128}$/.test(recipient));
    const price = quote(provider, config, months, stars);
    // Keep existing VIP request IDs stable across the upgrade.
    const requestParts = isStars ? ["stars", uid, key] : [uid, recipient, key, provider, months];
    const request = db.collection("vipRequests").doc(hash(JSON.stringify(requestParts)));
    const limit = db.collection("vipLimits").doc(uid);
    const order = await db.runTransaction(async tx => {
      const existing = (await tx.get(request)).data();
      const now = clock();
      if (existing) {
        const previous = (await tx.get(orders.doc(existing.id))).data();
        if (isStars) check(previous?.product === "stars" && previous.stars === stars &&
          previous.provider === provider && previous.recipient === recipient, "REQUEST_CONFLICT", 409);
        check(previous.status !== "creating", "IN_PROGRESS", 409);
        check(previous.status === "paid" || previous.createdAt + 3600000 > now, "EXPIRED", 409);
        return previous;
      }
      const user = (await tx.get(users.doc(recipient))).data();
      check(user, "PROFILE_MISSING", 409);
      if (isStars) {
        if (recipient !== uid) {
          check((await tx.get(users.doc(uid))).exists, "PROFILE_MISSING", 409);
          // Do not disclose whether a gift recipient is close to the balance limit.
          check(Number.isSafeInteger(user.balance) && user.balance >= 0 &&
            user.balance + stars <= maxBalance, "RECIPIENT_UNAVAILABLE", 409);
        } else creditedBalance(user, stars);
      } else check(!(user.vip_status && user.vip_expiration === 0), "LIFETIME", 409);
      const last = (await tx.get(limit)).data();
      check(!last || now - last.time >= 3000, "RATE_LIMITED", 429);
      const id = randomBytes(16).toString("hex");
      const item = isStars ? { product, stars } : { months };
      const value = { id, uid, recipient, provider, ...item, ...price, createdAt: now, status: "creating" };
      tx.set(limit, { time: now });
      tx.create(request, { id });
      tx.create(orders.doc(id), value);
      return value;
    });
    if (order.status !== "creating") return order;
    try {
      const invoice = await createInvoice(order, config[provider], call);
      check(invoice.external && typeof invoice.url === "string" && new URL(invoice.url).protocol === "https:",
        "PROVIDER_UNAVAILABLE", 502);
      const patch = { ...invoice, status: "pending" };
      if (isStars) {
        const batch = db.batch();
        batch.update(orders.doc(order.id), patch);
        batch.set(users.doc(uid).collection("starInvoices").doc(order.id), {
          provider, stars, recipient, amount: order.amount, currency: order.currency, createdAt: order.createdAt
        });
        await batch.commit();
      } else await orders.doc(order.id).update(patch);
      return { ...order, ...patch };
    } catch (error) {
      // No checkout link has been returned. Let the client retry with a new request.
      await request.delete();
      throw error;
    }
  }

  async function status(uid, id, product = "vip") {
    check(validId(id));
    const order = (await orders.doc(id).get()).data();
    check(order && order.uid === uid && (order.product ?? "vip") === product, "ORDER_NOT_FOUND", 404);
    if (order.status !== "pending") return order;
    const payment = await lookup(order, config[order.provider], call);
    if (!payment) return order;
    check(payment.orderId === id);
    return settle(order.provider, payment);
  }
  return { checkout, status, settle };
}

function handler(db, auth, secret) {
  return async (req, res) => {
    res.set("Cache-Control", "no-store");
    try {
      check(req.method === "POST");
      const config = secret.value();
      const service = vipService(db, config);
      const hook = /^\/webhook\/(stripe|crypto|yookassa|kofi)$/.exec(req.path);
      if (hook) {
        const provider = hook[1];
        const payment = await webhook(provider, config[provider], req.rawBody, req.headers);
        if (payment) await service.settle(provider, payment);
        return res.status(200).json({ ok: true });
      }
      check(req.is("application/json") && req.rawBody?.length <= 2048 &&
        ["/checkout", "/status", "/stars/checkout", "/stars/status"].includes(req.path));
      const token = req.get("authorization")?.match(/^Bearer (\S+)$/i)?.[1];
      const user = token && await auth.verifyIdToken(token, true).catch(() => null);
      check(user?.uid && user.firebase?.sign_in_provider !== "anonymous", "AUTH_REQUIRED", 401);
      check(req.body && typeof req.body === "object" && !Array.isArray(req.body));
      const product = req.path.startsWith("/stars/") ? "stars" : "vip";
      const order = req.path.endsWith("/checkout") ? await service.checkout(user.uid, req.body, product) :
        await service.status(user.uid, req.body.id, product);
      const { id, status, amount, currency, provider, months, stars, url, expires, recipient, createdAt } = order;
      check(status === "pending" || status === "paid", "IN_PROGRESS", 409);
      return res.json({ id, status, amount, currency, provider, months, stars, url, expires, createdAt,
        expired: status === "pending" && Date.now() >= createdAt + 3600000,
        giftTo: recipient === user.uid ? null : recipient });
    } catch (e) {
      if (e instanceof VipError) return res.status(e.status).json({ error: e.message });
      if (e instanceof SyntaxError) return res.status(400).json({ error: "INVALID_JSON" });
      return res.status(503).json({ error: "UNAVAILABLE" });
    }
  };
}

module.exports = { vipService, addMonths, handler };
