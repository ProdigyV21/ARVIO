/*
 * Live sync: every device keeps one WebSocket open to the account's live channel, which says
 * within a second that another device saved something. It never says what changed: the page then
 * reads the account as it always did (lib/store/refresh.ts). Android twin: LiveSyncChannel.kt.
 */

/** This page's own id, so it can skip the messages about its own saves. */
export const syncClientId: string =
  globalThis.crypto?.randomUUID?.() ?? `web-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 10)}`;

let peers: number | null = null;

/** What goes along with every save: who saves, its clock, and whether anybody else is listening. */
export function syncSender(): { clientId: string; clientNow: number; livePeers?: number } {
  return { clientId: syncClientId, clientNow: Date.now(), ...(peers === null ? {} : { livePeers: peers }) };
}

// ── What this page saved and read itself ──

export interface OwnSave {
  /** The version of the account the save was added to. */
  previousRevision: string | null;
  revision: string | null;
  /** Watching history changed, so Continue Watching has to be put together again. */
  history: boolean;
}

function signal<T>() {
  const listeners = new Set<(value: T) => void>();
  return {
    on(listener: (value: T) => void) { listeners.add(listener); return () => { listeners.delete(listener); }; },
    emit(value: T) { listeners.forEach((listener) => listener(value)); }
  };
}
const ownSaves = signal<OwnSave>();
const documents = signal<void>();
export const onOwnSave = ownSaves.on;
export const announceOwnSave = ownSaves.emit;
/** Another version of the account was just read: whatever keeps its own copy of a part takes it over. */
export const onAccountDocument = (listener: () => void) => documents.on(listener);
let announced: string | null = null;
export function announceAccountDocument(key: string, revision: string | null) {
  const version = revision && `${key}|${revision}`;
  if (version && version === announced) return;
  announced = version;
  documents.emit();
}

// ── When to read ──

const SETTLE_MS = 300;
const GAP_MS = 2_500;
const PROGRESS_GAP_MS = 10_000;
// A device that keeps saving by mistake must not keep all the others loading.
const BUSY_WINDOW_MS = 10 * 60_000;
const BUSY_READS = 40;
const BUSY_GAP_MS = 60_000;

/**
 * At once after a quiet moment, spaced out while changes keep coming. The last change always gets
 * its own read. Same timing as LiveSyncSchedule.kt.
 */
export function createLiveSyncSchedule(clock: () => number = Date.now) {
  let requestedAt: number | null = null;
  let onlyProgress = true;
  let lastReadAt = -Infinity;
  let recent: number[] = [];
  return {
    request(isProgress: boolean) {
      if (requestedAt === null) { requestedAt = clock(); onlyProgress = isProgress; }
      else if (!isProgress) onlyProgress = false;
    },
    /** How long to wait before the next read; null when nothing is waiting. */
    delayMs(): number | null {
      if (requestedAt === null) return null;
      const now = clock();
      recent = recent.filter((at) => now - at <= BUSY_WINDOW_MS);
      const gap = recent.length >= BUSY_READS ? BUSY_GAP_MS : onlyProgress ? PROGRESS_GAP_MS : GAP_MS;
      return Math.max(0, Math.max(requestedAt + SETTLE_MS, lastReadAt + gap) - now);
    },
    readStarted() { requestedAt = null; recent.push(clock()); },
    readEnded() { lastReadAt = clock(); }
  };
}

// ── The channel ──

export interface LiveChannelAccess { url: string; ticket: string; expiresAt?: string | null }
export interface LiveChange { revision: string | null; isProgress: boolean }

const PROTOCOL = "arvio-live";
const SWITCHED_OFF_RETRY_MS = 30 * 60_000;
const PING_MS = 45_000;
const PONG_TIMEOUT_MS = 20_000;

/** 1, 2, 4 … 60 seconds, spread so that a restart of the service does not bring everyone back at once. */
export const liveRetryDelayMs = (failures: number, spread = Math.random()) =>
  Math.round(Math.min(60_000, 1_000 * 2 ** Math.min(Math.max(failures, 0), 6)) * (0.75 + spread * 0.5));

/** Keeps one connection open, and comes back after every drop, until it is closed. */
export function openLiveChannel(options: {
  /** `renew`: the last ticket was not let in. Null when the channel is switched off. */
  access: (renew: boolean) => Promise<LiveChannelAccess | null>;
  onConnected: (connected: boolean) => void;
  onChanged?: (change: LiveChange) => void;
  /** Every message as it came in, for a channel that carries something else (lib/remote.ts). */
  onText?: (text: string) => void;
  /** Comes back with a new ticket this long after connecting, for a channel that listens only until the ticket ends. */
  renewMs?: number;
  connect?: (url: string, protocols: string[]) => WebSocket;
}) {
  const connect = options.connect ?? ((url: string, protocols: string[]) => new WebSocket(url, protocols));
  let closed = false;
  let socket: WebSocket | null = null;
  let retryTimer: ReturnType<typeof setTimeout> | undefined;
  let pingTimer: ReturnType<typeof setInterval> | undefined;
  let pongTimer: ReturnType<typeof setTimeout> | undefined;
  let renewTimer: ReturnType<typeof setTimeout> | undefined;
  let connected = false;
  let failures = 0;
  let refused = false;

  const setConnected = (next: boolean) => {
    if (connected === next) return;
    connected = next;
    if (!next) peers = null;
    options.onConnected(next);
  };
  const retry = (delay: number) => {
    if (closed) return;
    clearTimeout(retryTimer);
    retryTimer = setTimeout(() => { void open(); }, delay);
  };
  /** Lets go of a connection; a dead one can take minutes to report its own end. */
  const drop = () => {
    const ended = socket;
    socket = null;
    clearInterval(pingTimer);
    clearTimeout(pongTimer);
    clearTimeout(renewTimer);
    if (ended) {
      ended.onopen = ended.onmessage = ended.onclose = ended.onerror = null;
      try { ended.close(); } catch { /* Already gone. */ }
    }
    setConnected(false);
  };
  const lost = () => { drop(); retry(liveRetryDelayMs(failures++)); };

  async function open() {
    let channel: LiveChannelAccess | null;
    try {
      channel = await options.access(refused);
    } catch {
      retry(liveRetryDelayMs(failures++));
      return;
    }
    if (closed) return;
    if (!channel) { retry(SWITCHED_OFF_RETRY_MS); return; }
    let next: WebSocket;
    try {
      next = connect(channel.url, [PROTOCOL, channel.ticket]);
    } catch {
      retry(liveRetryDelayMs(failures++));
      return;
    }
    socket = next;
    let opened = false;
    next.onopen = () => {
      opened = true;
      refused = false;
      failures = 0;
      pingTimer = setInterval(() => {
        try { next.send("ping"); } catch { lost(); return; }
        clearTimeout(pongTimer);
        pongTimer = setTimeout(lost, PONG_TIMEOUT_MS);
      }, PING_MS);
      if (options.renewMs) renewTimer = setTimeout(() => { drop(); retry(0); }, options.renewMs);
      setConnected(true);
    };
    next.onmessage = (event) => {
      clearTimeout(pongTimer);
      options.onText?.(String(event.data));
      let message: { type?: unknown; revision?: unknown; origin?: unknown; kind?: unknown; peers?: unknown };
      try { message = JSON.parse(String(event.data)); } catch { return; }
      if (message?.type === "peers") peers = Number.isFinite(Number(message.peers)) ? Number(message.peers) : null;
      else if (message?.type === "changed" && message.origin !== syncClientId) {
        options.onChanged?.({
          revision: typeof message.revision === "string" && message.revision ? message.revision : null,
          isProgress: message.kind === "progress"
        });
      }
    };
    // The browser does not say why a connection failed, so it may have been the ticket.
    next.onclose = () => { if (!opened) refused = true; lost(); };
  }

  void open();
  return {
    /** False when there is no connection right now. */
    send(text: string): boolean {
      if (!connected || !socket) return false;
      try { socket.send(text); return true; } catch { return false; }
    },
    close() {
      closed = true;
      clearTimeout(retryTimer);
      drop();
    }
  };
}
