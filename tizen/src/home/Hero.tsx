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
    {look === "hero" ? <img className="backdrop-shade" src={shade()} alt="" /> : <div className="backdrop-shade" />}
    {look === "hero" && light && <TitleLight logo={light.logo} image={light.image} />}
  </div>;
}

// What is soft over the whole screen is drawn once in a tenth of its size and shown as a picture: a
// gradient of 1920 pixels, or a canvas, costs a TV many times more at every step.
const WIDE = 192, TALL = 108;
const drawn = new Map<string, string>();
const draw = (name: string, paint: (pen: CanvasRenderingContext2D) => void): string => {
  const ready = drawn.get(name);
  if (ready) return ready;
  const canvas = document.createElement("canvas");
  canvas.width = WIDE;
  canvas.height = TALL;
  paint(canvas.getContext("2d")!);
  const picture = canvas.toDataURL();
  drawn.set(name, picture);
  if (drawn.size > 80) drawn.delete(drawn.keys().next().value!);
  return picture;
};
const shade = () => draw("shade", (pen) => {
  const wash = (line: [number, number, number, number], stops: Array<[number, number]>) => {
    const fade = pen.createLinearGradient(...line);
    stops.forEach(([at, strength]) => fade.addColorStop(at, `rgba(8, 9, 10, ${strength})`));
    pen.fillStyle = fade;
    pen.fillRect(0, 0, WIDE, TALL);
  };
  wash([0, 0, 0, TALL], [[0, .1], [.3, .16], [.46, .52], [.62, .86], [1, .96]]);
  wash([0, 0, WIDE, 0], [[0, .95], [.106, .9], [.198, .8], [.289, .62], [.38, .38], [.456, .18], [.532, .05], [.76, 0]]);
  wash([0, 0, 0, TALL], [[0, .12], [.14, .1], [.3, .03], [.36, 0]]);
  wash([0, 0, 0, TALL], [[.85, 0], [.92, .5], [1, .85]]);
});
const glow = (colour: string) => draw(colour, (pen) => {
  const flat = 940 / 1382;
  pen.translate(WIDE * .32, TALL);
  pen.scale(1, flat);
  const light = pen.createRadialGradient(0, 0, 0, 0, 0, 1382 / 10);
  ([[0, .36], [.35, .22], [.7, .06], [1, 0]] as const).forEach(([at, strength]) => light.addColorStop(at, `hsla(${colour}, ${strength})`));
  pen.fillStyle = light;
  pen.fillRect(-WIDE, -TALL / flat, 2 * WIDE, TALL / flat);
});

/** The soft light behind the rows, in the colour of the title. */
export function TitleLight({ logo, image }: { logo?: string | null; image?: string | null }) {
  // Two pictures that take turns. One without a colour keeps the last, so it can fade away.
  const [{ sides, top }, setLight] = useState<{ sides: Array<string | null>; top: number | null }>({ sides: [null, null], top: null });
  const key = useDebounced(`${logo ?? ""}|${image ?? ""}`, 190);
  useEffect(() => {
    let active = true;
    const [first, second] = key.split("|");
    void titleColour(first, second).then((colour) => {
      if (active) setLight((old) => {
        if (!colour) return old.top === null ? old : { ...old, top: null };
        if (old.top !== null && old.sides[old.top] === colour) return old;
        const next = old.top === 0 ? 1 : 0;
        return { sides: old.sides.map((side, index) => index === next ? colour : side), top: next };
      });
    });
    return () => { active = false; };
  }, [key]);
  return <>{sides.map((side, index) => side && <img key={index} className="title-light" src={glow(side)} alt="" style={{ opacity: top === index ? 1 : 0 }} />)}</>;
}
