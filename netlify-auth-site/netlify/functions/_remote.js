// Cloud remote: who may send commands to an account's TVs through the relay
// (resolver-worker/src/remoteRelay.ts), and the guest links an owner hands out.
//
//   owner ticket: remote1.<expiry>.<account tag>.<key id>.<signature>
//   guest ticket: guest1.<expiry>.<account tag>.<guest id>.<key id>.<signature>
//
// Tickets last minutes and Premium is checked for each one, so a membership that ends or a link that
// is revoked stops working by itself. TVs need no ticket from here: they join with the live sync
// ticket every signed-in device has, which cannot send commands.
const crypto = require("crypto");
const { getStore } = require("@netlify/blobs");
const { sha256, connectWithStrongReads, getJSONOrNull } = require("./_backend");
const { accountTag } = require("./_live");
const { premiumState } = require("./_premium-state");
const { streamKeysStore, signText } = require("./_stream-keys");

const TICKET_TTL_SECONDS = 5 * 60;
const MAX_GUESTS = 10;
const MAX_GUEST_HOURS = 7 * 24;
const LINK = /^([0-9a-f]{32})\.([\w-]{22})\.([\w-]{43})$/;

const relayUrl = () => (process.env.LIVE_SYNC_URL || "https://resolve.arvio.tv/live").replace(/\/live\/*$/, "/remote/control").replace(/^http/, "ws");

function guestStore(event) {
  connectWithStrongReads(event);
  return getStore("remote-guests");
}

async function sign(event, textFor) {
  const expiry = Math.floor(Date.now() / 1000) + TICKET_TTL_SECONDS;
  return { url: relayUrl(), ticket: await signText(streamKeysStore(event), (kid) => textFor(expiry, kid)), expiresAt: new Date(expiry * 1000).toISOString() };
}

const hasPremium = async (event, identity) => (await premiumState(event, identity)).state.entitled === true;

/** Null without Premium. */
async function ownerTicket(event, identity) {
  if (!(await hasPremium(event, identity))) return null;
  const tag = accountTag(identity);
  return sign(event, (expiry, kid) => `remote1.${expiry}.${tag}.${kid}`);
}

async function listGuests(event, identity) {
  const store = guestStore(event);
  const { blobs } = await store.list({ prefix: `${accountTag(identity)}/` });
  const guests = await Promise.all(blobs.map(async ({ key }) => {
    const guest = await getJSONOrNull(store, key);
    if (!guest) return null;
    if (Date.parse(guest.expiresAt) > Date.now()) return { id: guest.id, name: guest.name, expiresAt: guest.expiresAt };
    await store.delete(key).catch(() => {});
    return null;
  }));
  return guests.filter(Boolean).sort((a, b) => a.expiresAt.localeCompare(b.expiresAt));
}

/** The link's secret is returned once; only its hash is kept. */
async function inviteGuest(event, identity, { name, hours }) {
  const duration = Number(hours);
  if (!Number.isInteger(duration) || duration < 1 || duration > MAX_GUEST_HOURS) return { error: "invalid_duration" };
  if (!(await hasPremium(event, identity))) return { error: "premium_required" };
  if ((await listGuests(event, identity)).length >= MAX_GUESTS) return { error: "too_many_guests" };
  const tag = accountTag(identity);
  const id = crypto.randomBytes(16).toString("base64url");
  const secret = crypto.randomBytes(32).toString("base64url");
  const guest = {
    id,
    name: String(name || "").replace(/[\p{C}\p{Zl}\p{Zp}]/gu, "").trim().slice(0, 40),
    secretHash: sha256(secret),
    // Whose Premium is checked each time the guest comes back.
    owner: { supabaseUserId: identity.supabaseUserId, email: identity.email },
    expiresAt: new Date(Date.now() + duration * 60 * 60 * 1000).toISOString()
  };
  await guestStore(event).setJSON(`${tag}/${id}`, guest);
  return { id, name: guest.name, expiresAt: guest.expiresAt, link: `${tag}.${id}.${secret}` };
}

async function revokeGuest(event, identity, id) {
  if (!/^[\w-]{22}$/.test(String(id || ""))) return false;
  await guestStore(event).delete(`${accountTag(identity)}/${id}`);
  return true;
}

/** Null for a link that is wrong, expired or revoked, or whose owner no longer has Premium. */
async function guestTicket(event, link) {
  const [, tag, id, secret] = LINK.exec(String(link || "")) || [];
  if (!tag) return null;
  // Past the cache: there a link that was taken back lives on for up to a minute.
  const guest = await getJSONOrNull(guestStore(event), `${tag}/${id}`);
  if (!guest || !(Date.parse(guest.expiresAt) > Date.now())) return null;
  if (!crypto.timingSafeEqual(Buffer.from(sha256(secret)), Buffer.from(guest.secretHash))) return null;
  if (!(await hasPremium(event, guest.owner))) return null;
  return sign(event, (expiry, kid) => `guest1.${expiry}.${tag}.${id}.${kid}`);
}

module.exports = { ownerTicket, listGuests, inviteGuest, revokeGuest, guestTicket, TICKET_TTL_SECONDS, MAX_GUESTS };
