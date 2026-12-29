// Signing in to a server at home (Android's HomeServerRepository.kt): what went wrong in words the
// form knows, Plex with a code or token, Jellyfin with Quick Connect, and the rest with a login.
import { proxiedGet, proxiedPost, testHomeServerConnection, trimUrl } from "@/lib/homeserver";
import type { HomeServerConfig } from "@/lib/types";

export type Brand = "plex" | "jellyfin" | "emby" | "silo";
export const BRANDS: Record<Brand, string> = { plex: "Plex", jellyfin: "Jellyfin", emby: "Emby", silo: "Silo" };
export type Why = "refused" | "no-answer" | "not-a-server" | "not-allowed" | "profile" | "pin" | "is-plex" | "nothing-shared" | "no-codes" | "expired" | "other";
export class SignInError extends Error { constructor(public why: Why, message = "") { super(message); } }
export interface Draft { brand: Brand; address: string; user: string; password: string; profile: string; pin: string }
export interface Code { id: string; code: string; url: string; seconds: number; every: number }

export const brandOf = (server: HomeServerConfig): Brand => server.type === "jellyfin" && /silo/i.test(server.name) ? "silo" : server.type;
const statusOf = (error: unknown) => (error as { status?: number } | null)?.status;
export function whyOf(error: unknown): SignInError {
  if (error instanceof SignInError) return error;
  const status = statusOf(error), message = error instanceof Error ? error.message : "";
  return new SignInError(status === 401 ? "refused" : status === 403 ? "not-allowed" : status === 404 || error instanceof SyntaxError ? "not-a-server" : !status || status === 429 || status >= 500 ? "no-answer" : "other", message);
}

/** The address as typed, without the page of the web client behind it. */
export function addressOf(typed: string): string {
  const text = typed.trim();
  if (!text) return "";
  try {
    const url = new URL(/^https?:\/\//i.test(text) ? text : `http://${text}`);
    return `${url.origin}${url.pathname.replace(/\/web(\/[^/]*\.html)?\/?$/i, "")}`.replace(/\/+$/, "");
  } catch { return ""; }
}
const newId = () => crypto.randomUUID?.() ?? `${Date.now().toString(16)}${Math.random().toString(16).slice(2)}`;
function deviceId(): string {
  let id = localStorage.getItem("arvio.tv.device");
  if (!id) { id = newId(); localStorage.setItem("arvio.tv.device", id); }
  return id;
}

async function login(base: string, draft: Draft): Promise<HomeServerConfig> {
  let info: { Id?: string } | null = null;
  try { info = await proxiedGet<{ Id?: string }>(`${base}/System/Info/Public`); } catch (error) {
    if (whyOf(error).why === "no-answer") throw whyOf(error);
  }
  if (!info?.Id && await proxiedGet<{ MediaContainer?: unknown }>(`${base}/identity`, { Accept: "application/json" }).then((answer) => Boolean(answer?.MediaContainer), () => false)) throw new SignInError("is-plex");
  const silo = draft.brand === "silo";
  const result = await testHomeServerConnection({ id: newId(), type: draft.brand === "emby" ? "emby" : "jellyfin", name: "", url: base, enabled: true, username: silo && draft.profile.trim() ? `${draft.user.trim()}#${draft.profile.trim()}` : draft.user.trim(), password: silo && draft.pin.trim() ? `${draft.password}#${draft.pin.trim()}` : draft.password });
  if (result.ok && result.connection) return { ...result.connection, name: result.serverName || result.connection.name };
  const text = result.error ?? "";
  throw new SignInError(/profile PIN/.test(text) ? "pin" : /needs a profile/.test(text) ? "profile" : /did not provide/.test(text) ? "not-a-server" : /^Authentication failed/.test(text) ? "refused" : /HTTP 403/.test(text) ? "not-allowed" : /HTTP|home network|connection failed|fetch|too long/i.test(text) ? "no-answer" : "other", text);
}

// ── Plex ──
interface Device { name?: string; provides?: string; clientIdentifier?: string; accessToken?: string; owned?: boolean; connections?: Array<{ uri?: string; local?: boolean; relay?: boolean }> }
const plexHeaders = (token?: string) => ({ Accept: "application/json", "X-Plex-Client-Identifier": deviceId(), "X-Plex-Product": "ARVIO", "X-Plex-Device": "Samsung TV", "X-Plex-Platform": "Tizen", ...(token ? { "X-Plex-Token": token } : {}) });
const sameHost = (one: string, other: string) => { try { return new URL(one).host.toLowerCase() === new URL(other).host.toLowerCase(); } catch { return false; } };
async function plexAccount(token: string, address: string): Promise<HomeServerConfig> {
  const user = await proxiedGet<{ username?: string; title?: string }>("https://plex.tv/api/v2/user", plexHeaders(token)).catch((error: unknown) => { if (statusOf(error) === 401 && !address) throw new SignInError("refused"); return null; });
  const devices = (await proxiedGet<Device[]>("https://plex.tv/api/v2/resources?includeHttps=1&includeRelay=1", plexHeaders(token)).catch(() => [])).filter((device) => device.provides?.split(",").includes("server") && device.clientIdentifier);
  const device = devices.find((item) => address && item.connections?.some(({ uri }) => uri && sameHost(uri, address)))
    ?? devices.filter((item) => item.accessToken).sort((a, b) => Number(b.owned ?? false) - Number(a.owned ?? false))[0];
  // At home first, a relay last.
  const rank = (item: { uri?: string; local?: boolean; relay?: boolean }) => (item.local && !item.relay ? 0 : item.relay ? 4 : 2) + (item.uri?.startsWith("https://") ? 0 : 1);
  const urls = [address, ...(device?.connections ?? []).slice().sort((a, b) => rank(a) - rank(b)).map((item) => item.uri ?? "")].filter(Boolean).filter((url, at, all) => all.indexOf(url) === at);
  let last: SignInError | null = null;
  for (const url of urls) {
    const wait = new Promise<never>((_, fail) => window.setTimeout(() => fail(new SignInError("no-answer")), 8000));
    try {
      const result = await Promise.race([testHomeServerConnection({ id: newId(), type: "plex", name: "", url, token: device?.accessToken || token, enabled: true }), wait]);
      if (!result.ok || !result.connection) { last = new SignInError(/401|unauthor/i.test(result.error ?? "") ? "refused" : /403/.test(result.error ?? "") ? "not-allowed" : "no-answer", result.error); continue; }
      if (!result.libraryCount) continue;
      return { ...result.connection, name: device?.name || result.serverName || "Plex", serverId: device?.clientIdentifier, accountToken: token, userName: user?.username || user?.title };
    } catch (error) { last = whyOf(error); }
  }
  throw last ?? new SignInError("nothing-shared");
}

export async function connect(draft: Draft): Promise<HomeServerConfig> {
  const base = addressOf(draft.address);
  if (draft.brand === "plex") return plexAccount(draft.password.trim(), base);
  if (!base) throw new SignInError("no-answer");
  return login(base, draft);
}

// ── With a code ──
const JELLYFIN = { "X-Emby-Authorization": 'MediaBrowser Client="ARVIO", Device="Samsung TV", DeviceId="arvio-tv", Version="1.0.0"' };
export async function askCode(brand: Brand, address: string): Promise<Code> {
  if (brand === "plex") {
    const pin = await proxiedPost<{ id?: number | string; code?: string; expiresIn?: number }>("https://plex.tv/api/v2/pins?strong=true", {}, plexHeaders());
    if (!pin.id || !pin.code) throw new SignInError("other");
    return { id: String(pin.id), code: pin.code, url: `https://app.plex.tv/auth#?clientID=${encodeURIComponent(deviceId())}&code=${encodeURIComponent(pin.code)}&context%5Bdevice%5D%5Bproduct%5D=ARVIO`, seconds: pin.expiresIn ?? 600, every: 5 };
  }
  try {
    const answer = await proxiedPost<{ Code?: string; Secret?: string }>(`${addressOf(address)}/QuickConnect/Initiate`, {}, JELLYFIN);
    if (!answer.Code || !answer.Secret) throw new SignInError("no-codes");
    return { id: answer.Secret, code: answer.Code, url: addressOf(address), seconds: 600, every: 5 };
  } catch (error) { const why = whyOf(error); throw why.why === "no-answer" ? why : new SignInError("no-codes"); }
}
/** Null while the code is not used yet. */
export async function useCode(brand: Brand, code: Code, address: string): Promise<HomeServerConfig | null> {
  if (brand === "plex") {
    const { authToken } = await proxiedGet<{ authToken?: string | null }>(`https://plex.tv/api/v2/pins/${code.id}`, plexHeaders());
    return authToken ? plexAccount(authToken, addressOf(address)) : null;
  }
  const base = addressOf(address);
  const { Authenticated } = await proxiedGet<{ Authenticated?: boolean }>(`${base}/QuickConnect/Connect?secret=${encodeURIComponent(code.id)}`, JELLYFIN);
  if (!Authenticated) return null;
  const auth = await proxiedPost<{ AccessToken: string; User: { Id: string; Name?: string } }>(`${base}/Users/AuthenticateWithQuickConnect`, { Secret: code.id }, JELLYFIN);
  const result = await testHomeServerConnection({ id: newId(), type: "jellyfin", name: "", url: trimUrl(base), token: auth.AccessToken, userId: auth.User.Id, enabled: true });
  if (!result.ok || !result.connection) throw new SignInError("other", result.error);
  return { ...result.connection, name: result.serverName || "Jellyfin", userName: auth.User.Name };
}
