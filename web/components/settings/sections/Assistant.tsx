"use client";
// The assistant: say in your own words which row you want or how Live TV should look, look at the
// proposal, and add it (lib/assistant.ts). Included with Premium, otherwise on your own AI key.
import { SendHorizontal } from "lucide-react";
import { useCallback, useEffect, useRef, useState } from "react";
import {
  MAX_ASSISTANT_MESSAGE, askAssistant, assistantAccess, assistantNameOf, assistantPatch, assistantUndoPatch,
  type AssistantCatalog, type AssistantChange, type AssistantError, type AssistantProposal, type AssistantUsage
} from "@/lib/assistant";
import { useTranslation } from "@/lib/i18n";
import { iptvPlaylistSignature } from "@/lib/iptv";
import { formatGuideOffset } from "@/lib/iptvGuideFixes";
import { hasStalkerPortals, stalkerSourceSignature } from "@/lib/stalkerPortals";
import { authClient, useAppPick } from "@/lib/store";
import { ownAiKey } from "@/lib/subtitleAi";
import type { AppSettings } from "@/lib/types";
import { Group, SectionHeader, SettingAnchor } from "../ui";

interface Exchange {
  id: number;
  message: string;
  proposal?: AssistantProposal;
  error?: AssistantError;
  applied?: boolean;
  undo?: Partial<AppSettings>;
}

const POSTER_URL = "https://image.tmdb.org/t/p/w185";
const MAX_NAMES = 6;
/** Errors that stop the assistant altogether until something changes. */
const BLOCKING: AssistantError[] = ["no_premium", "monthly_limit", "unavailable"];

/** Fills the %1$s and %2$d places in texts shared with the Android app. */
const fill = (text: string, ...values: Array<string | number>) => text.replace(/%(\d)\$[sd]/g, (place, index) => String(values[Number(index) - 1] ?? place));

export function AssistantSection({ openSection }: { openSection: (id: string, settingId?: string) => void }) {
  const { activeProfile } = useAppPick("activeProfile");
  // Another profile has other rows and channels: start over.
  return <Assistant key={activeProfile?.id ?? "local"} openSection={openSection} />;
}

function Assistant({ openSection }: { openSection: (id: string, settingId?: string) => void }) {
  const translateUi = useTranslation();
  const store = useAppPick("settings", "updateSettings", "iptvSnapshot", "refreshIptv", "auth", "activeProfile");
  const { settings, auth, activeProfile, iptvSnapshot, refreshIptv } = store;
  const latest = useRef(store);
  latest.current = store;
  const [exchanges, setExchanges] = useState<Exchange[]>([]);
  const [usage, setUsage] = useState<AssistantUsage | null>(null);
  const [blocked, setBlocked] = useState<AssistantError | null>(null);
  const [working, setWorking] = useState(false);
  const [draft, setDraft] = useState("");
  const nextId = useRef(1);

  const checkAccess = useCallback(async () => {
    const result = await assistantAccess(authClient, latest.current.settings);
    if (result.usage) setUsage(result.usage);
    setBlocked(result.ok ? null : result.error);
  }, []);
  useEffect(() => { void checkAccess(); }, [checkAccess, auth?.userId, settings.aiApiKey]);

  const hasLiveTv = settings.iptvPlaylists.length > 0 || hasStalkerPortals(settings);
  const liveTvLoaded = iptvSnapshot.scopeKey === `${auth?.userId ?? "local"}:${activeProfile?.id ?? "local"}`
    && iptvSnapshot.signature === iptvPlaylistSignature(settings.iptvPlaylists) + stalkerSourceSignature(settings);
  useEffect(() => { if (hasLiveTv && !liveTvLoaded) void refreshIptv({ quiet: true }); }, [hasLiveTv, liveTvLoaded, refreshIptv]);

  const change = (id: number, patch: Partial<Exchange>) => setExchanges((list) => list.map((item) => item.id === id ? { ...item, ...patch } : item));

  const ask = async () => {
    const message = draft.trim();
    if (!message || working) return;
    const id = nextId.current++;
    const earlier = exchanges.flatMap((exchange) => exchange.proposal ?? []);
    // A question that failed makes way for the next one.
    setExchanges((list) => [...list.filter((exchange) => !exchange.error), { id, message }]);
    setDraft("");
    setWorking(true);
    try {
      if (hasLiveTv && !liveTvLoaded) {
        await refreshIptv({ quiet: true });
        await new Promise((resolve) => setTimeout(resolve));
      }
      const { settings: current, iptvSnapshot: tv } = latest.current;
      const result = await askAssistant({
        auth: authClient,
        settings: current,
        channels: hasLiveTv ? tv.allChannels ?? tv.channels : [],
        hasGuide: (channelId) => Boolean(tv.nowNext[channelId]),
        message,
        earlier
      });
      if (result.ok) {
        change(id, { proposal: result.value });
        setUsage(result.usage);
        // That was the last one this month: their own key takes over, if they have one.
        if (!result.usage.ownKey && result.usage.used >= result.usage.limit) await checkAccess();
      } else {
        change(id, { error: result.error });
        setDraft(message);
        if (BLOCKING.includes(result.error)) setBlocked(result.error);
      }
    } catch {
      change(id, { error: "failed" });
      setDraft(message);
    } finally {
      setWorking(false);
    }
  };

  const apply = (exchange: Exchange) => {
    const before = latest.current.settings;
    const patch = assistantPatch(exchange.proposal!, before);
    store.updateSettings(patch);
    change(exchange.id, { applied: true, undo: assistantUndoPatch(patch, before) });
  };
  const undo = (exchange: Exchange) => {
    store.updateSettings(exchange.undo!);
    change(exchange.id, { applied: false, undo: undefined });
  };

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
    translateUi("Romance series from 2010 to 2014, highest rated first"),
    ...(hasLiveTv ? [translateUi("Only show the sports and news categories")] : [])
  ];
  const wantsKey = blocked === "no_premium" || blocked === "monthly_limit";

  return (
    <>
      <SectionHeader title="Assistant" description="Say what you want to see. The assistant makes the catalog or arranges Live TV for you." />
      <Group>
        <SettingAnchor id="assistant">
        <div className="st-assistant">
          <div className="st-assistant-log" role="log" aria-live="polite">
            {exchanges.map((exchange) => (
              <article key={exchange.id}>
                <p className="st-assistant-asked">{exchange.message}</p>
                {exchange.proposal && <>
                  <p dir="auto">{exchange.proposal.reply}</p>
                  {exchange.proposal.catalogs.map((catalog, index) => <CatalogCard key={index} catalog={catalog} />)}
                  {exchange.proposal.changes.length > 0 && <Changes proposal={exchange.proposal} />}
                  <Decision exchange={exchange} current={exchange === current} disabled={working} onApply={() => apply(exchange)} onUndo={() => undo(exchange)} />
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
                {wantsKey && <button type="button" className="st-btn" onClick={() => openSection("ai", "ai-key")}>{translateUi("AI subtitles")}</button>}
                {blocked !== "monthly_limit" && <button type="button" className="st-btn is-ghost" onClick={() => void checkAccess()}>{translateUi("Try again")}</button>}
              </div>
            </div>
          ) : <>
            {!exchanges.length && (
              <div className="st-assistant-examples">
                {examples.map((example) => <button type="button" className="st-btn" key={example} onClick={() => setDraft(example)}>{example}</button>)}
              </div>
            )}
            <form className="st-assistant-form" onSubmit={(event) => { event.preventDefault(); void ask(); }}>
              <input className="st-input is-wide" type="text" value={draft} maxLength={MAX_ASSISTANT_MESSAGE} dir="auto" autoComplete="off" enterKeyHint="send"
                aria-label={translateUi("What would you like?")} placeholder={translateUi("What would you like?")} onChange={(event) => setDraft(event.target.value)} />
              <button type="submit" className="st-btn is-primary" disabled={working || !draft.trim()}><SendHorizontal size={16} aria-hidden="true" /> {translateUi("Send")}</button>
            </form>
            {usage && (
              <span className="st-assistant-soft st-assistant-usage">
                {usage.ownKey ? translateUi("Using your own AI key") : fill(translateUi("%1$d of %2$d requests used this month"), usage.used, usage.limit)}
              </span>
            )}
          </>}
        </div>
        </SettingAnchor>
      </Group>
    </>
  );
}

/** Nothing has changed until the first button here is pressed; afterwards it offers the way back. */
function Decision({ exchange, current, disabled, onApply, onUndo }: { exchange: Exchange; current: boolean; disabled: boolean; onApply: () => void; onUndo: () => void }) {
  const translateUi = useTranslation();
  const { catalogs, changes } = exchange.proposal!;
  if (!changes.length && !catalogs.some((catalog) => catalog.count > 0)) return null;
  const { applied } = exchange;
  return (
    <div className="st-assistant-actions">
      {applied && <span className="st-assistant-soft" role="status">{translateUi("Done")}</span>}
      {current && (applied
        ? <button type="button" className="st-btn" disabled={disabled} onClick={onUndo}>{translateUi("Undo")}</button>
        : <button type="button" className="st-btn is-primary" disabled={disabled} onClick={onApply}>{changes.length ? translateUi("Save") : translateUi("Add")}</button>)}
    </div>
  );
}

function shortList(names: string[]) {
  const shown = names.slice(0, MAX_NAMES).join(", ");
  return names.length > MAX_NAMES ? `${shown} +${names.length - MAX_NAMES}` : shown;
}

function CatalogCard({ catalog }: { catalog: AssistantCatalog }) {
  const translateUi = useTranslation();
  return (
    <div className="st-assistant-card">
      <strong dir="auto">{catalog.title}</strong>
      <span className="st-assistant-soft">
        {catalog.count} {translateUi("titles")}
      </span>
      {catalog.preview.length > 0 && (
        <ul className="st-assistant-titles">
          {catalog.preview.map((title) => (
            <li key={`${title.type}:${title.id}`}>
              {title.poster ? <img src={POSTER_URL + title.poster} alt="" loading="lazy" width={92} height={138} /> : <span className="st-assistant-poster" />}
              <span>{title.title}</span>
              <small>{[title.year || "", title.rating && `★ ${title.rating}`].filter(Boolean).join(" ")}</small>
            </li>
          ))}
        </ul>
      )}
      {catalog.notFound.length > 0 && <span className="st-assistant-soft">{fill(translateUi("Not found: %1$s"), shortList(catalog.notFound))}</span>}
    </div>
  );
}

function Changes({ proposal }: { proposal: AssistantProposal }) {
  const translateUi = useTranslation();
  const nameOf = (ref: string) => assistantNameOf(proposal.context, ref);
  const describe = (change: AssistantChange) => {
    const names = shortList(change.targets.map(nameOf));
    switch (change.type) {
      case "group_hide": return `${translateUi("Hide")}: ${names}`;
      case "group_show": return `${translateUi("Show")}: ${names}`;
      case "group_show_only": return fill(translateUi("Show only: %1$s"), names);
      case "group_rename": case "catalog_rename": return `${translateUi("Rename")}: ${names} → ${change.name}`;
      case "catalog_remove": return `${translateUi("Remove")}: ${names}`;
      case "catalog_move": return `${translateUi("Move to position…").replace(/\s*(…|\.{3})/, "")} ${change.position}: ${names}`;
      case "group_order": case "channel_order": return `${translateUi("Move to top")}: ${names}`;
      case "group_favorite": case "channel_favorite": return `${translateUi("Add to favourites")}: ${names}`;
      case "group_unfavorite": case "channel_unfavorite": return `${translateUi("Remove from favourites")}: ${names}`;
      case "guide_use": return `${names} · ${translateUi("Use the guide of")} ${nameOf(change.source)}`;
      case "guide_none": return `${translateUi("No guide")}: ${names}`;
      case "guide_reset": return `${translateUi("The guide your provider matched")}: ${names}`;
      // The mark keeps the sign in front in Arabic and Hebrew.
      case "guide_offset": return `${translateUi("Guide times")}: ${names} \u200e${formatGuideOffset(change.minutes)}`;
      default: return names;
    }
  };
  return <ul className="st-assistant-card">{proposal.changes.map((change, index) => <li key={index} dir="auto">{describe(change)}</li>)}</ul>;
}
