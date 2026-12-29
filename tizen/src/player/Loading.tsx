// The picture with the beating logo while a source is searched and started (PlayerLoadingOverlay).
import { Img, sized, useT } from "~/ui/kit";

export function BeatingLogo({ logo, progress = null, phase = "" }: { logo: string | null; progress?: number | null; phase?: string }) {
  const share = Math.max(0, Math.min(1, progress ?? 0));
  const round = Math.PI * 2 * 192;
  return <div className="beat">
    <div className="beat-box">
      {progress !== null && <svg viewBox="0 0 392 392"><circle cx="196" cy="196" r="192" stroke="rgba(255,255,255,.15)" /><circle cx="196" cy="196" r="192" stroke="#fff" strokeLinecap="round" strokeDasharray={`${round * share} ${round}`} transform="rotate(-90 196 196)" /></svg>}
      <div className="beat-logo">{logo ? <img src={logo} alt="" /> : <i><i /></i>}</div>
    </div>
    {progress !== null && <b style={{ marginTop: 28 }}>{Math.round(share * 100)}%</b>}
    {phase && <small style={{ marginTop: progress !== null ? 16 : 32 }}>{phase}</small>}
  </div>;
}

export function LoadingScreen({ backdrop, logo, progress, phase }: { backdrop: string | null | undefined; logo: string | null; progress: number | null; phase: string }) {
  const t = useT();
  void t;
  return <div className="player-loading">
    {backdrop && <Img src={sized(backdrop, 1920, "backdrop")} className="cover" />}
    <div className="player-loading-shade" style={{ background: backdrop ? undefined : "#000" }} />
    <BeatingLogo logo={logo} progress={progress} phase={phase} />
  </div>;
}
