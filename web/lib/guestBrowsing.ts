// Guest browsing on hosted ARVIO Web: a visitor without an account can look
// around Home, Search and title pages (public catalogue metadata only). Pressing
// Play asks for an account and Premium; nothing plays without both.
//
// Browsers that were ever signed in to an account keep the sign-in screen:
// their cached profiles and rows belong to that account and must not show to
// whoever opens the browser next.
import { config } from "./config";
import { loadStored } from "./storage";
import type { MediaItem, NavSection } from "./types";

const PROFILES_OWNER_KEY = "arvio.web.profilesOwner";

/** Sections a guest can open. Everything else needs the visitor's own account or sources. */
export const GUEST_SECTIONS: readonly NavSection[] = ["home", "search"];

export function guestBrowsingAvailable(signedIn: boolean): boolean {
  if (signedIn || config.selfHosted || !config.paywallEnabled || typeof window === "undefined") return false;
  // Returning from the auth portal: the session is about to be adopted.
  if ((window.location.hash || "").includes("access_token=")) return false;
  const owner = loadStored<string | null>(PROFILES_OWNER_KEY, null);
  return !(typeof owner === "string" && owner.trim());
}

/**
 * Prepare the URL the auth portal returns to: the title the guest was on (a
 * validated title link, see partnerLinks) and, when a plan was picked, the
 * bounded Premium selection that opens the payment step after sign-in.
 */
export function prepareGuestSignIn(item: Pick<MediaItem, "id" | "mediaType"> | null, plan?: "monthly" | "yearly", now = Date.now()) {
  if (typeof window === "undefined") return;
  try {
    const url = new URL(window.location.href);
    for (const key of ["open", "imdb", "type", "id", "season", "episode", "premium_plan", "premium_intent_at"]) url.searchParams.delete(key);
    const id = Number(item?.id);
    if (item && Number.isSafeInteger(id) && id > 0 && (item.mediaType === "movie" || item.mediaType === "tv")) {
      url.searchParams.set("open", "1");
      url.searchParams.set("type", item.mediaType);
      url.searchParams.set("id", String(id));
    }
    if (plan) {
      url.searchParams.set("premium_plan", plan);
      url.searchParams.set("premium_intent_at", String(now));
    }
    window.history.replaceState(window.history.state, "", url.toString());
  } catch { /* the sign-in still works without the return details */ }
}
