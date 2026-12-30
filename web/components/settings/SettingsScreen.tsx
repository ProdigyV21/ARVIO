"use client";
// Settings. Grouped sections, a search across every setting, and a badge on
// each row saying where it applies, so ARVIO Web can be used to set up the
// Android and TV app too (settings sync through ARVIO Cloud).
import "@/app/settings.css";

import { ChevronLeft, ChevronRight, Cloud, Search, X } from "lucide-react";
import { Component, useCallback, useEffect, useMemo, useRef, useState, type ReactNode } from "react";
import { useTranslation } from "@/lib/i18n";
import { config } from "@/lib/config";
import { useAppPick } from "@/lib/store";
import { clearSourceSettingsRequest, requestedSetting, requestedSourceSettings, SOURCE_SETTINGS_EVENT } from "@/lib/sourceSetup";
import { SETTINGS_INDEX, type SettingsSectionId } from "./settingsIndex";
import { AccountSection, PremiumSection, ProfilesSection, ServicesSection } from "./sections/Account";
import { AiSubtitlesSection, LanguageSection, PlaybackSection, SubtitlesSection } from "./sections/Watching";
import { AddonsSection, CatalogsSection, HomeServerSection, LiveTvSection, MetadataSection } from "./sections/Sources";
import { TelegramSection } from "./sections/Telegram";
import { AndroidTvSection, AppearanceSection, BrowserSection, HomeStyleSection } from "./sections/Devices";
import { AboutSection } from "./sections/About";
import { AssistantSection } from "./sections/Assistant";
import { GROUPS, VISIBLE_SECTIONS, groupOf, isSection, labelOf, type GroupId, type SectionId } from "./sectionList";
import { ScopeBadge } from "./ui";

const PHONE = "(max-width: 760px)";

function isPhone() {
  return typeof window !== "undefined" && typeof window.matchMedia === "function" && window.matchMedia(PHONE).matches;
}

/** Scrolls to a row of the open section and points it out; false when it isn't there. */
function reveal(settingId: string) {
  const row = document.getElementById(`st-${settingId}`);
  if (!row) return false;
  row.scrollIntoView({ block: "center" });
  row.classList.remove("is-highlighted");
  void row.offsetWidth;
  row.classList.add("is-highlighted");
  (row.querySelector("button, input, [tabindex]") as HTMLElement | null)?.focus({ preventScroll: true });
  return true;
}

/** Shown next to a menu entry on phones when something in it needs attention. */
function useSummaries(): Partial<Record<GroupId, string>> {
  const translateUi = useTranslation();
  const { traktReconnect } = useAppPick("traktReconnect");
  return traktReconnect ? { accounts: translateUi("Reconnect Trakt") } : {};
}

export function SettingsScreen() {
  const translateUi = useTranslation();
  const { settingsSyncState, auth, managedStatus, activeProfile } = useAppPick("settingsSyncState", "auth", "managedStatus", "activeProfile");
  // Rows and channels of a child or a managed account are not theirs to rearrange.
  const noAssistant = Boolean(activeProfile?.isKidsProfile || managedStatus?.managed);
  const sections = useMemo(() => VISIBLE_SECTIONS.filter((item) => item.id !== "assistant" || !noAssistant), [noAssistant]);
  const requested = requestedSourceSettings();
  const [section, setSectionState] = useState<SectionId>(() => isSection(requested) ? requested : "account");
  // Phones show the list of sections first; a deep link opens its section.
  const [detail, setDetail] = useState(() => Boolean(requested));
  const [query, setQuery] = useState("");
  const [searchLocked, setSearchLocked] = useState(true);
  const pushedHistory = useRef(false);
  const mainRef = useRef<HTMLDivElement>(null);
  const pagesRef = useRef<HTMLElement>(null);
  const summaries = useSummaries();

  const open = useCallback((id: string, settingId?: string) => {
    if (!isSection(id)) return;
    setSectionState(id);
    setQuery("");
    setDetail(true);
    if (isPhone() && !pushedHistory.current) {
      history.pushState({ ...(history.state ?? {}), arvio: true, settingsDetail: true }, "", location.href);
      pushedHistory.current = true;
    }
    window.requestAnimationFrame(() => {
      if (settingId && reveal(settingId)) return;
      window.scrollTo({ top: 0 });
      if (isPhone()) mainRef.current?.querySelector<HTMLElement>(".st-back")?.focus({ preventScroll: true });
    });
  }, []);

  const closeDetail = useCallback(() => {
    if (pushedHistory.current) { history.back(); return; }
    setDetail(false);
    window.scrollTo({ top: 0 });
  }, []);

  useEffect(() => {
    const onPop = () => {
      if (!pushedHistory.current) return;
      pushedHistory.current = false;
      setDetail(false);
      window.scrollTo({ top: 0 });
    };
    window.addEventListener("popstate", onPop);
    return () => window.removeEventListener("popstate", onPop);
  }, []);

  useEffect(() => {
    const settingId = requestedSetting();
    if (settingId) window.requestAnimationFrame(() => reveal(settingId));
    clearSourceSettingsRequest();
    const navigate = (event: Event) => {
      const target = (event as CustomEvent).detail;
      if (target !== "homeserver" && target !== "tv" && target !== "catalogs") return;
      clearSourceSettingsRequest();
      open(target);
    };
    window.addEventListener(SOURCE_SETTINGS_EVENT, navigate);
    return () => window.removeEventListener(SOURCE_SETTINGS_EVENT, navigate);
  }, [open]);

  const results = useMemo(() => {
    const words = query.trim().toLowerCase().split(/\s+/).filter(Boolean);
    if (!words.length) return null;
    return SETTINGS_INDEX.filter((entry) => sections.some((item) => item.id === entry.section)).filter((entry) => {
      const text = `${entry.label} ${translateUi(entry.label)} ${entry.keywords ?? ""} ${labelOf(entry.section)} ${translateUi(labelOf(entry.section))}`.toLowerCase();
      return words.every((word) => text.includes(word));
    }).slice(0, 40);
  }, [query, translateUi, sections]);

  // Narrow screens: the open page's tab stays in view in its scrolling row.
  useEffect(() => {
    const row = pagesRef.current;
    const tab = row?.querySelector<HTMLElement>(".is-active");
    if (row && tab) row.scrollTo({ left: tab.offsetLeft - (row.clientWidth - tab.offsetWidth) / 2, behavior: "instant" });
  }, [section, detail, results]);

  const active = sections.find((s) => s.id === section) ?? sections[0];
  const pages = sections.filter((s) => s.group === active.group);
  const sync = !auth ? { tone: "", text: config.selfHosted ? "Saved in this browser" : "Not signed in — changes stay in this browser" }
    : settingsSyncState === "saved" ? { tone: "is-saved", text: "Synced with your ARVIO apps" }
    : settingsSyncState === "pending" ? { tone: "is-pending", text: "Saving…" }
    : settingsSyncState === "error" ? { tone: "is-error", text: "Couldn't sync — retrying" }
    : { tone: "", text: "Saved in this browser" };

  return (
    <div className={`st-shell ${detail ? "is-detail" : ""} ${results ? "is-searching" : ""}`}>
      <aside className="st-aside" aria-label={translateUi("Settings sections")}>
        <h1 className="st-title">{translateUi("Settings")}</h1>
        {managedStatus?.managed && <a className="st-btn" href="/partner/account">{managedStatus.name || "Managed account"}</a>}
        <p className={`st-sync ${sync.tone}`} role="status" aria-live="polite"><span className="st-sync-dot" aria-hidden="true" />{translateUi(sync.text)}</p>
        <div className="st-search">
          <Search size={16} aria-hidden="true" />
          {/* Browsers' password managers fill a saved e-mail into the text field
              before any password/key field on the page; this box is not a login
              field: no autocomplete, and read-only until the person focuses it. */}
          <input type="search" name="arvio-settings-search" autoComplete="off" autoCorrect="off" spellCheck={false} data-1p-ignore="" data-lpignore="true" data-form-type="other"
            readOnly={searchLocked} onFocus={() => setSearchLocked(false)} onPointerDown={() => setSearchLocked(false)}
            value={query} onChange={(e) => setQuery(e.target.value)} placeholder={translateUi("Search settings")} aria-label={translateUi("Search settings")}
            onKeyDown={(e) => { if (e.key === "Escape" && query) { e.stopPropagation(); setQuery(""); } }} />
          {query && <button type="button" className="st-search-clear" aria-label={translateUi("Clear search")} onClick={() => setQuery("")}><X size={16} /></button>}
        </div>
        <nav className="st-nav">
          {GROUPS.map((group) => {
            const items = sections.filter((s) => s.group === group.id);
            if (!items.length) return null;
            const Icon = group.icon;
            const current = active.group === group.id && !results;
            const summary = summaries[group.id];
            return (
              <button type="button" key={group.id} className={`st-nav-item ${current ? "is-active" : ""}`}
                aria-current={current ? "page" : undefined} onClick={() => open(items[0].id)}>
                <Icon size={18} aria-hidden="true" />
                <span className="st-nav-label">{translateUi(group.label)}
                  {items.length > 1 && <small>{items.map((item) => translateUi(item.label)).join(", ")}</small>}</span>
                {summary && <span className="st-nav-summary">{summary}</span>}
                <ChevronRight size={16} className="st-nav-chevron" aria-hidden="true" />
              </button>
            );
          })}
        </nav>
        <div className="st-legend-list" aria-label={translateUi("Where settings apply")}>
          <p>{translateUi("Where settings apply")}</p>
          <div><ScopeBadge scope="all" />{translateUi("Android, TV and ARVIO Web")}</div>
          <div><ScopeBadge scope="android" />{translateUi("Only the Android and TV app")}</div>
          <div><ScopeBadge scope="web" />{translateUi("ARVIO Web in any browser")}</div>
          <div><ScopeBadge scope="browser" />{translateUi("Not synced")}</div>
        </div>
      </aside>

      <div className="st-main" ref={mainRef}>
        {results ? (
          <>
            <header className="st-section-head">
              <div>
                <h2>{translateUi("Search results")}</h2>
                <p>{results.length ? translateUi("{value0} settings match “{value1}”.", { value0: results.length, value1: query.trim() }) : translateUi("Nothing matches “{value0}”.", { value0: query.trim() })}</p>
              </div>
            </header>
            {results.length > 0 && (
              <section className="st-group">
                <div className="st-results">
                  {results.map((entry) => (
                    <button type="button" className="st-result" key={`${entry.section}:${entry.id ?? entry.label}`} onClick={() => open(entry.section, entry.id)}>
                      <span>
                        <strong>{translateUi(entry.label)}</strong>
                        <small>{[...new Set([translateUi(groupOf(entry.section).label), translateUi(labelOf(entry.section))])].join(" › ")}</small>
                      </span>
                      {entry.scope && <ScopeBadge scope={entry.scope} />}
                    </button>
                  ))}
                </div>
              </section>
            )}
          </>
        ) : (
          <>
            <button type="button" className="st-back" onClick={closeDetail}><ChevronLeft size={20} /> {translateUi("Settings")}</button>
            {pages.length > 1 && (
              <nav className="st-pages" aria-label={translateUi(groupOf(active.id).label)} ref={pagesRef}>
                {pages.map((page) => (
                  <button type="button" key={page.id} className={page.id === active.id ? "is-active" : ""}
                    aria-current={page.id === active.id ? "page" : undefined} onClick={() => open(page.id)}>{translateUi(page.label)}</button>
                ))}
              </nav>
            )}
            <SettingsSectionBoundary section={active.id}>
              <SectionBody section={active.id} open={open} />
            </SettingsSectionBoundary>
          </>
        )}
      </div>
    </div>
  );
}


class SettingsSectionBoundary extends Component<{ section: SectionId; children: ReactNode }, { hasError: boolean; message: string }> {
  state = { hasError: false, message: "" };

  static getDerivedStateFromError(error: unknown) {
    return { hasError: true, message: error instanceof Error ? error.message : "This settings section could not be opened." };
  }

  componentDidUpdate(previous: { section: SectionId }) {
    if (previous.section !== this.props.section && this.state.hasError) this.setState({ hasError: false, message: "" });
  }

  componentDidCatch(error: unknown) {
    console.error("Settings section failed", error);
  }

  render() {
    if (!this.state.hasError) return this.props.children;
    return <SettingsError message={this.state.message} retry={() => this.setState({ hasError: false, message: "" })} />;
  }
}

function SettingsError({ message, retry }: { message: string; retry: () => void }) {
  const translateUi = useTranslation();
  return (
    <section className="st-group">
      <div className="st-group-head"><h3>{translateUi("Settings section unavailable")}</h3><p>{translateUi(message)}</p></div>
      <div className="st-group-foot"><button type="button" className="st-btn" onClick={retry}>{translateUi("Try again")}</button></div>
    </section>
  );
}

function SectionBody({ section, open }: { section: SectionId; open: (id: string, settingId?: string) => void }) {
  switch (section) {
    case "account": return <AccountSection />;
    case "premium": return <PremiumSection />;
    case "profiles": return <ProfilesSection />;
    case "services": return <ServicesSection />;
    case "playback": return <PlaybackSection />;
    case "language": return <LanguageSection />;
    case "subtitles": return <SubtitlesSection />;
    case "ai": return <AiSubtitlesSection openSection={(id) => open(id, id === "language" ? "subtitle-language" : undefined)} />;
    case "addons": return <AddonsSection />;
    case "catalogs": return <CatalogsSection />;
    case "assistant": return <AssistantSection openSection={open} />;
    case "tv": return <LiveTvSection />;
    case "homeserver": return <HomeServerSection />;
    case "telegram":
      return config.telegramEnabled ? <TelegramSection /> : null;
    case "metadata": return <MetadataSection />;
    case "homestyle": return <HomeStyleSection />;
    case "appearance": return <AppearanceSection />;
    case "android": return <AndroidTvSection />;
    case "browser": return <BrowserSection />;
    case "credits": return <AboutSection />;
    default: return null;
  }
}
