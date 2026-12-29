// Simkl and WeTrakr sign-in on the TV itself. The web app keeps those logins on
// its server behind a cookie; an installed app has no such cookie, so the TV
// signs in directly, like the Android app, and answers the same requests.
type Grant = { access: string; refresh: string; expires: number; connection: string };
type Pending = { device: string; user: string; verifier?: string; expires: number; interval: number; next: number; url: string };
type Session = { grant?: Grant; pending?: Pending };

class SessionError extends Error {
  constructor(public reason: string, public status = 400, public retryAfter?: string) { super(reason); }
}

const base64Url = (bytes: Uint8Array) => btoa(String.fromCharCode(...Array.from(bytes))).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
const json = (body: unknown, status = 200, headers: Record<string, string> = {}) =>
  new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json", ...headers } });

interface Service {
  name: "simkl" | "wetrakr";
  clientId: string;
  begin(): Promise<Omit<Pending, "next">>;
  exchange(pending: Pending): Promise<Record<string, any>>;
  refresh(token: string): Promise<Record<string, any>>;
  revoke(grant: Grant): Promise<void>;
  send(access: string, path: string, init: { method: string; search: URLSearchParams; body?: string }): Promise<Response>;
}

async function form(url: string, body: BodyInit, headers: Record<string, string>): Promise<Record<string, any>> {
  const response = await fetch(url, { method: "POST", headers, body, signal: AbortSignal.timeout(15_000) });
  const data = await response.json().catch(() => ({})) as Record<string, any>;
  const reason = data.error || data.code;
  if (!response.ok || data.error) throw new SessionError(String(reason || "provider_error"), response.status >= 400 ? response.status : 502, response.headers.get("retry-after") ?? undefined);
  return data;
}

const simklId = process.env.NEXT_PUBLIC_SIMKL_V2_CLIENT_ID || "ebde0a0712da059710ba65ba3efe1edb601c2e5ae8e23c048c8d6df58ed922c2";
const simklForm = (path: string, fields: Record<string, string>) =>
  form(`https://api.simkl.com/oauth2/${path}?${new URLSearchParams({ client_id: simklId, "app-name": "arvio", "app-version": "2.0" })}`,
    new URLSearchParams({ ...fields, client_id: simklId }).toString(), { "Content-Type": "application/x-www-form-urlencoded" });
const deviceGrant = "urn:ietf:params:oauth:grant-type:device_code";

const simkl: Service = {
  name: "simkl",
  clientId: simklId,
  async begin() {
    const verifier = base64Url(crypto.getRandomValues(new Uint8Array(32)));
    const challenge = base64Url(new Uint8Array(await crypto.subtle.digest("SHA-256", new TextEncoder().encode(verifier))));
    const data = await simklForm("device", { scope: "media:read media:write", code_challenge: challenge, code_challenge_method: "S256" });
    return { device: data.device_code, user: data.user_code, verifier, expires: Date.now() + Number(data.expires_in) * 1000,
      interval: Math.max(5, Number(data.interval) || 5), url: String(data.verification_uri_complete || data.verification_uri) };
  },
  exchange: (pending) => simklForm("token", { grant_type: deviceGrant, device_code: pending.device, code_verifier: pending.verifier ?? "" }),
  refresh: (token) => simklForm("token", { grant_type: "refresh_token", refresh_token: token }),
  async revoke(grant) { await simklForm("revoke", { token: grant.refresh }); },
  send(access, path, { method, search, body }) {
    const url = new URL(`https://api.simkl.com${path}`);
    search.forEach((value, key) => { if (!/^(client_id|client_secret|access_token|refresh_token|app-name|app-version)$/.test(key)) url.searchParams.set(key, value); });
    url.searchParams.set("client_id", simklId);
    url.searchParams.set("app-name", "arvio");
    url.searchParams.set("app-version", "2.0");
    if (/^\/scrobble\/(start|stop|checkin)$/.test(path)) url.searchParams.set("min_progress", "90");
    return fetch(url.toString(), { method, headers: { Authorization: `Bearer ${access}`, "Content-Type": "application/json" }, body, signal: AbortSignal.timeout(20_000) });
  }
};

// ARVIO's public app key at WeTrakr, the same one the web app uses.
const wetrakrId = process.env.NEXT_PUBLIC_WETRAKR_CLIENT_ID || "a96545eae15256f3302c72377acd3ade";
const wetrakrForm = (path: string, fields: Record<string, string>) => form(`https://api.wetrakr.com/oauth/${path}`,
  JSON.stringify({ ...fields, client_id: wetrakrId }), { "Content-Type": "application/json", "wetrakr-api-version": "1", "wetrakr-api-key": wetrakrId });
const wetrakr: Service = {
  name: "wetrakr",
  clientId: wetrakrId,
  async begin() {
    const data = await wetrakrForm("device/code", {});
    return { device: data.device_code, user: data.user_code, expires: Date.now() + Number(data.expires_in) * 1000, interval: Math.max(5, Number(data.interval) || 5), url: String(data.verification_url) };
  },
  exchange: (pending) => wetrakrForm("device/token", { code: pending.device }),
  refresh: (token) => wetrakrForm("token/refresh", { refresh_token: token }),
  async revoke(grant) {
    await fetch("https://api.wetrakr.com/oauth/logout", { method: "POST", body: JSON.stringify({ refresh_token: grant.refresh }), signal: AbortSignal.timeout(5000),
      headers: { Authorization: `Bearer ${grant.access}`, "Content-Type": "application/json", "wetrakr-api-version": "1", "wetrakr-api-key": wetrakrId } });
  },
  send(access, path, { method, search, body }) {
    const url = new URL(`https://api.wetrakr.com${path}`);
    search.forEach((value, key) => url.searchParams.set(key, value));
    if (/^\/scrobble\/(start|stop|pause)$/.test(path)) url.searchParams.set("min_progress", "90");
    return fetch(url.toString(), { method, headers: { Authorization: `Bearer ${access}`, "wetrakr-api-version": "1", "wetrakr-api-key": wetrakrId, "Content-Type": "application/json" }, body, signal: AbortSignal.timeout(20_000) });
  }
};

const REFUSED = /^(invalid_grant|expired_token|revoked_token|INVALID_REFRESH_TOKEN)$/;

class Tracker {
  private busy: Promise<unknown> = Promise.resolve();
  constructor(private service: Service) {}

  private key(profile: string) { return `arvio.tv.${this.service.name}.session:${profile}`; }
  private read(profile: string): Session {
    try { return JSON.parse(localStorage.getItem(this.key(profile)) || "{}") as Session; } catch { return {}; }
  }
  private write(profile: string, session: Session) { localStorage.setItem(this.key(profile), JSON.stringify(session)); }
  /** One change at a time, so two requests never spend the same refresh token. */
  private once<T>(run: () => Promise<T>): Promise<T> {
    const next = this.busy.then(run, run);
    this.busy = next.catch(() => undefined);
    return next;
  }
  private grant(data: Record<string, any>, connection: string = crypto.randomUUID()): Grant {
    const refresh = data.refresh_token || data.new_refresh_token;
    if (!data.access_token || !refresh || !(Number(data.expires_in) > 0)) throw new SessionError("invalid_grant_permissions", 502);
    return { access: data.access_token, refresh, expires: Date.now() + Number(data.expires_in) * 1000, connection };
  }
  private marker(grant?: Grant) {
    return grant ? { access_token: `${this.service.name}_session_${grant.connection}`, server_session: true, connection_id: grant.connection } : null;
  }

  async session(profile: string, input: Record<string, any> | null) {
    if (!input) return { token: this.marker(this.read(profile).grant) };
    return this.once(async () => {
      const session = this.read(profile);
      switch (input.action) {
        case "start": {
          const pending = await this.service.begin();
          this.write(profile, { ...session, pending: { ...pending, next: Date.now() + pending.interval * 1000 } });
          return { user_code: pending.user, verification_url: pending.url, expires_in: Math.round((pending.expires - Date.now()) / 1000), interval: pending.interval };
        }
        case "poll": {
          const pending = session.pending;
          if (!pending || pending.user !== input.user_code || pending.expires <= Date.now()) throw new SessionError("expired_token");
          if (Date.now() < pending.next) return { token: null };
          pending.next = Date.now() + pending.interval * 1000;
          this.write(profile, session);
          try {
            const grant = this.grant(await this.service.exchange(pending));
            this.write(profile, { grant });
            return { token: this.marker(grant) };
          } catch (error) {
            if (error instanceof SessionError && error.reason === "authorization_pending") return { token: null };
            if (error instanceof SessionError && (error.reason === "slow_down" || error.status === 429)) {
              pending.interval += 5;
              this.write(profile, session);
              return { token: null };
            }
            throw error;
          }
        }
        case "migrate": {
          if (!session.grant) {
            session.grant = this.grant(await this.service.refresh(String(input.refresh_token)), input.connection_id || undefined);
            this.write(profile, session);
          }
          return { token: this.marker(session.grant) };
        }
        case "disconnect": {
          localStorage.removeItem(this.key(profile));
          let revoked = !session.grant;
          if (session.grant) await this.service.revoke(session.grant).then(() => { revoked = true; }, () => undefined);
          return { disconnected: true, revoked };
        }
        default: throw new SessionError("invalid_action");
      }
    });
  }

  private async access(profile: string, connection: string, rejected?: string): Promise<string> {
    return this.once(async () => {
      const session = this.read(profile);
      const grant = session.grant;
      if (!grant) throw new SessionError("session_required", 401);
      if (connection && grant.connection !== connection) throw new SessionError("session_changed", 409);
      if (grant.expires > Date.now() + 60_000 && grant.access !== rejected) return grant.access;
      try { session.grant = this.grant(await this.service.refresh(grant.refresh), grant.connection); }
      catch (error) {
        if (error instanceof SessionError && REFUSED.test(error.reason)) {
          localStorage.removeItem(this.key(profile));
          throw new SessionError("session_required", 401);
        }
        throw error;
      }
      this.write(profile, session);
      return session.grant.access;
    });
  }

  async request(profile: string, connection: string, path: string, init: { method: string; search: URLSearchParams; body?: string }) {
    const access = await this.access(profile, connection);
    const response = await this.service.send(access, path, init);
    return response.status === 401 ? this.service.send(await this.access(profile, connection, access), path, init) : response;
  }
}

const trackers = { simkl: new Tracker(simkl), wetrakr: new Tracker(wetrakr) };

/** Answers `/api/simkl/...` and `/api/wetrakr/...`; null for requests the web server still handles. */
export async function answerTracker(name: "simkl" | "wetrakr", path: string, search: URLSearchParams, method: string, headers: Headers, body?: string): Promise<Response | null> {
  const profile = headers.get(`x-${name}-profile`);
  if (!profile) return null;
  try {
    if (path === "/session") return json(await trackers[name].session(profile, method === "GET" ? null : JSON.parse(body || "{}")));
    const connection = headers.get(`x-${name}-connection`);
    if (!connection) return name === "wetrakr" ? json({ error: "session_required" }, 401) : null;
    return await trackers[name].request(profile, connection, path, { method, search, body });
  } catch (error) {
    if (error instanceof SessionError) return json({ error: error.reason, message: error.reason }, error.status, error.retryAfter ? { "retry-after": error.retryAfter } : {});
    return json({ error: "session_unavailable", message: `${name === "simkl" ? "Simkl" : "WeTrakr"} is temporarily unavailable. Please retry.` }, 503);
  }
}
