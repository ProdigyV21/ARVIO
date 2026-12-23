// Netlify only bundles packages a modern function imports itself; the CommonJS
// helpers below require() these two.
import "@netlify/blobs";
import "pg";
import store from "./_discord-premium-store.js";
import badge from "./_discord-premium.js";

const { SITE, badgeCookie, eligibleForDiscordBadge, setDiscordBadge } = badge;

function finish(status) {
  return new Response(null, {
    status: 303,
    headers: {
      Location: SITE + "/?discord_badge=" + status,
      "Cache-Control": "no-store",
      "Referrer-Policy": "no-referrer",
      "Set-Cookie": badgeCookie(null)
    }
  });
}

// A modern function for the same reason as discord-premium-reconcile: it
// writes the link to the database.
export default async (request) => {
  if (request.method !== "GET") return new Response(null, { status: 405 });
  if (!badge.discordBadgeConfigured()) return finish("error");

  const params = new URL(request.url).searchParams;
  const code = params.get("code");
  const bound = badge.readState(params.get("state"), request.headers.get("cookie"));
  if (!bound || !code || code.length > 512) return finish("error");

  try {
    const { emailHash, accountId } = bound;
    if ((await eligibleForDiscordBadge(null, emailHash, accountId)) !== true) return finish("inactive");
    const discordId = await badge.discordIdentity(code);
    return finish(await store.claimDiscordBadge({
      event: null, emailHash, accountId, discordId, eligibleForDiscordBadge, setDiscordBadge
    }));
  } catch (error) {
    console.error("Discord Premium badge callback failed", badge.failureDetails(error));
    return finish("error");
  }
};
