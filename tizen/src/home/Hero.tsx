// The title above the rows: logo, one line of facts, the story, then who made it and its genres.
import { useEffect, useLayoutEffect, useRef, useState, type ReactNode } from "react";
import type { MediaItem } from "@/lib/types";
import { genresOf, isInCinema, shortenOverview, titleColour, useFacts, useImdb } from "~/data/facts";
import { asset } from "~/platform/net";
import type { Box } from "~/player/engine";
import { CrossImage, ImdbBadge, Img, sized, useDebounced, useT } from "~/ui/kit";
import { lengthOf, yearsOf } from "./Meta";

export interface HeroShown { item: MediaItem | null; title: string; overview?: string; subtitle?: string; backdrop?: string | null; logo?: string | null; /** A TV channel. */ live?: boolean }

/** The story, at most `lines` lines, ending on a whole sentence. */
export function Story({ text, className, lines = 3 }: { text: string; className: string; lines?: number }) {
  const element = useRef<HTMLParagraphElement>(null);
  const [cut, setCut] = useState(text);
  useLayoutEffect(() => {
    const paragraph = element.current!;
    const line = parseFloat(getComputedStyle(paragraph).lineHeight);
    const fits = (value: string, most: number) => { paragraph.textContent = value; return paragraph.scrollHeight <= line * most + 1; };
    let next = text;
    if (!fits(text, lines)) {
      const reach = (most: number) => { let low = 0, high = text.length; while (low < high) { const middle = (low + high + 1) >> 1; if (fits(text.slice(0, middle), most)) low = middle; else high = middle - 1; } return low; };
      next = shortenOverview(text, reach(1), reach(lines));
    }
    paragraph.textContent = next;
    setCut(next);
  }, [text, lines]);
  return <p ref={element} className={className}>{cut}</p>;
}

export function CinematicHero({ shown }: { shown: HeroShown }) {
  const t = useT();
  const { item } = shown;
  const facts = useFacts(item, 60);
  const rating = useImdb(item, facts);
  const series = item?.mediaType === "tv";
  const meta = item ? [yearsOf(item, facts), lengthOf(item, facts, t)].filter(Boolean) : shown.subtitle ? [shown.subtitle] : [];
  const overview = shown.overview || facts?.overview || "";
  const genres = item ? genresOf(item, facts).slice(0, 3).map((genre) => t(genre)).join(", ") : "";
  const maker = facts?.studio.split(",")[0].trim() ?? "";
  const logo = shown.logo ?? facts?.logo;
  return (
    <div className="hero" key={item ? `${item.mediaType}${item.id}` : shown.title}>
      <Img key={logo ?? "none"} src={logo ? sized(logo, 460, "logo") : null} className="hero-logo" fallback={<h1>{shown.title}</h1>} />
      <div className="hero-meta">
        {rating && <ImdbBadge rating={rating} />}
        {meta.length > 0 && <span>{meta.map((part, index) => <span key={index}>{index > 0 && <i>  ·  </i>}{part}</span>)}</span>}
        {facts?.age && <span className="age">{facts.age}</span>}
        {item && isInCinema(item) && <span className="cinema">{t("In cinema")}</span>}
      </div>
      {overview && <Story text={overview} className={`hero-text ${shown.live ? "is-lines" : ""}`} />}
      {(genres || maker) && <div className="hero-genres">{series && facts?.networkLogo ? <img src={asset(sized(facts.networkLogo, 170, "logo"))} alt="" /> : maker && <span className="maker">{maker}</span>}<span>{genres}</span></div>}
    </div>
  );
}

/** The picture that fills the screen, with the shades that keep the text readable. */
export function Backdrop({ url, look, light, children, hole, video = false }: { url: string | null | undefined; look: "hero" | "classic" | "plain"; light?: { logo?: string | null; image?: string | null } | null; children?: ReactNode; /** Where a card shows video. */ hole?: Box | null; /** Video fills the screen in place of the picture. */ video?: boolean }) {
  const calm = useDebounced(url, 110);
  const around = hole && `polygon(evenodd, 0 0, 1920px 0, 1920px 1080px, 0 1080px, 0 0, ${[[0, 0], [1, 0], [1, 1], [0, 1], [0, 0]].map(([x, y]) => `${hole.x + x * hole.width}px ${hole.y + y * hole.height}px`).join(", ")})`;
  return <div className={`backdrop is-${look} ${video ? "is-video" : ""}`} style={around ? { clipPath: around } : undefined}>
    <CrossImage src={sized(calm, 1280, "backdrop")} />
    {children}
    <div className="backdrop-shade" />
    {look === "hero" && light && <TitleLight logo={light.logo} image={light.image} />}
  </div>;
}

/** The soft light behind the rows, in the colour of the title. */
export function TitleLight({ logo, image }: { logo?: string | null; image?: string | null }) {
  const [colours, setColours] = useState<[string | null, string | null]>([null, null]);
  const [top, setTop] = useState(0);
  const key = useDebounced(`${logo ?? ""}|${image ?? ""}`, 190);
  useEffect(() => {
    let active = true;
    const [first, second] = key.split("|");
    void titleColour(first, second).then((colour) => { if (active) setTop((now) => { setColours((all) => now ? [colour, all[1]] : [all[0], colour]); return now ? 0 : 1; }); });
    return () => { active = false; };
  }, [key]);
  return <>{colours.map((colour, index) => <div key={index} className="title-light" style={{ opacity: top === index && colour ? 1 : 0, background: colour ? `radial-gradient(ellipse 1382px 940px at 32% 100%, hsla(${colour}, .36) 0, hsla(${colour}, .22) 35%, hsla(${colour}, .06) 70%, hsla(${colour}, 0) 100%)` : undefined }} />)}</>;
}
