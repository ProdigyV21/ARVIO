// Netlify only bundles packages a modern function imports itself; the CommonJS
// helpers below require() these two.
import "@netlify/blobs";
import "pg";
import store from "./_discord-premium-store.js";
import badge from "./_discord-premium.js";

// Runs every 15 minutes (schedule in netlify.toml). This must stay a modern
// function: Netlify does not give Lambda-compatible handlers NETLIFY_DB_URL.
export default async () => {
  if (!badge.discordBadgeConfigured()) return Response.json({ skipped: "not_configured" });
  try {
    const totals = await store.reconcileDiscordBadges({
      event: null,
      eligibleForDiscordBadge: badge.eligibleForDiscordBadge,
      setDiscordBadge: badge.setDiscordBadge
    });
    console.log("Discord Premium role sync finished", totals);
    if (totals.retry) console.warn("Discord Premium role sync has pending retries", { count: totals.retry });
    return Response.json(totals);
  } catch (error) {
    console.error("Discord Premium role sync could not run", badge.failureDetails(error));
    return Response.json({ error: "discord_role_sync_failed" }, { status: 500 });
  }
};
