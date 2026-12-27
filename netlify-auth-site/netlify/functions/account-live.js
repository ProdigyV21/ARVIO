// GET /account-live -> { enabled, url, ticket, expiresAt }
//
// The address and ticket for a device's live sync channel (see _live.js). A ticket lasts a week,
// so a device asks about once a week, not on every connection.
const { json, options, resolveIdentity } = require("./_backend");
const { issueLiveTicket } = require("./_live");

exports.handler = async (event) => {
  const cors = options(event);
  if (cors) return cors;
  if (event.httpMethod !== "GET" && event.httpMethod !== "POST") return json(405, { error: "method_not_allowed" });
  let identity;
  try {
    identity = await resolveIdentity(event);
  } catch (error) {
    return json(401, { error: "unauthorized", message: error.message });
  }
  try {
    return json(200, await issueLiveTicket(event, identity));
  } catch (error) {
    console.error("account-live failed", error && error.message);
    return json(500, { error: "live_unavailable" });
  }
};
