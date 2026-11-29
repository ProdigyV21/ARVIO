import React from "react";
import {
  AbsoluteFill,
  interpolate,
  spring,
  useCurrentFrame,
  useVideoConfig,
} from "remotion";
import { Phone } from "./devices";
import { Backdrop, Headline, Kicker, Screen, clamp, ease, easeInOut } from "./primitives";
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
  shade?: boolean;
}> = ({ src, trimBefore, kicker, title, accent, zoom = [1.0, 1.06], top = false, shade = false }) => {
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
      {shade && (
        <AbsoluteFill
          style={{
            background:
              "linear-gradient(0deg, rgba(5,7,7,1) 0%, rgba(5,7,7,0.97) 24%, rgba(5,7,7,0) 38%)",
          }}
        />
      )}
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


/* Opening: the TV home fills the screen, then pulls back into a TV with the phone beside it. */
export const HomeOpen: React.FC = () => {
  const frame = useCurrentFrame();
  const { fps } = useVideoConfig();
  const pull = interpolate(frame, [18, 52], [0, 1], { ...clamp, easing: easeInOut });
  const scale = 1 - 0.3 * pull;
  const ty = 70 * pull;
  const tx = -150 * pull;
  const radius = 28 * pull;
  const phone = spring({ frame: frame - 40, fps, config: { damping: 18, stiffness: 90 } });
  const drift = interpolate(frame, [52, 130], [0, -12], clamp);
  return (
    <AbsoluteFill style={{ background: C.bg }}>
      <Backdrop intensity={pull} />
      <AbsoluteFill style={{ alignItems: "center", paddingTop: 50, opacity: pull }}>
        <Kicker delay={44}>Android TV · Google TV · Fire TV · Phone</Kicker>
        <div style={{ height: 18 }} />
        <Headline text="Everything you watch. *One home.*" align="center" size={76} delay={46} />
      </AbsoluteFill>
      <AbsoluteFill
        style={{
          scale: String(scale),
          translate: `${tx}px ${ty + drift}px`,
          borderRadius: radius,
          overflow: "hidden",
          boxShadow: `0 ${60 * pull}px ${140 * pull}px rgba(0,0,0,${0.6 * pull}), 0 0 0 ${10 * pull}px #0b0d0d, 0 0 0 ${11 * pull}px rgba(255,255,255,0.08)`,
        }}
      >
        <Screen src={SCREENS.tvClipHero} trimBefore={10} />
      </AbsoluteFill>
      <div
        style={{
          position: "absolute",
          right: 90,
          top: 250,
          translate: `${(1 - phone) * 700}px ${-drift}px`,
          rotate: `${4 * phone}deg`,
        }}
      >
        <Phone width={360} aspect={2400 / 1080}>
          <Screen src={SCREENS.phoneClipHome} trimBefore={30} />
        </Phone>
      </div>
    </AbsoluteFill>
  );
};

/* Details: TV details page scrolling, with the phone details page beside it. */
export const DetailsBoth: React.FC = () => {
  const frame = useCurrentFrame();
  const { fps } = useVideoConfig();
  const phone = spring({ frame: frame - 8, fps, config: { damping: 18, stiffness: 90 } });
  const drift = interpolate(frame, [0, 110], [10, -14], clamp);
  return (
    <AbsoluteFill>
      <FullBleed
        src={SCREENS.tvClipDetails}
        trimBefore={140}
        shade
        zoom={[1.06, 1.0]}
        kicker="Discover"
        title="Every title,"
        accent="beautifully told."
      />
      <div
        style={{
          position: "absolute",
          right: 90,
          top: 110,
          translate: `${(1 - phone) * 700}px ${drift}px`,
          rotate: `${3 * phone}deg`,
        }}
      >
        <Phone width={330} aspect={2400 / 1080}>
          <Screen src={SCREENS.phoneClipDetails} trimBefore={150} />
        </Phone>
      </div>
    </AbsoluteFill>
  );
};
