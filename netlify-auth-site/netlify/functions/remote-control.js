// POST /remote-control { action } for the cloud remote on ARVIO Web (see _remote.js):
//   ticket                  -> { url, ticket, expiresAt }        Premium account
//   guests                  -> { guests }                        signed-in account
//   invite { name, hours }  -> { id, name, expiresAt, link }     Premium account
//   revoke { id }           -> { ok }                            signed-in account
//   guest { link }          -> { url, ticket, expiresAt }        nobody signed in; the link is the proof
const { json, options, parseBody, resolveIdentity } = require("./_backend");
const { ownerTicket, listGuests, inviteGuest, revokeGuest, guestTicket } = require("./_remote");

exports.handler = async (event) => {
  const cors = options(event);
  if (cors) return cors;
  if (event.httpMethod !== "POST") return json(405, { error: "method_not_allowed" });
  let body;
  try { body = parseBody(event) || {}; } catch { return json(400, { error: "invalid_body" }); }
  try {
    if (body.action === "guest") {
      const ticket = await guestTicket(event, body.link);
      return ticket ? json(200, ticket) : json(403, { error: "link_ended" });
    }
    let identity;
    try { identity = await resolveIdentity(event); } catch (error) {
      // Only a 401 means the session is over; storage that does not answer is a 503.
      return json(error.statusCode || 401, { error: "unauthorized", message: error.message });
    }
    if (!identity.email) return json(400, { error: "no_email_on_account" });
    if (body.action === "ticket") {
      const ticket = await ownerTicket(event, identity);
      return ticket ? json(200, ticket) : json(403, { error: "premium_required" });
    }
    if (body.action === "guests") return json(200, { guests: await listGuests(event, identity) });
    if (body.action === "invite") {
      const invite = await inviteGuest(event, identity, body);
      return json(!invite.error ? 200 : invite.error === "premium_required" ? 403 : 400, invite);
    }
    if (body.action === "revoke") return (await revokeGuest(event, identity, body.id)) ? json(200, { ok: true }) : json(400, { error: "invalid_id" });
    return json(400, { error: "unknown_action" });
  } catch (error) {
    console.error("remote-control failed", error && error.message);
    return json(500, { error: "remote_unavailable" });
  }
};
