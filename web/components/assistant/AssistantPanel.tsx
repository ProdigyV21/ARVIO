"use client";
// The assistant: ask what to watch, what is on TV or how something in ARVIO works, or say which row
// you want, how Live TV should look or what to set differently (lib/assistant.ts). Answers can be
// opened; a change is shown first and only made after a yes. Included with Premium, otherwise on
// your own AI key. Used in Settings and in Search.
import "@/app/settings.css";
import { SendHorizontal } from "lucide-react";
import { useCallback, useEffect, useRef, useState } from "react";
import {
  MAX_ASSISTANT_MESSAGE, askAssistant, assistantAccess, assistantPatch, assistantUndoPatch,
  type AssistantCatalog, type AssistantError, type AssistantSetting, type AssistantUsage
} from "@/lib/assistant";
import { assistantTitles, setSharesHistory, sharesHistory, watchedTitles } from "@/lib/assistantHistory";
import { useTranslation } from "@/lib/i18n";
import { iptvPlaylistSignature } from "@/lib/iptv";
import { hasStalkerPortals, stalkerSourceSignature } from "@/lib/stalkerPortals";
import { authClient, useAppPick } from "@/lib/store";
import type { AppStore } from "@/lib/store/types";
import { ownAiKey } from "@/lib/subtitleAi";
import { getBasicItem } from "@/lib/tmdb";
import type { MediaItem } from "@/lib/types";
import { assistantSettings } from "../settings/assistantSettings";
import { VISIBLE_SECTIONS, labelOf } from "../settings/sectionList";
import { Toggle } from "../settings/ui";
import { CatalogCard, Changes, Decision, Programmes, fill } from "./answers";
import { addQuestion, changeExchange, isWaiting, useConversation, type Exchange } from "./conversation";

/** Errors that stop the assistant altogether until something changes. */
const BLOCKING: AssistantError[] = ["no_premium", "monthly_limit", "unavailable"];

export interface AssistantLinks {
  openTitle: (item: MediaItem) => void;
  openSetting: (section: string, settingId?: string) => void;
}

export function AssistantPanel({ links, question }: { links: AssistantLinks; /** Asked right away, for someone who typed it in Search. */ question?: string }) {
  const { activeProfile, auth } = useAppPick("activeProfile", "auth");
  const scope = `${auth?.userId ?? "local"}:${activeProfile?.id ?? "local"}`;
  // Another profile has other rows, channels and titles.
  return <Panel key={scope} scope={scope} links={links} question={question} />;
}

function Panel({ scope, links, question }: { scope: string; links: AssistantLinks; question?: string }) {
  const translateUi = useTranslation();
  const store = useAppPick("settings", "updateSettings", "iptvSnapshot", "refreshIptv", "auth", "activeProfile", "continueWatching", "watchlist", "watchedKeys", "isSeen");
  const { settings, auth, activeProfile, iptvSnapshot, refreshIptv, continueWatching } = store;
  const latest = useRef(store);
  latest.current = store;
  const exchanges = useConversation(scope);
  const [usage, setUsage] = useState<AssistantUsage | null>(null);
  const [blocked, setBlocked] = useState<AssistantError | null>(null);
  const [draft, setDraft] = useState("");
  const profileId = activeProfile?.id ?? "local";
  const [shared, setShared] = useState(() => sharesHistory(profileId));
  const newest = useRef<HTMLElement>(null);
  const working = exchanges.some(isWaiting);

  const checkAccess = useCallback(async () => {
    const result = await assistantAccess(authClient, latest.current.settings);
    if (result.usage) setUsage(result.usage);
    setBlocked(result.ok ? null : result.error);
  }, []);
  useEffect(() => { void checkAccess(); }, [checkAccess, auth?.userId, settings.aiApiKey]);

  const hasLiveTv = settings.iptvPlaylists.length > 0 || hasStalkerPortals(settings);
  const liveTvLoaded = iptvSnapshot.scopeKey === scope
    && iptvSnapshot.signature === iptvPlaylistSignature(settings.iptvPlaylists) + stalkerSourceSignature(settings);
  useEffect(() => { if (hasLiveTv && !liveTvLoaded) void refreshIptv({ quiet: true }); }, [hasLiveTv, liveTvLoaded, refreshIptv]);

  const ask = async (text: string) => {
    const message = text.trim();
    if (!message || working) return;
    const earlier = exchanges.flatMap((exchange) => exchange.proposal ?? []);
    const id = addQuestion(scope, message);
    setDraft("");
    try {
      const [titles] = await Promise.all([
        shared ? ownTitles(latest.current) : null,
        hasLiveTv && !liveTvLoaded ? refreshIptv({ quiet: true }).then(() => new Promise((resolve) => setTimeout(resolve))) : null
      ]);
      const { settings: current, iptvSnapshot: tv, isSeen } = latest.current;
      const result = await askAssistant({
        auth: authClient,
        settings: current,
        channels: hasLiveTv ? tv.allChannels ?? tv.channels : [],
        guide: tv.nowNext,
        choices: assistantSettings({
          settings: current,
          sectionName: (section) => VISIBLE_SECTIONS.some((item) => item.id === section) ? labelOf(section) : undefined,
          translate: translateUi
        }),
        titles,
        isSeen,
        message,
        earlier
      });
      if (result.ok) {
        changeExchange(scope, id, { proposal: result.value });
        setUsage(result.usage);
        // That was the last one this month: their own key takes over, if they have one.
        if (!result.usage.ownKey && result.usage.used >= result.usage.limit) await checkAccess();
      } else {
        changeExchange(scope, id, { error: result.error });
        setDraft(message);
        if (BLOCKING.includes(result.error)) setBlocked(result.error);
      }
    } catch {
      changeExchange(scope, id, { error: "failed" });
      setDraft(message);
    }
  };
  const asked = useRef(false);
  useEffect(() => {
    if (!question || asked.current) return;
    asked.current = true;
    void ask(question);
    // Once, for the question this panel was opened with.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [question]);
  // A new answer is read from its question down.
  const answered = exchanges.length > 0 && !working ? exchanges[exchanges.length - 1].id : 0;
  const seen = useRef(answered);
  useEffect(() => {
    if (answered && answered !== seen.current) newest.current?.scrollIntoView({ block: "nearest", behavior: "smooth" });
    seen.current = answered;
  }, [answered]);

  const apply = (exchange: Exchange, suggestion?: AssistantCatalog) => {
    const before = latest.current.settings;
    const patch = assistantPatch(exchange.proposal!, before, suggestion);
    store.updateSettings(patch);
    changeExchange(scope, exchange.id, { applied: true, undo: assistantUndoPatch(patch, before, exchange.proposal!) });
  };
  const undo = (exchange: Exchange) => {
    store.updateSettings(exchange.undo!);
    changeExchange(scope, exchange.id, { applied: false, undo: undefined });
  };
  const share = (on: boolean) => { setSharesHistory(profileId, on); setShared(on); };

  const errorText = (error: AssistantError) => {
    switch (error) {
      case "no_premium": return fill(translateUi("Included with ARVIO Premium, see arvio.tv. Without Premium you can use your own AI key: add it in Settings, %1$s."), translateUi("AI subtitles"));
      case "monthly_limit": return usage && !usage.ownKey ? fill(translateUi("%1$d of %2$d requests used this month"), usage.limit, usage.limit) : null;
      case "offline": return translateUi("You're offline");
      case "own_key": return translateUi("Couldn't reach {value0}. Try again.", { value0: ownAiKey(settings)?.provider === "gemini" ? "Gemini" : "Groq" });
      default: return translateUi("Couldn't reach {value0}. Try again.", { value0: "ARVIO" });
    }
  };
  // Only the last answer can be added or undone; older ones are history.
  const current = [...exchanges].reverse().find((exchange) => exchange.proposal);
  const examples = [
    translateUi("What should I watch tonight?"),
    ...(hasLiveTv ? [translateUi("What's on TV tonight?")] : []),
    ...(continueWatching.some((item) => item.mediaType === "tv") ? [translateUi("Where was I in the series I'm watching?")] : []),
    translateUi("The 20 best thrillers under two hours"),
    translateUi("Make the subtitles bigger"),
    ...(hasLiveTv ? [translateUi("Only show the sports and news categories")] : [])
  ];
  const wantsKey = blocked === "no_premium" || blocked === "monthly_limit";
  const settingButton = (setting: AssistantSetting) => (
    <button type="button" className="st-btn" key={`${setting.section}:${setting.name}`} onClick={() => links.openSetting(setting.section, setting.settingId)}>
      {fill(translateUi("Open: %1$s"), setting.name)}
    </button>
  );
  const historySwitch = (
    <div className="st-assistant-history">
      <div>
        <strong>{translateUi("Use my watch history and watchlist")}</strong>
        <span className="st-assistant-soft">{translateUi("Sends the titles you watched and saved to the AI, for better suggestions and recaps. Only for this profile on this device.")}</span>
      </div>
      <Toggle label="Use my watch history and watchlist" value={shared} onChange={share} />
    </div>
  );

  return (
    <div className="st-assistant">
      <div className="st-assistant-log" role="log" aria-live="polite">
        {exchanges.map((exchange, index) => (
          <article key={exchange.id} ref={index === exchanges.length - 1 ? newest : undefined}>
            <p className="st-assistant-asked" dir="auto">{exchange.message}</p>
            {exchange.proposal && <>
              {exchange.proposal.reply && <p className="st-assistant-reply" dir="auto">{exchange.proposal.reply}</p>}
              {exchange.proposal.catalogs.map((catalog, place) => <CatalogCard key={place} catalog={catalog} onOpen={links.openTitle} />)}
              {exchange.proposal.programmes.length > 0 && <Programmes programmes={exchange.proposal.programmes} />}
              {exchange.proposal.openSettings.length > 0 && <div className="st-assistant-actions">{exchange.proposal.openSettings.map(settingButton)}</div>}
              {exchange.proposal.changes.length > 0 && <Changes proposal={exchange.proposal} />}
              <Decision exchange={exchange} current={exchange === current} disabled={working} onApply={(suggestion) => apply(exchange, suggestion)} onUndo={() => undo(exchange)} />
            </>}
            {exchange.error && exchange.error !== blocked && <p className="st-assistant-soft" role="alert">{errorText(exchange.error)}</p>}
          </article>
        ))}
        {working && <p className="st-assistant-soft">{translateUi("Loading…")}</p>}
      </div>

      {blocked ? (
        <div className="st-assistant-blocked">
          <p>{errorText(blocked)}</p>
          <div className="st-assistant-actions">
            {wantsKey && <button type="button" className="st-btn" onClick={() => links.openSetting("ai", "ai-key")}>{translateUi("AI subtitles")}</button>}
            {blocked !== "monthly_limit" && <button type="button" className="st-btn is-ghost" onClick={() => void checkAccess()}>{translateUi("Try again")}</button>}
          </div>
        </div>
      ) : <>
        {!exchanges.length && (
          <div className="st-assistant-examples">
            {examples.map((example) => <button type="button" className="st-btn" key={example} onClick={() => void ask(example)}>{example}</button>)}
          </div>
        )}
        <form className="st-assistant-form" onSubmit={(event) => { event.preventDefault(); void ask(draft); }}>
          <input className="st-input is-wide" type="text" value={draft} maxLength={MAX_ASSISTANT_MESSAGE} dir="auto" autoComplete="off" enterKeyHint="send"
            aria-label={translateUi("What would you like?")} placeholder={translateUi("What would you like?")} onChange={(event) => setDraft(event.target.value)} />
          <button type="submit" className="st-btn is-primary" disabled={working || !draft.trim()}><SendHorizontal size={16} aria-hidden="true" /> {translateUi("Send")}</button>
        </form>
        {historySwitch}
        {usage && (
          <span className="st-assistant-soft st-assistant-usage">
            {usage.ownKey ? translateUi("Using your own AI key") : fill(translateUi("%1$d of %2$d requests used this month"), usage.used, usage.limit)}
          </span>
        )}
      </>}
    </div>
  );
}

// Names of watched titles, so a next question does not look them up again.
const names = new Map<string, Promise<MediaItem | null>>();

async function ownTitles({ continueWatching, watchlist, watchedKeys, settings: { language } }: Pick<AppStore, "continueWatching" | "watchlist" | "watchedKeys" | "settings">) {
  const watched = await watchedTitles(watchedKeys, (type, id) => {
    const key = `${language}:${type}:${id}`;
    const name = names.get(key) ?? getBasicItem(type, id, language).catch(() => { names.delete(key); return null; });
    names.set(key, name);
    return name;
  });
  return assistantTitles({ watching: continueWatching, watched, watchlist });
}
