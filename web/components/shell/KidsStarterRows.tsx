"use client";
import { useTranslation } from "@/lib/i18n";
import { useEffect, useRef } from "react";
import { kidsLevelOf } from "@/lib/kids";
import { withKidsStarterRows } from "@/lib/kidsStarterRows";
import { useAppPick } from "@/lib/store";

/**
 * Gives a kids profile its starter rows on its first visit. Only with an account: without one the
 * browser keeps a single list of rows for all profiles. The flag on the profile keeps a row that a
 * parent removed from coming back.
 */
export function KidsStarterRows() {
  const translateUi = useTranslation();
  const { auth, activeProfile, settings, settingsLoadedFor, updateSettings, updateProfile } = useAppPick("auth", "activeProfile", "settings", "settingsLoadedFor", "updateSettings", "updateProfile");
  const addedTo = useRef<string | null>(null);
  useEffect(() => {
    if (!auth || !activeProfile || !kidsLevelOf(activeProfile) || activeProfile.kidsStarterRowsAdded) return;
    // The profile's own rows have to be here first, or this would save another profile's list to it.
    if (settingsLoadedFor !== activeProfile.id || addedTo.current === activeProfile.id) return;
    addedTo.current = activeProfile.id;
    const catalogs = withKidsStarterRows(settings.catalogs, translateUi);
    if (catalogs !== settings.catalogs) updateSettings({ catalogs });
    void updateProfile({ ...activeProfile, kidsStarterRowsAdded: true }).catch(() => undefined);
  }, [auth, activeProfile, settings.catalogs, settingsLoadedFor, translateUi, updateProfile, updateSettings]);
  return null;
}
