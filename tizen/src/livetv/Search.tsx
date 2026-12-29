// Search over all channels (Android's SearchOverlay.kt): name, number, group and what is on.
import { useEffect, useMemo, useRef, useState } from "react";
import { channelListName } from "@/lib/iptvChannelEdits";
import type { IptvChannel, IptvNowNext } from "@/lib/types";
import { F, focusElement, Overlay } from "~/ui/focus";
import { Icon, useDebounced, useT } from "~/ui/kit";
import { traitsOf } from "./category";
import { findLogo, logoOf } from "./logos";
import { initialsOf } from "./model";

const GENRES: Record<string, string> = { general: "General", sports: "Sports", movies: "Movies", series: "Series", news: "News", kids: "Kids", music: "Music", docs: "Documentary" };
interface Hit { channel: IptvChannel; number: string; match?: [string, string] }

function rank(channel: IptvChannel, number: string, guide: IptvNowNext | undefined, query: string): [number, Hit["match"]] {
  const name = channel.name.toLowerCase();
  let guideScore = 0, match: Hit["match"];
  if (guide) {
    const titles: Array<[string, string | undefined]> = [["Now", guide.now?.title], ["Next", guide.next?.title], ["Later", guide.later?.title], ...(guide.upcoming ?? []).slice(0, 8).map((program): [string, string] => ["Guide", program.title])];
    for (const [label, title] of titles) {
      const lower = title?.toLowerCase();
      if (!lower) continue;
      const score = lower === query ? 640 : lower.startsWith(query) ? 420 : lower.includes(query) ? 320 : 0;
      if (score > guideScore) { guideScore = score; match = [label, title!]; }
    }
  }
  const { genre, country } = traitsOf(channel);
  const score = number === query ? 1000 : name === query ? 900 : name.startsWith(query) ? 700 : name.includes(query) ? 500 : channelListName(channel).toLowerCase().includes(query) ? 480
    : guideScore || (genre.includes(query) ? 250 : country.toLowerCase() === query ? 200 : 0);
  return [score, match];
}

export function LiveSearch({ channels, guide, onPick, onClose }: { channels: IptvChannel[]; guide: Record<string, IptvNowNext>; onPick: (channel: IptvChannel) => void; onClose: () => void }) {
  const t = useT();
  const [query, setQuery] = useState("");
  const typed = useDebounced(query.trim().toLowerCase(), 150);
  const input = useRef<HTMLInputElement>(null);
  const list = useRef<HTMLDivElement>(null);
  const hits = useMemo<Hit[]>(() => {
    const numberOf = (channel: IptvChannel, index: number) => channel.number || String(index + 1);
    if (!typed) return channels.slice(0, 60).map((channel, index) => ({ channel, number: numberOf(channel, index), match: guide[channel.id]?.now ? ["Now", guide[channel.id].now!.title] : undefined }));
    return channels.map((channel, index) => { const number = numberOf(channel, index), [score, match] = rank(channel, number, guide[channel.id], typed); return { channel, number, match, score }; })
      .filter(({ score }) => score > 0).sort((a, b) => b.score - a.score).slice(0, 200);
    // The guide keeps coming in while the page is open; the list only follows what is typed.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [channels, typed]);
  useEffect(() => { const timer = window.setTimeout(() => input.current?.focus(), 60); return () => window.clearTimeout(timer); }, []);
  useEffect(() => { if (list.current) list.current.scrollTop = 0; }, [typed]);
  return <Overlay className="live-search" onClose={onClose}>
    <div className="live-search-panel">
      <F className="live-search-field" auto onOk={() => input.current?.focus()} onKey={(press) => { if (press.key !== "down") return false; focusElement(list.current?.querySelector("[data-f]")); return true; }}>
        <Icon name="search" size={20} />
        <input ref={input} value={query} tabIndex={-1} spellCheck={false} autoComplete="off" placeholder={t("Channel name, number, or group…")} onChange={(event) => setQuery(event.target.value)} />
      </F>
      <hr />
      <div ref={list} className="live-search-list" data-scroll="y" data-edge="0" data-group="">
        {hits.map(({ channel, number, match }) => <F key={channel.id} className="live-search-row" onOk={() => onPick(channel)}>
          <span className="live-search-number">{number}</span>
          <Logo channel={channel} />
          <span className="grow"><b>{channel.name}</b><small>{match ? `${t(match[0])}: ${match[1]}` : t(GENRES[traitsOf(channel).genre])}</small></span>
          {traitsOf(channel).quality && <em>{traitsOf(channel).quality}</em>}
          <em>{traitsOf(channel).language}</em>
        </F>)}
      </div>
    </div>
  </Overlay>;
}

/** A channel's logo in a box, or its initials. */
export function Logo({ channel, className = "" }: { channel: IptvChannel; className?: string }) {
  const [url, setUrl] = useState(() => logoOf(channel));
  useEffect(() => {
    let open = true;
    setUrl(logoOf(channel));
    if (logoOf(channel) === undefined) void findLogo(channel).then((found) => { if (open) setUrl(found); });
    return () => { open = false; };
  }, [channel.id, channel.logo]); // eslint-disable-line react-hooks/exhaustive-deps
  return url ? <img className={`live-logo ${className}`} src={url} alt="" /> : <span className={`live-logo is-letters ${className}`}>{initialsOf(channel.name)}</span>;
}
