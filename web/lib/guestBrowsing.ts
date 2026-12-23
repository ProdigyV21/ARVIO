// Guest browsing on hosted ARVIO Web: a visitor without an account can look
// around Home, Search and title pages (public catalogue metadata only). Pressing
// Play asks for an account and Premium; nothing plays without both.
//
// A browser that was signed in before and is now signed out first drops that
// account's cached profiles, settings, addons and playlists (all of them are
// in ARVIO Cloud), so whoever opens the browser next never sees them. Signing
// in again restores them through the normal new-device path.
import { config } from "./config";
import { loadStored } from "./storage";
import type { PremiumPurchasePlan } from "./premiumPurchaseIntent";
import type { MediaItem, NavSection } from "./types";

const PROFILES_OWNER_KEY = "arvio.web.profilesOwner";

/** Sections a guest can open. Everything else needs the visitor's own account or sources. */
export const GUEST_SECTIONS: readonly NavSection[] = ["home", "search"];

const SESSION_KEY = "arvio.web.supabase.session";
// The account's local copies (see resetDifferentAccount in lib/store/profiles.ts).
// Pending-change outboxes are kept: they are tied to the account and flush on its next sign-in.
const ACCOUNT_CACHE_KEYS = [
  "arvio.web.profiles",
  "arvio.web.activeProfileId",
  "arvio.web.avatarImages",
  "arvio.web.settings",
  "arvio.web.installed.addons",
  "arvio.web.iptv.playlists",
  PROFILES_OWNER_KEY
];

/**
 * Run once before the app store reads storage. Signed out on hosted web, on a
 * browser that held an account: forget that account's local copies so the
 * next visitor browses as a clean guest. Returns true when it cleared them.
 */
export function clearSignedOutAccountCache(storage: Pick<Storage, "getItem" | "removeItem"> | null = typeof window === "undefined" ? null : window.localStorage): boolean {
  if (!storage || config.selfHosted || !config.paywallEnabled) return false;
  try {
    if (typeof window !== "undefined" && (window.location.hash || "").includes("access_token=")) return false;
    if (storage.getItem(SESSION_KEY)) return false;
    const owner = storage.getItem(PROFILES_OWNER_KEY);
    if (!owner || owner === "null" || owner === "\"\"") return false;
    for (const key of ACCOUNT_CACHE_KEYS) storage.removeItem(key);
    return true;
  } catch { return false; }
}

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
export function prepareGuestSignIn(item: Pick<MediaItem, "id" | "mediaType"> | null, plan?: PremiumPurchasePlan, now = Date.now()) {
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
