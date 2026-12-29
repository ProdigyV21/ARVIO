// The "For you" banner of the Cards home style: a few slides, each another reason to press OK.
import { useEffect, useMemo, useState } from "react";
import { authClient } from "@/lib/store/clients";
import { requestPlayOnOpen } from "@/lib/playIntent";
import { loadSportsMetadata, type SportsEventArtwork } from "@/lib/sportsArtwork";
import { sportsFollowKey } from "@/lib/sportsFollows";
import { sportsScope, useSportsPreferences } from "@/lib/sportsPreferences";
import { useAppPick } from "@/lib/store";
import type { MediaItem } from "@/lib/types";
import { useFacts } from "~/data/facts";
import type { HomeRow } from "~/data/homeRows";
import { newsHeadlines, type NewsArticle } from "~/data/news";
import { usePrefs } from "~/data/prefs";
import { useOpenLive } from "~/livetv/open";
import { focusRoot, useKeys } from "~/ui/focus";
import { CrossImage, Icon, Img, sized, timeText, useClockFormat, useT } from "~/ui/kit";
import { useAgo } from "~/news/parts";
import { nav } from "~/ui/nav";
import { MetaLine } from "./Meta";
import { Trailer, useTrailer } from "./Trailer";

type Kind = "continue" | "team" | "news" | "new_episode" | "watchlist" | "popular";
const KINDS: Kind[] = ["continue", "team", "news", "new_episode", "watchlist", "popular"];
const QUOTA: Record<Kind, number> = { continue: 2, team: 2, news: 2, new_episode: 1, watchlist: 1, popular: 2 };
export interface Slide { kind: Kind; key: string; item?: MediaItem; game?: SportsEventArtwork; article?: NewsArticle }

export function billboardConfig(value: unknown): { order: Kind[]; on: Set<Kind> } {
  const order: Kind[] = [], on = new Set<Kind>();
  for (const raw of typeof value === "string" ? value.split(",") : []) {
    const kind = raw.replace(/^-/, "").trim() as Kind;
    if (!KINDS.includes(kind) || order.includes(kind)) continue;
    order.push(kind);
    if (!raw.startsWith("-")) on.add(kind);
  }
  for (const kind of KINDS) if (!order.includes(kind)) { order.push(kind); on.add(kind); }
  return { order, on };
}

const LIVE = 3 * 3_600_000;
const isLive = (game: SportsEventArtwork, now: number) => game.fixture?.status === "live" || Boolean(game.startsAt && !["finished", "postponed", "cancelled"].includes(game.fixture?.status ?? "") && now >= game.startsAt && now - game.startsAt < LIVE);

export function useBillboard(active: boolean, rows: HomeRow[]): Slide[] {
  const { continueWatching, watchlist, activeProfile } = useAppPick("continueWatching", "watchlist", "activeProfile");
  const { homeBillboard } = usePrefs();
  const { follows } = useSportsPreferences(authClient, activeProfile?.id);
  const config = useMemo(() => billboardConfig(homeBillboard), [homeBillboard]);
  const [games, setGames] = useState<SportsEventArtwork[]>([]);
  const [news, setNews] = useState<NewsArticle[]>([]);
  useEffect(() => {
    if (!active || !config.on.has("team") || !follows.length) { setGames([]); return undefined; }
    let live = true;
    const read = async () => {
      const events = await loadSportsMetadata().catch(() => []);
      const now = Date.now();
      const teams = new Set(follows.filter((follow) => follow.kind === "team").map((follow) => sportsFollowKey(follow.name)));
      const leagues = new Set(follows.filter((follow) => follow.kind === "league").map((follow) => sportsFollowKey(follow.name, true)));
      const found = events.filter((event) => event.startsAt && !["finished", "postponed", "cancelled"].includes(event.fixture?.status ?? "") && event.startsAt >= now - LIVE && event.startsAt <= now + 86_400_000)
        .filter((event) => event.title.split(/\s+(?:vs?\.?|–|-|@)\s+/i).some((team) => teams.has(sportsFollowKey(team))) || Boolean(event.fixture?.league && leagues.has(sportsFollowKey(event.fixture.league, true))))
        .sort((a, b) => Number(isLive(b, now)) - Number(isLive(a, now)) || a.startsAt! - b.startsAt!).slice(0, 3);
      if (live) setGames(found);
    };
    const first = window.setTimeout(read, 4000), timer = window.setInterval(read, 300_000);
    return () => { live = false; window.clearTimeout(first); window.clearInterval(timer); };
  }, [active, config, follows]);
  const wantsNews = active && config.on.has("news");
  useEffect(() => {
    if (!wantsNews) { setNews([]); return undefined; }
    let live = true;
    const read = () => { void newsHeadlines(activeProfile?.id ?? "").then((found) => { if (live) setNews(found.filter((article) => article.image).slice(0, 4)); }).catch(() => undefined); };
    const first = window.setTimeout(read, 4000), timer = window.setInterval(read, 20 * 60_000);
    return () => { live = false; window.clearTimeout(first); window.clearInterval(timer); };
  }, [wantsNews, activeProfile?.id]);

  return useMemo(() => {
    if (!active) return [];
    const titles = (kind: Kind, items: MediaItem[]): Slide[] => items.filter((item) => item.id > 0 && (item.backdrop || item.image)).map((item) => ({ kind, key: `${kind}:${item.mediaType}${item.id}`, item }));
    const popular = rows.find((row) => row.kind === "titles" && /^(trending|popular|top10|ranked)/.test(row.id) && row.items.length) ?? rows.find((row) => row.kind === "titles" && row.items.length);
    const all: Record<Kind, Slide[]> = {
      continue: titles("continue", continueWatching), watchlist: titles("watchlist", watchlist), popular: titles("popular", popular?.items ?? []),
      new_episode: titles("new_episode", rows.find((row) => row.id === "home_coming_up")?.items ?? []),
      team: games.map((game) => ({ kind: "team", key: `team:${game.key}`, game })), news: news.map((article) => ({ kind: "news", key: `news:${article.link}`, article }))
    };
    const shown = config.order.filter((kind) => config.on.has(kind)), out: Slide[] = [], used = new Set<string>(), taken = new Map<Kind, number>();
    const take = (kind: Kind, limit: number) => {
      for (const slide of all[kind]) {
        if (out.length >= 6 || (taken.get(kind) ?? 0) >= limit) return;
        const title = slide.item ? `${slide.item.mediaType}${slide.item.id}` : slide.key;
        if (used.has(title)) continue;
        used.add(title);
        out.push(slide);
        taken.set(kind, (taken.get(kind) ?? 0) + 1);
      }
    };
    shown.forEach((kind) => take(kind, 1));
    shown.forEach((kind) => take(kind, QUOTA[kind]));
    if (out.length < 3 && config.on.has("popular")) take("popular", 6);
    return out.sort((a, b) => shown.indexOf(a.kind) - shown.indexOf(b.kind));
  }, [active, rows, continueWatching, watchlist, games, news, config]);
}

const LABEL: Record<Kind, string> = { continue: "Continue Watching", team: "Your team", news: "News", new_episode: "New episode", watchlist: "From your watchlist", popular: "Popular today" };

export function Billboard({ slides, focused, onMenu }: { slides: Slide[]; focused: boolean; onMenu: (item: MediaItem) => void }) {
  const t = useT(), ago = useAgo(), clock = useClockFormat();
  const { openDetails, activeProfile } = useAppPick("openDetails", "activeProfile");
  const { reminders } = useSportsPreferences(authClient, activeProfile?.id);
  const live = useOpenLive();
  const [key, setKey] = useState<string | null>(null);
  const at = Math.max(0, slides.findIndex((slide) => slide.key === key));
  const slide = slides[at];
  const { item, game, article } = slide;
  const facts = useFacts(item, 0);
  const now = Date.now();
  // The trailer starts after two seconds of rest, or at once with the menu key, which also stops it.
  const [wish, setWish] = useState<{ key: string; on: boolean } | null>(null);
  const asked = wish && wish.key === slide.key ? wish.on : null;
  const trailer = useTrailer(item ?? null, focused && asked !== false, asked ? 0 : 2000, Boolean(asked));
  // A reminder knows the channels of its game: that one plays, without it Sports opens.
  const reminder = game && reminders.find((entry) => !entry.dismissed && Math.abs(entry.startsAt - game.startsAt!) < 15 * 60_000 && [game.homeTeam, game.awayTeam].every((team) => !team || entry.title.toLowerCase().includes(team.toLowerCase())));
  const plays = item && slide.kind !== "new_episode";
  useKeys((press) => {
    if (focusRoot() !== document.body) return false;
    if (press.key === "left" || press.key === "right") { if (!press.repeat) setKey(slides[(at + (press.key === "right" ? 1 : -1) + slides.length) % slides.length].key); return true; }
    if (press.key === "ok" || press.key === "play" || press.key === "playpause") {
      if (item) { if (plays) requestPlayOnOpen(item); void openDetails(item); }
      else if (article) nav.openNews(article);
      else if (game) live.watch(game.title, reminder?.channelIds ?? [], reminder?.eventId ?? (game.fixture ? `sportsdb:${game.fixture.id}` : ""));
      return true;
    }
    if (press.key === "okLong" && item) { onMenu(item); return true; }
    if (press.key === "menu" && item) { setWish({ key: slide.key, on: !(asked ?? Boolean(trailer)) }); return true; }
    return false;
  }, focused, 1);
  const score = game && isLive(game, now) && game.fixture?.homeScore !== undefined && game.fixture.awayScore !== undefined ? `${game.fixture.homeScore} – ${game.fixture.awayScore}` : "";
  const day = game?.startsAt ? (new Date(game.startsAt).toDateString() === new Date().toDateString() ? t("Today %1$s", timeText(game.startsAt, clock)) : t("Tomorrow %1$s", timeText(game.startsAt, clock))) : "";
  const label = item ? (slide.kind === "continue" ? item.seasonNumber ? t("Continue S%1$dE%2$d", item.seasonNumber, item.episodeNumber ?? 1) : "Continue" : plays ? "Play" : "More Info") : article ? "Read story" : !reminder?.channelIds.length ? "Open in Sports" : isLive(game!, now) ? "Watch live" : "Watch";
  return <div className={`billboard ${focused ? "is-focused" : ""}`}><div className={`billboard-face ${game ? "is-game" : ""}`}>
    <CrossImage src={item ? sized(item.backdrop || item.image, 1280, "backdrop") : game?.background || article?.image} />
    {trailer && <Trailer key={trailer.id} preview={trailer} large />}
    <div className={`billboard-shade ${game ? "is-dark" : ""}`} />
    <div className="billboard-info" key={slide.key}>
      <span className="billboard-kind">{t(LABEL[slide.kind])}</span>
      {game && game.homeBadge && game.awayBadge && <div className="billboard-teams"><Img src={game.homeBadge} /><b className={score ? "is-score" : ""}>{score || "vs"}</b><Img src={game.awayBadge} /></div>}
      {item ? <Img key={facts?.logo ?? "none"} src={facts?.logo ? sized(facts.logo, 680, "logo") : null} className="billboard-logo" fallback={<h1>{item.title}</h1>} /> : <h1 className={game ? "is-game" : "is-news"}>{game?.title ?? article?.title}</h1>}
      {item && <MetaLine item={item} facts={facts} size={15} age="short" />}
      {item && slide.kind === "continue" && !item.isWatched && (item.progress ?? 0) > 0 && (item.progress ?? 0) < 100 && <div className="billboard-progress"><i style={{ width: `${item.progress}%` }} /></div>}
      {game && <p className="billboard-line">{isLive(game, now) && <b className="billboard-live">{t("LIVE")}</b>}{[game.fixture?.league, isLive(game, now) ? "" : day].filter(Boolean).join("  •  ")}</p>}
      {article && <p className="billboard-line">{[article.source, ago(article.at, false)].filter(Boolean).join("  •  ")}</p>}
      {(item || article) && <p className="billboard-text">{item ? item.overview || facts?.overview : article!.summary}</p>}
      <div className="billboard-actions"><span className="pill"><Icon name={article ? "article" : !game ? "play" : isLive(game, now) ? "liveTv" : "soccer"} size={24} />{t(label)}</span>
        <small style={{ opacity: focused ? 1 : 0 }}>{[slides.length > 1 ? t("◀ ▶ More") : "", item ? t("Hold OK: more info") : "", item ? t("☰ Trailer") : ""].filter(Boolean).join("   ·   ")}</small></div>
    </div>
    {slides.length > 1 && <div className="billboard-dots">{slides.map((entry, index) => <i key={entry.key} className={index === at ? "is-on" : ""} />)}</div>}
  </div></div>;
}
