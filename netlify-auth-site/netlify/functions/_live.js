// Live sync: tells an account's other devices that its document was just saved.
//
// Devices keep one WebSocket open to the resolver worker (resolver-worker/src/accountLive.ts).
// This site hands out the ticket for it (account-live) and pings the worker after a save; the
// ping says only "changed, revision X", never what changed. Both are signed with the key of the
// Premium stream tickets, but start with their own word, so neither can stand in for the other.
//
//   ticket: live1.<expiry>.<account tag>.<key id>.<signature>   (device -> worker)
//   ping:   ping1.<expiry>.<account tag>.<key id>.<signature>   (this site -> worker)
//
// The channel is an extra: every failure here is logged and ignored, and devices then find the
// change with their slower revision check.
const { connectLambda, getStore } = require("@netlify/blobs");
const { privacyHash } = require("./_backend");
const { streamKeysStore, signText } = require("./_stream-keys");

const TICKET_TTL_SECONDS = 7 * 24 * 60 * 60;
const PING_TTL_SECONDS = 60;
const PING_TIMEOUT_MS = 1500;
const MARKER_REFRESH_MS = 24 * 60 * 60 * 1000;
// Accounts seen with a live device by this instance, so a busy account costs one marker read.
const recentlyLive = new Map();
const RECENT_MS = 10 * 60 * 1000;

const liveUrl = () => (process.env.LIVE_SYNC_URL || "https://resolve.arvio.tv/live").replace(/\/+$/, "");
const liveEnabled = () => String(process.env.LIVE_SYNC || "").trim().toLowerCase() !== "off";
const accountTag = (identity) => privacyHash("live-sync", identity.supabaseUserId).slice(0, 32);

function markerStore(event) {
  connectLambda(event);
  return getStore("live-accounts");
}

async function signed(event, word, tag, ttlSeconds) {
  const expiry = Math.floor(Date.now() / 1000) + ttlSeconds;
  return { token: await signText(streamKeysStore(event), (kid) => `${word}.${expiry}.${tag}.${kid}`), expiry };
}

/** What a device needs to open its live channel, or `{ enabled: false }` when it is switched off. */
async function issueLiveTicket(event, identity) {
  if (!liveEnabled()) return { enabled: false };
  const tag = accountTag(identity);
  const { token, expiry } = await signed(event, "live1", tag, TICKET_TTL_SECONDS);
  // Saves of accounts without a single live device need no ping (see notifyAccountChanged).
  const store = markerStore(event);
  const marker = await store.get(tag, { type: "json" }).catch(() => null);
  if (!marker || Date.now() - Number(marker.at || 0) > MARKER_REFRESH_MS) await store.setJSON(tag, { at: Date.now() });
  return { enabled: true, url: liveUrl().replace(/^http/, "ws"), ticket: token, expiresAt: new Date(expiry * 1000).toISOString() };
}

async function hasLiveDevice(event, tag) {
  if (Date.now() - (recentlyLive.get(tag) || 0) < RECENT_MS) return true;
  const marker = await markerStore(event).get(tag, { type: "json" });
  const live = Boolean(marker) && Date.now() - Number(marker.at || 0) < (TICKET_TTL_SECONDS * 1000) + MARKER_REFRESH_MS;
  if (live) {
    if (recentlyLive.size > 5000) recentlyLive.clear();
    recentlyLive.set(tag, Date.now());
  }
  return live;
}

const shortText = (value) => (typeof value === "string" && /^[\w-]{1,64}$/.test(value) ? value : null);

/**
 * `origin` is the saving device's own id for this run, so it can skip its own ping. `peers` is how
 * many other devices it sees on the channel: with none there is nobody to tell.
 */
async function notifyAccountChanged(event, identity, { revision, origin, peers, kind = "account" } = {}) {
  if (!liveEnabled() || peers === 0) return false;
  try {
    const tag = accountTag(identity);
    if (!(await hasLiveDevice(event, tag))) return false;
    const { token } = await signed(event, "ping1", tag, PING_TTL_SECONDS);
    const response = await fetch(`${liveUrl()}/changed`, {
      method: "POST",
      headers: { "content-type": "application/json", authorization: `Bearer ${token}` },
      body: JSON.stringify({ revision: revision || null, origin: shortText(origin), kind }),
      signal: AbortSignal.timeout(PING_TIMEOUT_MS)
    });
    if (!response.ok) console.warn("live sync ping refused", response.status);
    return response.ok;
  } catch (error) {
    console.warn("live sync ping failed", error && error.message);
    return false;
  }
}

module.exports = { issueLiveTicket, notifyAccountChanged, accountTag, _reset: () => recentlyLive.clear() };
