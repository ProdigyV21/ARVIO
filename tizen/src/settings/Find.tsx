// "Find a setting": type a word, get the switch or the page itself (Android's FindSetting.kt).
import { useEffect, useMemo, useRef, useState } from "react";
import { F, focusElement, Overlay } from "~/ui/focus";
import { Icon, useT } from "~/ui/kit";
import { Switch } from "./rows";

export interface Findable { key: string; title: string; where: string; value: string; on?: boolean; about: string; also: string; run: () => void }
const OFTEN = ["IPTV playlist", "Add-ons", "Home Server", "Default Subtitle", "Subtitle Size", "App Language", "Play the next episode", "Accent Color"];

const plain = (text: string) => text.normalize("NFD").replace(/[\u0300-\u036f]/g, "").toLowerCase();
const wordsOf = (text: string) => plain(text).split(/[^\p{L}\p{N}]+/u).filter(Boolean);
export function findSettings<S extends Pick<Findable, "title" | "where" | "about" | "also">>(query: string, all: S[]): S[] {
  const asked = wordsOf(query);
  if (!asked.length) return [];
  const scored: Array<{ item: S; score: number }> = [];
  for (const item of all) {
    const title = wordsOf(item.title), also = wordsOf(item.also), rest = [...wordsOf(item.about), ...wordsOf(item.where)], whole = plain(item.title);
    let total = 0;
    for (const word of asked) {
      const score = title[0]?.startsWith(word) ? 5 : title.some((part) => part.startsWith(word)) ? 4 : also.some((part) => part.startsWith(word)) ? 3 : word.length > 2 && whole.includes(word) ? 2 : rest.some((part) => part.startsWith(word)) ? 1 : 0;
      if (!score) { total = 0; break; }
      total += score;
    }
    if (total) scored.push({ item, score: total });
  }
  return scored.sort((a, b) => b.score - a.score).slice(0, 30).map(({ item }) => item);
}

export function Find({ all, onClose }: { all: Findable[]; onClose: () => void }) {
  const t = useT();
  const [query, setQuery] = useState("");
  const input = useRef<HTMLInputElement>(null), list = useRef<HTMLDivElement>(null);
  const often = useMemo(() => OFTEN.flatMap((name) => all.find((item) => item.title === t(name)) ?? []), [all, t]);
  const found = query.trim() ? findSettings(query, all) : often;
  useEffect(() => { const timer = window.setTimeout(() => input.current?.focus(), 250); return () => window.clearTimeout(timer); }, []);
  useEffect(() => {
    const own = input.current!;
    const leave = (event: Event) => {
      const key = (event as CustomEvent<string>).detail;
      if ((key === "ok" || key === "imeDone") && own.value.trim()) window.setTimeout(() => { const first = list.current?.querySelector<HTMLElement>("[data-f]"); if (first) focusElement(first); }, 0);
    };
    own.addEventListener("tv-leave", leave);
    return () => own.removeEventListener("tv-leave", leave);
  }, []);
  return <Overlay onClose={onClose} className="find">
    <div className="find-body">
      <h1>{t("Find a setting")}</h1>
      <F className="find-field" auto onOk={() => input.current?.focus()}><Icon name="searchF" size={20} /><input ref={input} value={query} placeholder={t("For example subtitles, trailer or Plex")} spellCheck={false} autoComplete="off" tabIndex={-1} onChange={(event) => setQuery(event.target.value)} /></F>
      <div className="find-list" ref={list} data-scroll="y" data-edge="60">
        {!query.trim() && <h3>{t("Often looked for")}</h3>}
        {found.length ? <div className="find-card">{found.map((item) => <F key={item.key} className="find-row" onOk={item.run}>
          <span className="grow"><b>{item.title}</b><small>{item.where}</small></span>
          {item.on !== undefined ? <Switch on={item.on} /> : <span className="set-value">{item.value && <em>{item.value}</em>}<Icon name="arrowRight" size={20} /></span>}
        </F>)}</div> : <p className="find-none"><b>{t("Nothing found for “%1$s”", query.trim())}</b><small>{t("Try another word, or a shorter one.")}</small></p>}
      </div>
    </div>
  </Overlay>;
}
