"use client";
// The assistant in Search: the words in the search field, or "What should I watch tonight?", go
// straight to it. Offered to everyone who can use it: Premium, or an AI key of their own.
import { Sparkles, X } from "lucide-react";
import { useEffect, useState } from "react";
import { assistantAccess } from "@/lib/assistant";
import { hasResolverConfig } from "@/lib/config";
import { useTranslation } from "@/lib/i18n";
import { requestSettings } from "@/lib/sourceSetup";
import { authClient, useAppPick } from "@/lib/store";
import { AssistantPanel } from "./AssistantPanel";

// One check per account and key per visit; the panel itself checks again.
const checks = new Map<string, Promise<boolean>>();

export function useAssistantOffered(): boolean {
  const { auth, settings, activeProfile, managedStatus } = useAppPick("auth", "settings", "activeProfile", "managedStatus");
  const allowed = hasResolverConfig() && Boolean(activeProfile) && !activeProfile?.isKidsProfile && !managedStatus?.managed;
  const { aiApiKey } = settings;
  const [offered, setOffered] = useState(false);
  useEffect(() => {
    setOffered(false);
    if (!allowed || !(auth || aiApiKey)) return;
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
    // Other settings make no difference to who may use it.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [allowed, auth?.userId, aiApiKey]);
  return allowed && offered;
}

/** The profile whose panel is open. A title opened from it takes the place of Search; coming back finds it open. */
let openFor: string | null = null;

export function useSearchAssistant() {
  const { activeProfile } = useAppPick("activeProfile");
  const profileId = activeProfile?.id ?? "local";
  const [state, setState] = useState<{ open: boolean; question?: string }>(() => ({ open: openFor === profileId }));
  return {
    ...state,
    ask: (question?: string) => { openFor = profileId; setState({ open: true, question }); },
    close: () => { openFor = null; setState({ open: false }); }
  };
}

/** What the search page offers: ask it about the typed words, or start with a suggestion. */
export function AssistantOffer({ query, onAsk }: { query: string; onAsk: (question?: string) => void }) {
  const translateUi = useTranslation();
  const typed = query.trim();
  const tonight = translateUi("What should I watch tonight?");
  return (
    <div className="search-assistant-offer">
      <button type="button" className="search-assistant-button" onClick={() => onAsk(typed || undefined)}>
        <Sparkles size={20} aria-hidden />
        <span>
          <strong>{translateUi("Ask the assistant")}</strong>
          <small dir="auto">{typed ? `“${typed}”` : translateUi("Films, TV, catalogs and settings")}</small>
        </span>
      </button>
      {!typed && (
        <button type="button" className="search-assistant-button" onClick={() => onAsk(tonight)}>
          <Sparkles size={20} aria-hidden />
          <span><strong>{tonight}</strong><small>{translateUi("A few picks to start right away")}</small></span>
        </button>
      )}
    </div>
  );
}

export function SearchAssistant({ question, onClose }: { question?: string; onClose: () => void }) {
  const translateUi = useTranslation();
  const { openDetails, setSection } = useAppPick("openDetails", "setSection");
  return (
    <section className="search-assistant st-shell is-embedded" aria-label={translateUi("Assistant")}>
      <header>
        <h2><Sparkles size={20} aria-hidden />{translateUi("Assistant")}</h2>
        <button type="button" className="search-chip" onClick={onClose}><X size={16} aria-hidden />{translateUi("Close")}</button>
      </header>
      <AssistantPanel question={question} links={{
        openTitle: (item) => void openDetails(item),
        openSetting: (section, settingId) => { requestSettings(section, settingId); setSection("settings"); }
      }} />
    </section>
  );
}
