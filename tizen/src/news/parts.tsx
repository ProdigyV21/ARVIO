// What the News page and its reader have in common (Android's NewsParts.kt).
import { memo, useCallback, useEffect, useState } from "react";
import { useLanguage } from "@/lib/i18n";
import { Icon, useT, type T } from "~/ui/kit";
import { mark, type Article, type Story } from "./model";
import { providerOf, type NewsState } from "./store";
import type { Title } from "./titles";

export const TOPIC_NAMES: Record<string, string> = { film: "Film & series", world: "World", national: "National", climate: "Climate", gaming: "Gaming", politics: "Politics", business: "Economy", tech: "Technology", sports: "Sports", health: "Health", science: "Science", entertainment: "Entertainment" };

/** "3 hours ago", or "3 hr. ago" on a card; a date after a week. */
export function useAgo() {
  const language = useLanguage();
  return useCallback((at: number | null, short: boolean): string | null => {
    if (!at) return null;
    const minutes = Math.max(0, Math.floor((Date.now() - at) / 60_000)), start = (time: number) => new Date(time).setHours(0, 0, 0, 0);
    const days = Math.round((start(Date.now()) - start(at)) / 86_400_000);
    try {
      if (minutes >= 1440 && days >= 7) return new Intl.DateTimeFormat(language, { day: "numeric", month: short ? "short" : "long" }).format(at);
      const format = new Intl.RelativeTimeFormat(language, { style: short ? "short" : "long", numeric: minutes < 1440 ? "always" : "auto" });
      const text = minutes < 60 ? format.format(-minutes, "minute") : minutes < 1440 ? format.format(-Math.floor(minutes / 60), "hour") : format.format(-Math.max(1, days), "day");
      return text.charAt(0).toUpperCase() + text.slice(1);
    } catch { return null; }
  }, [language]);
}
export const joined = (parts: Array<string | null | undefined>, by = " · ") => parts.filter(Boolean).join(by);
export function alsoAt(t: T, state: NewsState, story: Story): string | null {
  const names = Array.from(new Set(story.others.map((other) => other.provider))).filter((id) => id !== story.article.provider).flatMap((id) => providerOf(state, id)?.name ?? []);
  return names.length ? t("Also at %1$s", names.join(", ")) : null;
}
export const outletCount = (story: Story) => new Set([story.article.provider, ...story.others.map((other) => other.provider)]).size;

export function TitlePill({ title, hint, size = 13 }: { title: Title; hint: string; size?: number }) {
  const t = useT();
  const name = title.source === "watchlist" ? t("%1$s · on your watchlist", title.name) : title.source === "watching" ? t("%1$s · you are watching this", title.name) : title.name;
  return <span className="news-pill" style={{ fontSize: size * 2 }}><Icon name="movie" size={15} /><span>{hint} · {name}</span></span>;
}

const COLORS = [[0x26, 0x34, 0x3f], [0x3a, 0x2c, 0x3f], [0x2b, 0x3b, 0x31], [0x41, 0x33, 0x26], [0x2a, 0x2f, 0x47], [0x42, 0x2b, 0x2b]];
function tile(provider: string) {
  const color = COLORS[(((parseInt(mark(provider), 16) | 0) % 6) + 6) % 6];
  return `linear-gradient(135deg, rgb(${color.join()}), rgb(${color.map((part) => Math.round(part * 0.55)).join()}))`;
}
/** The addresses of a story's picture: the large one is a guess, the feed's own is the way back. */
export const picturesOf = (article: Article, url: string | null) => [url, url === article.image ? article.small : null].filter((address): address is string => Boolean(address));

/** Fills its box; the outlet's name stands in until the picture is there, or when there is none. */
export const NewsPicture = memo(function NewsPicture({ article, url, name, nameSize = 18, onNeed }: { article: Article; url: string | null; name?: string; nameSize?: number; onNeed: (article: Article) => void }) {
  const urls = picturesOf(article, url);
  const [state, setState] = useState({ url, step: 0, ready: false });
  const now = state.url === url ? state : { url, step: 0, ready: false };
  useEffect(() => { if (!url) onNeed(article); /* eslint-disable-next-line react-hooks/exhaustive-deps */ }, [article.link]);
  const source = urls[now.step];
  return <div className="news-picture" style={{ background: tile(article.provider) }}>
    {!now.ready && (name ? <b style={{ fontSize: nameSize * 2, lineHeight: `${nameSize * 2.6}px` }}>{name}</b> : <Icon name="newspaper" size={32} />)}
    {source && <img key={source} className="cover" src={source} alt="" decoding="async" style={{ visibility: now.ready ? "visible" : "hidden" }} onLoad={() => setState({ url, step: now.step, ready: true })} onError={() => setState({ url, step: now.step + 1, ready: false })} />}
  </div>;
});

/** The picture of `article` once it is loaded, and whether it is too small to look sharp when large. */
export function useLoadedPicture(article: Article | undefined, url: string | null, delay: number): { src: string; small: boolean } {
  const [shown, setShown] = useState({ src: "", small: false });
  useEffect(() => {
    let live = true;
    const urls = article ? picturesOf(article, url) : [];
    const attempt = (step: number) => {
      if (!live) return;
      if (!urls[step]) { setShown((now) => now.src ? { src: "", small: false } : now); return; }
      const image = new Image();
      image.onload = () => { if (live) setShown({ src: urls[step], small: image.naturalWidth < 560 }); };
      image.onerror = () => attempt(step + 1);
      image.src = urls[step];
    };
    const timer = window.setTimeout(() => attempt(0), delay);
    return () => { live = false; window.clearTimeout(timer); };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [article?.link, url]);
  return shown;
}
