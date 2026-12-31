// POST /entitlement-admin  { email, action, days?, tier?, plan? }
// Manually grant/revoke web access — founder deals, lifetime perks, comp'd
// accounts, testing. Protected by ADMIN_SECRET (sent as x-admin-secret header).
// action: "grant" (days=null → lifetime), "revoke", "undo-lifetime" or "get".
// "undo-lifetime" is for a refunded Lifetime Premium: it goes back to the paid
// time from before the purchase, or ends access. An ARVIO account that linked
// this billing email holds a copy, which is taken back too.
const { json, options, normalizeEmail, sha256 } = require("./_backend");
const {
  entitlementsStore,
  readEntitlement,
  writeEntitlement,
  evaluateEntitlement,
  buildPaidRecord,
  isLifetime,
  undoLifetime
} = require("./_entitlements");

exports.handler = async (event) => {
  const cors = options(event);
  if (cors) return cors;
  if (event.httpMethod !== "POST") return json(405, { error: "method_not_allowed" });

  const secret = process.env.ADMIN_SECRET || "";
  if (!secret || event.headers["x-admin-secret"] !== secret) {
    return json(401, { error: "unauthorized" });
  }

  let body = {};
  try { body = JSON.parse(event.body || "{}"); } catch { body = {}; }
  const email = normalizeEmail(body.email);
  if (!email) return json(400, { error: "missing_email" });
  const action = String(body.action || "get");

  try {
    const store = entitlementsStore(event);
    const emailHash = sha256(email);
    const existing = await readEntitlement(store, emailHash);

    if (action === "get") {
      return json(200, { email, ...evaluateEntitlement(existing) });
    }
    if (action === "undo-lifetime") {
      if (!isLifetime(existing)) return json(409, { error: "not_lifetime", email, ...evaluateEntitlement(existing) });
      const record = undoLifetime(existing, { event: "admin-lifetime-undone" });
      await writeEntitlement(store, emailHash, record);
      const owner = await store.get(`link-owner/${emailHash}`, { type: "json" }).catch(() => null);
      let linkedAccountUpdated = false;
      if (owner?.accountHash && owner.accountHash !== emailHash) {
        const copy = await readEntitlement(store, owner.accountHash);
        // Only a copy of this purchase; the account may own lifetime itself.
        if (isLifetime(copy) && existing.lifetimePayment && copy.lifetimePayment === existing.lifetimePayment) {
          await writeEntitlement(store, owner.accountHash, { ...record, linkedFrom: copy.linkedFrom, trialUsed: copy.trialUsed === true });
          linkedAccountUpdated = true;
        }
      }
      return json(200, { email, linkedAccountUpdated, ...evaluateEntitlement(record) });
    }
    if (action === "revoke") {
      const cancelled = {
        status: "cancelled",
        expiresAt: new Date().toISOString(),
        lastEvent: "admin-revoked",
        updatedAt: new Date().toISOString()
      };
      // Without linkedFrom: the status check copies an active billing record back over a linked one.
      const { linkedFrom, ...own } = existing || {};
      const record = { ...own, source: existing ? existing.source : "manual", ...cancelled };
      await writeEntitlement(store, emailHash, record);
      // An ARVIO account that linked this billing email holds its own copy.
      const owner = await store.get(`link-owner/${emailHash}`, { type: "json" });
      let linkedAccountUpdated = false;
      if (owner?.accountHash && owner.accountHash !== emailHash) {
        const copy = await readEntitlement(store, owner.accountHash);
        if (copy && normalizeEmail(copy.linkedFrom) === email) {
          await writeEntitlement(store, owner.accountHash, { ...copy, ...cancelled });
          linkedAccountUpdated = true;
        }
      }
      return json(200, { email, linkedAccountUpdated, ...evaluateEntitlement(record) });
    }
    if (action === "grant") {
      const days = body.days === null || body.days === undefined ? null : Number(body.days);
      // An admin grant sets the access window from now (it does not stack on
      // remaining time the way payments do).
      const record = buildPaidRecord(existing ? { ...existing, status: "admin-reset", expiresAt: undefined } : null, {
        source: body.source || "manual",
        tier: body.tier || null,
        days,
        plan: body.plan || (days === null ? "lifetime" : undefined),
        event: "admin-granted"
      });
      await writeEntitlement(store, emailHash, record);
      return json(200, { email, ...evaluateEntitlement(record) });
    }
    return json(400, { error: "unknown_action" });
  } catch (error) {
    console.error("entitlement-admin failed", error);
    return json(500, { error: "entitlement_admin_failed", message: error.message });
  }
};
