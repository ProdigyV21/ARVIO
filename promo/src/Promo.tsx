import React from "react";
import { Audio } from "@remotion/media";
import { AbsoluteFill, interpolate, staticFile } from "remotion";
import { linearTiming, TransitionSeries } from "@remotion/transitions";
import { fade } from "@remotion/transitions/fade";
import { slide } from "@remotion/transitions/slide";
import {
  Everywhere,
  Intro,
  Outro,
  Subtitles,
} from "./scenes";
import {
  HomeServers,
  LiveTv,
  MusicEverywhere,
  News,
  OwnSources,
  Sports,
} from "./scenes2";
import {
  CalendarFull,
  DetailsBoth,
  HomeOpen,
  PlayerFull,
  SeriesFull,
} from "./scenes3";
import { loadBrandFonts } from "./theme";
import { easeInOut } from "./primitives";

loadBrandFonts();

export const T = 15;
const timing = linearTiming({ durationInFrames: T, easing: easeInOut });

export const SCENES = [
  { id: "Intro", C: Intro, d: 42 },
  { id: "HomeOpen", C: HomeOpen, d: 125 },
  { id: "Details", C: DetailsBoth, d: 98 },
  { id: "SeriesFull", C: SeriesFull, d: 75 },
  { id: "LiveTv", C: LiveTv, d: 115 },
  { id: "PlayerFull", C: PlayerFull, d: 75 },
  { id: "Subtitles", C: Subtitles, d: 125 },
  { id: "Sports", C: Sports, d: 110 },
  { id: "Music", C: MusicEverywhere, d: 115 },
  { id: "CalendarFull", C: CalendarFull, d: 75 },
  { id: "News", C: News, d: 80 },
  { id: "HomeServers", C: HomeServers, d: 90 },
  { id: "OwnSources", C: OwnSources, d: 95 },
  { id: "Everywhere", C: Everywhere, d: 100 },
  { id: "Outro", C: Outro, d: 120 },
] as const;

export const PROMO_DURATION =
  SCENES.reduce((s, x) => s + x.d, 0) - T * (SCENES.length - 1);

// eslint-disable-next-line @typescript-eslint/no-explicit-any
const transitions: any[] = [
  fade(),
  fade(),
  fade(),
  slide({ direction: "from-right" }),
  fade(),
  fade(),
  slide({ direction: "from-bottom" }),
  fade(),
  fade(),
  slide({ direction: "from-right" }),
  fade(),
  fade(),
  fade(),
  fade(),
];

export const Promo: React.FC = () => (
  <AbsoluteFill>
    <Audio
      src={staticFile("audio/soundtrack.mp3")}
      trimBefore={Math.round(45 * 30 - PROMO_DURATION)}
      volume={(f) =>
        interpolate(
          f,
          [0, 10, PROMO_DURATION - 45, PROMO_DURATION - 1],
          [0, 0.9, 0.9, 0],
          { extrapolateLeft: "clamp", extrapolateRight: "clamp" },
        )
      }
    />
    <TransitionSeries>
      {SCENES.map((s, i) => (
        <React.Fragment key={s.id}>
          <TransitionSeries.Sequence name={s.id} durationInFrames={s.d}>
            <s.C />
          </TransitionSeries.Sequence>
          {i < SCENES.length - 1 && (
            <TransitionSeries.Transition
              presentation={transitions[i]}
              timing={timing}
            />
          )}
        </React.Fragment>
      ))}
    </TransitionSeries>
  </AbsoluteFill>
);
