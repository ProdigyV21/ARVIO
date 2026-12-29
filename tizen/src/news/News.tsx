// The News page (Android's NewsScreen.kt and TvNewsPage.kt): the story the remote is on shows large
// at the top, and a row for every topic moves under it.
import { memo, useEffect, useLayoutEffect, useMemo, useRef, useState } from "react";
import { kidsLevelOf } from "@/lib/kids";
import { useAppPick } from "@/lib/store";
import type { NewsArticle } from "~/data/news";
import { useProfileId, usePrefs } from "~/data/prefs";
import { Choices, Pill, type Pick } from "~/ui/Choices";
import { F, focusElement, focusRoot, useKeys } from "~/ui/focus";
import type { IconName } from "~/ui/icons";
import { CrossImage, Icon, useStable, useT } from "~/ui/kit";
import { Lanes, resolve, type Lane, type LanesHandle, type Spot } from "~/ui/Lanes";
import { nav, useNav } from "~/ui/nav";
import { focusBar } from "~/ui/TopBar";
import { SourcesDialog, TopicsDialog } from "./Dialogs";
import type { Article, Story } from "./model";
import { alsoAt, joined, NewsPicture, outletCount, TitlePill, TOPIC_NAMES, useAgo, useLoadedPicture } from "./parts";
import { Reader } from "./Reader";
import { isRead, newsOf, pictureOf, providerOf, TOP, useNews, visibleSections, type NewsState } from "./store";
import type { Title } from "./titles";

const HERO = 392, TOP_INSET = 148, SOURCES = "sources", ALL = "all";
/** Where the remote was, for a visit to another page and back. */
const spots = new Map<string, Spot | null>();

export function News({ hidden }: { hidden: boolean }) {
  const t = useT(), ago = useAgo();
  const profile = useProfileId();
  const news = newsOf(profile), state = useNews(news);
  const { newsSourcesJson } = usePrefs();
  const { settings, activeProfile, continueWatching, watchlist, openDetails } = useAppPick("settings", "activeProfile", "continueWatching", "watchlist", "openDetails");
  const { bar, barFocused, article: fromHome } = useNav();
  const [spot, setSpotNow] = useState<Spot | null>(spots.get(profile) ?? null);
  const setSpot = (next: Spot | null) => { spots.set(profile, next); setSpotNow(next); };
  const [menu, setMenu] = useState<{ title: string; items: Pick[] } | null>(null);
  const [dialog, setDialog] = useState<"sources" | "topics" | null>(null);
  const rows = useRef<LanesHandle>(null), sentinel = useRef<HTMLDivElement>(null), page = useRef<HTMLDivElement>(null);

  useLayoutEffect(() => { news.select(newsSourcesJson); }, [news, newsSourcesJson]);
  useEffect(() => { if (!hidden) news.shown(continueWatching, watchlist, settings.language || "en-US", Boolean(activeProfile && kidsLevelOf(activeProfile))); /* eslint-disable-next-line react-hooks/exhaustive-deps */ }, [hidden, news]);
  // A story picked on Home opens straight in the reader; closing it goes back there.
  const toHome = useRef(false);
  useLayoutEffect(() => {
    if (!fromHome) return;
    toHome.current = true;
    news.openArticle((fromHome as NewsArticle).article);
  }, [fromHome, news]);
  useEffect(() => () => news.close(), [news]);

  const openTitle = (title: Title) => { void openDetails({ id: title.id, title: title.name, mediaType: title.series ? "tv" : "movie" }); };
  const showSource = (source: string | null) => { setSpot(null); news.showSource(source); };
  const pages: Pick[] = [
    { label: t("Choose sources"), icon: "tuneO", run: () => setDialog("sources") }, { label: t("Choose topics"), icon: "checkCircleO", run: () => setDialog("topics") },
    { label: t("Refresh"), icon: "refreshO", run: () => { setSpot(null); news.refresh(); } }
  ];

  const sections = visibleSections(state), empty = !state.providers.length || !sections.length;
  const lanes = useMemo<Lane[]>(() => {
    if (empty) return [];
    const only = state.source && providerOf(state, state.source)?.name, name = (text: string) => <h2>{joined([only, text])}</h2>;
    const list = sections.map((section): Lane => ({
      id: section.id, title: name(t(section.topic ? TOPIC_NAMES[section.topic] : "Top stories")), width: 424, head: 96, height: 370,
      keys: section.stories.length ? section.stories.map((story) => story.article.link) : ["", "w1", "w2", "w3", "w4"],
      card: (index, focused) => {
        const story = section.stories[index];
        if (!story) return <div className={`news-card is-waiting ${focused ? "is-focused" : ""}`}><div className="news-face" /></div>;
        const { article } = story, outlet = providerOf(state, article.provider)?.name, count = outletCount(story);
        return <StoryCard article={article} focused={focused} meta={joined([outlet, ago(article.at, true)])} name={outlet} url={pictureOf(state, article)} read={isRead(state, article)} onNeed={news.needPicture}
          tag={count < 2 ? null : t("%d sources", count)} />;
      }
    }));
    const tiles: Array<{ key: string; label: string; icon?: IconName; problem?: boolean; chosen?: boolean }> = [
      { key: ALL, label: t("All sources"), chosen: !state.source },
      ...state.providers.map((provider) => ({ key: provider.id, label: provider.name, problem: state.failed.includes(provider.name), chosen: state.source === provider.id })),
      ...pages.map((choice, index) => ({ key: `page-${index}`, label: choice.label, icon: choice.icon }))
    ];
    list.push({
      id: SOURCES, title: <h2>{t("Sources")}</h2>, head: 96, height: 124, keys: tiles.map((tile) => tile.key),
      card: (index, focused) => {
        const { label, icon, problem, chosen } = tiles[index], shown = icon ?? (chosen ? "check" : undefined);
        return <div className={`news-tile ${focused ? "is-focused" : ""} ${chosen ? "is-chosen" : ""}`}>{shown && <Icon name={shown} size={18} />}<span>{label}{problem && <small>{t("Could not load")}</small>}</span></div>;
      }
    });
    return list;
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [state.sections, state.providers, state.source, state.failed, state.pictures, state.read, t, ago]);

  // Until the viewer moves, the first story stays under the remote, whichever story that becomes.
  const at = resolve(lanes, spot), lane = lanes[at.lane] as Lane | undefined, key = lane?.keys[at.card] ?? "";
  const section = state.sections.find((entry) => entry.id === lane?.id && entry.stories.length);
  const story = section?.stories.find((entry) => entry.article.link === key);
  const heroSection = section ?? sections.find((entry) => entry.stories.length), hero = story ?? heroSection?.stories[0];
  useEffect(() => { if (lane && lane.id !== SOURCES) news.loadFrom(lane.id); }, [news, lane?.id, section?.loadedAt === 0]); // eslint-disable-line react-hooks/exhaustive-deps

  const reader = state.reader, reading = Boolean(reader), over = Boolean(menu || dialog);
  const focusPage = useStable(() => { const first = empty ? page.current?.querySelector(".news-empty [data-f]") : null; return focusElement(first ?? sentinel.current); });
  useEffect(() => { if (!hidden && !over && !reading && !barFocused && focusRoot() === document.body) focusPage(); /* eslint-disable-next-line react-hooks/exhaustive-deps */ }, [hidden, over, reading, empty]);
  const toBar = () => { nav.showBar(); return focusBar(); };

  const storyMenu = (target: Story) => {
    const title = state.titles[target.article.link], items: Pick[] = [], outlets = new Set<string>([target.article.provider]);
    if (title) items.push({ label: t("Open %1$s", title.name), icon: "movie", run: () => openTitle(title) });
    for (const other of target.others) {
      const outlet = providerOf(state, other.provider);
      if (!outlet || outlets.has(outlet.id)) continue;
      outlets.add(outlet.id);
      items.push({ label: t("Read at %1$s", outlet.name), icon: "openInNew", run: () => news.openArticle(other) });
    }
    const own = providerOf(state, target.article.provider);
    if (state.source) items.push({ label: t("All sources"), icon: "publicO", run: () => showSource(null) });
    else if (own) items.push({ label: t("More from %1$s", own.name), icon: "newspaper", run: () => showSource(own.id) });
    setMenu({ title: target.article.title, items: [...items, ...pages] });
  };
  useKeys((press) => {
    if (focusRoot() !== document.body) return false;
    if (barFocused) { if (press.key !== "down") return false; focusPage(); return true; }
    if (press.key === "back") { if (state.source) { nav.showBar(); showSource(null); } else toBar(); return true; }
    if (empty) return press.key === "up" ? toBar() : false;
    if (press.key === "up" || press.key === "down" || press.key === "left" || press.key === "right") {
      if (!spot && lane) setSpot({ lane: lane.id, key });
      if (press.key === "up" && at.lane === 0) { if (!press.repeat) toBar(); return true; }
      const moved = rows.current?.move(press.key, press.repeat);
      if (press.key === "down" && (moved || at.lane > 0)) nav.hideBar();
      if (press.key === "up" && at.lane === 1) nav.showBar();
      return true;
    }
    if (press.key === "ok" && lane) {
      if (lane.id !== SOURCES) { if (story) news.openStory(story, lane.id); }
      else if (key.startsWith("page-")) pages[Number(key.slice(5))].run();
      else showSource(key === ALL ? null : key);
      return true;
    }
    if ((press.key === "okLong" || press.key === "menu") && story) { storyMenu(story); return true; }
    return false;
  }, !hidden && !reading, 0);

  const closeReader = () => {
    // The cursor goes back to the story that was read last.
    if (reader?.section) setSpot({ lane: reader.section, key: reader.article.link });
    news.close();
    if (toHome.current) { toHome.current = false; nav.leaveNews(); }
  };
  const barShown = bar || barFocused;
  return <div className="page news" ref={page} style={{ visibility: hidden ? "hidden" : "visible" }}>
    {!empty && hero && <Backdrop article={hero.article} url={pictureOf(state, hero.article)} />}
    <div className={`news-body ${barShown ? "" : "is-lifted"}`} style={{ top: TOP_INSET }}>
      {empty ? <Empty state={state} onRefresh={() => news.refresh()} onSources={() => setDialog("sources")} /> : <>
        <div className="news-hero" style={{ height: HERO }}>{hero && <Hero key={hero.article.link} state={state} story={hero} onRest={() => news.focused(hero.article, heroSection?.id ?? TOP)} />}</div>
        <Lanes lanes={lanes} spot={spot} onSpot={setSpot} focused={!barFocused && !hidden && !over && !reading} top={HERO} handle={rows} allLit={!spot && barFocused} />
      </>}
    </div>
    <F className="sentinel" elementRef={sentinel} />
    {reader && <Reader state={state} reader={reader} hidden={hidden} onStep={(step) => news.beside(step)} onTitle={openTitle} onNeed={news.needPicture} onClose={closeReader} />}
    {menu && <Choices title={menu.title} items={menu.items} onClose={() => setMenu(null)} />}
    {dialog === "topics" && <TopicsDialog onClose={() => setDialog(null)} />}
    {dialog === "sources" && <SourcesDialog onClose={() => setDialog(null)} />}
  </div>;
}

const StoryCard = memo(function StoryCard({ article, focused, meta, name, url, tag, read, onNeed }: { article: Article; focused: boolean; meta: string; name?: string; url: string | null; tag: string | null; read: boolean; onNeed: (article: Article) => void }) {
  return <div className={`news-card ${focused ? "is-focused" : read ? "is-read" : ""}`}>
    <div className="news-face"><NewsPicture article={article} url={url} name={name} onNeed={onNeed} />{tag && <span className="news-tag">{tag}</span>}</div>
    <p>{meta}</p><h3 dir="auto">{article.title}</h3>
  </div>;
});

/** The picture of the story, at the top right and fading into the black. */
function Backdrop({ article, url }: { article: Article; url: string | null }) {
  const { src, small } = useLoadedPicture(article, url, 180);
  return <div className={`news-backdrop ${small ? "is-small" : ""}`}><CrossImage src={src} ms={450} /><div className="news-shade" /></div>;
}

function Hero({ state, story, onRest }: { state: NewsState; story: Story; onRest: () => void }) {
  const t = useT(), ago = useAgo();
  const { article } = story, title = state.titles[article.link];
  const [long, setLong] = useState(article.title.length > 64);
  const name = useRef<HTMLHeadingElement>(null);
  // A long headline is set smaller, so that all of it fits.
  useLayoutEffect(() => { if (!long && name.current && name.current.scrollHeight > name.current.clientHeight + 4) setLong(true); }, [long]);
  const rest = useStable(onRest);
  useEffect(() => { const timer = window.setTimeout(rest, 400); return () => window.clearTimeout(timer); }, [rest]);
  const outlet = providerOf(state, article.provider)?.name, more = joined([ago(article.at, false), alsoAt(t, state, story)], "  ·  ");
  return <>
    <p className="news-hero-meta">{outlet && <b>{outlet}</b>}{outlet && more && "  ·  "}{more}</p>
    <h1 ref={name} className={long ? "is-long" : ""} dir="auto">{article.title}</h1>
    {article.summary && <p className="news-hero-text" dir="auto">{article.summary}</p>}
    {title && <TitlePill title={title} hint={t("Hold OK")} size={12} />}
  </>;
}

function Empty({ state, onRefresh, onSources }: { state: NewsState; onRefresh: () => void; onSources: () => void }) {
  const t = useT();
  const none = !state.providers.length;
  return <div className="news-empty">
    <Icon name="newspaper" size={48} />
    <h2>{t(none ? "No news sources yet" : state.failed.length ? "No headlines right now" : "None of your sources covers these topics")}</h2>
    {!none && state.failed.length > 0 && <p>{t("Could not load %1$s", state.failed.join(", "))}</p>}
    <div data-group="">{!none && <Pill label={t("Refresh")} icon="refreshO" filled onOk={onRefresh} />}<Pill label={t("Choose sources")} icon="tuneO" filled={none} onOk={onSources} /></div>
  </div>;
}
