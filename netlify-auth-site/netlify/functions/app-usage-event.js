const {
  json,
  options,
  parseBody,
  appRequestKeyStatus,
  snapshotStores,
  privacyHash,
  sha256
} = require("./_backend");

// Daily anonymous "app_open" check-in from the Android/TV app.
//
// This endpoint deliberately does not reject requests whose app key does not
// match APP_ANON_KEY. Many shipped builds carry a different key, and the
// rejection used to surface as HTTP 500 ("Unauthorized"). Those devices then
// retried on every app open and were never counted. The key is public in every
// APK anyway, so it never protected this endpoint; we record its status for
// diagnostics instead.
const MAX_METADATA_BYTES = 2048;

function shortString(value, max) {
  if (value === undefined || value === null || value === "") return null;
  return String(value).slice(0, max);
}

function safeMetadata(value) {
  if (!value || typeof value !== "object" || Array.isArray(value)) return {};
  try {
    return JSON.stringify(value).length <= MAX_METADATA_BYTES ? value : {};
  } catch {
    return {};
  }
}

exports.handler = async (event) => {
  const cors = options(event);
  if (cors) return cors;
  if (event.httpMethod !== "POST") {
    return json(405, { error: "method_not_allowed" });
  }

  let body;
  try {
    body = parseBody(event);
  } catch {
    return json(400, { error: "invalid_json" });
  }
  if (!body || typeof body !== "object" || Array.isArray(body)) {
    return json(400, { error: "invalid_body" });
  }

  const installId = String(body.install_id || "").slice(0, 160);
  if (!installId) return json(400, { error: "missing_install_id" });

  try {
    const appKeyStatus = appRequestKeyStatus(event);
    const stores = snapshotStores(event);
    const eventName = String(body.event_name || "app_open").slice(0, 80);
    const email = String(body.email || "").trim().toLowerCase();
    const supabaseUserId = String(body.user_id || "").trim();
    const profileId = String(body.profile_id || "").trim();
    const date = new Date().toISOString().slice(0, 10);
    const accountIdentity = supabaseUserId || email;
    const accountKey = accountIdentity ? privacyHash("usage-account", accountIdentity) : "";
    const installKey = privacyHash("usage-install", installId);
    const profileKey = profileId ? privacyHash("usage-profile", profileId) : null;
    const ownerPath = accountKey ? `account/${accountKey}` : "anonymous";
    const key = `date/${date}/${ownerPath}/${sha256(`${installKey}:${eventName}`)}.json`;
    const existing = await stores.usage.get(key, { type: "json", consistency: "strong" }).catch(() => null);
    await stores.usage.setJSON(key, {
      date,
      eventName,
      installKey,
      accountKey: accountKey || null,
      profileKey,
      platform: shortString(body.platform, 40),
      deviceType: shortString(body.device_type, 40),
      appVersion: shortString(body.app_version, 40),
      appVersionCode: shortString(body.app_version_code, 20),
      distribution: shortString(body.distribution, 40),
      appKeyStatus,
      metadata: safeMetadata(body.metadata),
      count: Number(existing?.count || 0) + 1,
      updatedAt: new Date().toISOString()
    });

    return json(200, { ok: true });
  } catch (error) {
    console.error("app-usage-event failed", error);
    return json(Number(error?.statusCode) || 500, { error: "usage_event_failed" });
  }
};
