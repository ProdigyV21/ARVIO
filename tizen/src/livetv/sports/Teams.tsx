// The pages of the teams that are followed: table, next games and last results (Android's SportsTeamPageDialog.kt).
import { useEffect, useMemo, useState } from "react";
import { useLanguage } from "@/lib/i18n";
import { jsonRequest } from "@/lib/http";
import { followKey, type SportsFollow } from "@/lib/sportsFollows";
import { sportOf } from "~/shims/sportsGuide";
import { F, Overlay } from "~/ui/focus";
import { timeText, useClockFormat, useT } from "~/ui/kit";
import { leagueName, sportTitle } from "./hub";
import { Mark } from "./Mark";
import { badgeUrl, metadataUrl, teamQuery } from "./pictures";
import { dateText } from "./Sports";

interface Standing { rank: number; team: string; badge: string | null; played?: number; difference?: number; points?: number; own: boolean }
interface TeamGame { startsAt: number; opponent: string; badge: string | null; home: boolean; league?: string; own?: number; other?: number; result?: string }
interface Page { name: string; badge: string | null; sport?: string; country?: string; league?: string; standingsTitle?: string; standings: Standing[]; next: TeamGame[]; last: TeamGame[] }

const text = (value: unknown) => typeof value === "string" && value.trim() ? value.trim().slice(0, 120) : undefined;
const number = (value: unknown) => typeof value === "number" && Number.isFinite(value) ? Math.trunc(value) : undefined;
const list = (value: unknown) => (Array.isArray(value) ? value.filter((item) => item && typeof item === "object").slice(0, 60) : []) as Array<Record<string, unknown>>;
function parse(payload: unknown): Page | null {
  const data = payload as Record<string, unknown> | null;
  if (!data || data.version !== 1 || data.found !== true) return null;
  const game = (row: Record<string, unknown>): TeamGame | null => {
    const home = row.home === true, startsAt = typeof row.startsAt === "number" ? row.startsAt : Date.parse(String(row.startsAt)), opponent = text(home ? row.awayTeam : row.homeTeam);
    const homeScore = number(row.homeScore), awayScore = number(row.awayScore);
    return opponent && Number.isFinite(startsAt) ? { startsAt, opponent, badge: badgeUrl(home ? row.awayBadge : row.homeBadge), home, league: text(row.league), own: home ? homeScore : awayScore, other: home ? awayScore : homeScore, result: ["W", "D", "L"].find((result) => result === row.result) } : null;
  };
  const games = (value: unknown) => list(value).map(game).filter((row): row is TeamGame => row !== null);
  return {
    name: text(data.name) ?? "", badge: badgeUrl(data.badge), sport: text(data.sport), country: text(data.country), league: text(data.league), standingsTitle: text(data.standingsTitle),
    standings: list(data.standings).map((row, index) => ({ rank: number(row.rank) ?? index + 1, team: text(row.team) ?? "", badge: badgeUrl(row.badge), played: number(row.played), difference: number(row.difference), points: number(row.points), own: row.highlight === true })).filter(({ team }) => team),
    next: games(data.next), last: games(data.last)
  };
}
const pages = new Map<string, { at: number; page: Page | null }>();
async function loadTeam(name: string, sport?: string): Promise<Page | null> {
  const query = teamQuery(name, sport), known = pages.get(query), url = metadataUrl(`team=${encodeURIComponent(query)}`);
  if (known && Date.now() - known.at < 600_000) return known.page;
  if (!url) return known?.page ?? null;
  try {
    const page = parse(await jsonRequest<unknown>(url, { signal: AbortSignal.timeout(10_000) }));
    pages.set(query, { at: Date.now(), page });
    return page;
  } catch { return known?.page ?? null; }
}
/** The rows of the table around the team. */
function aroundTeam(rows: Standing[], limit: number): Standing[] {
  if (rows.length <= limit) return rows;
  const at = Math.max(0, rows.findIndex(({ own }) => own)), start = Math.max(0, Math.min(rows.length - limit, at - Math.floor(limit / 2)));
  return rows.slice(start, start + limit);
}
/** Android keeps "AMERICAN_FOOTBALL", the web app "american-football". */
const sportId = (sport?: string) => sport?.toLowerCase().replace(/_/g, "-");

export function TeamPages({ follows, onClose }: { follows: SportsFollow[]; onClose: () => void }) {
  const t = useT();
  const teams = useMemo(() => follows.filter(({ kind }) => kind === "team"), [follows]);
  const [chosen, setChosen] = useState<SportsFollow | undefined>(teams[0]);
  return <Overlay className="scrim" onClose={onClose}><div className="teams">
    {!teams.length ? <F className="teams-none" auto onOk={onClose}>{t("Follow a team from any game to see its table and upcoming games here.")}</F> : <>
      <div className="teams-list" data-group="" data-lock="all" data-scroll="y" data-edge="20">
        <h3>{t("Team pages")}</h3>
        {teams.map((team, index) => <F key={followKey(team)} className={`teams-item ${team === chosen ? "is-chosen" : ""}`} auto={index === 0} onFocus={() => setChosen(team)}>
          <Mark name={team.name} sport={sportId(team.sport)} size={34} /><span><b>{team.name}</b>{team.sport && <small>{t(sportTitle(sportId(team.sport)!))}</small>}</span>
        </F>)}
      </div>
      {chosen && <Team key={followKey(chosen)} team={chosen} />}
    </>}
  </div></Overlay>;
}

function Team({ team }: { team: SportsFollow }) {
  const t = useT(), language = useLanguage(), clock = useClockFormat(), sport = sportId(team.sport);
  const [state, setState] = useState<{ busy: boolean; page: Page | null }>({ busy: true, page: null });
  useEffect(() => {
    let on = true;
    // A short pause, so running down the list does not fetch every team on the way.
    const timer = window.setTimeout(() => { void loadTeam(team.name, sport).then((page) => { if (on) setState({ busy: false, page }); }); }, 180);
    return () => { on = false; window.clearTimeout(timer); };
  }, [team.name, sport]);
  const { page, busy } = state, place = page?.standings.find(({ own }) => own);
  const form = (page?.last ?? []).map(({ result }) => result).filter((result): result is string => Boolean(result)).slice(0, 5).reverse();
  const kind = page?.sport ? sportOf(page.sport)?.id : sport;
  const about = [page?.league, page?.country].filter(Boolean).join(" · ") || (sport ? t(sportTitle(sport)) : "");
  return <div className="team">
    <div className="team-head">
      <span className="team-crest"><Mark name={team.name} badge={page?.badge} sport={sport} size={76} /></span>
      <div className="grow"><h2>{page?.name || team.name}</h2>{about && <p>{about}</p>}
        {page && <div className="team-stats">
          {place && <span className="team-stat"><small>{t("Position")}</small><b>#{place.rank}</b></span>}
          {place?.points !== undefined && <span className="team-stat"><small>{t("Pts")}</small><b>{place.points}</b></span>}
          {form.length > 0 && <span className="team-form">{form.map((result, index) => <i key={index} className={`is-${result.toLowerCase()}`}>{result}</i>)}</span>}
        </div>}
      </div>
    </div>
    {!page ? <p className={`team-text ${busy ? "is-busy" : ""}`}>{t(busy ? "Loading team…" : "No details found for this team yet.")}</p> : <div className="team-body">
      <div className="team-games">
        <h4>{t("Upcoming")}</h4>
        {!page.next.length && <p className="team-quiet">{t("No upcoming games listed")}</p>}
        {page.next.slice(0, 5).map((game, index) => <div key={index} className={`team-next ${index === 0 ? "is-first" : ""}`}>
          <span className="team-when"><b>{dateText(game.startsAt, language)}</b><small>{timeText(game.startsAt, clock)}</small></span>
          <Mark name={game.opponent} badge={game.badge} sport={kind} size={30} />
          <span className="team-who"><b>{game.opponent}</b>{game.league && <small>{game.league}</small>}</span>
          <u>{t(game.home ? "Home" : "Away")}</u>
        </div>)}
        {page.last.length > 0 && <><h4 className="is-second">{t("Recent results")}</h4><div className="team-results">{page.last.slice(0, 5).reverse().map((game, index) => <div key={index} className={`team-result is-${(game.result ?? "none").toLowerCase()}`}>
          <Mark name={game.opponent} badge={game.badge} sport={kind} size={30} /><b>{game.own !== undefined && game.other !== undefined ? `${game.own}–${game.other}` : "–"}</b><small>{game.result ?? ""}</small>
        </div>)}</div></>}
      </div>
      {page.standings.length > 0 && <div className="team-table">
        <h4>{page.standingsTitle ? leagueName(page.standingsTitle) : t("Standings")}</h4>
        <div>
          <p className="is-head"><i>#</i><b /><span>{t("P")}</span><span>{t("GD")}</span><strong>{t("Pts")}</strong></p>
          {aroundTeam(page.standings, 8).map((row) => <p key={`${row.rank}-${row.team}`} className={row.own ? "is-own" : ""}><i>{row.rank}</i><Mark name={row.team} badge={row.badge} sport={kind} size={20} /><b>{row.team}</b>
            <span>{row.played ?? "–"}</span><span>{row.difference === undefined ? "–" : row.difference > 0 ? `+${row.difference}` : row.difference}</span><strong>{row.points ?? "–"}</strong></p>)}
        </div>
      </div>}
    </div>}
  </div>;
}
