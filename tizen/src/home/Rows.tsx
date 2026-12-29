// The rows of Home. Cards are placed by hand, frame by frame, so that a held key runs smoothly.
import { memo, useEffect, useImperativeHandle, useLayoutEffect, useRef, useState, type Ref } from "react";
import type { TvHomeStyle } from "@/lib/types";
import type { CatalogConfig, IptvChannel, IptvNowNext, IptvProgram, MediaItem } from "@/lib/types";
import { peekFacts, useFacts, useScene } from "~/data/facts";
import type { HomeRow } from "~/data/homeRows";
import { asset } from "~/platform/net";
import { useAppPick, useAppSelector } from "@/lib/store";
import { Icon, Img, sized, useNow, useT } from "~/ui/kit";
import { RailMotion } from "~/ui/motion";
import { Poster } from "~/ui/Poster";
import { MetaLine, timeLeft } from "./Meta";
import { Trailer, type Preview } from "./Trailer";

// Screen pixels; 1 dp is 2 px.
const START = 72;
export interface Size { layout: "window" | "slide"; card: number; wide: number; tall: number; gap: number; head: number; below: number; total: number }

export function sizeOf(row: HomeRow, style: TvHomeStyle): Size {
  const make = (size: Omit<Size, "total">): Size => ({ ...size, total: size.head + size.tall + size.below });
  if (style !== "classic" && (row.kind === "titles" || row.kind === "channels")) return make({ layout: "window", card: 295, wide: 787, tall: 443, gap: 24, head: style === "cards" ? 64 : 55, below: style === "cards" ? 174 : 12 });
  if (style !== "classic" && row.kind === "continue") return make({ layout: "slide", card: 562, wide: 562, tall: 316, gap: 24, head: style === "cards" ? 64 : 55, below: style === "cards" ? 174 : 12 });
  // 210 x 118 dp, or 105 x 157 dp.
  const landscape = row.kind === "continue" || !row.poster;
  return make(landscape ? { layout: "slide", card: 420, wide: 420, tall: 236, gap: 28, head: style === "classic" ? 72 : 71, below: style === "classic" ? 96 : 97 } : { layout: "slide", card: 210, wide: 210, tall: 315, gap: 28, head: style === "classic" ? 72 : 71, below: style === "classic" ? 103 : 104 });
}
export const countOf = (row: HomeRow) => row.kind === "collections" ? row.folders.length : row.kind === "channels" ? row.channels.length : row.items.length + (row.viewAll ? 1 : 0);

const same = (a: string, b: string) => a.length > 0 && b.toLowerCase().includes(a.toLowerCase());
const clamp = (value: number, low: number, high: number) => Math.max(low, Math.min(high, value));

const Badge = ({ size = 18, className = "" }: { size?: number; className?: string }) => <span className={`seen ${className}`} style={{ width: size * 2, height: size * 2 }}><Icon name="check" size={size * 8 / 14} /></span>;
const Rank = ({ rank, width }: { rank: number; width: number }) => rank <= 10 ? <img className="rank" src={`drawable/rank_banner_${String(rank).padStart(2, "0")}.webp`} style={{ width: width * 2 }} alt="" /> : null;

export function useSeen(item: MediaItem): boolean {
  const { isSeen } = useAppPick("isSeen");
  return Boolean(item.isWatched) || isSeen(item);
}

/** A poster as it stands behind the window. */
const PosterCard = memo(function PosterCard({ item, rank, ranked }: { item: MediaItem; rank: number; ranked: boolean }) {
  const seen = useSeen(item);
  const facts = useFacts(item.image ? null : item, 200);
  const image = item.image || facts?.poster;
  const [failed, setFailed] = useState(false);
  return <>
    {image && !failed ? <Poster item={item} src={sized(image, 295)} className="cover" onFail={() => setFailed(true)} /> : <>
      <Img src={sized(item.backdrop, 787, "backdrop")} className="cover" /><div className="poster-shade" /><Logo item={item} className="poster-logo" /></>}
    {ranked && <Rank rank={rank} width={30} />}
    {seen && <Badge className="at-bottom" />}
  </>;
});

function Logo({ item, className, width = 300 }: { item: MediaItem; className: string; width?: number }) {
  const facts = useFacts(item, 60);
  return <Img key={facts?.logo ?? "none"} src={sized(facts?.logo, width, "logo")} className={className} fallback={<b className={`${className} is-text`}>{item.title}</b>} />;
}

/** The open card's picture: another scene of the title than the one behind the whole screen. */
const Scene = memo(function Scene({ item, rank, ranked, still, big, preview }: { item: MediaItem; rank: number; ranked: boolean; still: boolean; big: boolean; preview?: Preview | null }) {
  const seen = useSeen(item);
  const facts = useFacts(item, 0);
  const scene = useScene(item, still && !big);
  const main = item.backdrop || facts?.backdrop || item.image;
  return <>
    <Img src={sized(main, 787, "backdrop")} className="cover" />
    {scene && <Img src={sized(scene, 787, "backdrop")} className="cover is-slow" />}
    {preview && <Trailer key={preview.id} preview={preview} zoom={1.3} />}
    <div className="window-shade" />
    <Logo item={item} className={`window-logo ${big ? "is-big" : ""}`} width={200} />
    {ranked && <Rank rank={rank} width={big ? 38 : 30} />}
    {seen && <Badge className="at-window" />}
  </>;
});

/** Progress of the film or the episode itself, not of a series whose next episode was not started. */
const underway = (item: MediaItem) => !item.isWatched && (item.progress ?? 0) >= 1 && (item.progress ?? 0) < 90;

const ContinueCard = memo(function ContinueCard({ item, hero }: { item: MediaItem; hero: boolean }) {
  const t = useT();
  // Like Android, this row shows how far someone is, not that the show was started.
  const seen = Boolean(item.isWatched);
  const scene = useScene(item, hero && !item.episodeStill);
  const facts = useFacts(item, 60);
  const episode = item.mediaType === "tv" && item.seasonNumber ? `S${item.seasonNumber} • E${item.episodeNumber ?? 1}` : "";
  const left = timeLeft(item, t);
  return <>
    <Img src={sized(item.episodeStill || scene || item.backdrop || facts?.backdrop || item.image, 562, item.episodeStill ? "still" : "backdrop")} className="cover" />
    <div className="continue-shade" />
    <div className="continue-text">
      <Logo item={item} className="continue-logo" width={264} />
      {(episode || left) && <p>{episode && <><b>{episode}</b><span>{item.episodeTitle}</span></>}{left && <b className="is-left">{left}</b>}</p>}
      {underway(item) && <div className="continue-bar"><i style={{ width: `${item.progress}%` }} /></div>}
    </div>
    {seen && <Badge className="at-top" />}
  </>;
});

const LandscapeCard = memo(function LandscapeCard({ item, poster, ranked, rank, continuing }: { item: MediaItem; poster: boolean; ranked: boolean; rank: number; continuing: boolean }) {
  const seen = useSeen(item) && (!continuing || Boolean(item.isWatched));
  const t = useT(), facts = useFacts(poster ? null : item, 160);
  const right = continuing ? timeLeft(item, t) || (item.mediaType === "tv" && !item.progress && !item.isWatched ? t("New Episode") : "") : "";
  return <>
    {poster ? <Poster item={item} src={sized(item.image || item.backdrop, 210)} className="cover" /> : <Img src={sized((continuing && item.episodeStill) || item.backdrop || item.image, 420, "backdrop")} className="cover" />}
    {!poster && facts?.logo && <Img src={sized(facts.logo, 228, "logo")} className="small-logo" />}
    {ranked && <Rank rank={rank} width={poster ? 38 : 30} />}
    {seen && <Badge className="at-corner" size={14} />}
    {continuing && underway(item) && <div className="card-bar"><i style={{ width: `${item.progress}%` }} /></div>}
    {continuing && right && <span className="card-tag at-right">{right}</span>}
    {continuing && !item.isWatched && item.mediaType === "tv" && item.seasonNumber && <span className="card-tag at-episode">{t("S%1$d • E%2$d", item.seasonNumber, item.episodeNumber ?? 1)}</span>}
  </>;
});

const Folder = memo(function Folder({ folder }: { folder: CatalogConfig }) {
  const [failed, setFailed] = useState(false);
  const genre = String(folder.collectionGroup).toUpperCase() === "GENRE";
  const art = folder.collectionCoverImageUrl;
  return <>
    {art && !failed ? <img className="cover" src={asset(art)} alt="" onError={() => setFailed(true)} /> : <div className="folder-art"><Icon name="folder" size={30} /></div>}
    {(!folder.collectionHideTitle || !art || failed) && <span className={`folder-name ${genre ? "is-genre" : ""}`}>{folder.name}</span>}
  </>;
});

const Channel = memo(function Channel({ channel }: { channel: IptvChannel }) {
  const name = <b>{channel.name}</b>;
  return <div className="channel-art">{channel.logo ? <Img src={asset(channel.logo)} fallback={name} /> : name}</div>;
});

/** The open card of a channel: its logo, until its own picture plays behind it. */
const ChannelScene = memo(function ChannelScene({ channel, playing }: { channel: IptvChannel; playing: boolean }) {
  return <div className={`channel-scene ${playing ? "is-playing" : ""}`}>{channel.logo ? <Img src={asset(channel.logo)} /> : <b>{channel.name}</b>}</div>;
});

const ViewAll = () => { const t = useT(); return <div className="view-all-card"><Icon name="arrowForward" size={26} /><span>{t("View all")}</span></div>; };

export interface RailHandle { box(): DOMRect | null }

/** The classic card that opened for its trailer (FeaturedMediaCard): 360 dp wide, the name stays below in the picture. */
const OPEN_WIDE = 720, OPEN_TALL = 405;
const OpenCard = memo(function OpenCard({ item, preview }: { item: MediaItem; preview: Preview }) {
  const seen = useSeen(item);
  return <>
    <Img src={sized(item.backdrop || item.image, 720, "backdrop")} className="cover" />
    <Trailer preview={preview} />
    <div className="open-shade" /><span className="open-name">{item.title}</span>
    {seen && <Badge className="at-open" />}
  </>;
});

export const Rail = memo(function Rail({ row, at, held, focused, dimmed, style, accent, playing = "", handle, preview = null }: {
  row: HomeRow; at: number; held: boolean; focused: boolean; dimmed: boolean; style: TvHomeStyle; accent: string; /** The channel whose picture shows in the open card. */ playing?: string; handle?: Ref<RailHandle>; preview?: Preview | null;
}) {
  const size = sizeOf(row, style);
  const { card, wide, gap, tall } = size;
  const slot = card + gap;
  const windowed = size.layout === "window";
  const total = countOf(row);
  const last = (row.kind === "channels" ? row.channels.length : row.items.length) - 1;
  const cards = useRef(new Map<number, HTMLDivElement>());
  const scenes = useRef(new Map<number, HTMLDivElement>());
  const strip = useRef<HTMLDivElement>(null);
  const frame = useRef<HTMLDivElement>(null);
  const motion = useRef<RailMotion | null>(null);
  // Which cards exist: those around the place the rail is at, not where it is going.
  const [near, setNear] = useState(at);
  const nearNow = useRef(at);

  const place = (position: number) => {
    const next = Math.round(position);
    if (next !== nearNow.current) { nearNow.current = next; setNear(next); }
    if (!windowed) { if (strip.current) strip.current.style.transform = `translate3d(${-position * slot}px,0,0)`; return; }
    const leaving = clamp(position - last, 0, 1);
    if (frame.current) frame.current.style.transform = `translate3d(${-leaving * (wide + gap)}px,0,0)`;
    cards.current.forEach((element, index) => {
      const ahead = index - position;
      const x = ahead > 0 ? ahead * slot + (wide - card) * (1 - leaving) : ahead * slot;
      const from = ahead > 0 && index <= last ? clamp(slot * (1 - ahead), 0, card) : 0;
      const to = ahead <= 0 && index <= last ? clamp(slot * -ahead - gap, 0, card) : card;
      const hidden = index === total - 1 && row.viewAll ? false : to <= from;
      element.style.visibility = hidden ? "hidden" : "";
      if (hidden) return;
      element.style.transform = `translate3d(${x}px,0,0)`;
      element.style.clipPath = from > 0 || to < card ? `inset(0 ${card - to}px 0 ${from}px round 12px)` : "";
    });
    scenes.current.forEach((element, index) => {
      const away = index - position;
      const hidden = Math.abs(away) >= 1 && !(index === last && position > last);
      element.style.visibility = hidden ? "hidden" : "";
      if (hidden) return;
      const x = index === last && position > last ? 0 : away > 0 ? away * wide : away * wide * 0.45;
      element.style.transform = `translate3d(${x}px,0,0)`;
      element.style.zIndex = away > 0 ? "2" : "1";
      (element.lastElementChild as HTMLElement).style.opacity = String(away < 0 ? Math.min(0.45, -away * 0.45) : 0);
    });
  };
  const latest = useRef(place);
  latest.current = place;
  if (!motion.current) motion.current = new RailMotion(at, windowed ? 21 : 27.5, (position) => latest.current(position), slot);
  useLayoutEffect(() => { latest.current(motion.current!.position); });
  useEffect(() => () => motion.current!.stop(), []);
  useEffect(() => { if (motion.current!.goal !== at) motion.current!.to(at, held); }, [at, held]);
  useImperativeHandle(handle, () => ({
    box: () => (windowed && at <= last ? frame.current : cards.current.get(at))?.getBoundingClientRect() ?? null
  }), [at, last, windowed]);

  const from = Math.max(0, near - 2), to = Math.min(total - 1, near + Math.ceil((1920 - START) / slot) + 1);
  const shown: number[] = [];
  for (let index = from; index <= to; index++) shown.push(index);
  const keep = (map: Map<number, HTMLDivElement>, index: number) => (element: HTMLDivElement | null) => { if (element) map.set(index, element); else map.delete(index); };
  const open = row.items[Math.min(at, last)];
  // Classic: the card in focus opens half a second after it got the focus, once there is a trailer.
  const opens = !windowed && focused && at <= last ? preview : null;
  const [opened, setOpened] = useState<Preview | null>(null);
  useEffect(() => {
    if (!opens) { setOpened(null); return undefined; }
    const timer = window.setTimeout(() => setOpened(opens), 150);
    return () => window.clearTimeout(timer);
  }, [opens]);
  const wideOpen = opened && opened === opens;
  return (
    <section className={`rail-row ${dimmed ? "is-dimmed" : ""} is-${style}`} style={{ height: size.total }}>
      <h2>{row.title}</h2>
      <div className="rail-cards" style={{ height: tall, left: START, top: size.head }}>
        {row.loading && !row.items.length ? Array.from({ length: 6 }, (_, index) => <div key={index} className="card is-empty" style={{ width: index || !windowed ? card : wide, height: tall, transform: `translateX(${windowed && index ? wide + gap + (index - 1) * slot : index * slot}px)` }} />) : <>
          <div ref={strip} className="rail-strip">
            {shown.map((index) => {
              const all = row.kind !== "collections" && row.kind !== "channels" && index > last;
              const key = row.kind === "collections" ? row.folders[index].id : row.kind === "channels" ? row.channels[index].id : all ? "all" : `${row.items[index].mediaType}${row.items[index].id}:${row.items[index].seasonNumber ?? ""}:${index}`;
              const grown = wideOpen && index === at;
              return <div key={key} ref={keep(cards.current, index)} className={`card ${grown ? "is-open" : ""} ${focused && !windowed && index === at ? "is-focused" : ""} ${all && focused && index === at ? "is-focused" : ""}`}
                style={{ width: grown ? OPEN_WIDE : card, height: grown ? OPEN_TALL : tall, ...(windowed ? {} : { transform: `translate3d(${index * slot + (wideOpen && index > at ? OPEN_WIDE - card : 0)}px,0,0)` }), ["--ring" as string]: accent }}>
                <div className="card-face">
                  {grown ? <OpenCard item={row.items[index]} preview={opened!} /> : all ? <ViewAll /> : row.kind === "collections" ? <Folder folder={row.folders[index]} /> : row.kind === "channels" ? <Channel channel={row.channels[index]} />
                    : windowed ? <PosterCard item={row.items[index]} rank={index + 1} ranked={row.ranked} />
                      : row.kind === "continue" && style !== "classic" ? <ContinueCard item={row.items[index]} hero={style === "cards_hero"} />
                        : <LandscapeCard item={row.items[index]} poster={row.poster && row.kind !== "continue"} ranked={row.ranked} rank={index + 1} continuing={row.kind === "continue"} />}
                </div>
              </div>;
            })}
          </div>
          {windowed && last >= 0 && <div ref={frame} className={`rail-window ${focused && at <= last ? "is-focused" : ""} ${row.kind === "channels" ? "is-channel" : ""}`} style={{ width: wide, height: tall, ["--ring" as string]: accent }}>
            <div className="card-face">
              {shown.filter((index) => index <= last && Math.abs(index - near) <= 1).map((index) => <div key={index} ref={keep(scenes.current, index)} className="scene">
                {row.kind === "channels" ? <ChannelScene channel={row.channels[index]} playing={playing === row.channels[index].id} /> : <Scene item={row.items[index]} rank={index + 1} ranked={row.ranked} still={focused && index === at} big={style === "cards"} preview={focused && index === at ? preview : null} />}<div className="scene-shade" />
              </div>)}
            </div>
          </div>}
        </>}
      </div>
      {style === "cards" && focused && open && <Description key={`${open.mediaType}${open.id}`} item={open} />}
      {style === "cards" && focused && row.kind === "channels" && row.channels[at] && <ChannelDescription key={row.channels[at].id} channel={row.channels[at]} />}
    </section>
  );
}, (before, after) => before.row === after.row && before.at === after.at && before.focused === after.focused && before.dimmed === after.dimmed && before.style === after.style && before.accent === after.accent && before.preview === after.preview && before.playing === after.playing);

function Description({ item }: { item: MediaItem }) {
  const facts = useFacts(item, 120);
  return <div className="rail-text"><MetaLine item={item} facts={facts} /><p>{item.overview || facts?.overview}</p></div>;
}

const hour = (at: number) => { const date = new Date(at); return `${String(date.getHours()).padStart(2, "0")}:${String(date.getMinutes()).padStart(2, "0")}`; };
/** What is on a channel now and next, as the story of its card. */
export function onAir(guide: IptvNowNext | undefined, now: number): string {
  const running = guide?.now && guide.now.endUtcMillis > now ? guide.now : null;
  const next = guide?.next ?? guide?.later ?? guide?.upcoming?.[0];
  const line = (word: string, program: IptvProgram) => `${word}: ${hour(program.startUtcMillis)} - ${hour(program.endUtcMillis)}  ${program.title}`;
  return [running && line("Now", running), running?.description, next && line("Next", next)].filter(Boolean).join("\n") || "Live TV";
}

function ChannelDescription({ channel }: { channel: IptvChannel }) {
  const t = useT(), now = useNow();
  const { iptvSnapshot } = useAppPick("iptvSnapshot");
  return <div className="rail-text is-channel"><div className="live-line"><b>{t("Live").toUpperCase()}</b><span>{[...new Set([channel.name, channel.group].filter(Boolean))].join("  •  ")}</span></div><p>{onAir(iptvSnapshot.nowNext[channel.id], now)}</p></div>;
}
void same; void peekFacts; void useAppSelector;
