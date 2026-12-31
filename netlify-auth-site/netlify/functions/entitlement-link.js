// POST /entitlement-link { kofiEmail, code? }. Different billing emails require
// a short-lived ownership challenge before an active membership can be linked.
// For users whose Ko-fi/PayPal email differs from their ARVIO account email:
// copy an ACTIVE entitlement found under the Ko-fi email onto the signed-in
// account's email. Auth: the account's ARVIO access token (so a user can only
// attach an entitlement TO their own account). We only copy if the Ko-fi email
// actually has a live paid entitlement — no way to fabricate access.
const { randomInt, timingSafeEqual } = require("node:crypto");

// An 8-digit code is easy to type on a phone or TV remote. Each emailed code
// allows MAX_ATTEMPTS guesses, counted with atomic slots so parallel requests
// cannot exceed it; codes are mailed at most once per five minutes per account
// and per billing email. Codes from emails sent before the switch (16 hex
// characters) keep working until they expire.
const MAX_ATTEMPTS = 5;
function normalizeCode(value) {
  const raw = String(value || "").trim().toLowerCase().replace(/[\s-]/g, "");
  return /^\d{8}$/.test(raw) || /^[a-f0-9]{16}$/.test(raw) ? raw : null;
}
const { json, options, parseBody, resolveIdentity, normalizeEmail, sha256, privacyHash, sendTransactionalEmail } = require("./_backend");
const { recordPremiumEvent } = require("./_premium-funnel");
const {
  entitlementsStore,
  readEntitlement,
  writeEntitlement,
  evaluateEntitlement
} = require("./_entitlements");

// Strong reads need the uncached edge URL, which Lambda-compatible functions
// do not always receive. Fall back to a normal read like _entitlements does;
// without this every link request failed with 503 before a code was mailed.
async function readJson(store, key) {
  try {
    return await store.get(key, { type: "json", consistency: "strong" });
  } catch (error) {
    if (String(error?.message || "").includes("uncachedEdgeURL")) return store.get(key, { type: "json" });
    if (error?.status === 404 || error?.name === "BlobNotFoundError") return null;
    throw error;
  }
}

exports.handler = async (event) => {
  const cors = options(event);
  if (cors) return cors;
  if (event.httpMethod !== "POST") return json(405, { error: "method_not_allowed" });

  let identity;
  try {
    identity = await resolveIdentity(event);
  } catch (error) {
    return json(401, { error: "unauthorized", message: error.message });
  }

  const accountEmail = normalizeEmail(identity.email);
  if (!accountEmail) return json(400, { error: "no_email_on_account" });

  let body = {};
  try { body = parseBody(event); } catch { body = {}; }
  if (!body || typeof body !== "object" || Array.isArray(body)) body = {};
  const kofiEmail = normalizeEmail(body.kofiEmail);
  if (!kofiEmail || kofiEmail.length > 254 || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(kofiEmail)) return json(400, { error: "missing_kofi_email" });

  try {
    const store = entitlementsStore(event);
    const accountHash = sha256(accountEmail);

    // Same email → nothing to link; the webhook already targets this account.
    if (kofiEmail === accountEmail) {
      const current = evaluateEntitlement(await readEntitlement(store, accountHash));
      return json(200, { ...current, linked: false, note: "emails_match" });
    }

    const kofiHash = sha256(kofiEmail);
    const proofKey = `link-proof/${accountHash}/${kofiHash}`;
    const proof = await readJson(store, proofKey);
    const code = normalizeCode(body.code);
    if (!String(body.code || "").trim()) {
      const accountSlot = `link-mail-account/${accountHash}/${Math.floor(Date.now() / 300_000)}`;
      const accountClaim = await store.setJSON(accountSlot, { at: Date.now() }, { onlyIfNew: true });
      if (!accountClaim.modified) return json(429, { error: "Please wait five minutes before requesting another code." });
      // Atomic per-address time bucket prevents repeated requests from sending
      // email concurrently. The response does not reveal subscription status.
      const slot = `link-mail/${kofiHash}/${Math.floor(Date.now() / 300_000)}`;
      const claimed = await store.setJSON(slot, { at: Date.now() }, { onlyIfNew: true });
      if (!claimed.modified) return json(429, { error: "Please wait five minutes before requesting another code." });
      const generated = String(randomInt(0, 100_000_000)).padStart(8, "0");
      const shown = `${generated.slice(0, 4)} ${generated.slice(4)}`;
      await store.setJSON(proofKey, { digest: sha256(generated), expiresAt: Date.now() + 15 * 60_000, id: `${Date.now()}-${randomInt(0, 1e9)}` });
      await sendTransactionalEmail(kofiEmail, "Verify your ARVIO Premium email",
        `Your verification code is ${shown}. It expires in 15 minutes. Only enter this in ARVIO if you requested to link this billing email. Do not share it.`,
        `<p>Your ARVIO Premium verification code:</p><p><strong style="font-size:22px;letter-spacing:2px">${shown}</strong></p><p>Expires in 15 minutes. Only enter this in ARVIO if you requested it. Do not share it.</p>`);
      return json(202, { verificationRequired: true });
    }
    if (!code || !proof?.digest || proof.expiresAt < Date.now()) {
      return json(400, { error: "Invalid or expired verification code." });
    }
    // Claim one of this code's guesses before comparing it.
    let attempt = -1;
    for (let index = 0; index < MAX_ATTEMPTS && attempt < 0; index++) {
      const slot = await store.setJSON(`link-try/${accountHash}/${kofiHash}/${proof.id ?? proof.digest}/${index}`, { at: Date.now() }, { onlyIfNew: true });
      if (slot.modified) attempt = index;
    }
    if (attempt < 0) {
      await store.delete(proofKey);
      return json(429, { error: "Too many attempts. Request a new code." });
    }
    if (!timingSafeEqual(Buffer.from(sha256(code)), Buffer.from(proof.digest))) {
      return json(400, { error: "Invalid or expired verification code." });
    }
    const kofiRecord = await readEntitlement(store, kofiHash);
    const kofiState = evaluateEntitlement(kofiRecord);
    // A copy made by an earlier link is not a payment: linking from it would pass one membership on and on.
    if (!kofiState.entitled || kofiState.reason === "trial" || kofiRecord.linkedFrom) {
      return json(404, { error: "no_active_entitlement_for_kofi_email" });
    }

    // A paid billing identity can belong to only one ARVIO account. Conditional
    // creation prevents simultaneous verified links from claiming it twice.
    const ownerKey = `link-owner/${kofiHash}`;
    const claimed = await store.setJSON(ownerKey, { accountHash }, { onlyIfNew: true });
    if (!claimed.modified) {
      const owner = await readJson(store, ownerKey);
      if (owner?.accountHash !== accountHash) return json(409, { error: "This membership is already linked to another account. Contact support to transfer it." });
    }

    // Merge the paid entitlement onto the account email. Keep whichever record
    // is already richer (e.g. don't downgrade a lifetime).
    const existing = await readEntitlement(store, accountHash);
    const merged = {
      ...kofiRecord,
      linkedFrom: kofiEmail,
      updatedAt: new Date().toISOString()
    };
    // Preserve an existing later expiry / lifetime on the account.
    if (existing) {
      const existingExp = existing.expiresAt ? Date.parse(existing.expiresAt) : Infinity;
      const kofiExp = kofiRecord.expiresAt ? Date.parse(kofiRecord.expiresAt) : Infinity;
      const existingState = evaluateEntitlement(existing);
      if (existingState.entitled && existingState.reason !== "trial" && existingExp >= kofiExp) {
        merged.expiresAt = existing.expiresAt;
        merged.source = existing.source;
        merged.tier = existing.tier;
        merged.plan = existing.plan || null;
        merged.regional = existing.regional === true;
        // Whose lifetime purchase this is, so refunding one never ends another.
        merged.lifetimePayment = existing.lifetimePayment;
        merged.beforeLifetime = existing.beforeLifetime;
      }
      merged.trialUsed = existing.trialUsed === true || kofiRecord.trialUsed === true;
    }
    await writeEntitlement(store, accountHash, merged);
    await store.delete(proofKey);
    await recordPremiumEvent(event, {
      email: accountEmail,
      eventName: "billing_email_verified",
      metadata: { billing_key: privacyHash("premium-funnel-account", kofiEmail) }
    }).catch(() => console.error("Verified billing analytics temporarily unavailable"));
    return json(200, { ...evaluateEntitlement(merged), linked: true });
  } catch (error) {
    console.error("entitlement-link failed", { name: error.name, message: String(error?.message || "").slice(0, 200) });
    return json(503, { error: "Membership linking is temporarily unavailable. Please try again." });
  }
};
