import React from "react";
import { AbsoluteFill, interpolate, useCurrentFrame, useVideoConfig } from "remotion";
import { Kicker, Screen, clamp, ease, easeInOut } from "./primitives";
import { C, DISPLAY, SCREENS } from "./theme";

/**
 * A full-screen app recording with a small caption in the corner,
 * so the app itself fills the frame.
 */
const FullBleed: React.FC<{
  src: string;
  trimBefore?: number;
  kicker: string;
  title: string;
  accent: string;
  zoom?: [number, number];
  top?: boolean;
}> = ({ src, trimBefore, kicker, title, accent, zoom = [1.0, 1.06], top = false }) => {
  const frame = useCurrentFrame();
  const { durationInFrames } = useVideoConfig();
  const scale = interpolate(frame, [0, durationInFrames], zoom, {
    ...clamp,
    easing: easeInOut,
  });
  const card = interpolate(frame, [10, 28], [0, 1], { ...clamp, easing: ease });
  return (
    <AbsoluteFill style={{ background: C.bg }}>
      <AbsoluteFill style={{ scale: String(scale) }}>
        <Screen src={src} trimBefore={trimBefore} />
      </AbsoluteFill>
      <div
        style={{
          position: "absolute",
          left: 70,
          ...(top ? { top: 90 } : { bottom: 60 }),
          opacity: card,
          translate: `0 ${(1 - card) * (top ? -30 : 30)}px`,
          display: "flex",
          flexDirection: "column",
          gap: 12,
          padding: "26px 38px 30px",
          borderRadius: 28,
          background: "rgba(6,10,9,0.78)",
          backdropFilter: "blur(18px)",
          WebkitBackdropFilter: "blur(18px)",
          border: "1px solid rgba(255,255,255,0.10)",
          boxShadow: "0 30px 80px rgba(0,0,0,0.55)",
        }}
      >
        <Kicker delay={10}>{kicker}</Kicker>
        <div
          style={{
            fontFamily: DISPLAY,
            fontWeight: 650,
            fontSize: 64,
            letterSpacing: "-0.02em",
            color: C.ink,
            textShadow: "0 4px 30px rgba(0,0,0,0.6)",
          }}
        >
          {title} <span style={{ color: C.mint }}>{accent}</span>
        </div>
      </div>
    </AbsoluteFill>
  );
};

export const DetailsFull: React.FC = () => (
  <FullBleed
    src={SCREENS.tvClipDetails}
    trimBefore={30}
    kicker="Discover"
    title="Every title,"
    accent="beautifully told."
  />
);

export const SeriesFull: React.FC = () => (
  <FullBleed
    src={SCREENS.tvClipDetailsSeries}
    trimBefore={110}
    kicker="Series"
    title="Every season,"
    accent="every episode."
  />
);

export const CalendarFull: React.FC = () => (
  <FullBleed
    src={SCREENS.tvClipCalendar}
    trimBefore={20}
    kicker="Calendar"
    title="Never miss a"
    accent="new episode."
    zoom={[1.02, 1.08]}
  />
);

export const PlayerFull: React.FC = () => (
  <FullBleed
    src={SCREENS.tvClipLiveTvPlayer}
    trimBefore={60}
    kicker="New player"
    title="Live TV,"
    accent="full screen."
    zoom={[1.0, 1.03]}
    top
  />
);

