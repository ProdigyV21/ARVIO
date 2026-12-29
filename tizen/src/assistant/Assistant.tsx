// The assistant (Android's AssistantScreen.kt): ask what to watch, what is on TV or how something
// works, or say what should change. Opened from Search and from Settings.
import { useCallback, useEffect, useLayoutEffect, useRef, useState, type ReactNode } from "react";
import { addQuestion, changeExchange, isWaiting, useConversation, type Exchange } from "@/components/assistant/conversation";
import { assistantSettings } from "@/components/settings/assistantSettings";
import { labelOf, VISIBLE_SECTIONS } from "@/components/settings/sectionList";
import { askAssistant, assistantAccess, assistantNameOf, assistantPatch, assistantUndoPatch, MAX_ASSISTANT_MESSAGE, waitsForYes, type AssistantCatalog, type AssistantChange, type AssistantError, type AssistantProposal, type AssistantSetting, type AssistantUsage } from "@/lib/assistant";
import type { AssistantProgramme } from "@/lib/assistantGuide";
import { assistantTitles, setSharesHistory, sharesHistory, watchedTitles } from "@/lib/assistantHistory";
import { iptvPlaylistSignature } from "@/lib/iptv";
import { programmeReminder, remindedProgrammeIds, withProgrammeReminder } from "@/lib/programmeReminders";
import { requestSettings } from "@/lib/sourceSetup";
import { useSportsPreferences } from "@/lib/sportsPreferences";
import { hasStalkerPortals, stalkerSourceSignature } from "@/lib/stalkerPortals";
import { authClient, useAppPick } from "@/lib/store";
import type { AppStore } from "@/lib/store/types";
import { getBasicItem } from "@/lib/tmdb";
import type { MediaItem } from "@/lib/types";
import { useOpenLive } from "~/livetv/open";
import { F, focusElement, focusRoot, glideTo, move, useKeys } from "~/ui/focus";
import { Icon, timeText, useAccent, useStable, useT, type T } from "~/ui/kit";
import type { IconName } from "~/ui/icons";
import { nav, usePage } from "~/ui/nav";
import { TextModal } from "~/ui/TextModal";

const EXAMPLES = ["What should I watch tonight?", "What's on TV tonight?", "Where was I in the series I'm watching?", "The 20 best thrillers under two hours", "Make the subtitles bigger", "Only show the sports and news categories"];
/** Errors that stop the assistant altogether until something changes. */
const BLOCKING: AssistantError[] = ["no_premium", "monthly_limit", "unavailable"];
const LONG_REPLY = 300, MOST_NAMES = 4;
const POSTER = "https://image.tmdb.org/t/p/w185";

function errorText(error: AssistantError, t: T) {
  const section = t("AI Subtitles");
  if (error === "no_premium") return t("Included with ARVIO Premium, see arvio.tv. Without Premium you can use your own AI key: add it in Settings, %1$s.", section);
  if (error === "own_key") return t("Your own AI key didn't answer. Check it in Settings, %1$s.", section);
  if (error === "monthly_limit") return t("You've used all of this month's requests. They start again next month, or add your own AI key in Settings, %1$s.", section);
  if (error === "unavailable") return t("The assistant isn't available right now. Try again later.");
  return t(error === "offline" ? "No internet connection." : "That didn't work. Try again.");
}
const shortList = (names: string[], t: T) => { const shown = names.slice(0, MOST_NAMES).join(", "); return names.length > MOST_NAMES ? t("%1$s +%2$d", shown, names.length - MOST_NAMES) : shown; };
const shiftText = (minutes: number) => `\u200e${minutes > 0 ? "+" : minutes < 0 ? "-" : ""}${Math.floor(Math.abs(minutes) / 60)}:${String(Math.abs(minutes) % 60).padStart(2, "0")}`;
/** One proposed change in words, with the names the viewer knows. */
function describe(change: AssistantChange, { context }: AssistantProposal, t: T): string {
  const names = shortList(change.targets.map((ref) => assistantNameOf(context, ref)), t);
  switch (change.type) {
    case "group_hide": return t("Hide: %1$s", names);
    case "group_show": return t("Show: %1$s", names);
    case "group_show_only": return t("Show only: %1$s", names);
    case "group_rename": case "catalog_rename": return t("Rename %1$s to %2$s", names, change.name);
    case "catalog_remove": return t("Remove: %1$s", names);
    case "catalog_move": return t("Move %1$s to place %2$d", names, change.position);
    case "group_order": case "channel_order": return t("Put first: %1$s", names);
    case "group_favorite": case "channel_favorite": return t("Add to favorites: %1$s", names);
    case "group_unfavorite": case "channel_unfavorite": return t("Remove from favorites: %1$s", names);
    case "guide_use": return t("%1$s: use the guide of %2$s", names, assistantNameOf(context, change.source));
    case "guide_none": return t("No guide for: %1$s", names);
    case "guide_reset": return t("Original guide for: %1$s", names);
    case "guide_offset": return t("Shift the guide of %1$s: %2$s", names, shiftText(change.minutes));
    case "setting_set": {
      const before = context.settings.find((setting) => setting.ref === change.targets[0])?.value;
      return before ? t("%1$s: from %2$s to %3$s", names, before, change.name) : t("%1$s: %2$s", names, change.name);
    }
    default: return names;
  }
}

const AskButton = ({ text, onOk, primary, icon, auto, mark, wide }: { text: string; onOk: () => void; primary?: boolean; icon?: IconName; auto?: boolean; mark?: string; wide?: boolean }) =>
  <F className={`ask-button ${primary ? "is-main" : ""} ${wide ? "is-wide" : ""}`} onOk={onOk} auto={auto} data-mark={mark}>{icon && <Icon name={icon} size={18} />}<span>{text}</span></F>;

function CatalogCard({ catalog, onOpen, mark }: { catalog: AssistantCatalog; onOpen: (item: MediaItem, key: string) => void; mark: (key: string) => string | undefined }) {
  const t = useT(), suggestions = catalog.show === "titles";
  const facts = [t("Titles: %1$d", catalog.count), catalog.live && catalog.count > 0 && !suggestions ? t("Updates itself") : ""].filter(Boolean).join(" · ");
  const inner = <>
    <h3>{catalog.title}</h3><small>{facts}</small>
    {catalog.preview.length > 0 && <div className="ask-titles" data-scroll="x" data-edge="28" data-group="" data-lock="x"><div>
      {catalog.preview.map((title) => { const key = `title:${title.type}:${title.id}`; return <F key={key} className={`ask-title ${suggestions ? "is-big" : ""}`} data-mark={mark(key)} onOk={() => onOpen({ id: title.id, mediaType: title.type, title: title.title, year: title.year ? String(title.year) : "", image: title.poster ? POSTER + title.poster : "", overview: "" } as MediaItem, key)}>
        <span className="ask-poster">{title.poster && <img src={POSTER + title.poster} alt="" />}</span>
        <b>{title.title}</b><i>{[title.year || "", title.rating && `★ ${title.rating}`].filter(Boolean).join(" ")}</i>{title.why && <em>{title.why}</em>}
      </F>; })}
    </div></div>}
    {catalog.notFound.length > 0 && <small>{t("Not found: %1$s", shortList(catalog.notFound, t))}</small>}
  </>;
  return catalog.preview.length ? <div className="ask-card">{inner}</div> : <F className="ask-card">{inner}</F>;
}

function Programmes({ programmes, mark, onOpen }: { programmes: AssistantProgramme[]; mark: (key: string) => string | undefined; onOpen: (key: string) => void }) {
  const t = useT();
  const { settings, activeProfile, iptvSnapshot } = useAppPick("settings", "activeProfile", "iptvSnapshot");
  const open = useOpenLive();
  const { reminders, updateReminders } = useSportsPreferences(authClient, activeProfile?.id);
  const reminded = remindedProgrammeIds(reminders), channels = iptvSnapshot.allChannels ?? iptvSnapshot.channels, now = Date.now();
  const time = (at: number) => timeText(at, settings.clockFormat);
  return <div className="ask-card">{programmes.map(({ ref, program, channelIds, channelName }) => {
    const channel = channels.find((item) => channelIds.includes(item.id)), key = `programme:${ref}`;
    const live = program.startUtcMillis <= now && program.endUtcMillis > now;
    const reminder = programmeReminder(channelIds, program), on = Boolean(reminder && reminded.has(reminder.eventId));
    const day = new Date(program.startUtcMillis), today = day.toDateString() === new Date(now).toDateString();
    const watch = () => { onOpen(key); if (channel) open.watch(program.title, channelIds); };
    return <div key={ref} className="ask-programme">
      <h3>{program.title}</h3><small>{`${today ? "" : `${day.toLocaleDateString(settings.language, { weekday: "short" })} `}${time(program.startUtcMillis)} - ${time(program.endUtcMillis)} · ${channelName}`}</small>
      <div>{live ? <AskButton text={t("Watch now")} mark={mark(key)} onOk={watch} /> : <>
        <AskButton text={t(on ? "Reminder on" : "Remind me")} icon={on ? "bell" : "notificationsO"} mark={mark(key)} onOk={() => { if (reminder) updateReminders((list) => withProgrammeReminder(list, reminder, !on)); }} />
        <AskButton text={t("Open channel")} onOk={watch} /></>}</div>
    </div>;
  })}</div>;
}

/** Where someone was, for a visit to a title or a setting and back. */
const opened = new Map<string, string>();

export function Assistant({ question, hidden = false, onClose }: { question: string | null; hidden?: boolean; onClose: () => void }) {
  const { activeProfile, auth } = useAppPick("activeProfile", "auth");
  const scope = `${auth?.userId ?? "local"}:${activeProfile?.id ?? "local"}`;
  return <Page key={scope} scope={scope} question={question} hidden={hidden} onClose={onClose} />;
}

function Page({ scope, question, hidden, onClose }: { scope: string; question: string | null; hidden: boolean; onClose: () => void }) {
  const t = useT(), accent = useAccent();
  const [, go] = usePage();
  const store = useAppPick("settings", "updateSettings", "iptvSnapshot", "refreshIptv", "auth", "activeProfile", "continueWatching", "watchlist", "watchedKeys", "isSeen", "openDetails");
  const { settings, auth, activeProfile, iptvSnapshot, refreshIptv } = store;
  const latest = useRef(store);
  latest.current = store;
  const exchanges = useConversation(scope);
  const [usage, setUsage] = useState<AssistantUsage | null>(null);
  const [blocked, setBlocked] = useState<AssistantError | null>(null);
  const [draft, setDraft] = useState("");
  const [typing, setTyping] = useState(false);
  const profileId = activeProfile?.id ?? "local";
  const [shared, setShared] = useState(() => sharesHistory(profileId));
  const [offersHistory] = useState(!shared);
  const [undone, setUndone] = useState<number | null>(null);
  const working = exchanges.some(isWaiting);
  const page = useRef<HTMLDivElement>(null), log = useRef<HTMLDivElement>(null);
  const latestT = useRef(t);
  latestT.current = t;

  const checkAccess = useCallback(async () => {
    const result = await assistantAccess(authClient, latest.current.settings);
    if (result.usage) setUsage(result.usage); else if (result.ok) setUsage(null);
    setBlocked(result.ok ? null : result.error);
  }, []);
  useEffect(() => { void checkAccess(); }, [checkAccess, auth?.userId, settings.aiApiKey]);

  const hasLiveTv = settings.iptvPlaylists.length > 0 || hasStalkerPortals(settings);
  const loaded = iptvSnapshot.scopeKey === scope && iptvSnapshot.signature === iptvPlaylistSignature(settings.iptvPlaylists) + stalkerSourceSignature(settings);
  useEffect(() => { if (hasLiveTv && !loaded) void refreshIptv({ quiet: true }); }, [hasLiveTv, loaded, refreshIptv]);

  const ask = async (text: string) => {
    const message = text.trim();
    setTyping(false);
    if (!message || working) return;
    const earlier = exchanges.flatMap((exchange) => exchange.proposal ?? []);
    const id = addQuestion(scope, message);
    opened.delete(scope);
    setDraft("");
    try {
      const [titles] = await Promise.all([
        shared ? ownTitles(latest.current) : null,
        hasLiveTv && !loaded ? refreshIptv({ quiet: true }).then(() => new Promise((resolve) => setTimeout(resolve))) : null
      ]);
      const { settings: current, iptvSnapshot: tv, isSeen } = latest.current;
      const result = await askAssistant({
        auth: authClient, settings: current, channels: hasLiveTv ? tv.allChannels ?? tv.channels : [], guide: tv.nowNext,
        choices: assistantSettings({ settings: current, sectionName: (section) => VISIBLE_SECTIONS.some((item) => item.id === section) ? labelOf(section) : undefined, translate: (text) => latestT.current(text) }),
        titles, isSeen, message, earlier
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
    } catch { changeExchange(scope, id, { error: "failed" }); setDraft(message); }
  };
  const asked = useRef(false);
  useEffect(() => { if (question && !asked.current) { asked.current = true; void ask(question); } /* eslint-disable-next-line react-hooks/exhaustive-deps */ }, [question]);

  const apply = (exchange: Exchange, suggestion?: AssistantCatalog) => {
    const before = latest.current.settings, patch = assistantPatch(exchange.proposal!, before, suggestion);
    store.updateSettings(patch);
    setUndone(null);
    changeExchange(scope, exchange.id, { applied: true, undo: assistantUndoPatch(patch, before, exchange.proposal!) });
  };
  const undo = (exchange: Exchange) => { store.updateSettings(exchange.undo!); setUndone(exchange.id); changeExchange(scope, exchange.id, { applied: false, undo: undefined }); };
  const openTitle = (item: MediaItem, key: string) => { opened.set(scope, key); void store.openDetails(item); };
  const openSetting = (setting: AssistantSetting) => { opened.set(scope, `setting:${setting.name}`); requestSettings(setting.section, setting.settingId); nav.aimSettings(setting.section); go("settings"); };

  const newest = exchanges[exchanges.length - 1] as Exchange | undefined;
  const current = exchanges.slice().reverse().find((exchange) => exchange.proposal);
  const mark = (exchange: Exchange) => (key: string) => exchange === newest ? key : undefined;

  // Something always has the focus: the button of a new proposal, else what there is to open, else the question.
  const settle = useStable(() => {
    const root = page.current;
    if (!root || typing) return;
    const input = root.querySelector("[data-ask-input]");
    const proposal = newest?.proposal;
    const marks = Array.from(root.querySelectorAll<HTMLElement>("[data-mark]"));
    const result = marks.find((element) => element.dataset.mark === opened.get(scope)) ?? marks[0];
    const next = !working && proposal && waitsForYes(proposal) && !newest!.applied ? root.querySelector("[data-ask-yes]") : working || blocked ? input : result ?? input;
    focusElement(next ?? input);
  });
  useEffect(() => { if (!hidden) settle(); }, [hidden, exchanges.length, working, blocked, settle]);
  // Something new comes into view from below.
  const shown = useRef("");
  useLayoutEffect(() => {
    const now = `${exchanges.length} ${working}`;
    if (!exchanges.length || now === shown.current) return;
    const first = !shown.current;
    shown.current = now;
    if (log.current && !(first && opened.has(scope))) glideTo(log.current, { y: 1e6 });
  }, [exchanges.length, working, scope]);

  // Up with nothing left to land on scrolls the text above into view; any other key goes back.
  const leftAt = useRef<number | null>(null);
  useKeys((press) => {
    if (focusRoot() !== page.current) return false;
    if (press.key === "back") { onClose(); return true; }
    const area = log.current!;
    if (press.key === "up") {
      if (leftAt.current === null && move("up")) return true;
      if (area.scrollTop > 1) { leftAt.current = leftAt.current ?? area.scrollTop; glideTo(area, { y: area.scrollTop - area.clientHeight * 0.7 }); }
      return true;
    }
    if (leftAt.current !== null && (press.key === "down" || press.key === "left" || press.key === "right")) { glideTo(area, { y: leftAt.current }); leftAt.current = null; return true; }
    if (press.key === "ok") leftAt.current = null;
    return false;
  }, !hidden, 1);

  const history = <F className="ask-card ask-history" onOk={() => { setSharesHistory(profileId, !shared); setShared(!shared); }}>
    <div><p>{t("Use my watch history and watchlist")}</p><small>{t("Sends the titles you watched and saved to the AI, for better suggestions and recaps. Only for this profile on this device.")}</small></div>
    <span className={shared ? "is-on" : ""}>{t(shared ? "On" : "Off")}</span>
  </F>;
  const decision = (exchange: Exchange): ReactNode => {
    const proposal = exchange.proposal!, waits = waitsForYes(proposal);
    const suggestion = waits ? undefined : proposal.catalogs.find((catalog) => catalog.count > 0);
    if (!waits && !suggestion) return null;
    return <div className="ask-decision">
      {exchange.applied ? <p>{t("Done")}</p> : undone === exchange.id && <p>{t("Put back the way it was")}</p>}
      {exchange === current && <F className={`ask-button ${!suggestion && !exchange.applied ? "is-main" : ""}`} data-ask-yes="" onOk={() => { if (working) return; if (exchange.applied) undo(exchange); else apply(exchange, suggestion); }}>
        <span>{t(exchange.applied ? "Undo" : suggestion ? "Add as a row on Home" : proposal.changes.length ? "Apply" : "Add")}</span>
      </F>}
    </div>;
  };

  return <div ref={page} className="page assistant" data-layer="" style={{ ["--accent" as string]: accent, ...(hidden ? { visibility: "hidden" as const } : {}) }}>
    <div className="ask-column">
      <header><h1>{t("Assistant")}</h1>{usage && <small>{usage.ownKey ? t("Using your own AI key") : t("%1$d of %2$d requests used this month", usage.used, usage.limit)}</small>}</header>
      <div ref={log} className="ask-log" data-scroll="y" data-edge="8"><div>
        {!exchanges.length && <>
          <p className="is-soft">{t("Ask what to watch or what's on TV, let it make catalogs, arrange Live TV or change a setting.")}</p>
          {!blocked && <><small>{t("For example")}</small>{EXAMPLES.map((example) => <AskButton key={example} wide text={t(example)} onOk={() => void ask(t(example))} />)}{history}</>}
        </>}
        {exchanges.map((exchange) => { const { proposal } = exchange, marked = mark(exchange); return <div key={exchange.id} className="ask-turn">
          <p className="ask-asked">{exchange.message}</p>
          {proposal && <>
            {proposal.reply && (proposal.reply.length < LONG_REPLY ? <p className="ask-reply">{proposal.reply}</p> : <F className="ask-card"><p className="ask-reply">{proposal.reply}</p></F>)}
            {proposal.catalogs.map((catalog, index) => <CatalogCard key={index} catalog={catalog} onOpen={openTitle} mark={marked} />)}
            {proposal.programmes.length > 0 && <Programmes programmes={proposal.programmes} mark={marked} onOpen={(key) => opened.set(scope, key)} />}
            {proposal.openSettings.map((setting) => <div key={`${setting.section}${setting.name}`} className="ask-decision"><AskButton text={t("Open: %1$s", setting.name)} mark={marked(`setting:${setting.name}`)} onOk={() => openSetting(setting)} /></div>)}
            {proposal.changes.length > 0 && <F className="ask-card">{proposal.changes.map((change, index) => <p key={index}>{`• ${describe(change, proposal, t)}`}</p>)}</F>}
            {decision(exchange)}
            {exchange === newest && offersHistory && proposal.catalogs.some((catalog) => catalog.show === "titles") && history}
          </>}
          {exchange.error && <p className="is-soft">{errorText(exchange.error, t)}</p>}
          {isWaiting(exchange) && <p className="is-soft">{t("Working on it…")}</p>}
        </div>; })}
      </div></div>
      {working && <div className="ask-wait"><i /></div>}
      {blocked ? <div className="ask-blocked"><p>{errorText(blocked, t)}</p><F className="ask-button" data-ask-input="" onOk={() => { if (blocked === "monthly_limit") onClose(); else void checkAccess(); }}><span>{t(blocked === "monthly_limit" ? "Close" : "Retry")}</span></F></div>
        : <F className="ask-button is-wide" data-ask-input="" onOk={() => setTyping(true)}><span>{draft || t("What would you like?")}</span></F>}
    </div>
    {typing && <TextModal title={t("What would you like?")} value={draft} maxLength={MAX_ASSISTANT_MESSAGE} onClose={() => setTyping(false)} onDone={(text) => void ask(text)} />}
  </div>;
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
