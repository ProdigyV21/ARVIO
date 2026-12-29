// Device & performance (Android's DeviceSettings.kt and DeviceMediaSupport.kt): the TV, its memory,
// storage and connection, a speed test, and what it can play.
import { useEffect, useState, type ReactNode } from "react";
import { device, dolbyOut, readDevice, type Connection, type DeviceNow } from "~/platform/tv";
import { F, Overlay } from "~/ui/focus";
import { useT } from "~/ui/kit";
import { Above, Single } from "../rows";
import { mbps, running, startSpeed, useSpeed, verdict, type Speed } from "../speed";
import { bytesText, StorageDialog } from "../Storage";

const CONNECTION: Record<Connection, string> = { wifi: "Wi-Fi", ethernet: "Ethernet", mobile: "Mobile data", other: "Connected", offline: "Offline" };
function useDevice(): DeviceNow | null {
  const [now, setNow] = useState<DeviceNow | null>(null);
  useEffect(() => {
    let live = true;
    const read = () => void readDevice().then((found) => { if (live) setNow(found); });
    read();
    const timer = window.setInterval(read, 5000);
    return () => { live = false; window.clearInterval(timer); };
  }, []);
  return now;
}

// ── What a Samsung TV plays. The player of the TV does not report its formats, so this follows
// Samsung's specifications per year; the browser part can be asked about AV1. ──
const year = parseFloat(device.tizenVersion) || 5.5;
const can = (type: string) => { try { return MediaSource.isTypeSupported(type); } catch { return false; } };
type Support = "hardware" | "none";
const VIDEO = (): Array<[string, string, Support]> => {
  const av1 = year >= 6 || can('video/mp4; codecs="av01.0.12M.08"') ? "hardware" : "none";
  return [["H.264", "Most 1080p web releases and live TV", "hardware"], ["HEVC", "Most 4K and many 1080p releases", "hardware"], ["HEVC 10-bit", "4K HDR releases (HDR10, HDR10+, Dolby Vision)", "hardware"],
    ["AV1", "Newer web releases", av1], ["AV1 10-bit", "AV1 HDR releases", av1], ["VP9", "YouTube", "hardware"], ["VP9 10-bit", "YouTube HDR", "hardware"],
    ["MPEG-2", "DVDs and some live TV channels", "hardware"], ["VC-1", "Some older Blu-ray remuxes", "hardware"]];
};
type Route = "Passthrough" | "Decoded by the device" | "Not supported";
const AUDIO = (): Array<[string, string, Route]> => {
  const dolby: Route = dolbyOut() ? "Passthrough" : "Decoded by the device";
  return [["AAC", "Most web releases", "Decoded by the device"], ["Dolby Digital", "DVDs, TV and many releases (5.1)", dolby], ["Dolby Digital Plus", "Web releases from streaming services", dolby], ["DD+ Atmos", "Atmos in web releases", dolby],
    ["Dolby TrueHD", "Blu-ray remuxes, often with Atmos", "Not supported"], ["DTS", "Blu-ray and older releases", "Not supported"], ["DTS-HD", "Blu-ray remuxes, sometimes DTS:X", "Not supported"], ["FLAC", "Lossless audio", "Decoded by the device"], ["Opus", "YouTube and some web releases", "Decoded by the device"]];
};
const HDR = () => device.hdr ? ["HDR10", "HDR10+", "HLG"] : [];
const height = () => device.ultraHd ? 2160 : 1080;
const resolution = () => device.ultraHd ? "4K" : "1080p";

export function DevicePage() {
  const t = useT(), now = useDevice(), speed = useSpeed();
  const [open, setOpen] = useState<"report" | "media" | "storage" | null>(null);
  const memory = now?.memory, storage = now?.storage;
  const used = memory ? 1 - memory.free / memory.total : null, full = storage ? 1 - storage.free / storage.total : null;
  const hdr = HDR(), sound = AUDIO().filter(([, , route]) => route === "Passthrough").map(([name]) => name);
  const testing = running(speed);
  return <><div className="set-card is-device">
    <Single id={80} icon="info" title={device.model} about={now ? [t("Smart TV"), device.tizenVersion && `Tizen ${device.tizenVersion}`, memory && t("%1$s RAM", bytesText(memory.total))].filter(Boolean).join(" · ") : t("Measuring…")} value={t("Details")} onOk={() => setOpen("report")} />
    {now && (memory || now.app !== null) && <Single id={81} icon="memory" title={t("Memory (RAM)")} about={now.app !== null ? t("ARVIO is using %1$s", bytesText(now.app)) : undefined} value={memory ? t("%1$s free of %2$s", bytesText(memory.free), bytesText(memory.total)) : ""} bar={used} onOk={() => setOpen("report")} />}
    <Single id={82} icon="storage" title={t("Storage")} about={t("Select to see what ARVIO keeps and clear its caches.")} value={storage ? t("%1$s free of %2$s", bytesText(storage.free), bytesText(storage.total)) : ""} bar={full} onOk={() => setOpen("storage")} />
    <Single id={83} icon={now?.connection === "offline" ? "wifiOff" : now?.connection === "ethernet" ? "ethernet" : "wifi"} title={t("Connection")} about={now?.connection === "ethernet" ? t("Wired connection") : now?.ip || undefined} value={now ? t(CONNECTION[now.connection]) : ""} onOk={() => setOpen("report")} />
    <Single id={84} icon="speed" title={t("Internet speed test")} about={speedAbout(speed, t)} value={speed.phase === "idle" ? t("Start") : speed.phase === "failed" ? t("Failed") : testing ? "" : t("↓ %1$s Mb/s", mbps(speed.down!))} busy={testing} onOk={() => void startSpeed()} />
    <Single id={85} icon="highQuality" title={t("Video & audio support")} about={`${t("Hardware decoding: %1$s", VIDEO().filter(([name, , support]) => support === "hardware" && !/10-bit/.test(name)).map(([name]) => name).join(", "))} · ${sound.length ? t("Passthrough: %1$s", sound.join(", ")) : t("No surround passthrough")}`}
      value={hdr.length ? t("HDR: %1$s", hdr.join(", ")) : t("No HDR")} onOk={() => setOpen("media")} />
  </div>
    <Above>{open === "report" && <Report now={now} speed={speed} onClose={() => setOpen(null)} />}
    {open === "media" && <MediaDialog onClose={() => setOpen(null)} />}
    {open === "storage" && <StorageDialog onClose={() => setOpen(null)} />}</Above>
  </>;
}
function speedAbout(speed: Speed, t: ReturnType<typeof useT>): string {
  switch (speed.phase) {
    case "ping": return t("Measuring ping…");
    case "download": return speed.live ? t("%1$s Mb/s", mbps(speed.live)) : t("Measuring download…");
    case "upload": return t("Download %1$s · measuring upload…", t("%1$s Mb/s", mbps(speed.down!)));
    case "done": return [t(verdict(speed.down!)), speed.up ? t("Upload %1$s Mb/s", mbps(speed.up)) : null, t("Ping %1$d ms", speed.ping!)].filter(Boolean).join(" · ");
    case "failed": return t("The test server could not be reached. Check the connection and try again.");
    default: return t("Download, upload and ping to the nearest Cloudflare server. About 15 seconds, up to 300 MB of data.");
  }
}

function Report({ now, speed, onClose }: { now: DeviceNow | null; speed: Speed; onClose: () => void }) {
  const t = useT(), heap = (performance as unknown as { memory?: { usedJSHeapSize: number; jsHeapSizeLimit: number } }).memory;
  const up = Math.floor(performance.now() / 1000), two = (value: number) => String(value).padStart(2, "0");
  const sections: Array<[string, Array<[string, string] | null | false | undefined>]> = now ? [
    [t("Device"), [["Model", device.model], ["Type", "Smart TV"], ["Tizen", device.tizenVersion || "—"], device.firmware ? ["Firmware", device.firmware] : null, ["Engine", `Chromium ${device.chromium}`], ["CPU", `${navigator.hardwareConcurrency || "—"} cores`], ["Up for", `${two(Math.floor(up / 60))}:${two(up % 60)}`]]],
    ["Display", [["Output", `${window.innerWidth * devicePixelRatio} × ${window.innerHeight * devicePixelRatio}`], ["Largest mode", device.ultraHd ? "3840 × 2160" : "1920 × 1080"], ["HDR", HDR().join(", ") || "None"]]],
    ["Memory", [["Total", now.memory ? bytesText(now.memory.total) : "—"], ["Available", now.memory ? bytesText(now.memory.free) : "—"], heap && ["ARVIO", `${bytesText(heap.usedJSHeapSize)} of ${bytesText(heap.jsHeapSizeLimit)}`]]],
    [t("Storage"), [["Total", now.storage ? bytesText(now.storage.total) : "—"], ["Free", now.storage ? bytesText(now.storage.free) : "—"]]],
    ["Network", [["Connection", CONNECTION[now.connection]], now.ip ? ["Local IP", now.ip] : null]],
    ...(speed.phase === "done" ? [["Speed test", [["Download", `${mbps(speed.down!)} Mb/s`], speed.up ? ["Upload", `${mbps(speed.up)} Mb/s`] : null, ["Ping", `${speed.ping} ms`], ["Jitter", `${speed.jitter} ms`], speed.server ? ["Server", `Cloudflare ${speed.server}`] : null]] as [string, Array<[string, string] | null>]] : []),
    [t("Video decoding"), [...VIDEO().map(([name, , support]): [string, string] => [name, support === "hardware" ? `hardware, up to ${height()}p` : "not supported"]), ["Dolby Vision", "not supported"]]],
    [t("Audio"), AUDIO().map(([name, , route]): [string, string] => [name, route.toLowerCase()])],
    ["ARVIO", [["Version", process.env.ARVIO_TV_VERSION ?? ""]]]
  ] : [];
  return <Overlay onClose={onClose} className="scrim"><div className="storage is-report">
    <h2>{t("Device report")}</h2>
    {!now ? <p>{t("Measuring…")}</p> : <div className="report-list" data-scroll="y" data-edge="40">{sections.map(([title, lines], index) => <F key={title} className="report-part" auto={index === 0}>
      <small>{title}</small>{lines.map((line) => line && <p key={line[0]}><span>{line[0]}</span><b>{line[1]}</b></p>)}
    </F>)}</div>}
    <F className="grey-button is-white" onOk={onClose}>{t("Close")}</F>
  </div></Overlay>;
}

const GREEN = "good", AMBER = "amber", RED = "red", BLUE = "blue", NEUTRAL = "neutral";
export function MediaDialog({ onClose }: { onClose: () => void }) {
  const t = useT(), hdr = HDR();
  return <Overlay onClose={onClose} className="scrim"><div className="storage is-media">
    <h2>{t("Video & audio support")}</h2>
    <p>{t("As the device reports it; a real file can still fail. The format test plays short samples.").split(". ")[0]}.</p>
    <div className="report-list" data-scroll="y" data-edge="60">
      <Card title={t("Screen")} note={t("What the screen accepts; without it HDR is shown as SDR")}>
        <Line label={t("Largest resolution")} status={resolution()} detail={device.ultraHd ? "3840 × 2160" : "1920 × 1080"} auto />
        {["Dolby Vision", "HDR10", "HDR10+", "HLG"].map((name) => <Line key={name} label={name} status={t(hdr.includes(name) ? "Supported" : "Not supported")} tone={hdr.includes(name) ? GREEN : NEUTRAL} />)}
      </Card>
      <Card title={t("Video decoding")}>{VIDEO().map(([name, hint, support]) => <Line key={name} label={name} hint={t(hint)} status={t(support === "hardware" ? "Hardware" : "Not supported")} tone={support === "hardware" ? GREEN : RED} detail={support === "hardware" ? resolution() : undefined} />)}</Card>
      <Card title={t("Dolby Vision")}>{([[5, "Streaming-service and some web releases. Without it the colours look wrong (green and purple)."], [7, "Blu-ray remuxes. Without it they play as HDR10."], [8, "Web releases. Without it they play as HDR10."]] as const).map(([profile, hint]) => <Line key={profile} label={t("Profile %1$d", profile)} hint={t(hint)} status={t("Not supported")} tone={profile === 5 ? RED : AMBER} />)}</Card>
      <Card title={t("Audio")} note={t("Passthrough sends the sound untouched to your TV, soundbar or receiver, so Atmos and DTS:X stay intact. Decoded sound reaches it as ordinary multichannel audio. Passthrough follows what is connected right now.")}>
        {AUDIO().map(([name, hint, route]) => <Line key={name} label={name} hint={t(hint)} status={t(route)} tone={route === "Passthrough" ? GREEN : route === "Not supported" ? RED : BLUE} />)}
      </Card>
    </div>
    <F className="grey-button is-white" onOk={onClose}>{t("Close")}</F>
  </div></Overlay>;
}
const Card = ({ title, note, children }: { title: string; note?: string; children: ReactNode }) => <section className="media-card"><small>{title}</small>{note && <small className="is-note">{note}</small>}{children}</section>;
const Line = ({ label, hint, status, tone = NEUTRAL, detail, auto }: { label: string; hint?: string; status: string; tone?: string; detail?: string; auto?: boolean }) => <F className="media-line" auto={auto}>
  <span className="grow"><b>{label}</b>{hint && <small>{hint}</small>}</span><span className="media-end"><span className={`media-chip is-${tone}`}><i />{status}</span>{detail && <small>{detail}</small>}</span>
</F>;
