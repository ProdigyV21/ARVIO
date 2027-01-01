const { Pool } = require("pg");
const crypto = require("crypto");
const { connectLambda, getStore, setEnvironmentContext } = require("@netlify/blobs");

const JSON_HEADERS = {
  "content-type": "application/json; charset=utf-8",
  "access-control-allow-origin": "*",
  "access-control-allow-methods": "GET,POST,DELETE,OPTIONS",
  "access-control-allow-headers": "authorization,apikey,content-type,x-arvio-user-id,x-arvio-email,x-client-info,x-user-token",
  // Per-user responses must never be served from a shared cache: Netlify's
  // CDN cache key ignores the Authorization header, so a cached pull could
  // serve one user's payload to another (or a stale payload back to the same
  // user, which looks like "my addons disappeared"). tmdb-proxy overrides
  // this with its own public cache-control.
  "cache-control": "private, no-store"
};

let pool;

function getPool() {
  if (pool) return pool;
  const connectionString =
    process.env.NETLIFY_DB_URL ||
    process.env.NETLIFY_DATABASE_URL ||
    process.env.DATABASE_URL;
  if (!connectionString) {
    throw new Error("NETLIFY_DB_URL is not configured");
  }
  pool = new Pool({
    connectionString,
    max: Number(process.env.DB_POOL_MAX || 4),
    idleTimeoutMillis: 10_000,
    connectionTimeoutMillis: 8_000
  });
  return pool;
}

function json(statusCode, body) {
  return {
    statusCode,
    headers: JSON_HEADERS,
    body: JSON.stringify(body)
  };
}

function options(event) {
  return event.httpMethod === "OPTIONS" ? json(204, {}) : null;
}

function normalizeEmail(email) {
  return String(email || "").trim().toLowerCase();
}

function sha256(value) {
  return crypto.createHash("sha256").update(String(value || "")).digest("hex");
}

function privacyHash(namespace, value) {
  return crypto
    .createHmac("sha256", authSecret())
    .update(`${namespace}:${String(value || "")}`)
    .digest("hex");
}

function parseBody(event) {
  if (!event.body) return {};
  const raw = event.isBase64Encoded
    ? Buffer.from(event.body, "base64").toString("utf8")
    : event.body;
  return JSON.parse(String(raw || "").replace(/^\uFEFF/, ""));
}

function appAnonKey() {
  return process.env.APP_ANON_KEY || "";
}

function getHeader(headers = {}, name = "") {
  const target = String(name || "").toLowerCase();
  for (const [k, v] of Object.entries(headers || {})) {
    if (String(k || "").toLowerCase() === target) return String(v || "");
  }
  return "";
}

function assertAppRequest(event) {
  if (process.env.IS_LOCAL_DEV === "true") return;
  const expected = appAnonKey();
  if (!expected) {
    throw new Error("APP_ANON_KEY is not configured");
  }
  const apiKey = getHeader(event.headers, "apikey").trim();
  const auth = getHeader(event.headers, "authorization").trim();
  const bearer = auth.match(/^Bearer\s+(.+)$/i)?.[1]?.trim() || "";
  if (apiKey === expected || bearer === expected) return;
  const error = new Error("Unauthorized");
  error.statusCode = 401;
  throw error;
}

// Non-throwing variant for endpoints that must not reject old app builds.
// Returns "valid", "invalid", "missing" or "unconfigured".
function appRequestKeyStatus(event) {
  if (process.env.IS_LOCAL_DEV === "true") return "valid";
  const expected = appAnonKey();
  if (!expected) return "unconfigured";
  const apiKey = getHeader(event.headers, "apikey").trim();
  const auth = getHeader(event.headers, "authorization").trim();
  const bearer = auth.match(/^Bearer\s+(.+)$/i)?.[1]?.trim() || "";
  if (apiKey === expected || bearer === expected) return "valid";
  return apiKey || bearer ? "invalid" : "missing";
}

function errorMessage(error) {
  return error instanceof Error ? error.message : String(error);
}

function publicError(error, fallback = "Unexpected error") {
  if (!error) return fallback;
  if (typeof error === "string") return error;
  return error.message || fallback;
}

function parseAuthError(raw) {
  try {
    const data = JSON.parse(raw);
    return String(data.error_description || data.msg || data.message || data.error || raw);
  } catch {
    return raw || "Auth request failed";
  }
}

const EMAIL_RE = /^[A-Z0-9._%+-]+@[A-Z0-9.-]+\.[A-Z]{2,63}$/i;
const BLOCKED_EMAIL_DOMAINS = new Set([
  "10minutemail.com",
  "20minutemail.com",
  "dispostable.com",
  "emailondeck.com",
  "example.com",
  "example.net",
  "example.org",
  "fakeinbox.com",
  "getnada.com",
  "grr.la",
  "guerrillamail.biz",
  "guerrillamail.com",
  "guerrillamail.de",
  "guerrillamail.info",
  "guerrillamail.net",
  "guerrillamail.org",
  "invalid",
  "localhost",
  "maildrop.cc",
  "mailinator.com",
  "moakt.com",
  "sharklasers.com",
  "temp-mail.org",
  "tempmail.com",
  "tempmailo.com",
  "trashmail.com",
  "yopmail.com"
]);
const BLOCKED_EMAIL_DOMAIN_FRAGMENTS = [
  "10minutemail",
  "disposable",
  "fakeinbox",
  "guerrillamail",
  "maildrop",
  "mailinator",
  "tempmail",
  "temp-mail",
  "trashmail",
  "yopmail"
];
const BLOCKED_SIGNUP_LOCAL_PARTS = new Set([
  "asdf",
  "example",
  "fake",
  "invalid",
  "no-reply",
  "none",
  "noreply",
  "null",
  "qwerty",
  "test"
]);

function validateEmail(email, rejectDisposable = true) {
  const normalized = normalizeEmail(email);
  if (!normalized) return "Email is required";
  if (normalized.length > 254 || !EMAIL_RE.test(normalized)) return "Enter a valid email address";
  if ((normalized.match(/@/g) || []).length !== 1) return "Enter a valid email address";

  const [localPart, domain = ""] = normalized.split("@");
  if (!localPart || !domain) return "Use a real email address";
  if (localPart.length > 64 || localPart.startsWith(".") || localPart.endsWith(".") || localPart.includes("..")) {
    return "Enter a valid email address";
  }
  const labels = domain.split(".");
  if (labels.length < 2 || labels.some((part) => !part || part.length > 63)) return "Enter a valid email address";
  if (labels.some((part) => part.startsWith("-") || part.endsWith("-"))) return "Enter a valid email address";
  if (/^\d+$/.test(labels[labels.length - 1])) return "Enter a valid email address";

  const blockedDomain = BLOCKED_EMAIL_DOMAINS.has(domain) ||
    BLOCKED_EMAIL_DOMAIN_FRAGMENTS.some((fragment) => domain.includes(fragment));
  if (rejectDisposable && BLOCKED_SIGNUP_LOCAL_PARTS.has(localPart)) return "Use a real email address";
  if (rejectDisposable && blockedDomain) return "Use a real email address";
  if (
    rejectDisposable &&
    (
      domain.endsWith(".example") ||
      domain.endsWith(".invalid") ||
      domain.endsWith(".localhost") ||
      domain.endsWith(".local") ||
      domain.endsWith(".test")
    )
  ) {
    return "Use a real email address";
  }
  return "";
}

const AUTH_ISSUER = "arvio-netlify";
const ACCESS_TOKEN_TTL_SECONDS = 7 * 24 * 60 * 60;
const REFRESH_TOKEN_TTL_MS = 90 * 24 * 60 * 60 * 1000;
const PASSWORD_SETUP_TTL_MS = 60 * 60 * 1000;
const SIGNUP_CONFIRM_TTL_MS = 24 * 60 * 60 * 1000;
const SIGNUP_EMAIL_PAUSE_MS = 60 * 1000;
const ACCOUNT_PROPAGATION_GRACE_SECONDS = 60;
const ACCOUNT_DELETE_REAUTH_SECONDS = 10 * 60;
const ACCOUNT_DELETE_JOB_TTL_MS = 7 * 24 * 60 * 60 * 1000;
const ACCOUNT_DELETE_PROPAGATION_WAIT_MS = 8_000;

function authSecret() {
  const secret = process.env.ARVIO_AUTH_SECRET || "";
  if (!secret || secret.length < 32) {
    const error = new Error("ARVIO_AUTH_SECRET is not configured");
    error.statusCode = 503;
    throw error;
  }
  return secret;
}

function base64urlJson(value) {
  return Buffer.from(JSON.stringify(value)).toString("base64url");
}

function randomToken(bytes = 32) {
  return crypto.randomBytes(bytes).toString("base64url");
}

function authStores(event) {
  connectLambda(event);
  return getStore("arvio-auth");
}

/**
 * Sign-up and sign-in read what was written moments ago: a cached "not there" refused the link in the
 * email, or the password of an account made just now.
 */
function freshAuthStores(event) {
  connectWithStrongReads(event);
  return getStore("arvio-auth");
}

function accountKeyForEmail(email) {
  return `accounts/email/${sha256(normalizeEmail(email))}.json`;
}

function refreshKeyForToken(token) {
  return `refresh/${sha256(token)}.json`;
}

function refreshAccountPrefix(accountId) {
  return `refresh-account/${sha256(accountId)}/`;
}

function refreshAccountReferenceKey(accountId, token) {
  return `${refreshAccountPrefix(accountId)}${sha256(token)}.json`;
}

function passwordSetupKeyForToken(token) {
  const parts = String(token || "").split(".");
  if (parts.length === 3 && parts[0] === "p2") {
    try {
      const accountId = Buffer.from(parts[1], "base64url").toString("utf8");
      if (accountId) {
        return `${passwordSetupPrefixForAccount(accountId)}${sha256(token)}.json`;
      }
    } catch {
      // Fall through to the legacy key so already-issued links keep working.
    }
  }
  return `password-setup/${sha256(token)}.json`;
}

function passwordSetupPrefixForAccount(accountId) {
  return `password-setup/account/${sha256(accountId)}/`;
}

function legacyPasswordSetupReferencePrefix(accountId) {
  return `password-setup-account/${sha256(accountId)}/`;
}

function legacyPasswordSetupReferenceKey(accountId, token) {
  return `${legacyPasswordSetupReferencePrefix(accountId)}${sha256(token)}.json`;
}

function passwordSetupExpiryKey(expiresAt, token) {
  const hour = new Date(expiresAt).toISOString().slice(0, 13).replace(/[-T:]/g, "");
  return `password-setup-expiry/${hour}/${sha256(token)}.json`;
}

// One record per sign-up, so a later sign-up for the same address cannot cancel an earlier link.
function pendingSignupKey(emailHash, secret) {
  return `signup-pending/${emailHash}/${sha256(secret)}.json`;
}

function legacyAccountIdForEmail(email) {
  return `legacy_${sha256(normalizeEmail(email))}`;
}

function signArvioToken(account, tokenType, ttlSeconds) {
  const now = Math.floor(Date.now() / 1000);
  const header = { alg: "HS256", typ: "JWT" };
  const payload = {
    iss: AUTH_ISSUER,
    sub: account.accountId,
    email: normalizeEmail(account.email),
    token_type: tokenType,
    iat: now,
    exp: now + ttlSeconds
  };
  const signingInput = `${base64urlJson(header)}.${base64urlJson(payload)}`;
  const signature = crypto
    .createHmac("sha256", authSecret())
    .update(signingInput)
    .digest("base64url");
  return `${signingInput}.${signature}`;
}

function signArvioAccessToken(account) {
  return signArvioToken(account, "access", ACCESS_TOKEN_TTL_SECONDS);
}

function signArvioRefreshToken(account) {
  return signArvioToken(account, "refresh", Math.floor(REFRESH_TOKEN_TTL_MS / 1000));
}

function verifyArvioToken(token, expectedType) {
  const parts = String(token || "").split(".");
  if (parts.length !== 3) {
    throw new Error("Invalid ARVIO token");
  }
  const signingInput = `${parts[0]}.${parts[1]}`;
  const expected = crypto
    .createHmac("sha256", authSecret())
    .update(signingInput)
    .digest("base64url");
  const actual = parts[2];
  const expectedBuffer = Buffer.from(expected);
  const actualBuffer = Buffer.from(actual);
  if (
    expectedBuffer.length !== actualBuffer.length ||
    !crypto.timingSafeEqual(expectedBuffer, actualBuffer)
  ) {
    throw new Error("Invalid ARVIO token signature");
  }

  let payload;
  try {
    payload = JSON.parse(Buffer.from(parts[1], "base64url").toString("utf8"));
  } catch {
    throw new Error("Invalid ARVIO token payload");
  }
  if (payload.iss !== AUTH_ISSUER || !payload.sub || !payload.email) {
    throw new Error("Invalid ARVIO token claims");
  }
  const tokenType = payload.token_type || "access";
  if (tokenType !== expectedType) throw new Error("Invalid ARVIO token type");
  if (Number(payload.exp || 0) <= Math.floor(Date.now() / 1000)) {
    throw new Error("ARVIO token expired");
  }
  return {
    supabaseUserId: String(payload.sub),
    email: normalizeEmail(payload.email),
    authProvider: "netlify",
    issuedAt: Number(payload.iat || 0),
    expiresAt: Number(payload.exp || 0)
  };
}

function verifyArvioAccessToken(accessToken) {
  return verifyArvioToken(accessToken, "access");
}

function verifyArvioRefreshToken(refreshToken) {
  return verifyArvioToken(refreshToken, "refresh");
}

async function hashPassword(password) {
  const salt = crypto.randomBytes(16).toString("base64url");
  const n = 16384;
  const r = 8;
  const p = 1;
  const hash = await new Promise((resolve, reject) => {
    crypto.scrypt(password, salt, 64, { N: n, r, p }, (error, derivedKey) => {
      if (error) reject(error);
      else resolve(derivedKey.toString("base64url"));
    });
  });
  return `scrypt:${n}:${r}:${p}:${salt}:${hash}`;
}

async function verifyPassword(password, encoded) {
  const parts = String(encoded || "").split(":");
  if (parts.length !== 6 || parts[0] !== "scrypt") return false;
  const [, nRaw, rRaw, pRaw, salt, expected] = parts;
  const n = Number(nRaw);
  const r = Number(rRaw);
  const p = Number(pRaw);
  if (!n || !r || !p || !salt || !expected) return false;
  const actual = await new Promise((resolve, reject) => {
    crypto.scrypt(password, salt, 64, { N: n, r, p }, (error, derivedKey) => {
      if (error) reject(error);
      else resolve(derivedKey.toString("base64url"));
    });
  });
  const actualBuffer = Buffer.from(actual);
  const expectedBuffer = Buffer.from(expected);
  return actualBuffer.length === expectedBuffer.length &&
    crypto.timingSafeEqual(actualBuffer, expectedBuffer);
}

async function loadAuthAccount(event, email, { fresh = false } = {}) {
  const store = fresh ? freshAuthStores(event) : authStores(event);
  return getJSONOrNull(store, accountKeyForEmail(email));
}

async function loadActiveAuthAccount(event, identity, allowPropagationGrace = false) {
  const account = await loadAuthAccount(event, identity.email);
  if (account) {
    if (String(account.accountId) !== String(identity.supabaseUserId)) {
      throw rejectedAccount("Account identity no longer matches");
    }
    // A password set after this token was issued ends it: a reset must lock out whoever else holds one.
    if (Number(identity.issuedAt || 0) < Math.floor(Date.parse(account.passwordChangedAt || "") / 1000)) {
      throw rejectedAccount("Password changed; sign in again");
    }
    return account;
  }

  const tokenAge = Math.floor(Date.now() / 1000) - Number(identity.issuedAt || 0);
  if (
    allowPropagationGrace &&
    identity.issuedAt &&
    tokenAge >= 0 &&
    tokenAge <= ACCOUNT_PROPAGATION_GRACE_SECONDS
  ) {
    const revoked = await getJSONOrNull(
      accountDeletionStore(event),
      accountRevocationKey(identity.supabaseUserId)
    );
    if (!revoked) {
      return {
        accountId: identity.supabaseUserId,
        email: identity.email,
        propagationGrace: true
      };
    }
  }
  throw rejectedAccount("Account no longer exists");
}

// Only these mean the session is over. A storage error while loading the account is not a
// rejection: answered as 401 it made the app give up on a refresh token that was still good.
function rejectedAccount(message) {
  const error = new Error(message);
  error.statusCode = 401;
  return error;
}

async function saveAuthAccount(event, account) {
  const store = authStores(event);
  const normalizedEmail = normalizeEmail(account.email);
  const saved = {
    ...account,
    email: normalizedEmail,
    updatedAt: new Date().toISOString()
  };
  await store.setJSON(accountKeyForEmail(normalizedEmail), saved, {
    metadata: {
      accountId: saved.accountId,
      email: normalizedEmail,
      updatedAt: saved.updatedAt
    }
  });
  return saved;
}

async function loadLegacySnapshotByEmail(event, email) {
  const stores = snapshotStores(event);
  return getJSONOrNull(stores.legacy, `email/${sha256(normalizeEmail(email))}.json`);
}

async function loadLegacyUserByEmail(email) {
  const normalizedEmail = normalizeEmail(email);
  if (!normalizedEmail) return null;
  try {
    const result = await getPool().query(
      `SELECT supabase_user_id, email, email_normalized
         FROM public.legacy_supabase_users
        WHERE email_normalized = $1
        LIMIT 1`,
      [normalizedEmail]
    );
    return result.rows[0] || null;
  } catch (error) {
    console.warn(`legacy user lookup failed for ${normalizedEmail}: ${error.message}`);
    return null;
  }
}

async function loadLegacyAccountReference(event, email) {
  const [legacyUser, legacySnapshot] = await Promise.all([
    loadLegacyUserByEmail(email),
    loadLegacySnapshotByEmail(event, email)
  ]);
  if (!legacyUser && !legacySnapshot) return null;
  return {
    user: legacyUser,
    snapshot: legacySnapshot,
    accountId: legacyUser?.supabase_user_id || legacyAccountIdForEmail(email)
  };
}

async function issueArvioSession(event, account) {
  const normalizedAccount = {
    ...account,
    email: normalizeEmail(account.email)
  };
  const accessToken = signArvioAccessToken(normalizedAccount);
  const refreshToken = signArvioRefreshToken(normalizedAccount);
  return {
    access_token: accessToken,
    refresh_token: refreshToken,
    expires_in: ACCESS_TOKEN_TTL_SECONDS,
    token_type: "bearer",
    user: {
      id: normalizedAccount.accountId,
      email: normalizedAccount.email
    }
  };
}

async function refreshArvioSession(event, refreshToken) {
  if (String(refreshToken || "").split(".").length === 3) {
    let identity;
    try {
      identity = verifyArvioRefreshToken(refreshToken);
    } catch (error) {
      const rejected = new Error(publicError(error, "Invalid refresh token"));
      rejected.statusCode = 401;
      throw rejected;
    }
    let account;
    try {
      account = await loadActiveAuthAccount(event, identity, true);
    } catch (cause) {
      if (cause?.statusCode !== 401) throw unavailable(cause);
      const error = new Error("Invalid refresh token");
      error.statusCode = 401;
      throw error;
    }
    return issueArvioSession(event, account);
  }

  // Opaque refresh tokens were issued by older APKs. Accept each one once,
  // migrate it to the signed format, and remove its Blob record.
  const store = authStores(event);
  const refreshKey = refreshKeyForToken(refreshToken);
  const session = await getJSONOrNull(store, refreshKey);
  if (!session || !session.accountId || !session.email) {
    const error = new Error("Invalid refresh token");
    error.statusCode = 401;
    throw error;
  }
  if (Date.now() > Date.parse(session.expiresAt || "")) {
    const error = new Error("Refresh token expired");
    error.statusCode = 401;
    throw error;
  }
  const account = await loadAuthAccount(event, session.email);
  // These tokens are no longer issued, so each one is older than any password set since then.
  if (!account || String(account.accountId) !== String(session.accountId) || account.passwordChangedAt) {
    await Promise.all([
      store.delete(refreshKey).catch(() => {}),
      store.delete(refreshAccountReferenceKey(session.accountId, refreshToken)).catch(() => {})
    ]);
    const error = new Error("Invalid refresh token");
    error.statusCode = 401;
    throw error;
  }
  const replacement = await issueArvioSession(event, account);
  await Promise.all([
    store.delete(refreshKey).catch(() => {}),
    store.delete(refreshAccountReferenceKey(session.accountId, refreshToken)).catch(() => {})
  ]);
  return replacement;
}

function emailProviderName() {
  if (process.env.RESEND_API_KEY) return "resend";
  if (process.env.POSTMARK_SERVER_TOKEN) return "postmark";
  if (process.env.SENDGRID_API_KEY) return "sendgrid";
  return "";
}

async function sendTransactionalEmail(email, subject, text, html) {
  const provider = emailProviderName();
  if (!provider) {
    const error = new Error("Transactional email is not configured yet");
    error.statusCode = 503;
    throw error;
  }

  const from = process.env.AUTH_EMAIL_FROM || "ARVIO <noreply@auth.arvio.tv>";
  if (provider === "resend") {
    const response = await fetch("https://api.resend.com/emails", {
      method: "POST",
      headers: {
        authorization: `Bearer ${process.env.RESEND_API_KEY}`,
        "content-type": "application/json"
      },
      body: JSON.stringify({ from, to: [email], subject, html, text })
    });
    const result = await response.json().catch(() => ({}));
    if (!response.ok) {
      throw new Error(`Email delivery failed (${response.status}): ${publicError(result, response.statusText)}`);
    }
    return { provider, id: result?.id || null };
  }

  if (provider === "postmark") {
    const response = await fetch("https://api.postmarkapp.com/email", {
      method: "POST",
      headers: {
        "X-Postmark-Server-Token": process.env.POSTMARK_SERVER_TOKEN,
        "content-type": "application/json"
      },
      body: JSON.stringify({ From: from, To: email, Subject: subject, HtmlBody: html, TextBody: text })
    });
    const result = await response.json().catch(() => ({}));
    if (!response.ok) {
      throw new Error(`Email delivery failed (${response.status}): ${publicError(result, response.statusText)}`);
    }
    return { provider, id: result?.MessageID || result?.MessageId || null };
  }

  if (provider === "sendgrid") {
    const response = await fetch("https://api.sendgrid.com/v3/mail/send", {
      method: "POST",
      headers: {
        authorization: `Bearer ${process.env.SENDGRID_API_KEY}`,
        "content-type": "application/json"
      },
      body: JSON.stringify({
        personalizations: [{ to: [{ email }] }],
        from: { email: from.replace(/^.*<(.+)>$/, "$1"), name: "ARVIO" },
        subject,
        content: [
          { type: "text/plain", value: text },
          { type: "text/html", value: html }
        ]
      })
    });
    if (!response.ok) throw new Error(`Email delivery failed (${response.status})`);
    return { provider, id: response.headers.get("x-message-id") || null };
  }
  return { provider, id: null };
}

async function sendPasswordSetupEmail(email, setupUrl) {
  const subject = "Create your ARVIO Cloud password";
  const text = [
    "ARVIO Cloud moved to a new secure server.",
    "To keep your account protected, create a new ARVIO Cloud password:",
    setupUrl,
    "This link expires in 1 hour."
  ].join("\n\n");
  const html = `
    <p>ARVIO Cloud moved to a new secure server.</p>
    <p>To keep your account protected, create a new ARVIO Cloud password:</p>
    <p><a href="${setupUrl}">Create new password</a></p>
    <p>This link expires in 1 hour.</p>
  `;
  return sendTransactionalEmail(email, subject, text, html);
}

async function sendAccountDeletionConfirmation(email) {
  const subject = "Your ARVIO account has been deleted";
  const text = [
    "Your ARVIO account and cloud-synced data have been permanently deleted.",
    "No further action is required.",
    "If you did not request this deletion, contact arvio.app@gmail.com."
  ].join("\n\n");
  const html = `
    <p>Your ARVIO account and cloud-synced data have been permanently deleted.</p>
    <p>No further action is required.</p>
    <p>If you did not request this deletion, contact <a href="mailto:arvio.app@gmail.com">arvio.app@gmail.com</a>.</p>
  `;
  return sendTransactionalEmail(email, subject, text, html);
}

async function startPasswordSetup(event, email) {
  const normalizedEmail = normalizeEmail(email);
  const account = await loadAuthAccount(event, normalizedEmail);
  const legacy = account ? null : await loadLegacyAccountReference(event, normalizedEmail);
  if (!account && !legacy) {
    return { exists: false, emailSent: false };
  }

  const expiresAt = new Date(Date.now() + PASSWORD_SETUP_TTL_MS).toISOString();
  const accountId = account?.accountId || legacy?.accountId || legacyAccountIdForEmail(normalizedEmail);
  const token = `p2.${Buffer.from(String(accountId)).toString("base64url")}.${randomToken(48)}`;
  const pending = {
    email: normalizedEmail,
    accountId,
    createdAt: new Date().toISOString(),
    expiresAt
  };
  const store = authStores(event);
  const tokenKey = passwordSetupKeyForToken(token);
  const expiryKey = passwordSetupExpiryKey(expiresAt, token);
  await store.setJSON(tokenKey, pending, {
    metadata: {
      email: normalizedEmail,
      accountId: pending.accountId,
      expiresAt
    }
  });
  await store.setJSON(expiryKey, { tokenKey, expiresAt }, {
    metadata: { expiresAt }
  });

  const baseUrl = (process.env.SITE_URL || process.env.TV_AUTH_VERIFY_BASE_URL || "https://auth.arvio.tv").replace(/\/+$/, "");
  const setupUrl = `${baseUrl}/?mode=set-password&token=${encodeURIComponent(token)}`;
  const emailResult = await sendPasswordSetupEmail(normalizedEmail, setupUrl);
  return {
    exists: true,
    emailSent: true,
    emailProvider: emailResult?.provider || emailProviderName(),
    emailId: emailResult?.id || null
  };
}

async function deletePasswordSetupToken(store, token, pending) {
  await Promise.all([
    store.delete(passwordSetupKeyForToken(token)).catch(() => {}),
    pending?.expiresAt
      ? store.delete(passwordSetupExpiryKey(pending.expiresAt, token)).catch(() => {})
      : Promise.resolve(),
    pending?.accountId
      ? store.delete(legacyPasswordSetupReferenceKey(pending.accountId, token)).catch(() => {})
      : Promise.resolve()
  ]);
}

async function completePasswordSetup(event, token, password) {
  const store = authStores(event);
  const tokenKey = passwordSetupKeyForToken(token);
  const pending = await getJSONOrNull(store, tokenKey);
  if (!pending || !pending.email || !pending.accountId) {
    const error = new Error("Password setup link is invalid or expired");
    error.statusCode = 400;
    throw error;
  }
  if (Date.now() > Date.parse(pending.expiresAt || "")) {
    await deletePasswordSetupToken(store, token, pending);
    const error = new Error("Password setup link expired. Request a new one.");
    error.statusCode = 400;
    throw error;
  }
  const existing = await loadAuthAccount(event, pending.email);
  const legacy = existing ? null : await loadLegacyAccountReference(event, pending.email);
  const currentAccountId = existing?.accountId || legacy?.accountId || "";
  if (!currentAccountId || String(currentAccountId) !== String(pending.accountId)) {
    await deletePasswordSetupToken(store, token, pending);
    const error = new Error("Password setup link is invalid or expired");
    error.statusCode = 400;
    throw error;
  }
  const account = await saveAuthAccount(event, {
    ...(existing || {}),
    accountId: currentAccountId,
    email: pending.email,
    passwordHash: await hashPassword(password),
    passwordChangedAt: new Date().toISOString(),
    passwordSetupCompletedAt: new Date().toISOString(),
    migrationSource: "password_setup",
    migratedAt: existing?.migratedAt || new Date().toISOString(),
    createdAt: existing?.createdAt || new Date().toISOString()
  });
  if (typeof store.delete === "function") {
    await deletePasswordSetupToken(store, token, pending);
  }
  return issueArvioSession(event, account);
}

function requiresExplicitPasswordSetup(account) {
  return account?.migrationSource === "supabase_password_bridge" && !account?.passwordSetupCompletedAt;
}

async function throwPasswordSetupRequired(event, email, message) {
  const error = new Error(message);
  error.statusCode = 409;
  error.code = "password_setup_required";
  try {
    const setup = await startPasswordSetup(event, email);
    error.emailSent = !!setup.emailSent;
    error.emailProvider = setup.emailProvider || null;
    error.emailId = setup.emailId || null;
  } catch (sendError) {
    error.emailSent = false;
    error.setupError = publicError(sendError, "Password setup email failed");
  }
  throw error;
}

// Slows password guessing and floods of reset emails: a few tries a minute for one account, more
// for one caller. The daily cleanup empties the store.
async function enforceAuthRateLimit(event, action, email, emailLimit, callerLimit, windowMs = 60_000) {
  if (process.env.IS_LOCAL_DEV === "true") return;
  connectLambda(event);
  const store = getStore("auth-rate-limits");
  for (const [key, limit] of [[`${action}-email:${email}`, emailLimit], [`${action}-ip:${requestIp(event)}`, callerLimit]]) {
    const rate = await consumeSimklRateLimit(store, sha256(key), limit, Date.now(), windowMs);
    if (rate.exceeded) {
      const error = new Error(windowMs > 60_000 ? "Too many attempts. Try again later." : "Too many attempts. Try again in a minute.");
      error.statusCode = 429;
      error.retryAfter = rate.resetSeconds;
      throw error;
    }
  }
}

async function authenticateNetlifyPassword(event, email, password) {
  await enforceAuthRateLimit(event, "login", email, 10, 30);
  const account = await loadAuthAccount(event, email, { fresh: true });
  if (requiresExplicitPasswordSetup(account)) {
    await throwPasswordSetupRequired(
      event,
      email,
      "ARVIO Cloud moved to a new secure server. To keep your data protected, create a new ARVIO Cloud password from the email we sent you."
    );
  }
  if (!account || !account.passwordHash) {
    const legacy = account ? null : await loadLegacyAccountReference(event, email);
    if (legacy || account) {
      await throwPasswordSetupRequired(
        event,
        email,
        "ARVIO Cloud moved to a new secure server. To keep your data protected, create a new ARVIO Cloud password from the email we sent you."
      );
    }
    if ((await waitingSignups(event, email, password)).length) {
      throw confirmationRequired("Open the link in the email we sent you to confirm your address, then sign in here. No email? Look in your spam folder, or create the account again to get a new one.");
    }
    const error = new Error("Invalid email or password");
    error.statusCode = 401;
    throw error;
  }
  const ok = await verifyPassword(password, account.passwordHash);
  if (!ok) {
    const error = new Error("Invalid email or password");
    error.statusCode = 401;
    throw error;
  }
  return issueArvioSession(event, account);
}

// The sign-ups still waiting for this address that were made with this password, newest first.
async function waitingSignups(event, email, password) {
  const store = freshAuthStores(event);
  const prefix = `signup-pending/${sha256(email)}/`;
  // A list only goes past the cache when the store itself is opened that way.
  const keys = await listBlobKeys(getStore({ name: "arvio-auth", consistency: "strong" }), prefix)
    .catch(() => listBlobKeys(store, prefix));
  const waiting = [];
  await mapWithConcurrency(keys, 16, async (key) => {
    const pending = await getJSONOrNull(store, key);
    if (Date.now() < Date.parse(pending?.expiresAt || "")) waiting.push({ key, pending });
  });
  waiting.sort((a, b) => String(b.pending.createdAt).localeCompare(String(a.pending.createdAt)));
  // shortcut: only the 3 newest sign-ups are tried, a password check is slow; an older one counts as not found.
  for (const { pending } of waiting.slice(0, 3)) {
    // Trying again keeps the stored password, so an equal hash is the same person.
    if (await verifyPassword(password, pending.passwordHash)) return waiting.filter((other) => other.pending.passwordHash === pending.passwordHash);
  }
  return [];
}

// Refuses an address that already has an account, or one that is still being deleted. Returns the
// record of an account without a password, when there is one.
async function assertEmailCanSignUp(event, email) {
  const deletionPointer = await getJSONOrNull(
    accountDeletionStore(event),
    accountDeletionEmailPointerKey(email)
  );
  if (deletionPointer?.jobId) {
    const error = new Error("Account deletion is still being completed. Try again shortly.");
    error.statusCode = 409;
    throw error;
  }
  const existing = await loadAuthAccount(event, email, { fresh: true });
  const legacy = existing ? null : await loadLegacyAccountReference(event, email);
  if (requiresExplicitPasswordSetup(existing)) {
    await throwPasswordSetupRequired(
      event,
      email,
      "ARVIO Cloud moved to a new secure server. Create a new ARVIO Cloud password to keep your existing data."
    );
  }
  if (legacy && !existing?.passwordHash) {
    await throwPasswordSetupRequired(
      event,
      email,
      "ARVIO Cloud moved to a new secure server. Create a new ARVIO Cloud password to keep your existing data."
    );
  }
  if (existing?.passwordHash) {
    const error = new Error("Account already exists. Sign in instead.");
    error.statusCode = 409;
    throw error;
  }
  return existing;
}

function confirmationRequired(message, extra = {}) {
  // Installed apps recognise "confirm" and show their own translated "verify your email" text.
  return Object.assign(new Error(message), { statusCode: 403, code: "email_confirmation_required" }, extra);
}

function confirmationAnswer(error) {
  return json(error.statusCode, { code: error.code, error: error.message, browser_key: error.browserKey || null });
}

async function sendSignupConfirmation(email, confirmUrl) {
  const subject = "Confirm your email for ARVIO";
  const text = [
    "Someone, hopefully you, is creating an ARVIO account with this email address.",
    "Open this link to confirm it and finish your account:",
    confirmUrl,
    "The link works for 24 hours. If this wasn't you, ignore this email and no account is created."
  ].join("\n\n");
  const html = `
    <p>Someone, hopefully you, is creating an ARVIO account with this email address.</p>
    <p><a href="${confirmUrl}">Confirm my email and finish my account</a></p>
    <p>The link works for 24 hours. If this wasn't you, ignore this email and no account is created.</p>
  `;
  return sendTransactionalEmail(email, subject, text, html);
}

// A new account exists only once its owner has opened the emailed link. Until then the sign-up is
// kept apart from the accounts, each under its own link. The same person trying again (same password)
// keeps the links already sent, and gets no second email within a minute.
async function startSignup(event, email, password, { tvCode = "", redirectUri = "" } = {}) {
  await enforceAuthRateLimit(event, "signup", email, 3, 10);
  await assertEmailCanSignUp(event, email);
  const secret = randomToken(32);
  const browserKey = randomToken(32);
  const emailHash = sha256(email);
  const now = Date.now();
  const store = freshAuthStores(event);
  const message = "We sent you an email. Open the link in it to confirm your address, then sign in here. Look in your spam folder too.";
  const earlier = await waitingSignups(event, email, password);
  const signup = {
    email,
    passwordHash: earlier[0]?.pending.passwordHash || await hashPassword(password),
    browserKeyHash: sha256(browserKey),
    tvCode,
    redirectUri: String(redirectUri || "").slice(0, 1000)
  };
  // The links already sent then finish this latest try: its browser, its TV and its page.
  const updateEarlier = () => Promise.all(earlier.map(({ key, pending }) => store.setJSON(key, { ...pending, ...signup })));
  if (earlier.length && now - Date.parse(earlier[0].pending.createdAt || "") < SIGNUP_EMAIL_PAUSE_MS) {
    await updateEarlier();
    throw confirmationRequired(message, { browserKey });
  }
  // From here on an email is sent, so these are also counted by the hour.
  await enforceAuthRateLimit(event, "signup-hour", email, 5, 30, 3_600_000);
  const key = pendingSignupKey(emailHash, secret);
  await store.setJSON(key, {
    ...signup,
    secretHash: sha256(secret),
    createdAt: new Date(now).toISOString(),
    expiresAt: new Date(now + SIGNUP_CONFIRM_TTL_MS).toISOString()
  });
  const baseUrl = (process.env.SITE_URL || process.env.TV_AUTH_VERIFY_BASE_URL || "https://auth.arvio.tv").replace(/\/+$/, "");
  try {
    await sendSignupConfirmation(email, `${baseUrl}/?mode=confirm-email&token=${emailHash}.${secret}`);
  } catch (error) {
    console.error("Sign-up email failed", publicError(error));
    // Nothing was sent, so the next try must not wait for an email that is not coming.
    await store.delete(key).catch(() => {});
    const failure = new Error("We could not send the email for your new account. Please try again later.");
    failure.statusCode = 503;
    throw failure;
  }
  await updateEarlier().catch(() => {});
  throw confirmationRequired(message, { browserKey });
}

async function loadPendingSignup(event, token) {
  const [emailHash, secret] = String(token || "").split(".");
  const valid = /^[a-f0-9]{64}$/.test(emailHash) && !!secret;
  let key = pendingSignupKey(emailHash, secret || "");
  let pending = valid ? await getJSONOrNull(freshAuthStores(event), key) : null;
  if (valid && !pending) {
    // Links emailed before January 1, 2027, 16:00 UTC are kept per address. Can go after January 2, 2027.
    key = `signup-pending/${emailHash}.json`;
    pending = await getJSONOrNull(freshAuthStores(event), key);
  }
  const known = !!pending && [pending.secretHash, ...(pending.earlierSecretHashes || [])].some((hash) => safeTokenEqual(secret, hash));
  if (!known || Date.now() > Date.parse(pending.expiresAt || "")) {
    const error = new Error("This link is no longer valid. If you already used it, sign in. Otherwise create your account again.");
    error.statusCode = 400;
    throw error;
  }
  return { key, pending };
}

// The browser that signed up holds a key; anywhere else the chosen password is asked for. So an
// owner who opens the link of somebody else's sign-up does not hand that person an account.
async function handleSignupConfirm(event) {
  const preflight = options(event);
  if (preflight) return preflight;
  const wrongMethod = methodGuard(event, ["POST"]);
  if (wrongMethod) return wrongMethod;
  try {
    assertAppRequest(event);
    const body = parseBody(event);
    const { key, pending } = await loadPendingSignup(event, body.token);
    const { email } = pending;
    const sameBrowser = !!body.browser_key && safeTokenEqual(String(body.browser_key), pending.browserKeyHash);
    if (body.action === "check") return json(200, { email, password_required: !sameBrowser });
    if (!sameBrowser) {
      await enforceAuthRateLimit(event, "confirm", email, 10, 30);
      if (!await verifyPassword(String(body.password || ""), pending.passwordHash)) {
        return json(401, { error: "That is not the password chosen for this account." });
      }
    }
    const existing = await assertEmailCanSignUp(event, email);
    const account = await saveAuthAccount(event, {
      accountId: existing?.accountId || crypto.randomUUID(),
      email,
      passwordHash: pending.passwordHash,
      emailVerifiedAt: new Date().toISOString(),
      createdAt: existing?.createdAt || new Date().toISOString()
    });
    await authStores(event).delete(key).catch(() => {});
    const token = await issueArvioSession(event, account);
    let tvPaired = false;
    if (pending.tvCode) {
      const session = await loadTvSessionByCode(event, pending.tvCode);
      if (session?.status === "pending" && !isTvSessionExpired(session)) {
        await approveTvSession(event, session, token);
        tvPaired = true;
      }
    }
    return json(200, { ...token, tv_requested: !!pending.tvCode, tv_paired: tvPaired, redirect_uri: pending.redirectUri || null });
  } catch (error) {
    return handlerError(event, error, "Confirming the email address failed");
  }
}

async function handleAuthLogin(event) {
  const preflight = options(event);
  if (preflight) return preflight;
  const wrongMethod = methodGuard(event, ["POST"]);
  if (wrongMethod) return wrongMethod;
  try {
    assertAppRequest(event);
    const body = parseBody(event);
    const email = normalizeEmail(body.email);
    const password = String(body.password || "");
    const emailError = validateEmail(email, false);
    if (emailError) return json(400, { error: emailError });
    if (!password) return json(400, { error: "Password is required" });
    const token = await authenticateNetlifyPassword(event, email, password);
    return json(200, token);
  } catch (error) {
    if (error?.code === "password_setup_required") {
      return json(409, {
        code: "password_setup_required",
        error: error.message,
        email_sent: !!error.emailSent,
        email_provider: error.emailProvider || null,
        email_id: error.emailId || null,
        setup_error: error.setupError || null
      });
    }
    return handlerError(event, error, "Sign in failed");
  }
}

async function handleAuthPasswordStart(event) {
  const preflight = options(event);
  if (preflight) return preflight;
  const wrongMethod = methodGuard(event, ["POST"]);
  if (wrongMethod) return wrongMethod;
  try {
    assertAppRequest(event);
    const body = parseBody(event);
    const email = normalizeEmail(body.email);
    const emailError = validateEmail(email, false);
    if (emailError) return json(400, { error: emailError });
    await enforceAuthRateLimit(event, "reset", email, 3, 10);
    const setup = await startPasswordSetup(event, email);
    return json(200, {
      ok: true,
      email_sent: !!setup.emailSent,
      account_exists: !!setup.exists,
      email_provider: setup.emailProvider || null,
      email_id: setup.emailId || null
    });
  } catch (error) {
    return handlerError(event, error, "Password setup failed");
  }
}

async function handleAuthPasswordComplete(event) {
  const preflight = options(event);
  if (preflight) return preflight;
  const wrongMethod = methodGuard(event, ["POST"]);
  if (wrongMethod) return wrongMethod;
  try {
    const body = parseBody(event);
    const token = String(body.token || "").trim();
    const password = String(body.password || "");
    if (!token) return json(400, { error: "Password setup token is required" });
    if (password.length < 6) return json(400, { error: "Password must be at least 6 characters" });
    const session = await completePasswordSetup(event, token, password);
    return json(200, session);
  } catch (error) {
    return handlerError(event, error, "Password setup failed");
  }
}

function randomCode(length) {
  const alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
  const bytes = crypto.randomBytes(length);
  return Array.from(bytes).map((byte) => alphabet[byte % alphabet.length]).join("");
}

function tvSessionStores(event) {
  connectLambda(event);
  return getStore("tv-auth-sessions");
}

function tvSessionKeys(session) {
  const expiryHour = new Date(session.expiresAt).toISOString().slice(0, 13).replace(/[-T:]/g, "");
  return {
    device: `device/${session.deviceCode}.json`,
    code: `code/${String(session.userCode || "").toUpperCase()}.json`,
    expiry: `expiry/${expiryHour}/${session.deviceCode}/${String(session.userCode || "").toUpperCase()}.json`,
    account: session.userId
      ? `account/${sha256(session.userId)}/${session.deviceCode}.json`
      : null
  };
}

async function saveTvSession(event, session) {
  const store = tvSessionStores(event);
  const keys = tvSessionKeys(session);
  await store.setJSON(keys.device, session, {
    metadata: {
      deviceCode: session.deviceCode,
      userCode: session.userCode,
      status: session.status,
      expiresAt: session.expiresAt
    }
  });
  await store.setJSON(keys.code, session, {
    metadata: {
      deviceCode: session.deviceCode,
      userCode: session.userCode,
      status: session.status,
      expiresAt: session.expiresAt
    }
  });
  await store.setJSON(keys.expiry, {
    deviceCode: session.deviceCode,
    userCode: session.userCode,
    expiresAt: session.expiresAt
  }, {
    metadata: { expiresAt: session.expiresAt }
  });
  if (keys.account) {
    await store.setJSON(keys.account, {
      deviceCode: session.deviceCode,
      userCode: session.userCode,
      expiresAt: session.expiresAt
    }, {
      metadata: { expiresAt: session.expiresAt }
    });
  }
}

async function deleteTvSession(event, session) {
  if (!session?.deviceCode || !session?.userCode || !session?.expiresAt) return;
  const store = tvSessionStores(event);
  const keys = tvSessionKeys(session);
  await Promise.all([
    store.delete(keys.device).catch(() => {}),
    store.delete(keys.code).catch(() => {}),
    store.delete(keys.expiry).catch(() => {}),
    keys.account ? store.delete(keys.account).catch(() => {}) : Promise.resolve()
  ]);
}

async function loadTvSessionByDevice(event, deviceCode) {
  const store = tvSessionStores(event);
  return getJSONOrNull(store, `device/${deviceCode}.json`);
}

async function loadTvSessionByCode(event, userCode) {
  const store = tvSessionStores(event);
  return getJSONOrNull(store, `code/${String(userCode || "").toUpperCase()}.json`);
}

function isTvSessionExpired(session) {
  return !session?.expiresAt || Date.now() > Date.parse(session.expiresAt);
}

function discordSessionStore(event) {
  connectLambda(event);
  return getStore("discord-auth-sessions");
}

function discordSessionKeys(session) {
  const deviceHash = sha256(session.deviceCode);
  const expiryHour = new Date(session.expiresAt).toISOString().slice(0, 13).replace(/[-T:]/g, "");
  return {
    device: `device/${deviceHash}.json`,
    expiry: `expiry/${expiryHour}/${deviceHash}.json`
  };
}

async function loadDiscordSession(event, deviceCode) {
  return getJSONOrNull(discordSessionStore(event), `device/${sha256(deviceCode)}.json`);
}

async function saveDiscordSession(event, session) {
  const store = discordSessionStore(event);
  const keys = discordSessionKeys(session);
  await store.setJSON(keys.device, session, {
    metadata: {
      status: session.status,
      expiresAt: session.expiresAt
    }
  });
  await store.setJSON(keys.expiry, {
    deviceKey: keys.device,
    expiresAt: session.expiresAt
  }, {
    metadata: { expiresAt: session.expiresAt }
  });
}

async function deleteDiscordSession(event, session) {
  if (!session?.deviceCode || !session?.expiresAt) return;
  const store = discordSessionStore(event);
  const keys = discordSessionKeys(session);
  await Promise.all([
    store.delete(keys.device).catch(() => {}),
    store.delete(keys.expiry).catch(() => {})
  ]);
}

function isDiscordSessionExpired(session) {
  return !session?.expiresAt || Date.now() > Date.parse(session.expiresAt);
}

function validDiscordDeviceCode(value) {
  return /^[A-Za-z0-9_-]{40,128}$/.test(String(value || ""));
}

function validDiscordClientId(value) {
  return /^\d{17,20}$/.test(String(value || ""));
}

function validPkceChallenge(value) {
  return /^[A-Za-z0-9_-]{43,128}$/.test(String(value || ""));
}

function methodGuard(event, methods) {
  const method = event.httpMethod || "GET";
  if (methods.includes(method)) return null;
  return json(405, { error: "Method not allowed" });
}

function handlerError(event, error, fallback = "Unexpected error") {
  if (error?.code === "email_confirmation_required") return confirmationAnswer(error);
  const status = error?.statusCode || error?.status || 500;
  return json(status, { error: publicError(error, fallback) });
}

async function handleCloudAuthEmail(event) {
  const preflight = options(event);
  if (preflight) return preflight;
  const wrongMethod = methodGuard(event, ["POST"]);
  if (wrongMethod) return wrongMethod;
  try {
    assertAppRequest(event);
    const body = parseBody(event);
    const email = normalizeEmail(body.email);
    const password = String(body.password || "");
    const emailError = validateEmail(email, true);
    if (emailError) return json(400, { error: emailError });
    if (password.length < 6) return json(400, { error: "Password must be at least 6 characters" });

    await startSignup(event, email, password, { redirectUri: body.redirect_uri });
  } catch (error) {
    if (error?.code === "password_setup_required") {
      return json(409, {
        code: "password_setup_required",
        error: error.message,
        email_sent: !!error.emailSent,
        email_provider: error.emailProvider || null,
        email_id: error.emailId || null,
        setup_error: error.setupError || null
      });
    }
    return handlerError(event, error, "Account creation failed");
  }
}

async function handleCloudAuthReset(event) {
  const preflight = options(event);
  if (preflight) return preflight;
  const wrongMethod = methodGuard(event, ["POST"]);
  if (wrongMethod) return wrongMethod;
  try {
    assertAppRequest(event);
    const body = parseBody(event);
    const email = normalizeEmail(body.email);
    const emailError = validateEmail(email, true);
    if (emailError) return json(400, { error: emailError });
    await enforceAuthRateLimit(event, "reset", email, 3, 10);
    const setup = await startPasswordSetup(event, email);
    return json(200, {
      ok: true,
      email_sent: !!setup.emailSent,
      account_exists: !!setup.exists,
      email_provider: setup.emailProvider || null,
      email_id: setup.emailId || null
    });
  } catch (error) {
    return handlerError(event, error, "Password reset failed");
  }
}

async function handleAuthRefresh(event) {
  const preflight = options(event);
  if (preflight) return preflight;
  const wrongMethod = methodGuard(event, ["POST"]);
  if (wrongMethod) return wrongMethod;
  try {
    assertAppRequest(event);
    const body = parseBody(event);
    const refreshToken = String(body.refresh_token || "").trim();
    if (!refreshToken) return json(400, { error: "refresh_token is required" });
    const token = await refreshArvioSession(event, refreshToken);
    return json(200, token);
  } catch (error) {
    return handlerError(event, error, "Session refresh failed");
  }
}

async function handleDiscordAuthStart(event) {
  const preflight = options(event);
  if (preflight) return preflight;
  const wrongMethod = methodGuard(event, ["POST"]);
  if (wrongMethod) return wrongMethod;
  try {
    assertAppRequest(event);
    const body = parseBody(event);
    const clientId = String(body.client_id || "").trim();
    const challenge = String(body.code_challenge || "").trim();
    if (!validDiscordClientId(clientId)) return json(400, { error: "Invalid client_id" });
    if (!validPkceChallenge(challenge)) return json(400, { error: "Invalid code_challenge" });

    const deviceCode = crypto.randomBytes(32).toString("base64url");
    const expiresAt = new Date(Date.now() + 10 * 60 * 1000).toISOString();
    await saveDiscordSession(event, {
      deviceCode,
      status: "pending",
      createdAt: new Date().toISOString(),
      expiresAt
    });

    const verifyBase = (
      process.env.DISCORD_AUTH_VERIFY_BASE_URL ||
      "https://auth.arvio.tv"
    ).replace(/\/+$/, "");
    const query = new URLSearchParams({
      session: deviceCode,
      challenge,
      client_id: clientId
    });
    return json(200, {
      device_code: deviceCode,
      verification_uri_complete: `${verifyBase}/discord/?${query.toString()}`,
      expires_in: 600,
      interval: 3
    });
  } catch (error) {
    return handlerError(event, error, "Failed to start Discord pairing");
  }
}

async function handleDiscordAuthStatus(event) {
  const preflight = options(event);
  if (preflight) return preflight;
  const wrongMethod = methodGuard(event, ["POST"]);
  if (wrongMethod) return wrongMethod;
  try {
    assertAppRequest(event);
    const body = parseBody(event);
    const deviceCode = String(body.device_code || "").trim();
    if (!validDiscordDeviceCode(deviceCode)) return json(400, { error: "Invalid device_code" });

    const session = await loadDiscordSession(event, deviceCode);
    if (!session) return json(200, { status: "expired" });
    if (isDiscordSessionExpired(session)) {
      await deleteDiscordSession(event, session);
      return json(200, { status: "expired" });
    }
    if (session.status === "approved" && session.code) {
      await deleteDiscordSession(event, session);
      return json(200, { status: "approved", code: session.code });
    }
    return json(200, { status: "pending" });
  } catch (error) {
    return handlerError(event, error, "Failed to poll Discord pairing");
  }
}

async function handleDiscordAuthCallback(event) {
  const preflight = options(event);
  if (preflight) return preflight;
  const wrongMethod = methodGuard(event, ["POST"]);
  if (wrongMethod) return wrongMethod;
  try {
    const body = parseBody(event);
    const deviceCode = String(body.device_code || "").trim();
    const code = String(body.code || "").trim();
    if (!validDiscordDeviceCode(deviceCode)) return json(400, { error: "Invalid device_code" });
    if (!code || code.length > 2048) return json(400, { error: "Invalid authorization code" });

    const session = await loadDiscordSession(event, deviceCode);
    if (!session || session.status !== "pending" || isDiscordSessionExpired(session)) {
      if (session) await deleteDiscordSession(event, session);
      return json(400, { error: "Invalid or expired pairing session" });
    }
    await saveDiscordSession(event, {
      ...session,
      status: "approved",
      approvedAt: new Date().toISOString(),
      code
    });
    return json(200, { ok: true });
  } catch (error) {
    return handlerError(event, error, "Discord pairing failed");
  }
}

async function handleTvAuthStart(event) {
  const preflight = options(event);
  if (preflight) return preflight;
  const wrongMethod = methodGuard(event, ["POST"]);
  if (wrongMethod) return wrongMethod;
  try {
    assertAppRequest(event);
    const deviceCode = randomCode(32);
    const userCode = `${randomCode(4)}-${randomCode(4)}`;
    const expiresAt = new Date(Date.now() + 10 * 60 * 1000).toISOString();
    const session = {
      deviceCode,
      userCode,
      status: "pending",
      createdAt: new Date().toISOString(),
      expiresAt
    };
    await saveTvSession(event, session);
    const verifyBase = (process.env.TV_AUTH_VERIFY_BASE_URL || process.env.SITE_URL || "https://auth.arvio.tv").replace(/\/+$/, "");
    return json(200, {
      device_code: deviceCode,
      user_code: userCode,
      verification_url: `${verifyBase}/?code=${encodeURIComponent(userCode)}`,
      verification_uri: `${verifyBase}/?code=${encodeURIComponent(userCode)}`,
      expires_in: 600,
      interval: 3
    });
  } catch (error) {
    return handlerError(event, error, "Failed to start TV auth");
  }
}

async function handleTvAuthStatus(event) {
  const preflight = options(event);
  if (preflight) return preflight;
  const wrongMethod = methodGuard(event, ["POST"]);
  if (wrongMethod) return wrongMethod;
  try {
    assertAppRequest(event);
    const body = parseBody(event);
    const deviceCode = String(body.device_code || "").trim();
    if (!deviceCode) return json(400, { error: "device_code is required" });
    const session = await loadTvSessionByDevice(event, deviceCode);
    if (!session) return json(200, { status: "expired", message: "Session not found" });
    if (isTvSessionExpired(session)) {
      await deleteTvSession(event, session);
      return json(200, { status: "expired", message: "Code expired" });
    }
    if (session.status === "approved" && session.accessToken && session.refreshToken) {
      await deleteTvSession(event, session);
      return json(200, {
        status: "approved",
        access_token: session.accessToken,
        refresh_token: session.refreshToken,
        email: session.userEmail || null
      });
    }
    if (session.status === "expired" || session.status === "consumed") {
      await deleteTvSession(event, session);
      return json(200, { status: "expired", message: "Code expired" });
    }
    return json(200, { status: "pending" });
  } catch (error) {
    return handlerError(event, error, "Failed to poll TV auth status");
  }
}

async function handleTvAuthApprove(event) {
  const preflight = options(event);
  if (preflight) return preflight;
  const wrongMethod = methodGuard(event, ["POST"]);
  if (wrongMethod) return wrongMethod;
  try {
    assertAppRequest(event);
    const accessToken = bearerToken(event);
    if (!accessToken) return json(401, { error: "Missing user access token" });
    const identity = await resolveIdentity(event);
    const body = parseBody(event);
    const code = String(body.code || "").trim().toUpperCase();
    const refreshToken = String(body.refresh_token || "").trim();
    if (!code || !refreshToken) return json(400, { error: "Missing required fields" });
    const session = await loadTvSessionByCode(event, code);
    if (!session || isTvSessionExpired(session) || session.status !== "pending") {
      return json(400, { error: "Invalid or expired code" });
    }
    await saveTvSession(event, {
      ...session,
      status: "approved",
      approvedAt: new Date().toISOString(),
      userId: identity.supabaseUserId,
      userEmail: identity.email,
      accessToken,
      refreshToken
    });
    return json(200, { ok: true });
  } catch (error) {
    return handlerError(event, error, "TV pairing failed");
  }
}

function approveTvSession(event, session, token) {
  return saveTvSession(event, {
    ...session,
    status: "approved",
    approvedAt: new Date().toISOString(),
    userId: token.user.id,
    userEmail: token.user.email,
    accessToken: token.access_token,
    refreshToken: token.refresh_token
  });
}

async function handleTvAuthComplete(event) {
  const preflight = options(event);
  if (preflight) return preflight;
  const wrongMethod = methodGuard(event, ["POST"]);
  if (wrongMethod) return wrongMethod;
  try {
    assertAppRequest(event);
    const body = parseBody(event);
    const code = String(body.code || "").trim().toUpperCase();
    const email = normalizeEmail(body.email);
    const password = String(body.password || "");
    const intent = String(body.intent || body.action || "signin").trim().toLowerCase();
    if (!code || !email || !password) return json(400, { error: "Missing required fields" });
    const emailError = validateEmail(email, intent === "signup");
    if (emailError) return json(400, { error: emailError });
    const session = await loadTvSessionByCode(event, code);
    if (!session || isTvSessionExpired(session) || !["pending", "approved"].includes(session.status)) {
      return json(400, { error: "Invalid or expired code" });
    }
    // The emailed link already signed this device in. Installed apps only collect that sign-in after
    // an "ok" from here, so the same person signing in again gets one.
    if (session.status === "approved") {
      const account = await authenticateNetlifyPassword(event, email, password);
      if (account.user?.id !== session.userId) return json(400, { error: "Invalid or expired code" });
      return json(200, { ok: true });
    }
    if (intent === "signup") await startSignup(event, email, password, { tvCode: code });
    const token = await authenticateNetlifyPassword(event, email, password);
    if (!token.access_token || !token.refresh_token || !token.user?.id) {
      throw new Error("Auth response incomplete");
    }
    await approveTvSession(event, session, token);
    return json(200, { ok: true });
  } catch (error) {
    if (error?.code === "password_setup_required") {
      return json(409, {
        code: "password_setup_required",
        error: error.message,
        email_sent: !!error.emailSent,
        email_provider: error.emailProvider || null,
        email_id: error.emailId || null,
        setup_error: error.setupError || null
      });
    }
    if (error?.code === "email_confirmation_required") return confirmationAnswer(error);
    const status = error?.statusCode === 400 ? 401 : (error?.statusCode || 500);
    return json(status, { error: status === 401 ? "Invalid email or password" : publicError(error, "TV pairing failed") });
  }
}

const TMDB_ALLOWED_PATHS = [
  "/trending/",
  "/movie/",
  "/tv/",
  "/search/",
  "/discover/",
  "/find/",
  "/genre/",
  "/person/",
  "/collection/",
  "/watch/providers",
  "/configuration"
];

async function handleTmdbProxy(event) {
  const preflight = options(event);
  if (preflight) return preflight;
  try {
    assertAppRequest(event);
    const pathParam = event.queryStringParameters?.path || "";
    if (!pathParam) return json(400, { error: "Missing path parameter" });
    // Checked as it will be sent: "/movie/../account" starts like an allowed path and is not one.
    const tmdbUrl = new URL(`https://api.themoviedb.org/3${pathParam}`);
    if (!TMDB_ALLOWED_PATHS.some((allowed) => tmdbUrl.pathname.startsWith(`/3${allowed}`))) {
      return json(403, { error: "Path not allowed" });
    }
    const tmdbKey = process.env.TMDB_API_KEY || "";
    if (!tmdbKey) throw new Error("TMDB_API_KEY not configured");
    tmdbUrl.searchParams.set("api_key", tmdbKey);
    Object.entries(event.queryStringParameters || {}).forEach(([key, value]) => {
      if (key !== "path" && value !== undefined && value !== null) tmdbUrl.searchParams.set(key, String(value));
    });
    const response = await fetch(tmdbUrl, {
      headers: {
        accept: "application/json",
        "accept-encoding": "identity;q=1, *;q=0",
        "cache-control": "max-age=300",
        "user-agent": "ARVIO-Netlify-TMDB-Proxy/1.0"
      }
    });
    const text = await response.text();
    return {
      statusCode: response.status,
      headers: {
        ...JSON_HEADERS,
        // Clients (web data cache, app HTTP cache) key on the full URL, so they
        // may keep a copy. Netlify's edge must not: it kept serving one cached
        // body for unrelated queries (an episode object for "The Matrix"
        // searches) even with Netlify-Vary: query, and its hit rate on this
        // function was ~4%, so the shared edge copy buys almost nothing.
        "cache-control": response.ok ? "public, max-age=3600" : "no-store",
        "netlify-cdn-cache-control": "no-store",
        "cdn-cache-control": "no-store"
      },
      body: text
    };
  } catch (error) {
    return json(502, { error: errorMessage(error) });
  }
}

const TRAKT_ALLOWED_PATHS = [
  "/oauth/device/code",
  "/oauth/device/token",
  "/oauth/token",
  "/users/me",
  "/users/",
  "/sync/last_activities",
  "/sync/history",
  "/sync/watchlist",
  "/sync/watched",
  "/sync/playback",
  "/scrobble/",
  "/movies/",
  "/shows/",
  "/lists/",
  "/search/",
  "/calendars/"
];

function isTraktBlockPage(response, text) {
  return [401, 403].includes(response.status) &&
    (/text\/html/i.test(response.headers.get("content-type") || "") || /<html|<!doctype\s+html/i.test(text));
}

// Trakt serves sign-in from auth.trakt.tv and drops the old address on 1 February 2027. The old one
// stays as a way out when the new one cannot be reached; both know the same codes and tokens. An
// answer from Trakt itself is final, because a refresh token may be sent only once.
async function fetchTraktSignIn(traktUrl, init) {
  const signInUrl = new URL(traktUrl);
  signInUrl.hostname = "auth.trakt.tv";
  try {
    const response = await fetch(signInUrl, init);
    if (!isTraktBlockPage(response, await response.clone().text())) return response;
  } catch (error) {
    console.warn(`auth.trakt.tv unreachable: ${errorMessage(error)}`);
  }
  return fetch(traktUrl, init);
}

async function handleTraktProxy(event) {
  const preflight = options(event);
  if (preflight) return preflight;
  try {
    assertAppRequest(event);
    const pathParam = event.queryStringParameters?.path || "";
    const method = String(event.queryStringParameters?.method || "GET").toUpperCase();
    if (!pathParam) return json(400, { error: "Missing path parameter" });
    // Checked as it will be sent, like the TMDB path above.
    const traktUrl = new URL(`https://api.trakt.tv${pathParam}`);
    if (!TRAKT_ALLOWED_PATHS.some((allowed) => traktUrl.pathname.startsWith(allowed))) {
      return json(403, { error: "Path not allowed" });
    }
    const clientId = process.env.TRAKT_CLIENT_ID || "";
    const clientSecret = process.env.TRAKT_CLIENT_SECRET || "";
    if (!clientId || !clientSecret) throw new Error("Trakt credentials not configured");
    Object.entries(event.queryStringParameters || {}).forEach(([key, value]) => {
      if (key !== "path" && key !== "method" && value !== undefined && value !== null) {
        traktUrl.searchParams.set(key, String(value));
      }
    });

    let requestBody = undefined;
    let renewal = null;
    if (method === "POST" || method === "DELETE") {
      let body = {};
      try {
        body = event.body
          ? JSON.parse(event.isBase64Encoded ? Buffer.from(event.body, "base64").toString("utf8") : event.body)
          : {};
      } catch {
        body = {};
      }
      if (pathParam.includes("/oauth/device/code")) {
        body.client_id = clientId;
      } else if (pathParam.includes("/oauth/device/token")) {
        body.client_id = clientId;
        body.client_secret = clientSecret;
      } else if (pathParam.includes("/oauth/token")) {
        body.client_id = clientId;
        // Trakt answered real renewals with "invalid client_secret", and its own apps renew without
        // one. The secret is only sent when Trakt asks for it, below.
        if (body.grant_type === "refresh_token") {
          delete body.client_secret;
          renewal = body;
        } else {
          body.client_secret = clientSecret;
        }
      }
      requestBody = Object.keys(body).length > 0 ? JSON.stringify(body) : undefined;
    }

    const headers = {
      "content-type": "application/json",
      "trakt-api-key": clientId,
      "trakt-api-version": "2",
      // Trakt requires an application User-Agent. Generic Node/undici requests
      // can be denied at the edge before OAuth is evaluated.
      "user-agent": "ARVIO/2.2 (+https://arvio.tv)",
      "accept": "application/json"
    };
    const userToken = event.headers["x-user-token"] || event.headers["X-User-Token"];
    if (userToken) headers.authorization = `Bearer ${userToken}`;

    const init = { method, headers, body: requestBody };
    let response = pathParam.startsWith("/oauth/") ? await fetchTraktSignIn(traktUrl, init) : await fetch(traktUrl, init);
    let text = await response.text();
    // Refused because of our own credentials: the viewer's single-use token is still unspent.
    if (renewal && [400, 401].includes(response.status) && /"(invalid_client|invalid_request)"/.test(text)) {
      response = await fetchTraktSignIn(traktUrl, { ...init, body: JSON.stringify({ ...renewal, client_secret: clientSecret }) });
      text = await response.text();
    }
    if (isTraktBlockPage(response, text)) {
      return json(503, {
        error: "trakt_upstream_blocked",
        message: "Trakt is temporarily blocking this connection. Please try again later."
      });
    }
    let data;
    try {
      data = text ? JSON.parse(text) : { status: response.status };
    } catch {
      data = text ? { raw: text } : { status: response.status };
    }
    // Trakt's own reason only: never the request, which holds the viewer's token.
    if (pathParam === "/oauth/token" && !response.ok) {
      console.warn(`Trakt renewal refused: ${response.status} ${String(data.error || "")} ${String(data.error_description || "").slice(0, 120)}`);
    }
    return {
      statusCode: response.status,
      headers: {
        ...JSON_HEADERS,
        "cache-control": "no-store",
        ...(response.headers.get("retry-after") ? { "retry-after": response.headers.get("retry-after") } : {}),
        "x-pagination-page": response.headers.get("x-pagination-page") || "",
        "x-pagination-limit": response.headers.get("x-pagination-limit") || "",
        "x-pagination-page-count": response.headers.get("x-pagination-page-count") || "",
        "x-pagination-item-count": response.headers.get("x-pagination-item-count") || ""
      },
      body: JSON.stringify(data)
    };
  } catch (error) {
    return json(502, { error: errorMessage(error) });
  }
}

const SIMKL_REQUEST_RULES = [
  { path: /^\/oauth\/pin(?:\/[A-Za-z0-9-]+)?$/, methods: new Set(["GET"]) },
  { path: /^\/oauth\/token$/, methods: new Set(["POST"]) },
  { path: /^\/users\/settings$/, methods: new Set(["POST"]) },
  { path: /^\/scrobble\/(?:start|pause|stop)$/, methods: new Set(["POST"]) },
  { path: /^\/sync\/activities$/, methods: new Set(["GET"]) },
  { path: /^\/sync\/all-items(?:\/(?:movies|shows|anime|all)(?:\/(?:watching|plantowatch|hold|completed|dropped|all))?)?$/, methods: new Set(["GET"]) },
  { path: /^\/sync\/playback(?:\/(?:movies|episodes|shows|anime|all))?$/, methods: new Set(["GET"]) },
  { path: /^\/sync\/playback\/\d+$/, methods: new Set(["DELETE"]) },
  { path: /^\/sync\/(?:history|history\/remove|add-to-list)$/, methods: new Set(["POST"]) }
];

function isAllowedSimklRequest(path, method) {
  return SIMKL_REQUEST_RULES.some((rule) => rule.path.test(path) && rule.methods.has(method));
}

function requestIp(event) {
  return getHeader(event.headers, "x-nf-client-connection-ip").trim() ||
    getHeader(event.headers, "cf-connecting-ip").trim() ||
    getHeader(event.headers, "x-real-ip").trim() ||
    getHeader(event.headers, "x-forwarded-for").split(",")[0].trim() ||
    "unknown";
}

async function consumeSimklRateLimit(store, keyHash, limit, now = Date.now(), windowMs = 60_000) {
  const key = `ip/${keyHash}.json`;
  for (let attempt = 0; attempt < 5; attempt += 1) {
    const existing = await store.getWithMetadata(key, { type: "json" });
    const previousStart = Date.parse(existing?.data?.windowStartedAt || "");
    const isCurrentWindow = Number.isFinite(previousStart) && now - previousStart < windowMs;
    const windowStartedAt = isCurrentWindow ? previousStart : now;
    const requestCount = isCurrentWindow
      ? Math.max(0, Number(existing?.data?.requestCount || 0)) + 1
      : 1;
    const write = await store.setJSON(
      key,
      {
        windowStartedAt: new Date(windowStartedAt).toISOString(),
        requestCount
      },
      existing?.etag ? { onlyIfMatch: existing.etag } : { onlyIfNew: true }
    );
    if (!write.modified) continue;

    const resetSeconds = Math.max(1, Math.ceil((windowStartedAt + windowMs - now) / 1_000));
    return {
      exceeded: requestCount > limit,
      remaining: Math.max(0, limit - requestCount),
      resetSeconds
    };
  }

  const error = new Error("Rate limit check conflicted; retry shortly");
  error.statusCode = 429;
  error.retryAfter = 1;
  throw error;
}

async function enforceSimklRateLimit(event) {
  if (process.env.IS_LOCAL_DEV === "true") return { remaining: 999, resetSeconds: 60 };
  const configuredLimit = Number(process.env.SIMKL_PROXY_RATE_LIMIT || 100);
  const limit = Number.isFinite(configuredLimit)
    ? Math.max(10, Math.min(300, configuredLimit))
    : 100;
  connectLambda(event);
  const store = getStore("simkl-proxy-rate-limits");
  const rate = await consumeSimklRateLimit(
    store,
    sha256(`simkl:${requestIp(event)}`),
    limit
  );
  if (rate.exceeded) {
    const error = new Error("Rate limit exceeded");
    error.statusCode = 429;
    error.retryAfter = rate.resetSeconds;
    throw error;
  }
  return { remaining: rate.remaining, resetSeconds: rate.resetSeconds };
}

async function handleSimklProxy(event) {
  const preflight = options(event);
  if (preflight) return preflight;
  try {
    assertAppRequest(event);
    const pathParam = event.queryStringParameters?.path || "";
    const method = String(event.queryStringParameters?.method || "GET").toUpperCase();
    if (!pathParam) return json(400, { error: "Missing path parameter" });
    if (String(event.httpMethod || "GET").toUpperCase() !== method) {
      return json(400, { error: "HTTP method mismatch" });
    }
    if (!isAllowedSimklRequest(pathParam, method)) {
      return json(403, { error: "Path or method not allowed" });
    }
    const rate = await enforceSimklRateLimit(event);
    const clientId = process.env.SIMKL_CLIENT_ID || "";
    const clientSecret = process.env.SIMKL_CLIENT_SECRET || "";
    if (!clientId) throw new Error("Simkl credentials not configured");
    const simklUrl = new URL(`https://api.simkl.com${pathParam}`);
    Object.entries(event.queryStringParameters || {}).forEach(([key, value]) => {
      if (!["path", "method", "client_id", "client_secret"].includes(key) && value !== undefined && value !== null) {
        simklUrl.searchParams.set(key, String(value));
      }
    });

    // Simkl convention requires client_id, app-name, and app-version on EVERY request
    // https://api.simkl.org/conventions/headers
    simklUrl.searchParams.set("client_id", clientId);
    if (!simklUrl.searchParams.has("app-name") || simklUrl.searchParams.get("app-name") === "ARVIO") {
      simklUrl.searchParams.set("app-name", "arvio");
    }
    if (!simklUrl.searchParams.has("app-version")) {
      const incomingVersion = getHeader(event.headers, "x-app-version") || "1.9.996";
      simklUrl.searchParams.set("app-version", incomingVersion);
    }

    let requestBody = undefined;
    if (method === "POST" || method === "DELETE") {
      let body = {};
      try {
        body = event.body
          ? JSON.parse(event.isBase64Encoded ? Buffer.from(event.body, "base64").toString("utf8") : event.body)
          : {};
      } catch {
        body = {};
      }
      if (pathParam.includes("/oauth/token")) {
        body.client_id = clientId;
        if (clientSecret) body.client_secret = clientSecret;
      }
      requestBody = Object.keys(body).length > 0 ? JSON.stringify(body) : undefined;
    }

    const appVersion = simklUrl.searchParams.get("app-version") || "1.9.996";
    const incomingUa = getHeader(event.headers, "user-agent").trim();
    const userAgent = incomingUa && !incomingUa.startsWith("node-fetch")
      ? incomingUa
      : `ARVIO/${appVersion} (Netlify Proxy)`;

    const headers = {
      "content-type": "application/json",
      "simkl-api-key": clientId,
      "user-agent": userAgent
    };
    const userToken = getHeader(event.headers, "x-user-token").trim();
    if (userToken) headers.authorization = `Bearer ${userToken}`;

    const response = await fetch(simklUrl, { method, headers, body: requestBody });
    const text = await response.text();
    let data;
    try {
      data = text ? JSON.parse(text) : { status: response.status };
    } catch {
      data = text ? { raw: text } : { status: response.status };
    }
    const returnHeaders = {
      ...JSON_HEADERS,
      "cache-control": "no-store",
      "x-ratelimit-remaining": String(rate.remaining),
      "x-ratelimit-reset": String(rate.resetSeconds)
    };
    const upstreamRetryAfter = response.headers.get("retry-after");
    if (upstreamRetryAfter) {
      returnHeaders["retry-after"] = upstreamRetryAfter;
    }
    return {
      statusCode: response.status,
      headers: returnHeaders,
      body: JSON.stringify(data)
    };
  } catch (error) {
    const status = error.statusCode || 502;
    const response = json(status, { error: errorMessage(error) });
    if (error.retryAfter) response.headers = { ...response.headers, "retry-after": String(error.retryAfter) };
    return response;
  }
}

function payloadMetrics(payload) {
  const root = typeof payload === "string" ? JSON.parse(payload) : payload;
  const profiles = Array.isArray(root.profiles) ? root.profiles : null;
  const profileCount = profiles ? profiles.length : null;
  const profileIds = new Set(
    (profiles || [])
      .map((profile) => profile && profile.id)
      .filter((id) => typeof id === "string" && id.length > 0)
  );
  const scopedKeys = [
    "profileSettingsById",
    "addonsByProfile",
    "catalogsByProfile",
    "hiddenPreinstalledByProfile",
    "hiddenAddonByProfile",
    "hiddenHomeServerByProfile",
    "iptvByProfile",
    "watchlistByProfile"
  ];
  const scopedCoverage = scopedKeys.reduce((total, key) => {
    const obj = root[key];
    if (!obj || typeof obj !== "object" || Array.isArray(obj)) return total;
    let count = 0;
    profileIds.forEach((profileId) => {
      if (Object.prototype.hasOwnProperty.call(obj, profileId)) count += 1;
    });
    return total + count;
  }, 0);

  const hasFullShape = scopedKeys.some((key) => Object.prototype.hasOwnProperty.call(root, key));
  const hasConfiguredState =
    (Array.isArray(root.addons) && root.addons.length > 0) ||
    Boolean(String(root.iptvM3uUrl || "").trim()) ||
    Object.values(root.addonsByProfile || {}).some((value) => Array.isArray(value) && value.length > 0) ||
    Object.values(root.watchlistByProfile || {}).some((value) => Array.isArray(value) && value.length > 0) ||
    Object.values(root.iptvByProfile || {}).some((value) => {
      if (!value || typeof value !== "object") return false;
      return Boolean(String(value.m3uUrl || "").trim()) ||
        Boolean(String(value.epgUrl || "").trim()) ||
        (Array.isArray(value.playlists) && value.playlists.length > 0) ||
        (Array.isArray(value.favoriteChannels) && value.favoriteChannels.length > 0) ||
        (Array.isArray(value.favoriteGroups) && value.favoriteGroups.length > 0);
    });

  let usefulProfiles = false;
  if (profileCount > 1) {
    usefulProfiles = true;
  } else if (profileCount === 1) {
    const profile = profiles[0] || {};
    usefulProfiles = !(
      String(profile.name || "").toLowerCase() === "profile 1" &&
      Number(profile.avatarId || 0) === 0 &&
      Number(profile.avatarImageVersion || 0) <= 0 &&
      !profile.isKidsProfile &&
      !profile.isLocked &&
      !String(profile.pin || "").trim()
    );
  }

  let restoreRank;
  if (profileCount !== null && profileCount <= 0) restoreRank = 0;
  else if (profileCount !== null && profileCount > 1 && hasFullShape) restoreRank = 80;
  else if (profileCount !== null && profileCount > 1) restoreRank = 70;
  else if ((usefulProfiles || hasConfiguredState) && hasFullShape) restoreRank = 50;
  else if (usefulProfiles || hasConfiguredState) restoreRank = 40;
  else if (profileCount === null && hasFullShape) restoreRank = 30;
  else if (profileCount === null) restoreRank = 20;
  else restoreRank = 10;

  return {
    payload: root,
    profileCount,
    scopedCoverage,
    restoreRank,
    payloadVersion: Number(root.version || 1),
    payloadUpdatedAt: Number(root.updatedAt || 0) > 0
      ? new Date(Number(root.updatedAt)).toISOString()
      : null
  };
}

// ---------------------------------------------------------------------------
// Addon wipe guard. Recurring incident: a client (observed: the Android app on
// 2026-07-05T22:03Z) pulls an empty/failed snapshot, keeps only its built-in
// OpenSubtitles entry locally, then PUSHES that list — replacing 5 addons with
// 1 across root + every profile. Client-side guards can't cover every app
// version, so the server refuses catastrophic shrinks: if an existing list has
// >= 3 addons and an incoming push keeps <= 1, the existing addons are merged
// back in (union). Deliberate one-by-one removals (5→4→3→2→1) still work.
//
// New clients send per-id add/remove records. Missing entries alone are never
// removals: a stale device may have toggled/refreshed its incomplete local list.
// Keep removal records in the snapshot so later stale uploads cannot resurrect
// them. Legacy snapshots retain the conservative shrink guard below.
function addonUrlOf(addon) {
  if (!addon || typeof addon !== "object") return "";
  return String(addon.manifestUrl || addon.url || addon.transportUrl || "").trim();
}

function normalizeAddonUrlKey(raw) {
  const trimmed = String(raw || "").trim().toLowerCase();
  if (!trimmed) return "";
  return trimmed.replace(/\/manifest\.json(\?.*)?$/, "$1").replace(/\/+$/, "");
}

function isConfiguredAddonUrl(raw) {
  const value = String(raw || "").trim();
  if (!value) return false;
  try {
    const parsed = new URL(value);
    if (parsed.search && parsed.search.length > 1) return true;
    const stripped = parsed.pathname.replace(/\/manifest\.json$/i, "").replace(/^\/+|\/+$/g, "");
    return stripped.length > 0;
  } catch {
    return value.includes("?");
  }
}

function isPlainObject(value) {
  return Boolean(value) && typeof value === "object" && !Array.isArray(value);
}

function addonIdentity(addon) {
  if (!addon || typeof addon !== "object") return "";
  return String(addon.manifestUrl || addon.url || addon.transportUrl || addon.id || "").trim().toLowerCase();
}

function addonMetadataKey(addon) {
  const urlKey = normalizeAddonUrlKey(addonUrlOf(addon));
  if (urlKey) return urlKey;
  return String(addon?.id || "").trim().toLowerCase();
}

function addonMatchKeys(addon) {
  const keys = [];
  const metaKey = addonMetadataKey(addon);
  if (metaKey) keys.push(metaKey);
  const id = String(addon?.id || "").trim().toLowerCase();
  if (id && !keys.includes(id)) keys.push(id);
  const manifestId = String(addon?.manifest?.id || "").trim().toLowerCase();
  if (manifestId && !keys.includes(manifestId)) keys.push(manifestId);
  return keys;
}

function mergeCatalogMetadataList(primaryList, fallbackList, allowOverrideRemovedMetadata = false) {
  const primary = Array.isArray(primaryList) ? primaryList : [];
  const fallback = Array.isArray(fallbackList) ? fallbackList : [];
  if (allowOverrideRemovedMetadata && Array.isArray(primaryList)) return primary;
  if (!primary.length) return fallback;
  if (!fallback.length) return primary;
  const fallbackByKey = new Map();
  for (const cat of fallback) {
    if (!cat || typeof cat !== "object") continue;
    const key = `${String(cat.type || "").toLowerCase()}:${String(cat.id || "")}`;
    if (cat.id) fallbackByKey.set(key, cat);
  }
  return primary.map((cat) => {
    if (!cat || typeof cat !== "object") return cat;
    const key = `${String(cat.type || "").toLowerCase()}:${String(cat.id || "")}`;
    const fb = fallbackByKey.get(key);
    if (!fb) return cat;
    const next = { ...cat };
    if (!allowOverrideRemovedMetadata) {
      if (next.clientDelegate == null && fb.clientDelegate != null) next.clientDelegate = fb.clientDelegate;
      if (next.clientFilter == null && fb.clientFilter != null) next.clientFilter = fb.clientFilter;
    }
    return next;
  });
}

function extractAddonMetadata(addon) {
  if (!addon || typeof addon !== "object") return null;
  const manifest = isPlainObject(addon.manifest) ? addon.manifest : null;
  const catalogs = Array.isArray(addon.catalogs)
    ? addon.catalogs
    : Array.isArray(manifest?.catalogs)
      ? manifest.catalogs
      : null;
  const resources = Array.isArray(addon.resources)
    ? addon.resources
    : Array.isArray(manifest?.resources)
      ? manifest.resources
      : null;
  const metadataUpdatedAt = Number(addon.metadataUpdatedAt || manifest?.metadataUpdatedAt || 0) || 0;
  if (!manifest && !catalogs && !resources && metadataUpdatedAt <= 0) return null;
  const record = {};
  if (manifest) record.manifest = manifest;
  if (catalogs) record.catalogs = catalogs;
  if (resources) record.resources = resources;
  if (Array.isArray(addon.types)) record.types = addon.types;
  else if (Array.isArray(manifest?.types)) record.types = manifest.types;
  if (Array.isArray(addon.idPrefixes)) record.idPrefixes = addon.idPrefixes;
  else if (Array.isArray(manifest?.idPrefixes)) record.idPrefixes = manifest.idPrefixes;
  if (addon.version) record.version = addon.version;
  if (addon.description) record.description = addon.description;
  if (addon.logo) record.logo = addon.logo;
  if (addon.background) record.background = addon.background;
  if (isPlainObject(manifest?.behaviorHints)) record.behaviorHints = manifest.behaviorHints;
  if (metadataUpdatedAt > 0) record.metadataUpdatedAt = metadataUpdatedAt;
  return record;
}

function mergeMetadataRecords(olderMeta, newerMeta) {
  if (!olderMeta) return newerMeta || null;
  if (!newerMeta) return olderMeta || null;
  const olderTs = Number(olderMeta.metadataUpdatedAt || 0) || 0;
  const newerTs = Number(newerMeta.metadataUpdatedAt || 0) || 0;
  const newerWins = newerTs >= olderTs && newerTs > 0;
  const primary = newerWins ? newerMeta : (olderTs > newerTs ? olderMeta : newerMeta);
  const fallback = primary === newerMeta ? olderMeta : newerMeta;
  const allowClear = olderTs !== newerTs;

  const merged = { ...fallback, ...primary };
  for (const field of ["catalogs", "resources", "types", "idPrefixes"]) {
    const p = primary[field] ?? primary.manifest?.[field];
    const f = fallback[field] ?? fallback.manifest?.[field];
    if (!Array.isArray(p) && !Array.isArray(f)) continue;
    merged[field] = field === "catalogs"
      ? mergeCatalogMetadataList(p, f, allowClear)
      : Array.isArray(p) && (allowClear || p.length) ? p : (f ?? p);
  }
  if (primary.manifest || fallback.manifest) {
    merged.manifest = { ...fallback.manifest, ...primary.manifest };
    for (const field of ["catalogs", "resources", "types", "idPrefixes"]) {
      if (Array.isArray(merged[field])) merged.manifest[field] = merged[field];
    }
  }
  const maxTs = Math.max(olderTs, newerTs);
  if (maxTs > 0) merged.metadataUpdatedAt = maxTs;
  return merged;
}

function applyMetadataRecordToAddon(addon, metadataRecord) {
  if (!addon || typeof addon !== "object" || !metadataRecord) return addon;
  const out = { ...addon };
  // The setup winner may carry an older manifest. Compare metadata independently;
  // on equal timestamps keep the entry, filling only fields it omitted.
  const merged = mergeMetadataRecords(metadataRecord, extractAddonMetadata(addon));
  for (const field of ["manifest", "version", "description", "logo", "background", "metadataUpdatedAt"]) {
    if (Object.prototype.hasOwnProperty.call(merged, field)) out[field] = merged[field];
  }
  for (const field of ["catalogs", "resources", "types", "idPrefixes"]) {
    if (Array.isArray(merged[field]) && (out[field] !== undefined || addon.manifestUrl !== undefined)) {
      out[field] = merged[field];
    }
  }
  return out;
}

/**
 * Merges two representations of the same addon (`stored` and `incoming`)
 * without letting legacy or metadata-stripped clients clobber newer metadata
 * or configured URLs.
 */
function mergeAddonRecord(stored, incoming, preferIncomingOnTie = true, storedUpdatedAt = 0, incomingUpdatedAt = 0) {
  if (!stored) return incoming;
  if (!incoming) return stored;

  const storedSetupTs = Number(stored.setupUpdatedAt || 0) || storedUpdatedAt;
  const incomingSetupTs = Number(incoming.setupUpdatedAt || 0) || incomingUpdatedAt;
  const setupWinner = storedSetupTs > incomingSetupTs
    ? stored
    : (incomingSetupTs > storedSetupTs ? incoming : (preferIncomingOnTie ? incoming : stored));
  const setupFallback = setupWinner === incoming ? stored : incoming;

  const out = { ...setupFallback, ...setupWinner };

  // Protect configured URLs against unconfigured generic URLs unless setupUpdatedAt explicitly changed it.
  const winnerUrl = addonUrlOf(setupWinner);
  const fallbackUrl = addonUrlOf(setupFallback);
  if (isConfiguredAddonUrl(fallbackUrl) && !isConfiguredAddonUrl(winnerUrl)) {
    const explicitNewerUrl = Number(setupWinner.setupUpdatedAt || 0) >
      (setupWinner === incoming ? storedSetupTs : incomingSetupTs);
    if (!explicitNewerUrl) {
      if (setupFallback.url) out.url = setupFallback.url;
      if (setupFallback.manifestUrl) out.manifestUrl = setupFallback.manifestUrl;
      if (setupFallback.transportUrl) out.transportUrl = setupFallback.transportUrl;
    }
  }

  const storedMeta = extractAddonMetadata(stored);
  const incomingMeta = extractAddonMetadata(incoming);
  const mergedMeta = mergeMetadataRecords(storedMeta, incomingMeta);
  const enriched = mergedMeta ? applyMetadataRecordToAddon(out, mergedMeta) : out;
  const maxSetupTs = Math.max(storedSetupTs, incomingSetupTs);
  const setupChanged = ["name", "enabled", "isEnabled", "url", "manifestUrl", "transportUrl"]
    .some(key => stored[key] !== enriched[key]);
  if (maxSetupTs > 0 && (stored.setupUpdatedAt || incoming.setupUpdatedAt || setupChanged)) {
    enriched.setupUpdatedAt = maxSetupTs;
  }
  return enriched;
}

function findComparableAddonKey(map, addon) {
  const directKey = addonIdentity(addon);
  if (directKey && map.has(directKey)) return directKey;
  const urlNorm = normalizeAddonUrlKey(addonUrlOf(addon));
  if (urlNorm) {
    for (const [k, candidate] of map.entries()) {
      if (normalizeAddonUrlKey(addonUrlOf(candidate)) === urlNorm) return k;
    }
  }
  const addonId = String(addon?.id || "").trim();
  if (addonId) {
    for (const [k, candidate] of map.entries()) {
      if (String(candidate?.id || "").trim() === addonId) return k;
    }
  }
  return directKey;
}

function unionAddonLists(existingList, incomingList, incomingWinsOnTie = true, existingUpdatedAt = 0, incomingUpdatedAt = 0) {
  const merged = new Map();
  const ordered = incomingWinsOnTie
    ? incomingList.map(a => ({ addon: a, isIncoming: true })).concat(existingList.map(a => ({ addon: a, isIncoming: false })))
    : existingList.map(a => ({ addon: a, isIncoming: false })).concat(incomingList.map(a => ({ addon: a, isIncoming: true })));

  for (const { addon, isIncoming } of ordered) {
    const key = findComparableAddonKey(merged, addon);
    if (!key) continue;
    const prev = merged.get(key);
    if (!prev) {
      merged.set(key, addon);
    } else {
      merged.set(
        key,
        isIncoming
          ? mergeAddonRecord(prev, addon, incomingWinsOnTie, existingUpdatedAt, incomingUpdatedAt)
          : mergeAddonRecord(addon, prev, incomingWinsOnTie, existingUpdatedAt, incomingUpdatedAt)
      );
    }
  }
  return Array.from(merged.values());
}

function addonsUpdatedAtOf(payload) {
  const value = Number(payload && payload.addonsUpdatedAt);
  return Number.isFinite(value) && value > 0 ? value : 0;
}

function addonChangesOf(payload) {
  const raw = payload?.addonChanges;
  if (!raw || typeof raw !== "object" || Array.isArray(raw)) return null;
  return Object.fromEntries(Object.entries(raw).filter(([id, change]) =>
    id.trim() && change && typeof change.removed === "boolean" &&
    Number.isSafeInteger(change.updatedAt) && change.updatedAt > 0 &&
    !(id === "opensubtitles" && change.removed)
  ).map(([id, change]) => [id, { removed: change.removed, updatedAt: change.updatedAt }]));
}

function buildMergedAddonMetadataCache(existing, incoming, addonsList) {
  const storedCache = isPlainObject(existing?.addonMetadataByKey) ? existing.addonMetadataByKey : null;
  const incomingCache = isPlainObject(incoming?.addonMetadataByKey) ? incoming.addonMetadataByKey : null;
  const nextCache = {};

  if (storedCache) {
    for (const [k, v] of Object.entries(storedCache)) {
      if (isPlainObject(v)) nextCache[k] = v;
    }
  }
  if (incomingCache) {
    for (const [k, v] of Object.entries(incomingCache)) {
      if (!isPlainObject(v)) continue;
      nextCache[k] = mergeMetadataRecords(nextCache[k], v);
    }
  }
  for (const addon of addonsList || []) {
    const meta = extractAddonMetadata(addon);
    const key = addonMetadataKey(addon);
    if (meta && key) {
      nextCache[key] = mergeMetadataRecords(nextCache[key], meta);
    }
  }
  return Object.keys(nextCache).length > 0 ? nextCache : null;
}

function enrichAddonWithMetadataCache(addon, metadataCache) {
  if (!addon || typeof addon !== "object" || !metadataCache) return addon;
  const cacheEntry = addonMatchKeys(addon).map((k) => metadataCache[k]).find(Boolean);
  return cacheEntry ? applyMetadataRecordToAddon(addon, cacheEntry) : addon;
}

function mergeExplicitAddonChanges(existing, incoming) {
  const changes = Object.assign(Object.create(null), addonChangesOf(existing));
  for (const [id, change] of Object.entries(addonChangesOf(incoming) || {})) {
    const previous = changes[id];
    if (!previous || change.updatedAt > previous.updatedAt ||
        (change.updatedAt === previous.updatedAt && change.removed)) {
      Object.defineProperty(changes, id, { value: change, enumerable: true, configurable: true, writable: true });
    }
  }
  const incomingIsNewer = addonsUpdatedAtOf(incoming) >= addonsUpdatedAtOf(existing);
  const keep = (addon) => addon && !changes[addon.id]?.removed;
  const merge = (oldList, newList) => {
    const old = Array.isArray(oldList) ? oldList : [];
    const next = Array.isArray(newList) ? newList : [];
    return unionAddonLists(old, next, incomingIsNewer, addonsUpdatedAtOf(existing), addonsUpdatedAtOf(incoming)).filter(keep);
  };
  const byProfile = {};
  const profileLists = value => value && typeof value === "object" && !Array.isArray(value) ? value : {};
  const oldProfiles = profileLists(existing.addonsByProfile);
  const newProfiles = profileLists(incoming.addonsByProfile);
  const allAddons = (root, profiles) => unionAddonLists(
    Object.values(profiles).flatMap(list => Array.isArray(list) ? list : []),
    Array.isArray(root.addons) ? root.addons : [],
    true
  );
  const sharedRaw = merge(allAddons(existing, oldProfiles), allAddons(incoming, newProfiles));
  const metadataCache = buildMergedAddonMetadataCache(existing, incoming, [
    ...(Array.isArray(existing.addons) ? existing.addons : []),
    ...sharedRaw
  ]);
  const shared = sharedRaw.map(addon => enrichAddonWithMetadataCache(addon, metadataCache));
  const canonical = new Map();
  for (const addon of shared) {
    const key = addonIdentity(addon);
    if (key) canonical.set(key, addon);
    const id = String(addon?.id || "").trim();
    if (id && !canonical.has(id)) canonical.set(id, addon);
  }
  const resolveCanonical = (addon) => canonical.get(addonIdentity(addon)) || canonical.get(String(addon?.id || "").trim()) || addon;
  for (const id of new Set([...Object.keys(oldProfiles), ...Object.keys(newProfiles)])) {
    Object.defineProperty(byProfile, id, {
      value: unionAddonLists(shared, merge(oldProfiles[id], newProfiles[id]), true).map(resolveCanonical),
      enumerable: true
    });
  }
  const output = {
    ...incoming,
    addons: shared,
    addonsByProfile: byProfile,
    addonChanges: changes,
    addonsUpdatedAt: Object.values(changes).reduce((time, change) => Math.max(time, change.updatedAt),
      Math.max(addonsUpdatedAtOf(existing), addonsUpdatedAtOf(incoming)))
  };
  if (metadataCache) output.addonMetadataByKey = metadataCache;
  return output;
}

function applyAddonWipeGuard(existingSnapshot, incomingPayload) {
  const existingPayload = existingSnapshot && existingSnapshot.payload;
  if (!incomingPayload || typeof incomingPayload !== "object") {
    return { payload: incomingPayload, guarded: false };
  }
  if (addonChangesOf(incomingPayload) || addonChangesOf(existingPayload)) {
    return { payload: mergeExplicitAddonChanges(existingPayload || {}, incomingPayload), guarded: false };
  }
  if (!existingPayload) return { payload: incomingPayload, guarded: false };
  let guarded = false;
  let restored = false;
  const guardList = (existingListRaw, incomingListRaw) => {
    const existingList = Array.isArray(existingListRaw) ? existingListRaw.filter(Boolean) : [];
    const incomingList = Array.isArray(incomingListRaw) ? incomingListRaw.filter(Boolean) : [];
    if (existingList.length >= 3 && incomingList.length <= 1) {
      guarded = true;
      restored = true;
      return unionAddonLists(existingList, incomingList, false);
    }
    return incomingList.map(addon => {
      const existingMatch = existingList.find(e =>
        addonIdentity(e) === addonIdentity(addon) || (e?.id && e.id === addon?.id)
      );
      return existingMatch ? mergeAddonRecord(existingMatch, addon,
        addonsUpdatedAtOf(incomingPayload) >= addonsUpdatedAtOf(existingPayload),
        addonsUpdatedAtOf(existingPayload), addonsUpdatedAtOf(incomingPayload)) : addon;
    });
  };

  const output = { ...incomingPayload };
  const mergedAddonsRaw = Array.isArray(incomingPayload.addons)
    ? guardList(existingPayload.addons, incomingPayload.addons)
    : incomingPayload.addons;
  const metadataCache = buildMergedAddonMetadataCache(existingPayload, incomingPayload, [
    ...(Array.isArray(existingPayload.addons) ? existingPayload.addons : []),
    ...(Array.isArray(mergedAddonsRaw) ? mergedAddonsRaw : [])
  ]);
  output.addons = Array.isArray(mergedAddonsRaw)
    ? mergedAddonsRaw.map(addon => enrichAddonWithMetadataCache(addon, metadataCache))
    : mergedAddonsRaw;

  const existingByProfile = existingPayload.addonsByProfile;
  if (existingByProfile && typeof existingByProfile === "object" && !Array.isArray(existingByProfile)) {
    const incomingByProfile = incomingPayload.addonsByProfile;
    if (incomingByProfile && typeof incomingByProfile === "object" && !Array.isArray(incomingByProfile)) {
      const mergedByProfile = { ...incomingByProfile };
      for (const [profileId, existingList] of Object.entries(existingByProfile)) {
        const mergedProfile = guardList(existingList, mergedByProfile[profileId]);
        mergedByProfile[profileId] = Array.isArray(mergedProfile)
          ? mergedProfile.map(addon => enrichAddonWithMetadataCache(addon, metadataCache))
          : mergedProfile;
      }
      output.addonsByProfile = mergedByProfile;
    } else if (Object.values(existingByProfile).some((list) => Array.isArray(list) && list.length > 0)) {
      // Incoming omitted the per-profile map entirely while data exists — keep it.
      output.addonsByProfile = existingByProfile;
      guarded = true;
    }
  }
  if (metadataCache) output.addonMetadataByKey = metadataCache;

  if (restored && Object.prototype.hasOwnProperty.call(existingPayload, "addonsUpdatedAt")) {
    output.addonsUpdatedAt = existingPayload.addonsUpdatedAt;
  }

  return { payload: output, guarded };
}

function isExistingSnapshotRicher(existing, incoming) {
  if (!existing) return false;
  const existingRank = Number(existing.restore_rank ?? existing.restoreRank ?? 0);
  const incomingRank = Number(incoming?.restoreRank ?? 0);

  if (incomingRank >= 40) return false;
  if (existingRank >= 40 && incomingRank < 40) return true;
  return existingRank > incomingRank;
}

function bearerToken(event) {
  const auth = event.headers.authorization || event.headers.Authorization || "";
  const match = auth.match(/^Bearer\s+(.+)$/i);
  return match ? match[1].trim() : "";
}

async function resolveIdentity(event) {
  const token = bearerToken(event);
  if (!token) {
    throw rejectedAccount("Missing Authorization bearer token");
  }
  let identity;
  try {
    identity = verifyArvioAccessToken(token);
  } catch (error) {
    throw rejectedAccount(`Token rejected (${publicError(error)})`);
  }
  try {
    await loadActiveAuthAccount(event, identity, true);
  } catch (error) {
    if (error?.statusCode !== 401) throw unavailable(error);
    throw rejectedAccount(`Token rejected (${publicError(error)})`);
  }
  return identity;
}

function unavailable(cause) {
  console.error("account storage unavailable", cause?.message);
  const error = new Error("Account service temporarily unavailable");
  error.statusCode = 503;
  return error;
}

/**
 * connectLambda leaves out the address for reads past the cache, so in these functions every
 * `consistency: "strong"` read failed and fell back to a copy that can be a minute old. A device
 * that read such a copy right after saving took its own new row for one deleted elsewhere.
 */
function connectWithStrongReads(event) {
  connectLambda(event);
  if (!event?.blobs || typeof setEnvironmentContext !== "function") return;
  try {
    const context = JSON.parse(Buffer.from(event.blobs, "base64").toString("utf8"));
    if (!context.url_uncached) return;
    setEnvironmentContext({
      deployID: event.headers?.["x-nf-deploy-id"],
      siteID: event.headers?.["x-nf-site-id"],
      edgeURL: context.url,
      uncachedEdgeURL: context.url_uncached,
      token: context.token
    });
  } catch {
    // connectLambda's own context stays in place.
  }
}

/**
 * `read` past the cache. When that is not possible, or finds nothing, the cached copy decides:
 * an account must never look empty because one address could not be reached.
 */
async function readNewest(read) {
  try {
    const newest = await read({ consistency: "strong" });
    if (newest) return newest;
  } catch (error) {
    const expected = String(error?.message || "").includes("uncachedEdgeURL") ||
      error?.status === 404 || error?.name === "BlobNotFoundError";
    if (!expected) console.warn("account storage: read past the cache failed, using the cached copy", error?.message);
  }
  try {
    return await read({});
  } catch (error) {
    if (error?.status === 404 || error?.name === "BlobNotFoundError") return null;
    throw error;
  }
}

function snapshotStores(event) {
  connectWithStrongReads(event);
  return {
    account: getStore("account-sync"),
    legacy: getStore("legacy-supabase-sync"),
    events: getStore("account-sync-events"),
    usage: getStore("app-usage")
  };
}

function snapshotKeys(identity) {
  const supabaseUserId = String(identity.supabaseUserId || "").trim();
  const email = normalizeEmail(identity.email);
  return {
    supabase: `supabase/${supabaseUserId}.json`,
    email: `email/${sha256(email)}.json`
  };
}

async function getJSONOrNull(store, key) {
  try {
    return await store.get(key, { type: "json", consistency: "strong" });
  } catch (error) {
    if (error?.status === 404 || error?.name === "BlobNotFoundError") return null;
    // No way past the cache here, or it failed just now: the cached copy still answers.
    return await store.get(key, { type: "json" });
  }
}

async function loadSnapshotFromBlobs(event, identity) {
  const { snapshot, etag } = await loadSnapshotForUpdate(event, identity);
  if (!snapshot) return null;
  if (etag) return { ...snapshot, source: snapshot.source || "netlify", revision: etag };
  // Import only if no push created the canonical blob while we read fallback
  // storage. A losing claim must use the newly saved snapshot, not overwrite it.
  const saved = await saveSnapshotToBlobs(event, identity, snapshot, { etag: null });
  return saved || (await loadSnapshotForUpdate(event, identity)).snapshot;
}

// Read the canonical blob and its version together. Fallback snapshots are only
// candidates here: claiming them without a condition could overwrite a push
// that created the canonical blob while this request was reading the fallback.
async function loadSnapshotForUpdate(event, identity) {
  const stores = snapshotStores(event);
  const keys = snapshotKeys(identity);
  const current = await readNewest((options) => stores.account.getWithMetadata(keys.supabase, { type: "json", ...options }));
  if (current) return { snapshot: current.data, etag: current.etag };
  const older = (store, key) => readNewest((options) => store.get(key, { type: "json", ...options }));
  const byEmail = await older(stores.account, keys.email);
  if (byEmail) return { snapshot: byEmail, etag: null };
  const legacy = await older(stores.legacy, keys.supabase) ||
    await older(stores.legacy, keys.email);
  return {
    snapshot: legacy ? { ...legacy, source: "supabase_import_claimed" } : null,
    etag: null
  };
}

async function saveSnapshotToBlobs(event, identity, snapshot, condition) {
  const stores = snapshotStores(event);
  const keys = snapshotKeys(identity);
  const normalized = {
    payload: snapshot.payload,
    payloadVersion: snapshot.payloadVersion ?? snapshot.payload_version ?? 1,
    restoreRank: snapshot.restoreRank ?? snapshot.restore_rank ?? 0,
    profileCount: snapshot.profileCount ?? snapshot.profile_count ?? null,
    scopedCoverage: snapshot.scopedCoverage ?? snapshot.scoped_coverage ?? 0,
    payloadUpdatedAt: snapshot.payloadUpdatedAt ?? snapshot.payload_updated_at ?? null,
    source: snapshot.source || "netlify",
    updatedAt: snapshot.updatedAt || new Date().toISOString()
  };
  const metadata = {
    email: normalizeEmail(identity.email),
    supabaseUserId: identity.supabaseUserId,
    restoreRank: String(normalized.restoreRank),
    profileCount: String(normalized.profileCount ?? ""),
    updatedAt: normalized.updatedAt
  };
  const write = await stores.account.setJSON(keys.supabase, normalized, {
    metadata,
    ...(condition ? (condition.etag ? { onlyIfMatch: condition.etag } : { onlyIfNew: true }) : {})
  });
  if (condition && !write.modified) return null;
  await stores.account.setJSON(keys.email, normalized, { metadata });
  // Not stored: callers report it, and spreading the snapshot elsewhere must not carry it along.
  Object.defineProperty(normalized, "revision", { value: write.etag || null, enumerable: false });
  return normalized;
}

/**
 * A cheap "did the account document change?" signal for clients that poll. It reads only the
 * metadata of the stored document (no body), and the etag changes on every write, so two equal
 * revisions mean nothing was saved in between. Returns null when the account has no document yet.
 */
async function loadSnapshotRevision(event, identity) {
  const stores = snapshotStores(event);
  const key = snapshotKeys(identity).supabase;
  const meta = await readNewest((options) => stores.account.getMetadata(key, options));
  if (!meta) return null;
  const revision = String(meta.etag || meta.metadata?.updatedAt || "").trim();
  return revision || null;
}

async function getOrCreateAccount(client, identity) {
  const email = normalizeEmail(identity.email);
  const existing = await client.query(
    `SELECT *
       FROM public.arvio_accounts
      WHERE supabase_user_id = $1 OR email_normalized = $2
      ORDER BY CASE WHEN supabase_user_id = $1 THEN 0 ELSE 1 END
      LIMIT 1`,
    [identity.supabaseUserId, email]
  );
  if (existing.rows[0]) {
    const account = existing.rows[0];
    await client.query(
      `UPDATE public.arvio_accounts
          SET email = $2,
              email_normalized = $3,
              supabase_user_id = COALESCE(supabase_user_id, $1::uuid),
              updated_at = now(),
              last_seen_at = now()
        WHERE id = $4`,
      [identity.supabaseUserId, identity.email, email, account.id]
    );
    return { ...account, email: identity.email, email_normalized: email };
  }

  const inserted = await client.query(
    `INSERT INTO public.arvio_accounts (email, email_normalized, supabase_user_id, last_seen_at)
     VALUES ($1, $2, $3::uuid, now())
     RETURNING *`,
    [identity.email, email, identity.supabaseUserId]
  );
  return inserted.rows[0];
}

async function claimLegacySnapshotIfNeeded(client, account, identity) {
  const current = await client.query(
    `SELECT payload, payload_version, restore_rank, profile_count, scoped_coverage,
            payload_updated_at, updated_at, source
       FROM public.account_sync_snapshots
      WHERE account_id = $1`,
    [account.id]
  );
  if (current.rows[0]) return current.rows[0];

  const legacy = await client.query(
    `SELECT *
       FROM public.legacy_supabase_snapshots
      WHERE supabase_user_id = $1::uuid OR email_normalized = $2
      ORDER BY restore_rank DESC, profile_count DESC NULLS LAST, scoped_coverage DESC, payload_updated_at DESC NULLS LAST
      LIMIT 1`,
    [identity.supabaseUserId, normalizeEmail(identity.email)]
  );
  const row = legacy.rows[0];
  if (!row) return null;

  await client.query(
    `INSERT INTO public.account_sync_snapshots (
       account_id, payload, payload_version, restore_rank, profile_count,
       scoped_coverage, payload_updated_at, source, updated_at
     )
     VALUES ($1, $2::jsonb, $3, $4, $5, $6, $7, 'supabase_import', now())
     ON CONFLICT (account_id) DO NOTHING`,
    [
      account.id,
      JSON.stringify(row.payload),
      row.payload_version,
      row.restore_rank,
      row.profile_count,
      row.scoped_coverage,
      row.payload_updated_at
    ]
  );
  await client.query(
    `UPDATE public.legacy_supabase_snapshots
        SET claimed_account_id = $2,
            claimed_at = now()
      WHERE supabase_user_id = $1::uuid`,
    [identity.supabaseUserId, account.id]
  );

  return {
    payload: row.payload,
    payload_version: row.payload_version,
    restore_rank: row.restore_rank,
    profile_count: row.profile_count,
    scoped_coverage: row.scoped_coverage,
    payload_updated_at: row.payload_updated_at,
    updated_at: row.imported_at,
    source: "supabase_import"
  };
}

function accountDeletionStore(event) {
  connectLambda(event);
  return getStore("account-deletion-jobs");
}

function accountDeletionJobKey(jobId) {
  return `jobs/${jobId}.json`;
}

function accountDeletionPointerKey(accountId) {
  return `active/account/${sha256(accountId)}.json`;
}

function accountDeletionEmailPointerKey(email) {
  return `active/email/${sha256(normalizeEmail(email))}.json`;
}

function accountRevocationKey(accountId) {
  return `revoked/account/${sha256(accountId)}.json`;
}

function safeTokenEqual(actual, expectedHash) {
  const actualHash = sha256(actual);
  const actualBuffer = Buffer.from(actualHash);
  const expectedBuffer = Buffer.from(String(expectedHash || ""));
  return actualBuffer.length === expectedBuffer.length &&
    crypto.timingSafeEqual(actualBuffer, expectedBuffer);
}

async function saveAccountDeletionJob(event, job) {
  const store = accountDeletionStore(event);
  await store.setJSON(accountDeletionJobKey(job.jobId), job, {
    metadata: {
      status: job.status,
      accountHash: job.accountHash,
      updatedAt: job.updatedAt,
      expiresAt: job.expiresAt
    }
  });
  return job;
}

async function listBlobKeys(store, prefix) {
  const keys = [];
  for await (const page of store.list({ prefix, paginate: true })) {
    for (const blob of page.blobs || []) keys.push(blob.key);
  }
  return keys;
}

async function mapWithConcurrency(items, limit, task) {
  let cursor = 0;
  const workers = Array.from({ length: Math.min(limit, items.length) }, async () => {
    while (cursor < items.length) {
      const index = cursor++;
      await task(items[index], index);
    }
  });
  await Promise.all(workers);
}

async function deleteBlobPrefix(store, prefix) {
  const keys = await listBlobKeys(store, prefix);
  await mapWithConcurrency(keys, 24, (key) => store.delete(key));
  return keys.length;
}

async function deleteTvSessionsForAccount(event, accountId) {
  const store = tvSessionStores(event);
  const prefix = `account/${sha256(accountId)}/`;
  const keys = await listBlobKeys(store, prefix);
  await mapWithConcurrency(keys, 12, async (key) => {
    const reference = await getJSONOrNull(store, key);
    if (reference?.deviceCode && reference?.userCode && reference?.expiresAt) {
      await deleteTvSession(event, {
        ...reference,
        userId: accountId
      });
    }
    await store.delete(key).catch(() => {});
  });
  return keys.length;
}

async function deleteUsageForAccount(event, accountId) {
  const store = snapshotStores(event).usage;
  const accountKey = privacyHash("usage-account", accountId);
  let deleted = 0;
  for (let daysAgo = 0; daysAgo <= 31; daysAgo++) {
    const date = new Date(Date.now() - daysAgo * 24 * 60 * 60 * 1000).toISOString().slice(0, 10);
    deleted += await deleteBlobPrefix(store, `date/${date}/account/${accountKey}/`);
  }
  // The date this account last asked for a live sync channel (_live.js).
  const liveTag = privacyHash("live-sync", accountId).slice(0, 32);
  await getStore("live-accounts").delete(liveTag).catch(() => {});
  await deleteBlobPrefix(getStore("remote-guests"), `${liveTag}/`);
  return deleted;
}

async function deletePremiumDataForAccount(event, email) {
  connectLambda(event);
  const normalizedEmail = normalizeEmail(email);
  const accountKey = privacyHash("premium-funnel-account", normalizedEmail);
  const funnelStore = getStore("premium-funnel");
  const trialEmailStore = getStore("premium-trial-emails");
  const entitlementStore = getStore("entitlements");
  let funnelEvents = 0;
  for (let daysAgo = 0; daysAgo <= 90; daysAgo++) {
    const date = new Date(Date.now() - daysAgo * 24 * 60 * 60 * 1000).toISOString().slice(0, 10);
    funnelEvents += await deleteBlobPrefix(funnelStore, `events/date/${date}/account/${accountKey}/`);
  }
  const trialEmailJobs = await deleteBlobPrefix(trialEmailStore, `jobs/${accountKey}/`);
  const emailHash = sha256(normalizedEmail);
  const entitlementRecord = await entitlementStore.get(`email/${emailHash}.json`, { type: "json" }).catch(() => null);
  const linkedEmail = normalizeEmail(entitlementRecord && entitlementRecord.linkedFrom);
  const entitlementKey = `email/${emailHash}.json`;
  const entitlementDeleted = await entitlementStore.delete(entitlementKey).then(() => 1).catch(() => 0);
  // Free the billing email this account had linked, or no later account can ever link it.
  if (linkedEmail && linkedEmail !== normalizedEmail) {
    const ownerKey = `link-owner/${sha256(linkedEmail)}`;
    const linkOwner = await entitlementStore.get(ownerKey, { type: "json" }).catch(() => null);
    if (linkOwner?.accountHash === emailHash) await entitlementStore.delete(ownerKey).catch(() => {});
  }
  // Member emails, invite codes and exit-survey answers (see _member-emails.js,
  // _referrals.js and premium-exit-survey.js; keys are derived the same way).
  const memberEmailStore = getStore("premium-member-emails");
  const memberKey = privacyHash("premium-member-email", normalizedEmail);
  let memberEmailJobs = await deleteBlobPrefix(memberEmailStore, `jobs/${memberKey}/`);
  // Pass reminders for a linked account are queued under its billing email.
  if (linkedEmail && linkedEmail !== normalizedEmail) memberEmailJobs += await deleteBlobPrefix(memberEmailStore, `jobs/${privacyHash("premium-member-email", linkedEmail)}/`);
  await memberEmailStore.delete(`optout/${memberKey}.json`).catch(() => {});
  const referralStore = getStore("premium-referrals");
  const owner = await referralStore.get(`owner/${emailHash}.json`, { type: "json" }).catch(() => null);
  if (owner?.code) await referralStore.delete(`code/${owner.code}.json`).catch(() => {});
  await referralStore.delete(`owner/${emailHash}.json`).catch(() => {});
  await referralStore.delete(`referred/${emailHash}.json`).catch(() => {});
  const surveyStore = getStore("premium-exit-survey");
  const surveyKey = privacyHash("premium-exit-survey", normalizedEmail);
  for (let monthsAgo = 0; monthsAgo < 24; monthsAgo++) {
    const month = new Date(Date.UTC(new Date().getUTCFullYear(), new Date().getUTCMonth() - monthsAgo, 1)).toISOString().slice(0, 7);
    await surveyStore.delete(`responses/${month}/${surveyKey}.json`).catch(() => {});
  }
  return { funnelEvents, trialEmailJobs, entitlementDeleted, memberEmailJobs };
}

async function deleteReferencedAuthRecords(store, prefix) {
  const references = await listBlobKeys(store, prefix);
  await mapWithConcurrency(references, 16, async (key) => {
    const reference = await getJSONOrNull(store, key);
    const targetKey = reference?.targetKey || reference?.refreshKey || reference?.tokenKey;
    await Promise.all([
      targetKey ? store.delete(targetKey).catch(() => {}) : Promise.resolve(),
      store.delete(key).catch(() => {})
    ]);
  });
  return references.length;
}

async function deleteAuthRecordsForAccount(event, accountId) {
  const store = authStores(event);
  const [setupTokens, legacySetupTokens, refreshTokens] = await Promise.all([
    deleteBlobPrefix(store, passwordSetupPrefixForAccount(accountId)),
    deleteReferencedAuthRecords(store, legacyPasswordSetupReferencePrefix(accountId)),
    deleteReferencedAuthRecords(store, refreshAccountPrefix(accountId))
  ]);
  return {
    passwordSetupTokens: setupTokens + legacySetupTokens,
    refreshTokens
  };
}

async function deleteDatabaseAccount(email, accountId) {
  const connectionString = process.env.NETLIFY_DB_URL ||
    process.env.NETLIFY_DATABASE_URL ||
    process.env.DATABASE_URL;
  if (!connectionString) return { skipped: true, deleted: 0 };

  const client = await getPool().connect();
  try {
    await client.query("BEGIN");
    const rows = await client.query(
      `DELETE FROM public.legacy_supabase_rows
        WHERE supabase_user_id::text = $1`,
      [String(accountId)]
    );
    const snapshots = await client.query(
      `DELETE FROM public.legacy_supabase_snapshots
        WHERE supabase_user_id::text = $1 OR email_normalized = $2`,
      [String(accountId), normalizeEmail(email)]
    );
    const users = await client.query(
      `DELETE FROM public.legacy_supabase_users
        WHERE supabase_user_id::text = $1 OR email_normalized = $2`,
      [String(accountId), normalizeEmail(email)]
    );
    const accounts = await client.query(
      `DELETE FROM public.arvio_accounts
        WHERE supabase_user_id::text = $1 OR email_normalized = $2`,
      [String(accountId), normalizeEmail(email)]
    );
    await client.query("COMMIT");
    return {
      skipped: false,
      deleted: rows.rowCount + snapshots.rowCount + users.rowCount + accounts.rowCount
    };
  } catch (error) {
    await client.query("ROLLBACK").catch(() => {});
    throw error;
  } finally {
    client.release();
  }
}

async function revokeAuthAccount(event, email, accountId) {
  const store = authStores(event);
  const key = accountKeyForEmail(email);
  const account = await getJSONOrNull(store, key);
  if (account && String(account.accountId) !== String(accountId)) {
    const error = new Error("Account identity changed while deletion was queued");
    error.statusCode = 409;
    throw error;
  }
  const revokedAt = new Date();
  await accountDeletionStore(event).setJSON(accountRevocationKey(accountId), {
    accountHash: sha256(accountId),
    revokedAt: revokedAt.toISOString(),
    expiresAt: new Date(revokedAt.getTime() + ACCOUNT_DELETE_JOB_TTL_MS).toISOString()
  }, {
    metadata: {
      revokedAt: revokedAt.toISOString(),
      expiresAt: new Date(revokedAt.getTime() + ACCOUNT_DELETE_JOB_TTL_MS).toISOString()
    }
  });
  if (account) await store.delete(key);
  return !!account;
}

async function purgeAccountData(event, email, accountId) {
  const stores = snapshotStores(event);
  const identity = { email, supabaseUserId: accountId };
  const keys = snapshotKeys(identity);

  const [events, authRecords, tvSessions, usageEvents, premiumData, database] = await Promise.all([
    deleteBlobPrefix(stores.events, `supabase/${accountId}/`),
    deleteAuthRecordsForAccount(event, accountId),
    deleteTvSessionsForAccount(event, accountId),
    deleteUsageForAccount(event, accountId),
    deletePremiumDataForAccount(event, email),
    deleteDatabaseAccount(email, accountId)
  ]);

  const fixedKeys = [
    [stores.account, keys.supabase],
    [stores.account, keys.email],
    [stores.legacy, keys.supabase],
    [stores.legacy, keys.email]
  ];
  // A failed delete fails the job, which retries: "complete" must mean the copies are gone.
  await Promise.all(fixedKeys.map(([store, key]) => store.delete(key)));

  return {
    syncSnapshots: fixedKeys.length,
    syncEvents: events,
    passwordSetupTokens: authRecords.passwordSetupTokens,
    refreshTokens: authRecords.refreshTokens,
    tvSessions,
    usageEvents,
    premiumFunnelEvents: premiumData.funnelEvents,
    premiumTrialEmailJobs: premiumData.trialEmailJobs,
    premiumEntitlements: premiumData.entitlementDeleted,
    databaseRows: database.deleted,
    databaseSkipped: database.skipped
  };
}

function functionOrigin(event) {
  const candidate = event?.rawUrl || process.env.URL || process.env.DEPLOY_PRIME_URL || process.env.SITE_URL;
  if (!candidate) throw new Error("Function origin is unavailable");
  return new URL(candidate).origin;
}

async function triggerAccountDeletionWorker(event, jobId, workerToken) {
  const response = await fetch(`${functionOrigin(event)}/.netlify/functions/account-delete-worker-background`, {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify({ job_id: jobId, worker_token: workerToken })
  });
  if (!response.ok && response.status !== 202) {
    throw new Error(`Deletion worker could not start (${response.status})`);
  }
}

async function handleAccountDeleteStart(event) {
  const preflight = options(event);
  if (preflight) return preflight;
  const wrongMethod = methodGuard(event, ["POST"]);
  if (wrongMethod) return wrongMethod;

  try {
    assertAppRequest(event);
    const identity = await resolveIdentity(event);
    const body = parseBody(event);
    if (String(body.confirmation || "") !== "DELETE") {
      return json(400, { error: "Type DELETE to confirm permanent account deletion" });
    }
    const tokenAge = Math.floor(Date.now() / 1000) - Number(identity.issuedAt || 0);
    if (!identity.issuedAt || tokenAge < 0 || tokenAge > ACCOUNT_DELETE_REAUTH_SECONDS) {
      return json(401, { error: "Sign in again before deleting your account" });
    }

    const store = accountDeletionStore(event);
    const pointerKey = accountDeletionPointerKey(identity.supabaseUserId);
    const pointer = await getJSONOrNull(store, pointerKey);
    if (pointer?.jobId) {
      const activeJob = await getJSONOrNull(store, accountDeletionJobKey(pointer.jobId));
      if (activeJob && ["queued", "running"].includes(activeJob.status)) {
        return json(409, { error: "Account deletion is already in progress" });
      }
    }

    const now = new Date();
    const jobId = randomToken(24);
    const receiptToken = randomToken(32);
    const workerToken = randomToken(32);
    const job = {
      jobId,
      status: "queued",
      accountId: identity.supabaseUserId,
      accountHash: sha256(identity.supabaseUserId),
      email: identity.email,
      emailHash: sha256(identity.email),
      receiptTokenHash: sha256(receiptToken),
      workerToken,
      workerTokenHash: sha256(workerToken),
      attempts: 0,
      createdAt: now.toISOString(),
      updatedAt: now.toISOString(),
      expiresAt: new Date(now.getTime() + ACCOUNT_DELETE_JOB_TTL_MS).toISOString()
    };
    await saveAccountDeletionJob(event, job);
    await Promise.all([
      store.setJSON(pointerKey, { jobId, status: "queued" }),
      store.setJSON(accountDeletionEmailPointerKey(identity.email), {
        jobId,
        accountHash: job.accountHash,
        status: "queued"
      })
    ]);

    try {
      await triggerAccountDeletionWorker(event, jobId, workerToken);
    } catch (error) {
      await saveAccountDeletionJob(event, {
        ...job,
        status: "failed",
        error: publicError(error, "Deletion worker could not start"),
        updatedAt: new Date().toISOString()
      });
      throw error;
    }

    return json(202, {
      ok: true,
      status: "queued",
      job_id: jobId,
      receipt_token: receiptToken
    });
  } catch (error) {
    return handlerError(event, error, "Account deletion could not start");
  }
}

async function handleAccountDeleteStatus(event) {
  const preflight = options(event);
  if (preflight) return preflight;
  const wrongMethod = methodGuard(event, ["POST"]);
  if (wrongMethod) return wrongMethod;

  try {
    assertAppRequest(event);
    const body = parseBody(event);
    const jobId = String(body.job_id || "").trim();
    const receiptToken = String(body.receipt_token || "").trim();
    if (!jobId || !receiptToken) return json(400, { error: "Missing deletion receipt" });
    const store = accountDeletionStore(event);
    let job = await getJSONOrNull(store, accountDeletionJobKey(jobId));
    if (!job || !safeTokenEqual(receiptToken, job.receiptTokenHash)) {
      return json(404, { error: "Deletion receipt not found" });
    }
    if (job.status === "failed" && job.workerToken && Number(job.restartCount || 0) < 2) {
      const retryJob = {
        ...job,
        status: "queued",
        attempts: 0,
        restartCount: Number(job.restartCount || 0) + 1,
        error: null,
        updatedAt: new Date().toISOString()
      };
      try {
        job = await saveAccountDeletionJob(event, retryJob);
        await triggerAccountDeletionWorker(event, job.jobId, job.workerToken);
      } catch (error) {
        job = await saveAccountDeletionJob(event, {
          ...retryJob,
          status: "failed",
          error: publicError(error, "Deletion retry could not start"),
          updatedAt: new Date().toISOString()
        });
      }
    }
    return json(200, {
      ok: job.status === "complete",
      status: job.status,
      started_at: job.startedAt || job.createdAt,
      completed_at: job.completedAt || null,
      email_sent: job.emailSent ?? null,
      error: job.status === "failed" ? (job.error || "Deletion failed") : null
    });
  } catch (error) {
    return handlerError(event, error, "Deletion status could not be loaded");
  }
}

async function runAccountDeletionJob(event, jobId, workerToken) {
  const store = accountDeletionStore(event);
  let job = await getJSONOrNull(store, accountDeletionJobKey(jobId));
  if (!job || !safeTokenEqual(workerToken, job.workerTokenHash)) {
    const error = new Error("Invalid deletion worker token");
    error.statusCode = 401;
    throw error;
  }
  if (job.status === "complete") return job;

  for (let attempt = Number(job.attempts || 0) + 1; attempt <= 3; attempt++) {
    job = await saveAccountDeletionJob(event, {
      ...job,
      status: "running",
      attempts: attempt,
      startedAt: job.startedAt || new Date().toISOString(),
      updatedAt: new Date().toISOString(),
      error: null
    });
    try {
      const authRevokedInitially = await revokeAuthAccount(event, job.email, job.accountId);
      const firstPass = await purgeAccountData(event, job.email, job.accountId);
      await new Promise((resolve) => setTimeout(resolve, ACCOUNT_DELETE_PROPAGATION_WAIT_MS));
      const authRevokedAfterPropagation = await revokeAuthAccount(event, job.email, job.accountId);
      const deleted = await purgeAccountData(event, job.email, job.accountId);
      let emailResult = null;
      let emailError = null;
      try {
        emailResult = await sendAccountDeletionConfirmation(job.email);
      } catch (error) {
        emailError = publicError(error, "Confirmation email failed");
      }

      const completedAt = new Date().toISOString();
      const completed = await saveAccountDeletionJob(event, {
        jobId: job.jobId,
        status: "complete",
        accountHash: job.accountHash,
        emailHash: job.emailHash,
        receiptTokenHash: job.receiptTokenHash,
        attempts: attempt,
        authRevoked: authRevokedInitially || authRevokedAfterPropagation,
        deleted: {
          ...deleted,
          firstPass
        },
        emailSent: !!emailResult,
        emailProvider: emailResult?.provider || null,
        emailError,
        createdAt: job.createdAt,
        startedAt: job.startedAt,
        completedAt,
        updatedAt: completedAt,
        expiresAt: job.expiresAt
      });
      await Promise.all([
        store.delete(accountDeletionPointerKey(job.accountId)).catch(() => {}),
        store.delete(accountDeletionEmailPointerKey(job.email)).catch(() => {})
      ]);
      return completed;
    } catch (error) {
      job = await saveAccountDeletionJob(event, {
        ...job,
        status: attempt < 3 ? "retrying" : "failed",
        error: publicError(error, "Account deletion failed"),
        updatedAt: new Date().toISOString()
      });
      if (attempt < 3) {
        await new Promise((resolve) => setTimeout(resolve, attempt * 750));
      }
    }
  }
  return job;
}

async function handleRetentionCleanup(event) {
  const now = new Date();
  const currentHour = now.toISOString().slice(0, 13).replace(/[-T:]/g, "");
  const tvStore = tvSessionStores(event);
  const discordStore = discordSessionStore(event);
  const authStore = authStores(event);
  const deletionStore = accountDeletionStore(event);

  const tvExpiryKeys = (await listBlobKeys(tvStore, "expiry/"))
    .filter((key) => String(key.split("/")[1] || "") < currentHour);
  await mapWithConcurrency(tvExpiryKeys, 16, async (key) => {
    const reference = await getJSONOrNull(tvStore, key);
    const session = reference?.deviceCode
      ? await loadTvSessionByDevice(event, reference.deviceCode)
      : null;
    if (session) {
      await deleteTvSession(event, session);
      return;
    }
    await Promise.all([
      reference?.deviceCode
        ? tvStore.delete(`device/${reference.deviceCode}.json`).catch(() => {})
        : Promise.resolve(),
      reference?.userCode
        ? tvStore.delete(`code/${String(reference.userCode).toUpperCase()}.json`).catch(() => {})
        : Promise.resolve(),
      tvStore.delete(key).catch(() => {})
    ]);
  });

  const discordExpiryKeys = (await listBlobKeys(discordStore, "expiry/"))
    .filter((key) => String(key.split("/")[1] || "") < currentHour);
  await mapWithConcurrency(discordExpiryKeys, 16, async (key) => {
    const reference = await getJSONOrNull(discordStore, key);
    await Promise.all([
      reference?.deviceKey ? discordStore.delete(reference.deviceKey).catch(() => {}) : Promise.resolve(),
      discordStore.delete(key).catch(() => {})
    ]);
  });

  const passwordExpiryKeys = (await listBlobKeys(authStore, "password-setup-expiry/"))
    .filter((key) => String(key.split("/")[1] || "") < currentHour);
  await mapWithConcurrency(passwordExpiryKeys, 16, async (key) => {
    const reference = await getJSONOrNull(authStore, key);
    await Promise.all([
      reference?.tokenKey ? authStore.delete(reference.tokenKey).catch(() => {}) : Promise.resolve(),
      authStore.delete(key).catch(() => {})
    ]);
  });

  await mapWithConcurrency(await listBlobKeys(authStore, "signup-pending/"), 16, async (key) => {
    const pending = await getJSONOrNull(authStore, key);
    if (pending && !(Date.parse(pending.expiresAt || "") > now.getTime())) await authStore.delete(key).catch(() => {});
  });

  // Links of the cloud remote (_remote.js) that have ended; each names its owner's account.
  const guestStore = getStore("remote-guests");
  await mapWithConcurrency(await listBlobKeys(guestStore, ""), 16, async (key) => {
    const guest = await getJSONOrNull(guestStore, key);
    if (guest && !(Date.parse(guest.expiresAt || "") > now.getTime())) await guestStore.delete(key).catch(() => {});
  });

  const jobKeys = await listBlobKeys(deletionStore, "jobs/");
  let deletionJobs = 0;
  await mapWithConcurrency(jobKeys, 12, async (key) => {
    const job = await getJSONOrNull(deletionStore, key);
    if (!job?.expiresAt || Date.parse(job.expiresAt) > now.getTime()) return;
    await Promise.all([
      deletionStore.delete(key).catch(() => {}),
      job.accountId
        ? deletionStore.delete(accountDeletionPointerKey(job.accountId)).catch(() => {})
        : Promise.resolve(),
      job.email
        ? deletionStore.delete(accountDeletionEmailPointerKey(job.email)).catch(() => {})
        : Promise.resolve()
    ]);
    deletionJobs++;
  });

  const revocationKeys = await listBlobKeys(deletionStore, "revoked/account/");
  let revocations = 0;
  await mapWithConcurrency(revocationKeys, 12, async (key) => {
    const record = await getJSONOrNull(deletionStore, key);
    if (!record?.expiresAt || Date.parse(record.expiresAt) > now.getTime()) return;
    await deletionStore.delete(key).catch(() => {});
    revocations++;
  });

  // Every day past the limit, not only the one that just crossed it: a run that failed or was
  // skipped would otherwise leave its day behind for good.
  const usageCutoff = new Date(now.getTime() - 31 * 24 * 60 * 60 * 1000).toISOString().slice(0, 10);
  const usageStore = snapshotStores(event).usage;
  const usageDays = (await usageStore.list({ prefix: "date/", directories: true })).directories || [];
  let usageEvents = 0;
  for (const day of usageDays) {
    const date = day.split("/")[1] || "";
    if (/^\d{4}-\d{2}-\d{2}$/.test(date) && date <= usageCutoff) usageEvents += await deleteBlobPrefix(usageStore, `date/${date}/`);
  }

  // Windows of one minute; a few still running start again.
  await deleteBlobPrefix(getStore("auth-rate-limits"), "ip/");

  return json(200, {
    ok: true,
    tv_sessions: tvExpiryKeys.length,
    discord_sessions: discordExpiryKeys.length,
    password_setup_tokens: passwordExpiryKeys.length,
    deletion_jobs: deletionJobs,
    revocations,
    usage_events: usageEvents
  });
}

module.exports = {
  connectWithStrongReads,
  getJSONOrNull,
  getPool,
  json,
  options,
  parseBody,
  assertAppRequest,
  appRequestKeyStatus,
  payloadMetrics,
  isExistingSnapshotRicher,
  applyAddonWipeGuard,
  resolveIdentity,
  getOrCreateAccount,
  claimLegacySnapshotIfNeeded,
  normalizeEmail,
  sha256,
  privacyHash,
  snapshotStores,
  snapshotKeys,
  loadSnapshotFromBlobs,
  loadSnapshotForUpdate,
  loadSnapshotRevision,
  saveSnapshotToBlobs,
  listBlobKeys,
  deleteBlobPrefix,
  handleAccountDeleteStart,
  handleAccountDeleteStatus,
  runAccountDeletionJob,
  handleRetentionCleanup,
  handleAuthLogin,
  handleAuthPasswordStart,
  handleAuthPasswordComplete,
  handleAuthRefresh,
  handleCloudAuthEmail,
  handleSignupConfirm,
  handleCloudAuthReset,
  handleTmdbProxy,
  handleTraktProxy,
  handleSimklProxy,
  handleTvAuthApprove,
  handleTvAuthComplete,
  handleTvAuthStart,
  handleTvAuthStatus,
  handleDiscordAuthStart,
  handleDiscordAuthStatus,
  handleDiscordAuthCallback,
  sendTransactionalEmail,
  _test: {
    signArvioAccessToken,
    signArvioRefreshToken,
    verifyArvioAccessToken,
    verifyArvioRefreshToken,
    passwordSetupKeyForToken,
    passwordSetupPrefixForAccount,
    safeTokenEqual,
    isAllowedSimklRequest,
    consumeSimklRateLimit,
    validDiscordDeviceCode,
    validDiscordClientId,
    validPkceChallenge
  }
};
