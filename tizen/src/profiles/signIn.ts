// Signing in to ARVIO Cloud on a TV: a code (and its QR code) that is approved on a phone, or the
// email address and password. The same endpoints as Android's TvDeviceAuthRepository.
import { SESSION_KEY, decodeJwtPayload } from "@/lib/auth";
import { config } from "@/lib/config";
import { saveStored } from "@/lib/storage";
import { authClient } from "@/lib/store";
import { resetDifferentAccount } from "@/lib/store/profiles";
import type { StoreCore } from "@/lib/store/core";
import type { AuthSession } from "@/lib/types";

export interface Pairing { userCode: string; deviceCode: string; url: string; expiresAt: number; every: number }
export type PairingStatus = { status: "pending" | "approved" | "expired" | "error"; accessToken?: string; refreshToken?: string; email?: string; message?: string };
type Reply = Record<string, unknown>;
const text = (value: unknown) => typeof value === "string" && value.trim() ? value : undefined;

async function post(name: string, body: Reply): Promise<{ status: number; ok: boolean; json: Reply }> {
  const response = await fetch(`${config.netlifyBackendUrl.replace(/\/+$/, "")}/${name}`, {
    method: "POST",
    headers: { "content-type": "application/json", apikey: config.appAnonKey, Authorization: `Bearer ${config.appAnonKey}` },
    body: JSON.stringify(body)
  });
  return { status: response.status, ok: response.ok, json: await response.json().catch(() => ({})) as Reply };
}
const problem = (json: Reply, fallback: string) => new Error(text(json.error) ?? text(json.message) ?? text(json.error_description) ?? fallback);

export async function startPairing(): Promise<Pairing> {
  const { ok, json } = await post("tv-auth-start", {});
  const userCode = text(json.user_code), deviceCode = text(json.device_code);
  if (!ok || !userCode || !deviceCode) throw problem(json, "Failed to start cloud login");
  return {
    userCode, deviceCode,
    url: text(json.verification_url) ?? text(json.verification_uri) ?? `https://auth.arvio.tv/?code=${encodeURIComponent(userCode)}`,
    expiresAt: Date.now() + Math.min(600, Number(json.expires_in) || 600) * 1000,
    every: Math.min(3000, Math.max(500, (Number(json.interval) || 3) * 1000))
  };
}

/** Null when the answer could not be read; asking again may work. */
export async function pairingStatus(deviceCode: string): Promise<PairingStatus | null> {
  try {
    let reply = await post("tv-auth-status", { device_code: deviceCode });
    if (reply.status === 404) reply = await post("tv-auth-poll", { device_code: deviceCode });
    if (!reply.ok) return null;
    const { json } = reply, status = String(json.status ?? "").toLowerCase();
    return {
      status: status === "pending" || status === "approved" || status === "expired" ? status : "error",
      accessToken: text(json.access_token), refreshToken: text(json.refresh_token), email: text(json.email), message: text(json.message)
    };
  } catch { return null; }
}

export function sessionOf(accessToken: string, refreshToken: string, email = ""): AuthSession {
  const payload = decodeJwtPayload(accessToken);
  return {
    accessToken, refreshToken, userId: (payload.sub as string | undefined) ?? "", email: typeof payload.email === "string" ? payload.email : email,
    expiresAt: typeof payload.exp === "number" ? payload.exp * 1000 : Date.now() + 3_600_000, provider: payload.iss === "arvio-netlify" ? "netlify" : "supabase"
  };
}

export const store = () => (globalThis as unknown as { arvioStore: StoreCore }).arvioStore;
const cloud = globalThis as { arvioRestoreFailed?: boolean };
/** The last time the profiles were read from the account, that failed. */
export const restoreFailed = () => cloud.arvioRestoreFailed === true;

/** Waits until the account's profiles are here. False when they could not be read. */
export async function restored(ms = 32_000): Promise<boolean> {
  for (const end = Date.now() + ms; Date.now() < end;) {
    if (store().cloudProfilesHydrated) return !restoreFailed();
    await new Promise((resolve) => window.setTimeout(resolve, 100));
  }
  return false;
}

/** Uses a session on this TV and reads the account's profiles. */
export async function adoptSession(session: AuthSession): Promise<boolean> {
  cloud.arvioRestoreFailed = false;
  resetDifferentAccount(store(), session.email);
  saveStored(SESSION_KEY, session);
  authClient.session = session;
  store().setCloudProfilesHydrated(false);
  store().setAuth({ ...session });
  await new Promise((resolve) => window.setTimeout(resolve, 100));
  return restored();
}

// What Android's AuthEmailValidator accepts.
const EMAIL = /^[A-Z0-9._%+-]+@[A-Z0-9.-]+\.[A-Z]{2,63}$/i;
const BLOCKED = new Set("example.com example.net example.org invalid localhost mailinator.com guerrillamail.com guerrillamail.net 10minutemail.com tempmail.com temp-mail.org yopmail.com trashmail.com trashmail.at trashmail.io sharklasers.com throwam.com dispostable.com mailnull.com spamgourmet.com discard.email fakeinbox.com spamherelots.com maildrop.cc".split(" "));
/** What is wrong with an email address, or null. A new account needs a real one. */
export function emailProblem(email: string, creating: boolean): string | null {
  const address = email.trim().toLowerCase(), domain = address.split("@")[1] ?? "";
  if (!address) return "Email is required";
  if (address.length > 254 || !EMAIL.test(address) || domain.split(".").some((part) => !part)) return "Enter a valid email address";
  return creating && (BLOCKED.has(domain) || /\.(invalid|test|local)$/.test(domain)) ? "Use a real email address" : null;
}
