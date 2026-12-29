// Who may use the assistant: Premium, or an AI key of their own; never a kids profile. One check
// per account and key per visit (web: components/assistant/SearchAssistant.tsx).
import { useEffect, useState } from "react";
import { assistantAccess } from "@/lib/assistant";
import { hasResolverConfig } from "@/lib/config";
import { authClient, useAppPick } from "@/lib/store";

const checks = new Map<string, Promise<boolean>>();
export function useAssistantOffered(): boolean {
  const { auth, settings, activeProfile, managedStatus } = useAppPick("auth", "settings", "activeProfile", "managedStatus");
  const allowed = hasResolverConfig() && Boolean(activeProfile) && !activeProfile?.isKidsProfile && !managedStatus?.managed;
  const { aiApiKey } = settings;
  const [offered, setOffered] = useState(false);
  useEffect(() => {
    setOffered(false);
    if (!allowed || !(auth || aiApiKey)) return undefined;
    let active = true;
    const who = `${auth?.userId ?? ""}:${aiApiKey}`;
    const check = checks.get(who) ?? assistantAccess(authClient, settings).then((result) => {
      // Offline or a server that is down says nothing about this person.
      if (!result.ok && result.error !== "no_premium") checks.delete(who);
      return result.ok;
    });
    checks.set(who, check);
    void check.then((ok) => { if (active) setOffered(ok); });
    return () => { active = false; };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [allowed, auth?.userId, aiApiKey]);
  return allowed && offered;
}
