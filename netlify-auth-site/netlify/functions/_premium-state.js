// Whether an account has Premium right now: bought by itself, linked from another
// billing email, or managed by a Partner. `record` is the personal membership, if that is what counts.
const { normalizeEmail, sha256 } = require("./_backend");
const { entitlementsStore, readEntitlement, evaluateEntitlement } = require("./_entitlements");
const { partnerEntitlement } = require("./_partner-entitlement");

async function premiumState(event, identity) {
  const store = entitlementsStore(event);
  let record = await readEntitlement(store, sha256(normalizeEmail(identity.email)));
  let state = evaluateEntitlement(record);
  if (!state.entitled && record && record.linkedFrom) {
    record = await readEntitlement(store, sha256(normalizeEmail(record.linkedFrom)));
    state = evaluateEntitlement(record);
  }
  if (!state.entitled) {
    record = null;
    state = await partnerEntitlement(identity) || state;
  }
  return { state, record };
}

module.exports = { premiumState };
