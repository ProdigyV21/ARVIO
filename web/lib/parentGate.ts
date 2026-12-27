// What a kids profile's parent PIN guards in this browser: leaving that profile for one with fewer
// limits, adding or managing profiles, and Settings. Watching never asks for it. The web port of
// Android's KidsGate.kt.
import { KIDS_LEVEL_MAX_AGE, kidsLevelOf } from "./kids";
import type { Profile } from "./types";

type Guarded = Pick<Profile, "isKidsProfile" | "kidsAgeLevel" | "parentPin">;

export function isGuarded(profile: Guarded | null | undefined): boolean {
  return Boolean(profile?.isKidsProfile && profile.parentPin);
}

/** The kids profile that was used last here and has a parent PIN, or null when nothing is guarded. */
export function guardingProfile(profiles: Profile[], lastProfileId: string | null): Profile | null {
  const last = profiles.find((profile) => profile.id === lastProfileId);
  return last && isGuarded(last) ? last : null;
}

/**
 * Whether opening [target] from [guard] needs the parent PIN. A profile with a PIN of its own is
 * already closed to a child, and another kids profile that is at least as strict is no way out.
 */
export function needsParent(guard: Profile | null, target: Profile): boolean {
  if (!guard || guard.id === target.id) return false;
  if (target.isLocked && target.pin) return false;
  const from = kidsLevelOf(guard), to = kidsLevelOf(target);
  if (!from) return false;
  return !to || KIDS_LEVEL_MAX_AGE[to] > KIDS_LEVEL_MAX_AGE[from];
}
