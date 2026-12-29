// Everything Samsung: the remote's keys, the TV's model and picture, the screen saver, leaving the app.
type TizenApi = {
  tvinputdevice?: { registerKeyBatch?(keys: string[]): void; registerKey(key: string): void };
  application?: { getCurrentApplication(): { exit(): void; hide(): void; getRequestedAppControl?(): { appControl?: { data?: Array<{ key: string; value: string[] }> } } }; launchAppControl?(control: unknown, id: string | null, done: () => void, failed: () => void): void };
  ApplicationControl?: new (operation: string, uri: string) => unknown;
  systeminfo?: { getCapability(key: string): unknown; getTotalMemory?(): number; getAvailableMemory?(): number; getPropertyValue?(name: string, found: (value: { units?: Array<{ type: string; capacity: number; availableCapacity: number }>; ipAddress?: string }) => void, failed?: () => void): void };
};
type WebApis = {
  productinfo?: { getModel?(): string; getModelCode?(): string; getRealModel?(): string; getDuid?(): string; getFirmware?(): string; isUdPanelSupported?(): boolean; is8KPanelSupported?(): boolean };
  avinfo?: { isHdrTvSupport?(): boolean; getAudioOutputMode?(): number };
  appcommon?: { setScreenSaver(state: number): void; AppCommonScreenSaverState: { SCREEN_SAVER_OFF: number; SCREEN_SAVER_ON: number } };
  network?: { getActiveConnectionType?(): number };
  avplay?: unknown;
};
export const tizen = (window as unknown as { tizen?: TizenApi }).tizen;
export const webapis = (window as unknown as { webapis?: WebApis }).webapis;
export const onSamsungTv = Boolean(tizen && webapis);

function attempt<T>(read: () => T, fallback: T): T {
  try { return read() ?? fallback; } catch { return fallback; }
}

const chromium = Number(navigator.userAgent.match(/(?:Chrome|Chromium)\/(\d+)/)?.[1] ?? 0);
export const device = {
  tizenVersion: attempt(() => String(tizen!.systeminfo!.getCapability("http://tizen.org/feature/platform.version")), navigator.userAgent.match(/Tizen (\d+\.\d+)/)?.[1] ?? ""),
  model: attempt(() => webapis!.productinfo!.getRealModel?.() || webapis!.productinfo!.getModel!(), onSamsungTv ? "Samsung TV" : "Preview"),
  firmware: attempt(() => webapis!.productinfo!.getFirmware!(), ""),
  ultraHd: attempt(() => webapis!.productinfo!.isUdPanelSupported!(), true),
  hdr: attempt(() => webapis!.avinfo!.isHdrTvSupport!(), true),
  chromium
};

export type Connection = "wifi" | "ethernet" | "mobile" | "other" | "offline";
export interface DeviceNow { memory: { total: number; free: number } | null; app: number | null; storage: { total: number; free: number } | null; connection: Connection; ip: string }
/** What changes while the TV is on: memory, storage and the network. */
export async function readDevice(): Promise<DeviceNow> {
  const ask = <T,>(name: string, read: (value: any) => T): Promise<T | null> => new Promise((done) => {
    window.setTimeout(() => done(null), 1500);
    try { tizen!.systeminfo!.getPropertyValue!(name, (value) => { try { done(read(value)); } catch { done(null); } }, () => done(null)); } catch { done(null); }
  });
  const type = attempt(() => webapis!.network!.getActiveConnectionType!(), -1);
  const connection: Connection = type === 0 || !navigator.onLine ? "offline" : type === 1 ? "wifi" : type === 2 ? "mobile" : type === 3 ? "ethernet" : "other";
  const total = attempt(() => tizen!.systeminfo!.getTotalMemory!(), 0);
  const [storage, ip] = await Promise.all([
    ask("STORAGE", (value: { units: Array<{ type: string; capacity: number; availableCapacity: number }> }) => { const unit = value.units.find((item) => item.type === "INTERNAL") ?? value.units[0]; return { total: Number(unit.capacity), free: Number(unit.availableCapacity) }; }),
    ask(connection === "ethernet" ? "ETHERNET_NETWORK" : "WIFI_NETWORK", (value: { ipAddress: string }) => value.ipAddress)
  ]);
  const heap = (performance as unknown as { memory?: { totalJSHeapSize: number } }).memory;
  return { memory: total ? { total, free: attempt(() => tizen!.systeminfo!.getAvailableMemory!(), 0) } : null, app: heap?.totalJSHeapSize ?? null, storage, connection, ip: ip ?? "" };
}
/** The sound goes to the receiver untouched (Dolby) instead of decoded by the TV. */
export const dolbyOut = () => attempt(() => webapis!.avinfo!.getAudioOutputMode!() === 1, false);

export type TvKey = "up" | "down" | "left" | "right" | "ok" | "back" | "play" | "pause" | "playpause" | "stop" | "ff" | "rw" | "next" | "previous"
  | "chup" | "chdown" | "red" | "green" | "yellow" | "blue" | "info" | "guide" | "menu" | "digit" | "imeDone" | "imeCancel" | "okLong" | "backLong";

const codes: Record<number, TvKey> = {
  38: "up", 40: "down", 37: "left", 39: "right", 13: "ok", 10009: "back", 415: "play", 19: "pause", 10252: "playpause", 413: "stop",
  417: "ff", 412: "rw", 10233: "next", 10232: "previous", 427: "chup", 428: "chdown", 403: "red", 404: "green", 405: "yellow", 406: "blue",
  457: "info", 458: "guide", 18: "menu", 10133: "menu", 65376: "imeDone", 65385: "imeCancel"
};
// A keyboard stands in for the remote while developing.
const keyboard: Record<string, TvKey> = {
  Escape: "back", Backspace: "back", " ": "playpause", PageUp: "chup", PageDown: "chdown", MediaPlayPause: "playpause", MediaTrackNext: "next", MediaTrackPrevious: "previous", ContextMenu: "menu"
};

export function keyOf(event: KeyboardEvent): TvKey | null {
  return codes[event.keyCode] ?? (/^\d$/.test(event.key) ? "digit" : null) ?? keyboard[event.key] ?? null;
}

export function registerKeys() {
  const keys = ["MediaPlayPause", "MediaPlay", "MediaPause", "MediaStop", "MediaFastForward", "MediaRewind", "MediaTrackPrevious", "MediaTrackNext",
    "ChannelUp", "ChannelDown", "ChannelList", "Info", "Guide", "ColorF0Red", "ColorF1Green", "ColorF2Yellow", "ColorF3Blue",
    "0", "1", "2", "3", "4", "5", "6", "7", "8", "9"];
  for (const key of keys) attempt(() => tizen?.tvinputdevice?.registerKey(key), undefined);
}

export function exitApp() {
  attempt(() => tizen?.application?.getCurrentApplication().exit(), undefined);
}

/** Opens a page in the TV's own browser; `failed` gets the address when that is not possible. */
export function openLink(url: string, failed: (address: string) => void) {
  const address = url.replace(/^https?:\/\//, "");
  try {
    const { application, ApplicationControl } = tizen!;
    application!.launchAppControl!(new ApplicationControl!("http://tizen.org/appcontrol/operation/view", url), null, () => undefined, () => failed(address));
  } catch { failed(address); }
}

/** The screen saver stays away while something plays. */
export function keepAwake(on: boolean) {
  attempt(() => {
    const common = webapis?.appcommon;
    common?.setScreenSaver(on ? common.AppCommonScreenSaverState.SCREEN_SAVER_OFF : common.AppCommonScreenSaverState.SCREEN_SAVER_ON);
  }, undefined);
}
