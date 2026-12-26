import React from "react";
import { Audio } from "@remotion/media";
import {
  AbsoluteFill,
  Img,
  interpolate,
  Sequence,
  spring,
  staticFile,
  useCurrentFrame,
} from "remotion";
import { clamp, ease, easeInOut } from "./primitives";
import { C, DISPLAY, loadBrandFonts, TEXT } from "./theme";

loadBrandFonts();

/**
 * The 20-second film about the AI assistant. One continuous shot, so everything shares one clock:
 * `t` is seconds since the start. The cuts sit on the music (120 BPM): the drop is at 4.0 s, the
 * accents at 12.0, 14.0 and 17.24 s. The film titles and posters are made up for this film.
 */
export const ASSISTANT_FPS = 60;
export const ASSISTANT_DURATION = 20 * ASSISTANT_FPS;

const ASK_1 = "Space movies for a rainy Sunday";
const ASK_2 = "Only show sports and news";
const TYPE_1: [number, number] = [0.75, 2.85];
const TYPE_2: [number, number] = [10.95, 11.7];
const DROP = 3.98;
const ADD = 7;
const TO_TV = 9.75;
const CARD = 12;
const SAVE = 13;
const END = 16;
const LAST_HIT = 17.24;

const img = (name: string) => staticFile(`assistant/${name}`);
const POSTERS = [
  "orbit",
  "airlock",
  "salt",
  "quiet",
  "perihelion",
  "half",
  "moonshot",
];

/* ---------- clock ---------- */

const useTime = () => useCurrentFrame() / ASSISTANT_FPS;
/** 0 → 1 between two moments. */
const between = (t: number, from: number, to: number, easing = ease) =>
  interpolate(t, [from, to], [0, 1], { ...clamp, easing });
/** Springs from 0 to 1, starting at a moment. */
const springAt = (t: number, at: number, damping = 18, stiffness = 120) =>
  spring({
    frame: (t - at) * ASSISTANT_FPS,
    fps: ASSISTANT_FPS,
    config: { damping, stiffness },
  });
const mix = (a: number, b: number, p: number) => a + (b - a) * p;
/** Visible between two moments, with a short fade on both sides. */
const during = (t: number, from: number, to: number, fade = 0.25) =>
  between(t, from, from + fade) * (1 - between(t, to - fade, to));

/* ---------- small parts ---------- */

const Center: React.FC<{
  y: number;
  children: React.ReactNode;
  style?: React.CSSProperties;
}> = ({ y, children, style }) => (
  <div
    style={{
      position: "absolute",
      left: 0,
      right: 0,
      top: y,
      display: "flex",
      justifyContent: "center",
      ...style,
    }}
  >
    {children}
  </div>
);

/** A line that rises word by word from behind a mask and leaves the same way. */
const Line: React.FC<{
  text: string;
  t: number;
  from: number;
  to?: number;
  size: number;
  y: number;
}> = ({ text, t, from, to = 99, size, y }) => {
  if (t < from || t > to + 0.6) return null;
  return (
    <Center y={y}>
      <div
        style={{
          display: "flex",
          gap: size * 0.24,
          fontFamily: DISPLAY,
          fontWeight: 600,
          fontSize: size,
          lineHeight: 1.15,
          letterSpacing: "-0.035em",
          color: C.ink,
        }}
      >
        {text.split(" ").map((word, i) => {
          const p = between(t, from + i * 0.05, from + i * 0.05 + 0.6);
          const out = between(t, to + i * 0.03, to + i * 0.03 + 0.4, easeInOut);
          return (
            <span
              key={i}
              style={{ overflow: "hidden", padding: "0 0.05em 0.08em 0" }}
            >
              <span
                style={{
                  display: "inline-block",
                  translate: `0 ${(1 - p) * 110 - out * 115}%`,
                  color: word.startsWith("*") ? C.mint : undefined,
                }}
              >
                {word.replace(/\*/g, "")}
              </span>
            </span>
          );
        })}
      </div>
    </Center>
  );
};

const Arrow: React.FC<{ size: number }> = ({ size }) => (
  <svg width={size} height={size} viewBox="0 0 24 24" fill="none">
    <path
      d="M12 19V5M5.5 11.5 12 5l6.5 6.5"
      stroke="#04150f"
      strokeWidth={2.4}
      strokeLinecap="round"
      strokeLinejoin="round"
    />
  </svg>
);

/** Where someone taps: a ring that closes in and pops. */
const Tap: React.FC<{ t: number; at: number; x: number; y: number }> = ({
  t,
  at,
  x,
  y,
}) => {
  if (t < at - 0.45 || t > at + 0.6) return null;
  const come = between(t, at - 0.45, at - 0.05);
  const pop = between(t, at, at + 0.55);
  return (
    <div
      style={{
        position: "absolute",
        left: x - 45,
        top: y - 45,
        width: 90,
        height: 90,
      }}
    >
      <div
        style={{
          position: "absolute",
          inset: 0,
          borderRadius: 99,
          background: "rgba(255,255,255,0.32)",
          border: "2px solid rgba(255,255,255,0.85)",
          boxShadow: "0 8px 30px rgba(0,0,0,0.4)",
          opacity: come * (1 - pop),
          scale: String(mix(1.7, 0.62, come) + pop * 0.2),
          translate: `${(1 - come) * 70}px ${(1 - come) * 90}px`,
        }}
      />
      <div
        style={{
          position: "absolute",
          inset: 0,
          borderRadius: 99,
          border: `3px solid ${C.mint}`,
          opacity: pop > 0 ? 1 - pop : 0,
          scale: String(0.6 + pop * 2.2),
        }}
      />
    </div>
  );
};

/** The question box, with a light that runs around its edge. */
const Prompt: React.FC<{
  t: number;
  text: string;
  typing: [number, number];
  send: number;
  width: number;
  height: number;
  /** 0 → 1: everything inside fades and only the round light is left. */
  gone?: number;
}> = ({ t, text, typing, send, width, height, gone = 0 }) => {
  const typed = Math.round(interpolate(t, typing, [0, text.length], clamp));
  const isTyping = t > typing[0] && t < typing[1];
  const caret = isTyping || Math.floor(t * 2.4) % 2 === 0;
  const font = height * 0.36;
  const ready = between(t, typing[1], typing[1] + 0.25);
  const press = 1 - 0.16 * Math.max(0, 1 - Math.abs(t - send) / 0.1);
  return (
    <div
      style={{
        position: "relative",
        width,
        height,
        borderRadius: height / 2,
        padding: 3,
        boxSizing: "border-box",
        background: `conic-gradient(from ${t * 150}deg, rgba(158,251,213,0.95), rgba(255,255,255,0.10) 22%, rgba(88,166,255,0.75) 48%, rgba(255,255,255,0.10) 70%, rgba(158,251,213,0.95))`,
        boxShadow: `0 0 ${90 + 30 * Math.sin(t * 3)}px rgba(98,240,194,0.24), 0 40px 90px rgba(0,0,0,0.55)`,
      }}
    >
      <div
        style={{
          width: "100%",
          height: "100%",
          borderRadius: height / 2,
          background: "#0b1110",
          position: "relative",
          overflow: "hidden",
        }}
      >
        <div
          style={{
            position: "absolute",
            left: height * 0.42,
            top: 0,
            height: "100%",
            display: "flex",
            alignItems: "center",
            whiteSpace: "pre",
            fontFamily: TEXT,
            fontWeight: 480,
            fontSize: font,
            letterSpacing: "-0.02em",
            color: C.ink,
            opacity: 1 - gone,
          }}
        >
          {text.slice(0, typed)}
          <span
            style={{
              width: font * 0.07,
              height: font * 1.12,
              marginLeft: font * 0.06,
              borderRadius: 9,
              background: C.mint,
              opacity: caret && t < send ? 1 : 0,
            }}
          />
          {typed === 0 && (
            <span style={{ color: "rgba(255,255,255,0.34)" }}>
              What would you like?
            </span>
          )}
        </div>
        <div
          style={{
            position: "absolute",
            right: height * 0.12,
            top: height * 0.12 - 3,
            width: height * 0.76,
            height: height * 0.76,
            borderRadius: 999,
            background: `color-mix(in srgb, ${C.mint} ${20 + ready * 80}%, #16211e)`,
            display: "flex",
            alignItems: "center",
            justifyContent: "center",
            scale: String(press + ready * 0.04),
            opacity: 1 - gone,
          }}
        >
          <Arrow size={height * 0.4} />
        </div>
        <div
          style={{
            position: "absolute",
            inset: 0,
            background: `radial-gradient(circle, #fff, ${C.mint} 60%)`,
            opacity: gone,
          }}
        />
      </div>
    </div>
  );
};

const Button: React.FC<{
  t: number;
  at: number;
  label: string;
  size?: number;
}> = ({ t, at, label, size = 34 }) => {
  const done = between(t, at, at + 0.2);
  const press = 1 - 0.1 * Math.max(0, 1 - Math.abs(t - at) / 0.12);
  return (
    <div
      style={{
        position: "relative",
        height: size * 2.1,
        width: size * 5.4,
        borderRadius: 999,
        background: C.mint,
        color: "#04150f",
        fontFamily: TEXT,
        fontWeight: 650,
        fontSize: size,
        scale: String(press),
        boxShadow: `0 0 ${50 + done * 60}px rgba(98,240,194,${0.28 + done * 0.3})`,
      }}
    >
      {[label, "Done"].map((text, i) => (
        <div
          key={text}
          style={{
            position: "absolute",
            inset: 0,
            display: "flex",
            alignItems: "center",
            justifyContent: "center",
            opacity: i ? done : 1 - done,
            translate: `0 ${(i ? 1 - done : -done) * 18}px`,
          }}
        >
          {text}
        </div>
      ))}
    </div>
  );
};

/* ---------- backdrop ---------- */

/** A round light that fades like a real one, without a visible edge. */
const glow = (shape: string, rgb: string, alpha: number) =>
  `radial-gradient(${shape}, ${[1, 0.92, 0.74, 0.52, 0.32, 0.17, 0.07, 0.02, 0]
    .map((a, i) => `rgba(${rgb},${(a * alpha).toFixed(4)}) ${i * 12.5}%`)
    .join(", ")})`;

const Aurora: React.FC<{ t: number }> = ({ t }) => {
  const calm = during(t, 7.4, 15.8, 0.8);
  const flash = Math.max(0, 1 - Math.abs(t - DROP - 0.05) / 0.9);
  const end = between(t, END, END + 0.4);
  const k = 0.55 + 0.45 * between(t, 0.2, 3.4) - calm * 0.35 + end * 0.25;
  // The light drifts, and comes to rest behind the logo.
  const x = 50 + Math.sin(t * 0.55) * 14 * (1 - end);
  return (
    <AbsoluteFill style={{ background: "#040606" }}>
      <AbsoluteFill
        style={{
          opacity: k * between(t, 0, 0.8),
          background: [
            glow(
              `ellipse 56% 64% at ${x}% ${60 + Math.cos(t * 0.5) * 8}%`,
              "47,211,154",
              0.34,
            ),
            glow(
              `ellipse 50% 58% at ${mix(84 - x, 50, end)}% ${36 + Math.sin(t * 0.6) * 8}%`,
              "52,104,255",
              0.26,
            ),
            glow(
              `ellipse 44% 50% at ${x + 26}% 78%`,
              "255,176,96",
              0.06 + 0.14 * during(t, DROP, 8, 0.6),
            ),
          ].join(", "),
        }}
      />
      <AbsoluteFill
        style={{
          opacity: flash * flash * (t > DROP - 0.06 ? 1 : 0),
          background: [
            glow("circle 520px at 50% 44%", "225,255,244", 0.95),
            glow("circle 1250px at 50% 44%", "98,240,194", 0.5),
          ].join(", "),
        }}
      />
    </AbsoluteFill>
  );
};

/** Fine film grain; it also keeps the dark gradients free of banding. */
const Grain: React.FC = () => {
  const frame = useCurrentFrame();
  const step = Math.floor(frame / 2);
  return (
    <AbsoluteFill
      style={{ mixBlendMode: "overlay", opacity: 0.12, overflow: "hidden" }}
    >
      {Array.from({ length: 24 }, (_, i) => (
        <Img
          key={i}
          src={img("grain.png")}
          style={{
            position: "absolute",
            width: 384,
            height: 384,
            left: (i % 6) * 384 - ((step * 137) % 384),
            top: Math.floor(i / 6) * 384 - ((step * 211) % 384),
          }}
        />
      ))}
    </AbsoluteFill>
  );
};

/* ---------- the app window ---------- */

/** The window shows a 1920 x 1080 screen at this scale and place. */
const K = 0.8;
const WX = (1920 - 1920 * K) / 2;
const WY = 178;
const ROW_TOP = 602;
const CARD_W = 230;
const CARD_STEP = 252;

const ICONS = {
  Home: "M4 11 12 4l8 7v9h-5.5v-6h-5v6H4z",
  Search: "M11 4a7 7 0 1 0 0 14 7 7 0 0 0 0-14M16.2 16.2 20.5 20.5",
  Library: "M6.5 4h11v16.5L12 16.5l-5.5 4z",
  TV: "M3.5 7.5h17v12h-17zM8 3.5l4 4 4-4",
};
const NAV = [
  { name: "Home", x: 640, w: 164 },
  { name: "Search", x: 822, w: 176 },
  { name: "Library", x: 1016, w: 178 },
  { name: "TV", x: 1212, w: 124 },
] as const;

const Nav: React.FC<{ t: number }> = ({ t }) => {
  const p = between(t, TO_TV, TO_TV + 0.45, easeInOut);
  const [home, , , tv] = NAV;
  return (
    <>
      <div
        style={{
          position: "absolute",
          top: 32,
          left: 632,
          width: 712,
          height: 76,
          borderRadius: 99,
          background: "rgba(8,12,12,0.62)",
        }}
      />
      <div
        style={{
          position: "absolute",
          top: 40,
          left: mix(home.x, tv.x, p),
          width: mix(home.w, tv.w, p),
          height: 60,
          borderRadius: 99,
          background: "rgba(255,255,255,0.16)",
        }}
      />
      {NAV.map(({ name, x, w }) => (
        <div
          key={name}
          style={{
            position: "absolute",
            top: 40,
            left: x,
            width: w,
            height: 60,
            display: "flex",
            alignItems: "center",
            justifyContent: "center",
            gap: 12,
            fontFamily: TEXT,
            fontSize: 26,
            fontWeight: 600,
            color: C.ink,
            opacity:
              name === "Home"
                ? 1 - p * 0.4
                : name === "TV"
                  ? 0.6 + p * 0.4
                  : 0.6,
          }}
        >
          <svg width={27} height={27} viewBox="0 0 24 24" fill="none">
            <path
              d={ICONS[name]}
              stroke="currentColor"
              strokeWidth={2}
              strokeLinejoin="round"
              strokeLinecap="round"
            />
          </svg>
          {name}
        </div>
      ))}
      <Img
        src={staticFile("brand/arvio-wordmark.svg")}
        style={{ position: "absolute", left: 90, top: 61, width: 150 }}
      />
    </>
  );
};

const CONTINUE = [
  { art: "rain", left: 0.62 },
  { art: "cabin", left: 0.3 },
  { art: "kitchen", left: 0.8 },
  { art: "car", left: 0.45 },
];

const HomePage: React.FC<{ t: number }> = ({ t }) => {
  // The row that was there makes way for the new one.
  const open = between(t, 7.55, 8.15, easeInOut);
  const label: React.CSSProperties = {
    position: "absolute",
    left: 90,
    fontFamily: TEXT,
    fontWeight: 650,
    fontSize: 34,
    letterSpacing: "-0.02em",
    color: C.ink,
  };
  return (
    <AbsoluteFill>
      <Img
        src={img("hero.webp")}
        style={{
          position: "absolute",
          width: 1920,
          height: 1080,
          top: -70,
          scale: String(1.08 - 0.05 * between(t, 7, 10, easeInOut)),
        }}
      />
      <AbsoluteFill
        style={{
          background:
            "linear-gradient(0deg, #050707 26%, rgba(5,7,7,0.78) 47%, transparent 70%), linear-gradient(90deg, rgba(5,7,7,0.75), transparent 55%)",
        }}
      />
      <div
        style={{
          position: "absolute",
          left: 90,
          top: 158,
          width: 860,
          fontFamily: TEXT,
          color: C.ink,
        }}
      >
        <div
          style={{
            fontSize: 66,
            fontWeight: 300,
            letterSpacing: "0.12em",
            whiteSpace: "nowrap",
          }}
        >
          THE LONG QUIET
        </div>
        <div style={{ marginTop: 18, fontSize: 25, color: C.soft }}>
          2024 &nbsp;·&nbsp; Science fiction &nbsp;·&nbsp; 2h 11m
        </div>
        <div
          style={{
            marginTop: 18,
            fontSize: 27,
            lineHeight: 1.45,
            color: C.soft,
          }}
        >
          The last keeper of a lighthouse at the edge of the rings hears a
          second signal.
        </div>
        <div
          style={{
            marginTop: 26,
            width: 150,
            height: 62,
            borderRadius: 16,
            background: "#fff",
            color: "#050707",
            fontSize: 26,
            fontWeight: 650,
            display: "flex",
            alignItems: "center",
            justifyContent: "center",
            gap: 12,
          }}
        >
          <svg width={18} height={20} viewBox="0 0 18 20">
            <path d="M1 1v18l16-9z" fill="currentColor" />
          </svg>
          Play
        </div>
      </div>
      <div
        style={{
          ...label,
          top: ROW_TOP - 58,
          opacity: between(t, 7.85, 8.15),
          translate: `${(1 - between(t, 7.85, 8.35)) * -40}px 0`,
        }}
      >
        Rainy Sunday in space
      </div>
      {POSTERS.map((name, i) => (
        <Img
          key={name}
          src={img(`${name}.webp`)}
          style={{
            position: "absolute",
            left: 90 + i * CARD_STEP,
            top: ROW_TOP,
            width: CARD_W,
            height: CARD_W * 1.5,
            borderRadius: 16,
            opacity: t >= LANDED ? 1 : 0,
          }}
        />
      ))}
      <div
        style={{
          position: "absolute",
          inset: 0,
          translate: `0 ${open * 428}px`,
        }}
      >
        <div style={{ ...label, top: ROW_TOP - 58 }}>Continue Watching</div>
        {CONTINUE.map(({ art, left }, i) => (
          <div
            key={art}
            style={{
              position: "absolute",
              left: 90 + i * 444,
              top: ROW_TOP,
              width: 420,
              height: 236,
              borderRadius: 16,
              overflow: "hidden",
            }}
          >
            <Img
              src={img(`${art}.webp`)}
              style={{ width: "100%", height: "100%", objectFit: "cover" }}
            />
            <div
              style={{
                position: "absolute",
                left: 16,
                right: 16,
                bottom: 14,
                height: 5,
                borderRadius: 9,
                background: "rgba(255,255,255,0.3)",
              }}
            >
              <div
                style={{
                  width: `${left * 100}%`,
                  height: "100%",
                  borderRadius: 9,
                  background: "#fff",
                }}
              />
            </div>
          </div>
        ))}
      </div>
    </AbsoluteFill>
  );
};

/* ---------- Live TV ---------- */

const ROW_H = 64;
const LIST_TOP = 150;
const JUNK_GROUPS = [
  "DE | KINO BACKUP 2",
  "FR | TÉLÉRÉALITÉ HD",
  "##### 24/7 #####",
  "US | SHOPPING",
  "ES | VOD PREVIEW",
  "PL | OGÓLNE",
  "TR | DIZI ULTRA",
  "XX | TEST FEEDS",
  "IT | INTRATTENIMENTO",
  "US | LOCALS EAST",
  "UK | SHOPPING +1",
  "BR | NOVELAS 24H",
  "SE | BARN",
  "**** RAW 60FPS ****",
  "IN | MUSIC HITS",
  "PT | GERAL SD",
  "US | LOCALS WEST",
  "GR | CINEMA OLD",
];
/** What is left after "only sports and news", by its place on screen when the list stops. */
const KEEP: Record<number, { name: string; count: number }> = {
  2: { name: "UK | SPORTS", count: 86 },
  5: { name: "WORLD | NEWS", count: 41 },
  8: { name: "US | SPORTS HD", count: 74 },
  12: { name: "UK | NEWS", count: 39 },
};
const LEFT_OVER = 240;
const ALL = 12480;
const STOP_ROW = 34;
const GROUPS = Array.from({ length: STOP_ROW + 16 }, (_, i) => {
  const keep = KEEP[i - STOP_ROW];
  return {
    name: keep?.name ?? JUNK_GROUPS[(i * 7) % JUNK_GROUPS.length],
    count: keep?.count ?? 40 + ((i * 197) % 560),
    slot: keep ? Object.keys(KEEP).indexOf(String(i - STOP_ROW)) : -1,
  };
});
const JUNK_CHANNELS = [
  "24/7 COOKING 3",
  "SHOP ONE +1",
  "BACKUP FEED 12",
  "TEST CHANNEL 4",
  "RADIO VISUAL 9",
  "KINO 7 SD",
  "LOCAL 31 RAW",
  "TELE GERAL 2",
  "MUSIC MIX 80",
  "SHOP TWO HD",
  "EVENT 118 (NO SIGNAL)",
];
const CHANNEL_STOP = 52;
const CHANNELS = Array.from({ length: CHANNEL_STOP + 16 }, (_, i) => ({
  number: 4210 + i,
  name: JUNK_CHANNELS[(i * 5) % JUNK_CHANNELS.length],
  hue: (i * 67) % 360,
}));

const GUIDE = [
  {
    n: "City Sports 1",
    s: "CS1",
    c: "#2e9e4f",
    p: ["Match Day Live", "Football Tonight", "Goal Rush"],
    w: [0.42, 0.34],
  },
  {
    n: "Court Side",
    s: "CS",
    c: "#e8590c",
    p: ["Tennis: Quarter Final", "Basketball Live"],
    w: [0.58, 0.42],
  },
  {
    n: "Motor Max",
    s: "MM",
    c: "#c92a2a",
    p: ["Qualifying", "Grand Prix Preview", "Pit Lane"],
    w: [0.3, 0.44],
  },
  {
    n: "Goal TV",
    s: "GT",
    c: "#1b6e3a",
    p: ["Sports Desk", "Highlights Show"],
    w: [0.36, 0.64],
  },
  {
    n: "News One",
    s: "N1",
    c: "#1c6fd1",
    p: ["Evening Report", "World Today", "Business Hour"],
    w: [0.4, 0.32],
  },
  {
    n: "Capital News",
    s: "CN",
    c: "#5f3dc4",
    p: ["The Briefing", "Live: Parliament"],
    w: [0.5, 0.5],
  },
  {
    n: "Metro 24",
    s: "24",
    c: "#0b7285",
    p: ["Headlines", "City Report", "Weather"],
    w: [0.24, 0.46],
  },
  {
    n: "Tennis Live",
    s: "TL",
    c: "#a3a01a",
    p: ["Centre Court", "Courtside Extra"],
    w: [0.62, 0.38],
  },
  {
    n: "Global Desk",
    s: "GD",
    c: "#364fc7",
    p: ["Around the World", "The Interview", "Late Edition"],
    w: [0.34, 0.38],
  },
];

const rowBox: React.CSSProperties = {
  position: "absolute",
  height: ROW_H - 8,
  borderRadius: 12,
  display: "flex",
  alignItems: "center",
  fontFamily: TEXT,
  color: C.ink,
  whiteSpace: "nowrap",
  boxSizing: "border-box",
};

const LiveTv: React.FC<{ t: number }> = ({ t }) => {
  const scroll = between(t, TO_TV - 0.1, 12.2, (x) => 1 - (1 - x) ** 2.2);
  const groupsY = scroll * STOP_ROW * ROW_H;
  const channelsY = scroll * CHANNEL_STOP * ROW_H;
  /** A row that is thrown out: a wave from the top, each one flicked to the right. */
  const thrown = (screenRow: number, extra = 0) =>
    interpolate(t - SAVE - 0.04 - screenRow * 0.028 - extra, [0, 0.5], [0, 1], {
      ...clamp,
      easing: (x) => x * x * x,
    });
  const settle = between(t, SAVE + 0.35, SAVE + 1, easeInOut);
  const mark = between(t, SAVE - 0.55, SAVE - 0.2);
  return (
    <AbsoluteFill style={{ background: "#070a0a" }}>
      {CHANNELS.map((channel, i) => {
        const y = LIST_TOP + i * ROW_H - channelsY;
        const row = (y - LIST_TOP) / ROW_H;
        if (y < 40 || y > 1080) return null;
        const out = thrown(row, 0.05);
        if (out >= 1) return null;
        return (
          <div
            key={i}
            style={{
              ...rowBox,
              left: 660,
              top: y,
              width: 1200,
              paddingLeft: 20,
              gap: 20,
              fontSize: 24,
              background: "rgba(255,255,255,0.045)",
              translate: `${out * 1500}px ${out * -60}px`,
              rotate: `${out * 9}deg`,
              opacity: 1 - out * 0.6,
            }}
          >
            <span style={{ width: 62, color: C.muted, fontSize: 20 }}>
              {channel.number}
            </span>
            <span
              style={{
                width: 38,
                height: 38,
                borderRadius: 7,
                background: `hsl(${channel.hue} 32% 34%)`,
              }}
            />
            <span style={{ width: 380 }}>{channel.name}</span>
            <span style={{ color: "rgba(255,255,255,0.3)" }}>
              No information
            </span>
          </div>
        );
      })}

      {GUIDE.map((channel, i) => {
        const p = between(t, 13.62 + i * 0.045, 14.15 + i * 0.045);
        const h = 92;
        const top = LIST_TOP + 52 + i * (h + 8);
        const widths = [...channel.w, 1 - channel.w.reduce((a, b) => a + b, 0)];
        return (
          <div
            key={channel.n}
            style={{
              position: "absolute",
              left: 660,
              top,
              width: 1200,
              height: h,
              display: "flex",
              gap: 8,
              fontFamily: TEXT,
              color: C.ink,
              opacity: p,
              translate: `${(1 - p) * 120}px 0`,
            }}
          >
            <div
              style={{
                width: 320,
                borderRadius: 14,
                background: i === 0 ? "#fff" : "rgba(255,255,255,0.055)",
                color: i === 0 ? "#050707" : C.ink,
                display: "flex",
                alignItems: "center",
                gap: 18,
                paddingLeft: 20,
                fontSize: 26,
                fontWeight: 550,
                boxSizing: "border-box",
              }}
            >
              <span
                style={{
                  width: 50,
                  height: 50,
                  borderRadius: 10,
                  background: channel.c,
                  color: "#fff",
                  fontSize: 19,
                  fontWeight: 750,
                  display: "flex",
                  alignItems: "center",
                  justifyContent: "center",
                }}
              >
                {channel.s}
              </span>
              {channel.n}
            </div>
            <div style={{ flex: 1, display: "flex", gap: 8 }}>
              {channel.p.map((title, j) => (
                <div
                  key={title}
                  style={{
                    flex: `${Math.max(0.2, widths[j])} 0 0`,
                    minWidth: 0,
                    overflow: "hidden",
                    borderRadius: 14,
                    padding: "15px 18px",
                    boxSizing: "border-box",
                    background:
                      j === 0
                        ? "rgba(158,251,213,0.13)"
                        : "rgba(255,255,255,0.045)",
                    fontSize: 24,
                    fontWeight: 550,
                    whiteSpace: "nowrap",
                    textOverflow: "ellipsis",
                  }}
                >
                  {title}
                  {j === 0 ? (
                    <div
                      style={{
                        marginTop: 16,
                        height: 5,
                        borderRadius: 9,
                        background: "rgba(255,255,255,0.16)",
                      }}
                    >
                      <div
                        style={{
                          width: `${p * (38 + ((i * 23) % 46))}%`,
                          height: "100%",
                          borderRadius: 9,
                          background: C.mint,
                        }}
                      />
                    </div>
                  ) : (
                    <div style={{ marginTop: 6, fontSize: 18, color: C.muted }}>
                      {j === 1 ? "Up next" : "Later"}
                    </div>
                  )}
                </div>
              ))}
            </div>
          </div>
        );
      })}
      <div
        style={{
          position: "absolute",
          left: 996,
          right: 60,
          top: LIST_TOP + 4,
          display: "flex",
          justifyContent: "space-between",
          fontFamily: TEXT,
          fontSize: 21,
          color: C.muted,
          opacity: between(t, 13.8, 14.2),
        }}
      >
        {["20:00", "20:30", "21:00", "21:30", "22:00"].map((x) => (
          <span key={x}>{x}</span>
        ))}
      </div>

      {GROUPS.map((group, i) => {
        const y = LIST_TOP + i * ROW_H - groupsY;
        const row = (y - LIST_TOP) / ROW_H;
        const kept = group.slot >= 0;
        if (y < 40 || y > 1080) return null;
        const out = kept ? 0 : thrown(row);
        if (out >= 1) return null;
        const on = kept ? mark * (1 - 0.7 * between(t, 14, 14.5)) : 0;
        const top = kept
          ? mix(y, LIST_TOP + 52 + group.slot * (ROW_H + 14), settle)
          : y;
        return (
          <div
            key={i}
            style={{
              ...rowBox,
              left: 60,
              top,
              width: 570,
              height: ROW_H - 8 + (kept ? settle * 14 : 0),
              padding: "0 22px",
              justifyContent: "space-between",
              fontSize: 25,
              fontWeight: 550,
              zIndex: kept ? 2 : 1,
              background: `color-mix(in srgb, ${C.mint} ${on * 18}%, #131817)`,
              border: `2px solid rgba(158,251,213,${on * 0.8})`,
              translate: `${out * 2100}px ${out * -80}px`,
              rotate: `${out * 11}deg`,
              opacity: 1 - out * 0.5,
            }}
          >
            {group.name}
            <span style={{ color: on > 0.5 ? C.mint : C.muted, fontSize: 21 }}>
              {group.count}
            </span>
          </div>
        );
      })}
      <div
        style={{
          position: "absolute",
          left: 0,
          right: 0,
          top: 0,
          height: 146,
          zIndex: 3,
          background: "linear-gradient(180deg, #070a0a 82%, transparent)",
        }}
      />
    </AbsoluteFill>
  );
};

const Window: React.FC<{ t: number }> = ({ t }) => {
  if (t < ADD || t > END + 0.1) return null;
  const rise = between(t, ADD + 0.1, LANDING);
  const leave = between(t, END - 0.55, END, (x) => x * x * x);
  const tv = between(t, TO_TV, TO_TV + 0.55, easeInOut);
  const dim = during(t, CARD - 0.05, SAVE + 0.15, 0.25);
  return (
    <AbsoluteFill style={{ perspective: 2200 }}>
      <div
        style={{
          position: "absolute",
          left: WX,
          top: WY,
          width: 1920 * K,
          height: 1080 * K,
          borderRadius: 30,
          overflow: "hidden",
          background: "#050707",
          boxShadow:
            "0 0 0 1.5px rgba(255,255,255,0.13), 0 70px 160px rgba(0,0,0,0.7), 0 0 140px rgba(98,240,194,0.10)",
          opacity: between(t, ADD + 0.1, ADD + 0.5) * (1 - leave),
          translate: `0 ${(1 - rise) * 420}px`,
          rotate: `x ${(1 - rise) * 22}deg`,
          scale: String(1 - leave * 0.35),
          filter: leave > 0 ? `blur(${leave * 14}px)` : undefined,
        }}
      >
        <div
          style={{
            position: "absolute",
            width: 1920,
            height: 1080,
            transformOrigin: "0 0",
            scale: String(K),
          }}
        >
          {tv < 1 && (
            <AbsoluteFill style={{ translate: `${tv * -1920}px 0` }}>
              <HomePage t={t} />
            </AbsoluteFill>
          )}
          {tv > 0 && (
            <AbsoluteFill style={{ translate: `${(1 - tv) * 1920}px 0` }}>
              <LiveTv t={t} />
            </AbsoluteFill>
          )}
          <Nav t={t} />
          <AbsoluteFill
            style={{ background: "#030505", opacity: dim * 0.62 }}
          />
        </div>
      </div>
    </AbsoluteFill>
  );
};

/* ---------- posters: burst, fan, land in the row ---------- */

/** When the first poster touches down, and when the last one has. */
const LANDING = 8;
const LANDED = 8.62;

const FlyingPosters: React.FC<{ t: number }> = ({ t }) => {
  if (t < DROP - 0.02 || t >= LANDED) return null;
  return (
    <AbsoluteFill style={{ perspective: 1700, perspectiveOrigin: "50% 42%" }}>
      {POSTERS.map((name, i) => {
        const side = i - 3;
        const far = Math.abs(side);
        const burst = springAt(t, DROP + far * 0.045, 15, 95);
        const fly = between(
          t,
          ADD + 0.18 + i * 0.05,
          LANDING + i * 0.05,
          easeInOut,
        );
        const drift = (t - 5.6) * -16;
        const bob = Math.sin(t * 1.5 + i * 0.9) * 7;
        const fanX = 960 + side * 262 * burst + drift * burst;
        const fanY = 412 + far * far * 6 + bob - (1 - burst) * -90;
        const rowX = WX + K * (90 + i * CARD_STEP + CARD_W / 2);
        const rowY = WY + K * (ROW_TOP + CARD_W * 0.75);
        // On the way down each poster swings up first, so the row lands like dealt cards.
        const lift = Math.sin(fly * Math.PI) * 90;
        const z =
          (burst * -far * 14 + Math.sin(burst * Math.PI) * 260) * (1 - fly);
        const fanScale = 0.06 + 0.8 * burst;
        return (
          <Img
            key={name}
            src={img(`${name}.webp`)}
            style={{
              position: "absolute",
              left: mix(fanX, rowX, fly) - 150,
              top: mix(fanY, rowY, fly) - 225 - lift,
              width: 300,
              height: 450,
              borderRadius: mix(18, (16 * 300) / CARD_W, fly),
              zIndex: 10 - far,
              boxShadow: `0 40px 80px rgba(0,0,0,${0.55 * (1 - fly)})`,
              transform: `translateZ(${z}px) rotateY(${side * -5 * burst * (1 - fly)}deg) rotateZ(${(1 - burst) * side * 14}deg) scale(${mix(fanScale, (CARD_W * K) / 300, fly)})`,
            }}
          />
        );
      })}
    </AbsoluteFill>
  );
};

/* ---------- the film ---------- */

const FirstAsk: React.FC<{ t: number }> = ({ t }) => {
  if (t > DROP + 0.1) return null;
  const enter = springAt(t, 0.05, 20, 90);
  const typed = interpolate(t, TYPE_1, [0, 1], clamp);
  // Close on the caret while it types, then pull back to show the whole box.
  const back = between(t, 2.1, 3.2, easeInOut);
  const zoom = mix(1.95, 1, back);
  const caretX = mix(-520, 420, typed);
  const shrink = between(t, 3.42, 3.86, easeInOut);
  const implode = between(t, 3.8, DROP, (x) => x * x);
  return (
    <AbsoluteFill
      style={{ alignItems: "center", justifyContent: "center", opacity: enter }}
    >
      <div
        style={{
          scale: String(zoom * (1 - implode * 0.75)),
          translate: `${-caretX * zoom * (1 - back)}px ${(1 - enter) * 60}px`,
        }}
      >
        <Prompt
          t={t}
          text={ASK_1}
          typing={TYPE_1}
          send={3.3}
          width={mix(1260, 150, shrink)}
          height={150}
          gone={between(t, 3.42, 3.7)}
        />
      </div>
    </AbsoluteFill>
  );
};

const Collection: React.FC<{ t: number }> = ({ t }) => {
  const out = 1 - between(t, ADD + 0.12, ADD + 0.4);
  if (t < DROP || out <= 0) return null;
  const ask = between(t, 4.15, 4.7);
  const count = Math.round(24 * between(t, 4.75, 5.6));
  return (
    <AbsoluteFill style={{ opacity: out }}>
      <Center y={66}>
        <div
          style={{
            padding: "18px 34px",
            borderRadius: 99,
            background: "rgba(255,255,255,0.09)",
            fontFamily: TEXT,
            fontSize: 30,
            color: C.soft,
            opacity: ask,
            translate: `0 ${(1 - ask) * 40}px`,
          }}
        >
          {ASK_1}
        </div>
      </Center>
      <Line t={t} text="Rainy Sunday in space" from={4.5} size={92} y={708} />
      <Center y={826}>
        <div
          style={{
            fontFamily: TEXT,
            fontSize: 32,
            color: C.soft,
            fontVariantNumeric: "tabular-nums",
            opacity: between(t, 4.75, 5.1),
          }}
        >
          {count} titles
        </div>
      </Center>
      <Center y={904}>
        <div
          style={{
            opacity: between(t, 5.25, 5.5),
            scale: String(0.7 + 0.3 * springAt(t, 5.25, 14, 150)),
          }}
        >
          <Button t={t} at={ADD} label="Add" size={38} />
        </div>
      </Center>
    </AbsoluteFill>
  );
};

const SecondAsk: React.FC<{ t: number }> = ({ t }) => {
  const enter = springAt(t, 10.6, 17, 120);
  const open = springAt(t, CARD - 0.04, 19, 150);
  const out = between(t, SAVE + 0.08, SAVE + 0.36);
  if (t < 10.6 || out >= 1) return null;
  const width = mix(900, 880, open);
  const height = mix(112, 366, open);
  const inside = (at: number) => ({
    opacity: between(t, at, at + 0.2),
    translate: `0 ${(1 - between(t, at, at + 0.35)) * 22}px`,
  });
  return (
    <>
      <div
        style={{
          position: "absolute",
          left: 960 - width / 2,
          top: mix(880, 420, open),
          opacity: Math.min(1, enter * 1.4) * (1 - out),
          translate: `0 ${(1 - enter) * 240}px`,
          scale: String(1 - out * 0.12),
        }}
      >
        {open < 0.02 ? (
          <Prompt
            t={t}
            text={ASK_2}
            typing={TYPE_2}
            send={11.9}
            width={900}
            height={112}
          />
        ) : (
          <div
            style={{
              width,
              height,
              borderRadius: mix(56, 34, open),
              boxSizing: "border-box",
              overflow: "hidden",
              background: "#0c1211",
              border: "2px solid rgba(158,251,213,0.42)",
              boxShadow:
                "0 0 110px rgba(98,240,194,0.22), 0 60px 120px rgba(0,0,0,0.7)",
              padding: "38px 44px",
              fontFamily: TEXT,
              color: C.ink,
            }}
          >
            <div style={{ fontSize: 31, color: C.soft, ...inside(12.08) }}>
              I’ll keep sports and news, and hide the rest.
            </div>
            <div
              style={{
                marginTop: 26,
                display: "flex",
                alignItems: "center",
                flexWrap: "wrap",
                gap: 14,
                fontSize: 26,
                ...inside(12.18),
              }}
            >
              <span style={{ fontWeight: 650, marginRight: 6 }}>Show only</span>
              {Object.values(KEEP).map(({ name }) => (
                <span
                  key={name}
                  style={{
                    padding: "10px 18px",
                    borderRadius: 12,
                    background: "rgba(158,251,213,0.13)",
                    color: C.mint,
                    fontWeight: 550,
                  }}
                >
                  {name}
                </span>
              ))}
            </div>
            <div
              style={{
                position: "absolute",
                left: 44,
                bottom: 38,
                ...inside(12.3),
              }}
            >
              <Button t={t} at={SAVE} label="Save" size={32} />
            </div>
          </div>
        )}
      </div>
      <Tap t={t} at={SAVE} x={650} y={716} />
    </>
  );
};

const Counter: React.FC<{ t: number }> = ({ t }) => {
  const p = between(t, 10.15, 10.7);
  const out = between(t, 14.1, 14.4, easeInOut);
  if (t < 10.15 || out >= 1) return null;
  const n = Math.round(
    mix(ALL, LEFT_OVER, between(t, SAVE + 0.08, 13.95, easeInOut)),
  );
  const hit = Math.max(0, 1 - Math.abs(t - 13.98) / 0.2);
  return (
    <Center y={46}>
      <div style={{ overflow: "hidden", padding: "0 20px 8px" }}>
        <div
          style={{
            fontFamily: DISPLAY,
            fontWeight: 600,
            fontSize: 88,
            lineHeight: 1.15,
            letterSpacing: "-0.035em",
            color: C.ink,
            fontVariantNumeric: "tabular-nums",
            translate: `0 ${(1 - p) * 110 - out * 115}%`,
            scale: String(1 + hit * 0.05),
          }}
        >
          <span style={{ color: t > SAVE ? C.mint : C.ink }}>
            {n.toLocaleString("en-US")}
          </span>{" "}
          channels
        </div>
      </div>
    </Center>
  );
};

const EndCard: React.FC<{ t: number }> = ({ t }) => {
  if (t < END - 0.1) return null;
  const slam = springAt(t, END - 0.03, 16, 140);
  const up = between(t, LAST_HIT - 0.24, LAST_HIT + 0.3, easeInOut);
  const mark = between(t, LAST_HIT, LAST_HIT + 0.75);
  const sub = between(t, LAST_HIT + 0.35, LAST_HIT + 0.95);
  const flash =
    Math.max(0, 1 - Math.abs(t - END) / 0.5) * 0.55 +
    Math.max(0, 1 - Math.abs(t - LAST_HIT) / 0.6) * 0.35;
  return (
    <AbsoluteFill>
      <AbsoluteFill
        style={{
          opacity: flash,
          background: glow("ellipse 72% 78% at 50% 50%", "150,250,216", 0.7),
        }}
      />
      <Center y={400}>
        <div
          style={{
            fontFamily: DISPLAY,
            fontWeight: 620,
            fontSize: 250,
            lineHeight: 1.1,
            letterSpacing: "-0.05em",
            color: C.ink,
            opacity: Math.min(1, slam * 2),
            translate: `0 ${up * -165}px`,
            scale: String(
              mix(1.35, 1, slam) * mix(1, 0.74, up) * (1 + (t - END) * 0.006),
            ),
          }}
        >
          Just <span style={{ color: C.mint }}>ask.</span>
        </div>
      </Center>
      <Center y={574}>
        <div style={{ clipPath: `inset(-20% ${(1 - mark) * 100}% -20% 0)` }}>
          <Img
            src={staticFile("brand/arvio-wordmark.svg")}
            style={{ width: 620, display: "block" }}
          />
        </div>
      </Center>
      <Center y={704}>
        <div
          style={{
            textAlign: "center",
            fontFamily: TEXT,
            fontSize: 36,
            lineHeight: 1.5,
            color: C.soft,
            opacity: sub,
            translate: `0 ${(1 - sub) * 24}px`,
          }}
        >
          The AI assistant, included with ARVIO Premium
          <div style={{ marginTop: 26, color: C.mint, fontWeight: 600 }}>
            arvio.tv
          </div>
        </div>
      </Center>
    </AbsoluteFill>
  );
};

/* ---------- sound ---------- */

const Sound: React.FC<{
  at: number;
  src: string;
  volume: number;
  rate?: number;
}> = ({ at, src, volume, rate = 1 }) => (
  <Sequence from={Math.round(at * ASSISTANT_FPS)} name={src} layout="none">
    <Audio src={img(src)} volume={volume} playbackRate={rate} />
  </Sequence>
);

/** One tap for every letter, a little different each time. */
const Typing: React.FC<{
  text: string;
  typing: [number, number];
  volume: number;
}> = ({ text, typing: [from, to], volume }) => (
  <>
    {[...text].map((letter, i) =>
      letter === " " ? null : (
        <Sound
          key={i}
          src="key.mp3"
          at={from + ((i + 0.5) / text.length) * (to - from)}
          volume={volume * (0.75 + ((i * 37) % 10) / 20)}
          rate={0.92 + ((i * 53) % 10) / 50}
        />
      ),
    )}
  </>
);

export const AssistantFilm: React.FC = () => {
  const t = useTime();
  return (
    <AbsoluteFill style={{ background: "#040606" }}>
      <Audio src={img("music.mp3")} volume={0.9} />
      <Typing text={ASK_1} typing={TYPE_1} volume={1} />
      <Typing text={ASK_2} typing={TYPE_2} volume={0.9} />
      <Sound at={3.3} src="click.mp3" volume={0.35} />
      <Sound at={DROP - 0.14} src="whoosh.mp3" volume={0.4} />
      <Sound at={ADD} src="click.mp3" volume={0.6} />
      <Sound at={11.9} src="click.mp3" volume={0.35} />
      <Sound at={SAVE} src="click.mp3" volume={0.6} />
      <Sound at={SAVE - 0.05} src="sweep.mp3" volume={1} />
      <Sound at={END - 0.14} src="whoosh.mp3" volume={0.35} />

      <Aurora t={t} />
      <FirstAsk t={t} />
      <Window t={t} />
      <Collection t={t} />
      <FlyingPosters t={t} />
      <Tap t={t} at={ADD} x={960} y={944} />
      <Line
        t={t}
        text="Added to your *Home*"
        from={7.95}
        to={9.65}
        size={88}
        y={46}
      />
      <Counter t={t} />
      <SecondAsk t={t} />
      <Line
        t={t}
        text="Only what you *watch*"
        from={14.35}
        to={15.4}
        size={88}
        y={46}
      />
      <EndCard t={t} />
      <Grain />
    </AbsoluteFill>
  );
};
