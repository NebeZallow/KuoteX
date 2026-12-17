"use strict";

const { createPhoneChange, PhoneError } = require("./phone-change");
const { createDelivery } = require("./delivery");

function createPhoneHandler(db, auth, settingsProvider) {
  return async function handle(req, res) {
    res.set("Cache-Control", "no-store");
    if (req.method !== "POST" || !req.is("application/json") || req.rawBody?.length > 2048) {
      return res.status(400).json({ error: "INVALID_REQUEST" });
    }
    const token = req.get("authorization")?.match(/^Bearer ([^\s]+)$/i)?.[1];
    let identity;
    try {
      if (token) identity = await auth.verifyIdToken(token, true);
    } catch {
      // Avoid returning Firebase diagnostics or token contents.
    }
    if (!identity?.uid || identity.firebase?.sign_in_provider === "anonymous") {
      return res.status(401).json({ error: "AUTH_REQUIRED" });
    }
    try {
      const settings = settingsProvider();
      const change = createPhoneChange({
        auth, db, key: settings.otpKey,
        deliver: createDelivery(settings)
      });
      return res.json(await change(identity.uid, req.body));
    } catch (error) {
      if (error instanceof PhoneError) {
        const status = { RATE_LIMITED: 429, DELIVERY_FAILED: 502, METHOD_UNAVAILABLE: 503, AUTH_REQUIRED: 401 };
        return res.status(status[error.code] || 400).json({ error: error.code, retrySeconds: error.retrySeconds });
      }
      return res.status(503).json({ error: "UNAVAILABLE" });
    }
  };
}

module.exports = { createPhoneHandler };
