# ARVIO Resolver Worker

Cloudflare Worker used by ARVIO Web for server-side addon stream discovery and subtitle normalization.

It is intentionally lightweight:

- Resolves Stremio-compatible addon `/stream/{type}/{id}.json` endpoints from Cloudflare instead of the browser.
- Streams source results back as NDJSON so the source picker can show fast addons first.
- Adds browser/iOS playability hints for HLS/MP4 versus Android-only containers/codecs.
- Converts remote SRT subtitles to WebVTT through `/subtitle`.
- Uses optional KV short-cache to reduce repeated addon calls.

This is not a full transcoder. It improves addon discovery, CORS, subtitle loading, and direct HLS/MP4 playback. MKV, unsupported audio, torrent `infoHash` streams without direct URLs, and encrypted/host-blocked streams still require an external player or a real transcoding service.

## Setup

1. Install dependencies:

   ```bash
   npm install
   ```

2. Review `wrangler.toml`. It already contains the Worker name, entrypoint, allowed origins, and timeout defaults.

3. Create a KV namespace:

   ```bash
   npx wrangler kv namespace create RESOLVER_KV
   ```

4. Put the returned namespace id into `wrangler.toml` by uncommenting the KV block:

   ```toml
   [[kv_namespaces]]
   binding = "RESOLVER_KV"
   id = "your_namespace_id"
   ```

5. Deploy:

   ```bash
   npm run deploy
   ```

6. Add a Cloudflare route or custom domain, for example:

   ```text
   resolve.arvio.tv/*
   ```

7. Set the web app environment variable:

   ```text
   NEXT_PUBLIC_ARVIO_RESOLVER_URL=https://resolve.arvio.tv
   ```

## Cloudflare Permissions Needed

Create a scoped Cloudflare API token instead of using a global API key:

- Account: Workers Scripts Edit
- Account: Workers KV Storage Edit
- Account: Account Settings Read
- Zone: DNS Edit, only if Codex should configure `resolve.arvio.tv`
- Zone: Zone Read

If an old global API key was pasted into chat or logs, rotate it in Cloudflare before deploying.

## Local Dev

```bash
npm run dev
```

Then set the web app to:

```text
NEXT_PUBLIC_ARVIO_RESOLVER_URL=http://localhost:8787
```

The web app falls back to direct browser addon lookups if the resolver is not configured or unavailable.

## Premium-only media relay (optional)

`/media` relays video for ARVIO Web. To serve it only to ARVIO Premium members, give the Worker the same secret as the auth site's `STREAM_TICKET_SECRET` (32+ random characters):

```bash
npx wrangler secret put STREAM_TICKET_SECRET
```

ARVIO Web then fetches a short-lived signed ticket from the auth site (`/stream-ticket`, Premium accounts only) and adds it to `/media` URLs as `t`; playlists rewritten by the Worker carry it to every segment. Without the secret the relay behaves as before. Deploy order: auth site and web app first, then set the secret on the Worker.

## AI subtitles for ARVIO Premium (optional)

The Android app can translate subtitles and Live TV speech for ARVIO Premium accounts without a key on the device. The Worker checks the account's stream ticket (`/stream-ticket` on the auth site, sent as `Authorization: Bearer`), counts the lines and asks Gemini.

| Route | Body | Reply |
| --- | --- | --- |
| `GET /ai/subtitles` | none | `available`, `used`, `limit`, `resetsAt` |
| `POST /ai/subtitles` | `language`, `lines` (at most 40) | `text`: the model's reply, plus the count |
| `POST /ai/live` | `language`, `context`, `audio` (base64 WAV, 16 kHz mono, at most 8 s) | same |

Errors: 401 no valid ticket, 429 allowance used up, 502 Gemini failed (not counted), 503 switched off or out of Gemini quota.

- `AI_SUBTITLE_MONTHLY_LINES` in `wrangler.toml` is the allowance per account and calendar month (UTC). A Live TV segment counts as 4 lines. Tickets of accounts on a regional price get half.
- The count per account lives in the `AiUsage` Durable Object and is deleted 40 days after its last use. Subtitle text and audio are never stored or logged.
- Without the secret below the routes answer 503 and the app falls back to the user's own key.

```bash
npx wrangler secret put GEMINI_API_KEY
```

Set a monthly spend cap on the key's project in Google AI Studio as well: it bounds the bill if anything here goes wrong. Run `npm test` for the request, limit and ticket tests.
