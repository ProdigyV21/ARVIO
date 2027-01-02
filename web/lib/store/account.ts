// App store (lib/store.tsx): Sign-in / sign-out and the ARVIO auth portal callback (#access_token=...).
import { useCallback, useEffect } from "react";
import { SESSION_KEY, sessionFromPortal } from "../auth";
import { config } from "../config";
import { loadStored, saveStored } from "../storage";
import type { Profile } from "../types";
import { authClient } from "./clients";
import { ACTIVE_PROFILE_KEY, PROFILES_KEY, resetDifferentAccount } from "./profiles";
import type { StoreCore } from "./core";
import type { useRefreshData } from "./refresh";

export function useAuthCallback(store: StoreCore) {
  const { setAuth, setCloudProfilesHydrated, setView, settings } = store;
  useEffect(() => {
    if (typeof window === "undefined") return;
    const hash = window.location.hash || "";
    if (hash.includes("access_token=") && hash.includes("refresh_token=")) {
      if (config.selfHosted) {
        window.history.replaceState({}, document.title, window.location.pathname + window.location.search);
        return;
      }
      try {
        const session = sessionFromPortal(hash);
        if (session) {
          resetDifferentAccount(store, session.email);
          saveStored(SESSION_KEY, session);
          authClient.session = session;
          setAuth(session);
          setCloudProfilesHydrated(false);

          // Clear hash parameters from URL without a page reload
          const cleanUrl = window.location.pathname + window.location.search;
          window.history.replaceState({}, document.title, cleanUrl);

          // Redirect to appropriate view
          const stored = loadStored<Profile[]>(PROFILES_KEY, []);
          const activeId = loadStored<string | null>(ACTIVE_PROFILE_KEY, null);
          const skip = settings.skipProfileSelection;
          if (skip && activeId && stored.some((p) => p.id === activeId && !p.isLocked)) {
            setView("app");
          } else {
            setView("profiles");
          }
        }
      } catch (err) {
        console.error("Failed to parse callback auth parameters", err);
      }
    }
  }, [settings.skipProfileSelection]);
  return {  };
}

export function useAccountActions(store: StoreCore & Pick<ReturnType<typeof useRefreshData>, "refreshData">) {
  const { activeProfileId, refreshData, setAuth, setBusy, setCloudProfilesHydrated, setToast } = store;
  const signIn = useCallback(async (email: string, password: string, mode: "sign-in" | "sign-up") => {
    const trimmedEmail = email.trim();
    if (!trimmedEmail || !password) throw new Error("Enter your email and password.");
    setBusy(mode === "sign-up" ? "Creating account" : "Signing in");
    setToast(null);
    try {
      const session = mode === "sign-up" ? await authClient.signUp(trimmedEmail, password) : await authClient.signIn(trimmedEmail, password);
      // Signing into a DIFFERENT account on this browser: drop the previous
      // account's in-memory + cached profiles so they don't show through while
      // the new account's cloud profiles load. A brand-new account then starts
      // with one clean profile instead of inheriting the old ones.
      resetDifferentAccount(store, session.email);
      setCloudProfilesHydrated(false);
      setAuth(session);
    } catch (error) {
      const message = error instanceof Error ? error.message : "Authentication failed.";
      setToast(message);
      throw error;
    } finally {
      setBusy("");
    }
  }, [refreshData, activeProfileId]);

  const signOut = useCallback(() => {
    authClient.signOut();
    // Hosted web: reload so this account's local copies are cleared before
    // the page shows again, as a guest (lib/guestBrowsing).
    if (config.paywallEnabled && !config.selfHosted && typeof window !== "undefined") {
      window.location.reload();
      return;
    }
    setAuth(null);
    setCloudProfilesHydrated(true);
    setToast("Signed out of ARVIO Cloud.");
  }, []);
  return { signIn, signOut };
}
