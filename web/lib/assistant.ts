import { assistantLocalTime, findProgrammes, type AssistantProgramme, type GuideLoader } from "./assistantGuide";
import type { AssistantTitle } from "./assistantHistory";
import type { AuthClient } from "./auth";
import { catalogsPatch, mergeCatalogs } from "./catalogs";
import { config, hasResolverConfig } from "./config";
import { applyChannelNames } from "./iptvChannelEdits";
import { channelRef, groupDisplayName, groupNameOf, isFavoriteGroup, normalizeGroupNames, playlistGroupKey, replacePlaylistGroupOrder } from "./iptvGroups";
import { GUIDE_SOURCE_NONE, guideChannelOf, normalizeGuideOffsets } from "./iptvGuideFixes";
import { channelPlaylistId, stalkerPortalsOf } from "./stalkerPortals";
import { currentStreamTicket, refreshStreamTicket } from "./streamTicket";
import { completeWithOwnKey, ownAiKey } from "./subtitleAi";
import type { AppSettings, CatalogConfig, IptvChannel, IptvNowNext, MediaItem } from "./types";

/**
 * The assistant: included with ARVIO Premium, and for everyone else on their own AI key. Someone
 * asks in their own words what to watch, what is on TV or how a setting works, or says which catalog
 * they want or how Live TV should look. The resolver worker (resolver-worker/src/assistant.ts)
 * answers with titles, programmes or a proposal, and assistantPatch() makes that proposal a settings
 * change that syncs like any other. The Android app's version is data/assistant.
 *
 * The server is told names only: catalog titles and the kind of source behind them, settings with
 * their value, TV categories and, when it asks, channels or programmes, each under a short
 * reference. What someone watched goes along only when they switched that on (assistantHistory.ts).
 * Playlist addresses, logins, keys and provider ids stay in the browser, and categories behind the
 * parental PIN are left out altogether.
 */

/** A row the assistant proposes, already looked up on TMDB. */
export interface AssistantCatalog {
  title: string;
  sourceRef: string;
  count: number;
  /** TMDB keeps this row up to date; otherwise it is a fixed list. */
  live: boolean;
  preview: Array<{ id: number; type: "movie" | "tv"; title: string; year: number; poster: string; rating: string; /** Why it fits, in a few words; often empty. */ why?: string }>;
  notFound: string[];
  /** Suggestions to open right away; adding them as a row is the second choice. */
  show?: "row" | "titles";
  hideWatched?: boolean;
}

/** A setting as the assistant knows it (components/settings/assistantSettings.ts), in the member's language. */
export interface AssistantSetting {
  section: string;
  /** The row on that page, when it has its own. */
  settingId?: string;
  name: string;
  where: string;
  about: string;
  value: string;
  /** Empty for what it can only explain and open. */
  options: string[];
  /** The change that sets this option; null when that is how it is already. */
  patch: (option: string, current: AppSettings) => Partial<AppSettings> | null;
  /** What `before` held, for undo: fields that were never saved get the value they stand for. */
  restore: (before: AppSettings) => Partial<AppSettings>;
}

/** One proposed change; `targets` and `source` are references ("g3", "h12", "p1", "c2"). */
export interface AssistantChange { type: string; targets: string[]; name: string; position: number; minutes: number; source: string }

interface Playlist { ref: string; id: string; name: string }
interface Group { ref: string; playlistId: string; key: string; label: string; count: number }
interface Channel { ref: string; id: string; aliases: string[]; name: string; groupKey: string; guide: boolean }
export interface AssistantContext {
  catalogs: Array<{ ref: string; id: string; title: string; source: string }>;
  playlists: Playlist[];
  /** In the order the member sees them. */
  groups: Group[];
  channels: Channel[] | null;
  settings: Array<AssistantSetting & { ref: string }>;
}

/** What the assistant answered to `message`. Nothing changes until it is applied. */
export interface AssistantProposal {
  message: string;
  reply: string;
  /** The server's own notes on this answer; sent along with the next question. */
  memo: string;
  catalogs: AssistantCatalog[];
  /** Changes to confirm. */
  changes: AssistantChange[];
  /** Settings the answer points at, to open. */
  openSettings: AssistantSetting[];
  programmes: AssistantProgramme[];
  context: AssistantContext;
}

/** Requests used this month, or the member's own AI key, which has no limit of ours. */
export type AssistantUsage = { ownKey: true } | { ownKey: false; used: number; limit: number };
export type AssistantError = "no_premium" | "monthly_limit" | "unavailable" | "offline" | "own_key" | "failed";
export type AssistantResult<T> = { ok: true; value: T; usage: AssistantUsage } | { ok: false; error: AssistantError; usage?: AssistantUsage };

// The server's limits (resolver-worker/src/assistant.ts).
export const MAX_ASSISTANT_MESSAGE = 600;
const MAX_TURNS = 4;
const MAX_CATALOGS = 200;
const MAX_PLAYLISTS = 30;
const MAX_GROUPS = 600;
const MAX_CHANNELS = 500;
const MAX_SETTINGS = 150;
const MAX_ABOUT = 120;
/** This app shows suggestions, programmes and settings; the server offers those from version 2 on. */
const REQUEST_VERSION = 2;
/** What an Xtream panel is asked for per channel, so a question at noon still reaches tonight. */
const PROGRAMMES_PER_CHANNEL = 24;
const MIN_CHANNELS_PER_SEARCH = 20;
const TIMEOUT_MS = 90_000;
/** Premium can't help: the member's own key may. */
const OWN_KEY_INSTEAD: AssistantError[] = ["no_premium", "monthly_limit", "unavailable"];

/* ---------- asking ---------- */

type Answer = { ok: true; json: any } | { ok: false; error: AssistantError };

async function request(path: string, body?: unknown, ticket?: string): Promise<Answer> {
  if (!hasResolverConfig()) return { ok: false, error: "unavailable" };
  try {
    const response = await fetch(`${config.resolverUrl.replace(/\/+$/, "")}${path}`, {
      method: body ? "POST" : "GET",
      signal: AbortSignal.timeout(TIMEOUT_MS),
      headers: { ...(body ? { "Content-Type": "application/json" } : {}), ...(ticket ? { Authorization: `Bearer ${ticket}` } : {}) },
      ...(body ? { body: JSON.stringify(body) } : {})
    });
    if (response.ok) return { ok: true, json: await response.json() };
    // Without a ticket nothing is counted: 429 there only means "slower".
    if (response.status === 429) return { ok: false, error: ticket ? "monthly_limit" : "failed" };
    // 404: this server has no assistant yet.
    return { ok: false, error: response.status === 401 ? "no_premium" : response.status === 503 || response.status === 404 ? "unavailable" : "failed" };
  } catch {
    return { ok: false, error: typeof navigator !== "undefined" && navigator.onLine === false ? "offline" : "failed" };
  }
}

async function premiumRequest(auth: AuthClient, body?: unknown): Promise<Answer> {
  if (!auth.session) return { ok: false, error: "no_premium" };
  await refreshStreamTicket(auth);
  const ticket = currentStreamTicket();
  return ticket ? request("/ai/assistant", body, ticket) : { ok: false, error: "no_premium" };
}

const usageOf = (json: any): AssistantUsage => ({ ownKey: false, used: Number(json?.used) || 0, limit: Number(json?.limit) || 0 });

/** What this person can use right now: Premium, their own key, or neither (and why). */
export async function assistantAccess(auth: AuthClient, settings: AppSettings): Promise<AssistantResult<null>> {
  const answer = await premiumRequest(auth);
  let error: AssistantError = "unavailable";
  let usage: AssistantUsage | undefined;
  if (!answer.ok) error = answer.error;
  else if (answer.json?.available) {
    usage = usageOf(answer.json);
    if (!usage.ownKey && usage.used < usage.limit) return { ok: true, value: null, usage };
    error = "monthly_limit";
  }
  if (OWN_KEY_INSTEAD.includes(error) && ownAiKey(settings)) return { ok: true, value: null, usage: { ownKey: true } };
  return { ok: false, error, usage };
}

/** Asks on Premium, or on the member's own key when Premium can't: not a member, used up, or down. */
async function send(auth: AuthClient, settings: AppSettings, body: Record<string, unknown>): Promise<AssistantResult<any>> {
  const answer = await premiumRequest(auth, body);
  if (answer.ok) return { ok: true, value: answer.json, usage: usageOf(answer.json) };
  const key = ownAiKey(settings);
  if (!key || !OWN_KEY_INSTEAD.includes(answer.error)) return answer;
  // The server writes the question and reads the answer; the key and the call to its provider stay here.
  const question = await request("/ai/assistant/own", body);
  if (!question.ok) return question;
  const reply = await completeWithOwnKey(key, String(question.json.system), String(question.json.user));
  if (!reply) return { ok: false, error: "own_key" };
  const read = await request("/ai/assistant/own", { ...body, answer: reply });
  return read.ok ? { ok: true, value: read.json, usage: { ownKey: true } } : read;
}

export async function askAssistant({ auth, settings, channels, guide, loadGuide = guideLoader(settings), choices = [], titles = null, isSeen = () => false, message, earlier }: {
  auth: AuthClient;
  settings: AppSettings;
  /** Every loaded Live TV channel. */
  channels: IptvChannel[];
  /** The guide loaded so far, by channel id. */
  guide: Record<string, IptvNowNext>;
  loadGuide?: GuideLoader;
  /** The settings it may explain, change and open. */
  choices?: AssistantSetting[];
  /** What this person watched and saved; null unless they share it. */
  titles?: AssistantTitle[] | null;
  isSeen?: (item: Pick<MediaItem, "id" | "mediaType">) => boolean;
  message: string;
  earlier: AssistantProposal[];
}): Promise<AssistantResult<AssistantProposal>> {
  let context = assistantContext(settings, channels, choices);
  const body: Record<string, unknown> = {
    version: REQUEST_VERSION,
    now: assistantLocalTime(Date.now()),
    settings: context.settings.map(({ ref, name, where, about, value, options }) => ({ ref, name, where, about: about.slice(0, MAX_ABOUT), value, options })),
    titles,
    message: message.slice(0, MAX_ASSISTANT_MESSAGE),
    locale: settings.language,
    turns: earlier.slice(-MAX_TURNS).map((turn) => ({ user: turn.message, memo: turn.memo })),
    catalogs: context.catalogs.slice(0, MAX_CATALOGS).map(({ ref, title, source }) => ({ ref, title, source })),
    playlists: context.playlists.map(({ ref, id, name }) => ({ ref, name, offset: settings.iptvGuideOffsets?.[id] ?? 0 })),
    groups: groupsBody(context, settings)
  };
  let answer = await send(auth, settings, body);
  let programmes: AssistantProgramme[] = [];
  if (answer.ok && answer.value.lookup) {
    const { words = [], groups = [], guide: wanted, recap } = answer.value.lookup;
    if (wanted) {
      programmes = await findProgrammes({ lookup: wanted, groups: context.groups, groupRefs: groups, channels, settings, loaded: guide, load: loadGuide });
      body.programmes = programmesBody(programmes);
    }
    if (words.length || (groups.length && !wanted)) {
      context = { ...context, channels: findChannels({ words, groups }, context, settings, channels, (id) => Boolean(guide[id])) };
      body.channels = channelsBody(context, settings);
    }
    // The server reads the story so far itself; it only wants to hear its own question back.
    if (recap) body.recap = recap;
    answer = await send(auth, settings, body);
  }
  if (!answer.ok) return answer;
  const { reply, memo } = answer.value;
  const changes: AssistantChange[] = answer.value.changes ?? [];
  const settingsOf = (change: AssistantChange) => context.settings.filter((setting) => change.targets.includes(setting.ref));
  return {
    ok: true,
    usage: answer.usage,
    value: {
      message,
      reply: String(reply ?? ""),
      memo: String(memo ?? ""),
      catalogs: (answer.value.catalogs ?? []).map((catalog: AssistantCatalog) => unseen(catalog, isSeen)),
      changes: changes.filter((change) => change.type !== "setting_open" && (change.type !== "setting_set" || settingsOf(change)[0]?.options.includes(change.name))),
      openSettings: [...new Set(changes.filter((change) => change.type === "setting_open").flatMap(settingsOf))],
      programmes: (answer.value.programmes ?? []).flatMap((ref: string) => programmes.find((programme) => programme.ref === ref) ?? []),
      context
    }
  };
}

const guideLoader = (settings: AppSettings): GuideLoader => async (channels) =>
  (await import("./iptv")).loadIptvGuideForChannels(settings.iptvPlaylists ?? [], channels, PROGRAMMES_PER_CHANNEL);

/** The titles without what this profile has seen, when that was the wish. Only this browser knows which. */
function unseen(catalog: AssistantCatalog, isSeen: (item: Pick<MediaItem, "id" | "mediaType">) => boolean): AssistantCatalog {
  if (!catalog.hideWatched) return catalog;
  const preview = catalog.preview.filter((title) => !isSeen({ id: title.id, mediaType: title.type }));
  return { ...catalog, preview, count: Math.max(preview.length, catalog.count - (catalog.preview.length - preview.length)) };
}

/** Rows to put on Home, as opposed to suggestions to watch now. */
const rowsOf = (proposal: AssistantProposal) => proposal.catalogs.filter((catalog) => catalog.show !== "titles" && catalog.count > 0);
/** There is something here that waits for a yes. */
export const waitsForYes = (proposal: AssistantProposal) => proposal.changes.length > 0 || rowsOf(proposal).length > 0;

/* ---------- what the assistant is told ---------- */

/** The rows of Settings, Home rows that can be moved, renamed or removed; folders inside a collection are not rows. */
function homeRows(settings: AppSettings) {
  return mergeCatalogs(settings.catalogs ?? [], settings.hiddenCatalogIds ?? [], settings.hiddenAddonCatalogIds ?? []);
}
const isRow = (catalog: CatalogConfig) => String(catalog.kind).toUpperCase() !== "COLLECTION";

/** Where a row's titles come from, in words the server knows; a list's name, never its address or maker. */
function sourceOf(catalog: CatalogConfig): string {
  const ref = catalog.sourceRef ?? "";
  const list = catalog.sourceUrl?.split(/[?#]/)[0].replace(/\/+$/, "").split("/").pop() ?? "";
  if (ref.startsWith("tmdb:titles:")) return "fixed list";
  if (ref.startsWith("tmdb:discover:")) return `live TMDB list ${ref.slice("tmdb:discover:".length)}`;
  if (catalog.kind === "COLLECTION_RAIL") return "folder of collections";
  switch (catalog.sourceType) {
    case "mdblist": return `MDBList list ${list}`;
    case "trakt": return `Trakt list ${list}`;
    case "simkl": return "Simkl list";
    case "tmdb": return "TMDB page";
    case "addon": return `add-on ${catalog.addonName ?? ""}`.trim();
    case "home-server": return "the member's home server";
    case "youtube": return "YouTube videos the member added";
    default: return BUILT_IN[catalog.id] ?? "built into ARVIO";
  }
}
const BUILT_IN: Record<string, string> = {
  favorite_tv: "the member's favourite Live TV channels",
  home_based_on_watched: "picked by ARVIO from what the member watched"
};

export function assistantContext(settings: AppSettings, channels: IptvChannel[], choices: AssistantSetting[] = []): AssistantContext {
  const counts = new Map<string, Map<string, number>>();
  for (const channel of channels) {
    const playlist = channelPlaylistId(channel.id);
    const groups = counts.get(playlist) ?? new Map<string, number>();
    if (!counts.has(playlist)) counts.set(playlist, groups);
    const key = playlistGroupKey(playlist, channel.group);
    groups.set(key, (groups.get(key) ?? 0) + 1);
  }
  const names = new Map([...(settings.iptvPlaylists ?? []), ...stalkerPortalsOf(settings)].map((source) => [source.id, source.name]));
  const playlists = [...counts.keys()].slice(0, MAX_PLAYLISTS).map((id, index) => {
    // Some people save the address as the name; that is not for the server.
    const name = names.get(id)?.trim();
    return { ref: `p${index + 1}`, id, name: name && !name.includes("://") ? name : `Playlist ${index + 1}` };
  });
  const locked = new Set(settings.lockedIptvGroupIds ?? []);
  const ranks = new Map((settings.groupOrder ?? []).map((key, index) => [key, index]));
  const rank = (key: string) => ranks.get(key) ?? Number.MAX_SAFE_INTEGER;
  const groups = playlists.flatMap(({ id }) => [...counts.get(id)!]
    .filter(([key]) => !locked.has(key))
    .sort(([a], [b]) => rank(a) - rank(b))
    .map(([key, count]) => ({ playlistId: id, key, label: groupDisplayName(settings.iptvGroupNames, key), count })));
  return {
    catalogs: homeRows(settings).filter(isRow).map((catalog, index) => ({ ref: `c${index + 1}`, id: catalog.id, title: catalog.name, source: sourceOf(catalog) })),
    playlists,
    groups: groups.map((group, index) => ({ ...group, ref: `g${index + 1}` })),
    channels: null,
    settings: choices.slice(0, MAX_SETTINGS).map((setting, index) => ({ ...setting, ref: `s${index + 1}` }))
  };
}

function groupsBody(context: AssistantContext, settings: AppSettings) {
  const hidden = new Set(settings.hiddenGroupIds ?? []);
  const playlistRefs = new Map(context.playlists.map((playlist) => [playlist.id, playlist.ref]));
  // On a huge playlist the hidden categories are left out first; "show only" still covers them.
  const sent = new Set([...context.groups].sort((a, b) => Number(hidden.has(a.key)) - Number(hidden.has(b.key))).slice(0, MAX_GROUPS));
  return context.groups.filter((group) => sent.has(group)).map(({ ref, playlistId, key, label, count }) => ({
    ref, playlist: playlistRefs.get(playlistId), name: label, count, hidden: hidden.has(key), favorite: isFavoriteGroup(settings.favoriteGroupIds, key)
  }));
}

function findChannels(
  lookup: { words?: string[]; groups?: string[] },
  context: AssistantContext,
  settings: AppSettings,
  channels: IptvChannel[],
  hasGuide: (channelId: string) => boolean
): Channel[] {
  const words = (lookup.words ?? []).map((word) => word.toLowerCase());
  const groupKeys = context.groups.filter((group) => lookup.groups?.includes(group.ref)).map((group) => group.key);
  const share = Math.max(MIN_CHANNELS_PER_SEARCH, Math.floor(MAX_CHANNELS / Math.max(1, words.length + groupKeys.length)));
  const locked = new Set(settings.lockedIptvGroupIds ?? []);
  const keyOf = (channel: IptvChannel) => playlistGroupKey(channelPlaylistId(channel.id), channel.group);
  // The member speaks of a channel by the name they gave it.
  const named = applyChannelNames(channels, settings.iptvChannelNames);
  const open = locked.size ? named.filter((channel) => !locked.has(keyOf(channel))) : named;
  const take = (matches: (channel: IptvChannel) => boolean) => {
    const found: IptvChannel[] = [];
    for (const channel of open) if (matches(channel) && found.push(channel) >= share) break;
    return found;
  };
  const found = new Set([
    ...words.flatMap((word) => take((channel) => channel.name.toLowerCase().includes(word))),
    ...groupKeys.flatMap((key) => take((channel) => keyOf(channel) === key))
  ]);
  const fixes = { sources: settings.iptvGuideSources ?? {}, offsets: {} };
  return [...found].slice(0, MAX_CHANNELS).map((channel, index) => {
    const guide = guideChannelOf(fixes, channel.id);
    return {
      ref: `h${index + 1}`,
      id: channel.id,
      aliases: [channelRef(channel), channel.id, ...(channel.syncAliases ?? [])],
      name: channel.name,
      groupKey: keyOf(channel),
      // The browser loads the guide a few channels at a time, so one with a guide id counts as having one.
      guide: Boolean(guide) && (hasGuide(guide!) || Boolean(channel.tvgId))
    };
  });
}

function channelsBody(context: AssistantContext, settings: AppSettings) {
  const favorites = new Set(settings.favoriteChannelIds ?? []);
  return (context.channels ?? []).map(({ ref, aliases, name, groupKey, guide }) => ({
    ref, name, group: groupDisplayName(settings.iptvGroupNames, groupKey), favorite: aliases.some((id) => favorites.has(id)), guide
  }));
}

function programmesBody(programmes: AssistantProgramme[]) {
  return programmes.map(({ ref, program, channelName }) => ({
    ref,
    title: program.title,
    channel: channelName,
    start: assistantLocalTime(program.startUtcMillis),
    end: assistantLocalTime(program.endUtcMillis),
    about: [program.category, program.description].filter((text) => text?.trim()).join(". ").slice(0, MAX_ABOUT)
  }));
}

/** The name the member knows a reference by. */
export function assistantNameOf({ catalogs, playlists, groups, channels, settings }: AssistantContext, ref: string) {
  return settings.find((row) => row.ref === ref)?.name ?? catalogs.find((row) => row.ref === ref)?.title ?? groups.find((row) => row.ref === ref)?.label
    ?? playlists.find((row) => row.ref === ref)?.name ?? channels?.find((row) => row.ref === ref)?.name ?? ref;
}

/* ---------- making the change ---------- */

const TV_FIELDS = ["hiddenGroupIds", "favoriteGroupIds", "groupOrder", "iptvGroupNames", "iptvChannelOrder", "favoriteChannelIds", "iptvGuideSources", "iptvGuideOffsets"] as const;
const CATALOG_FIELDS = ["catalogs", "hiddenCatalogIds", "hiddenAddonCatalogIds", "hiddenHomeServerCatalogIds"] as const;
const LIST_FIELDS = new Set<string>([...CATALOG_FIELDS, ...TV_FIELDS]);
const MAP_FIELDS = new Set<string>(["iptvGroupNames", "iptvChannelOrder", "iptvGuideSources", "iptvGuideOffsets"]);
type TvState = Required<Pick<AppSettings, (typeof TV_FIELDS)[number]>>;

/**
 * The settings to save for a proposal the member confirmed. References that no longer exist do
 * nothing. Suggestions stay out of it: `suggestion` is the one to add as a row instead.
 */
export function assistantPatch(proposal: AssistantProposal, settings: AppSettings, suggestion?: AssistantCatalog): Partial<AppSettings> {
  const changes = suggestion ? [] : proposal.changes;
  const rowChanges = changes.filter((change) => change.type.startsWith("catalog_"));
  const settingChanges = changes.filter((change) => change.type === "setting_set");
  const tvChanges = changes.filter((change) => !rowChanges.includes(change) && !settingChanges.includes(change));
  const rows = suggestion ? [suggestion] : rowsOf(proposal);
  // One after another: two of them may be about the same field, such as the tabs in the menu.
  const chosen = settingChanges.reduce<Partial<AppSettings>>((patch, change) => ({
    ...patch, ...proposal.context.settings.find((setting) => setting.ref === change.targets[0])?.patch(change.name, { ...settings, ...patch })
  }), {});
  return {
    ...chosen,
    ...(rows.length || rowChanges.length ? catalogsPatch(settings, changeRows(homeRows(settings), rows, rowChanges, proposal.context)) : {}),
    ...(tvChanges.length ? changeTv(settings, tvChanges, proposal.context) : {})
  };
}

/** Puts back what `patch` replaced in `before`. */
export function assistantUndoPatch(patch: Partial<AppSettings>, before: AppSettings, proposal: AssistantProposal): Partial<AppSettings> {
  const changed = proposal.changes.filter((change) => change.type === "setting_set").flatMap((change) => change.targets);
  const unsaved: Partial<AppSettings> = Object.assign({}, ...proposal.context.settings.filter((setting) => changed.includes(setting.ref)).map((setting) => setting.restore(before)));
  const fields = Object.keys(patch) as Array<keyof AppSettings>;
  return Object.fromEntries(fields.map((field) => [field, before[field] ?? unsaved[field] ?? (MAP_FIELDS.has(field) ? {} : LIST_FIELDS.has(field) ? [] : undefined)]));
}

function changeRows(current: CatalogConfig[], added: AssistantCatalog[], changes: AssistantChange[], context: AssistantContext): CatalogConfig[] {
  let rows = current;
  for (const change of changes) {
    const ids = context.catalogs.filter((row) => change.targets.includes(row.ref)).map((row) => row.id);
    if (change.type === "catalog_rename") {
      rows = rows.map((row) => ids.includes(row.id) ? { ...row, name: change.name, title: change.name } : row);
    } else if (change.type === "catalog_remove") {
      // Built-in, addon and server rows would come back by themselves, so those are hidden.
      rows = rows.filter((row) => !ids.includes(row.id) || !isOwnRow(row)).map((row) => ids.includes(row.id) ? { ...row, enabled: false } : row);
    } else if (change.type === "catalog_move") {
      rows = moveRow(rows, ids[0], change.position - 1);
    }
  }
  return [
    ...added.map(({ title, sourceRef }): CatalogConfig => ({ id: `custom_assistant_${crypto.randomUUID()}`, name: title, title, sourceType: "tmdb", sourceRef, enabled: true })),
    ...rows
  ];
}

const isOwnRow = (row: CatalogConfig) => !row.isPreinstalled && !["preinstalled", "addon", "home-server"].includes(row.sourceType);

/** Moves a row to a place among the rows the member sees; collection folders in between stay with their neighbours. */
function moveRow(rows: CatalogConfig[], id: string | undefined, place: number): CatalogConfig[] {
  const visible = rows.filter(isRow);
  const from = visible.findIndex((row) => row.id === id);
  const to = Math.min(visible.length - 1, Math.max(0, place));
  if (from < 0 || from === to) return rows;
  const rest = rows.filter((row) => row.id !== id);
  const anchor = rest.findIndex((row) => row.id === visible[to].id) + (to > from ? 1 : 0);
  return [...rest.slice(0, anchor), visible[from], ...rest.slice(anchor)];
}

function changeTv(settings: AppSettings, changes: AssistantChange[], context: AssistantContext): Partial<AppSettings> {
  const before: TvState = {
    hiddenGroupIds: settings.hiddenGroupIds ?? [],
    favoriteGroupIds: settings.favoriteGroupIds ?? [],
    groupOrder: settings.groupOrder ?? [],
    iptvGroupNames: settings.iptvGroupNames ?? {},
    iptvChannelOrder: settings.iptvChannelOrder ?? {},
    favoriteChannelIds: settings.favoriteChannelIds ?? [],
    iptvGuideSources: settings.iptvGuideSources ?? {},
    iptvGuideOffsets: settings.iptvGuideOffsets ?? {}
  };
  const after = changes.reduce((state, change) => ({ ...state, ...tvChange(state, change, context) }), before);
  return Object.fromEntries(TV_FIELDS.filter((field) => after[field] !== before[field]).map((field) => [field, after[field]]));
}

const without = (list: string[], gone: string[]) => { const set = new Set(gone); return list.filter((item) => !set.has(item)); };
const unique = (...lists: string[][]) => [...new Set(lists.flat())];

function tvChange(state: TvState, change: AssistantChange, context: AssistantContext): Partial<TvState> {
  // In the order the assistant named them: that order matters for "put first".
  const pick = <T extends { ref: string }>(rows: T[] | null) => change.targets.flatMap((ref) => rows?.find((row) => row.ref === ref) ?? []);
  const groups = pick(context.groups);
  const channels = pick(context.channels);
  const keys = groups.map((group) => group.key);
  switch (change.type) {
    case "group_hide": return { hiddenGroupIds: unique(state.hiddenGroupIds, keys) };
    case "group_show": return { hiddenGroupIds: without(state.hiddenGroupIds, keys) };
    case "group_show_only": {
      const playlists = new Set(groups.map((group) => group.playlistId));
      const others = context.groups.filter((group) => playlists.has(group.playlistId)).map((group) => group.key);
      return groups.length ? { hiddenGroupIds: without(unique(state.hiddenGroupIds, others), keys) } : {};
    }
    case "group_rename": return keys.length ? { iptvGroupNames: normalizeGroupNames({ ...state.iptvGroupNames, [keys[0]]: change.name }) } : {};
    case "group_order": {
      let groupOrder = state.groupOrder;
      for (const playlistId of new Set(groups.map((group) => group.playlistId))) {
        const inPlaylist = (list: Group[]) => list.filter((group) => group.playlistId === playlistId).map((group) => group.key);
        groupOrder = replacePlaylistGroupOrder(groupOrder, unique(inPlaylist(groups), inPlaylist(context.groups)));
      }
      return { groupOrder };
    }
    // Favourite categories are saved by name, which is what the Android app reads.
    case "group_favorite": return { favoriteGroupIds: unique(keys.map(groupNameOf), state.favoriteGroupIds) };
    case "group_unfavorite": return { favoriteGroupIds: without(state.favoriteGroupIds, [...keys, ...keys.map(groupNameOf)]) };
    case "channel_favorite": {
      const added = channels.filter((channel) => !channel.aliases.some((id) => state.favoriteChannelIds.includes(id))).map((channel) => channel.aliases[0]);
      return { favoriteChannelIds: [...added, ...state.favoriteChannelIds] };
    }
    case "channel_unfavorite": return { favoriteChannelIds: without(state.favoriteChannelIds, channels.flatMap((channel) => channel.aliases)) };
    case "channel_order": {
      const iptvChannelOrder = { ...state.iptvChannelOrder };
      for (const key of new Set(channels.map((channel) => channel.groupKey))) {
        const first = channels.filter((channel) => channel.groupKey === key);
        iptvChannelOrder[key] = [...first.map((channel) => channel.aliases[0]), ...without(iptvChannelOrder[key] ?? [], first.flatMap((channel) => channel.aliases))];
      }
      return { iptvChannelOrder };
    }
    case "guide_use": {
      const source = context.channels?.find((channel) => channel.ref === change.source);
      return source && channels.length && source !== channels[0] ? { iptvGuideSources: { ...state.iptvGuideSources, [channels[0].id]: source.id } } : {};
    }
    case "guide_none": return { iptvGuideSources: { ...state.iptvGuideSources, ...Object.fromEntries(channels.map((channel) => [channel.id, GUIDE_SOURCE_NONE])) } };
    case "guide_reset": return { iptvGuideSources: Object.fromEntries(Object.entries(state.iptvGuideSources).filter(([id]) => !channels.some((channel) => channel.id === id))) };
    case "guide_offset": return { iptvGuideOffsets: normalizeGuideOffsets({ ...state.iptvGuideOffsets, ...Object.fromEntries(pick(context.playlists).map((playlist) => [playlist.id, change.minutes])) }) };
    default: return {};
  }
}
