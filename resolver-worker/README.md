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

## Video

ARVIO's own Worker passes no video on (`MEDIA_RELAY = "off"`): films and channels go straight from their host to the browser, with the [ARVIO Browser Helper](../browser-extension/README.md) where a web page can't reach them. `play.arvio.tv` is a small page without https with one player on it, for `http://` streams in a browser without the helper. It never sees the address it plays.

On your own Worker you can keep the relay: leave `MEDIA_RELAY` out, take out the `play.arvio.tv` route, and build the web app with `NEXT_PUBLIC_ARVIO_MEDIA_RELAY=true`.

## Premium-only media relay (optional)

With the relay on, `/media` passes video on for ARVIO Web. To serve it only to ARVIO Premium members, give the Worker the same secret as the auth site's `STREAM_TICKET_SECRET` (32+ random characters):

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

## Reviews

The reviews on the details page of the apps (`src/reviews.ts`). Public, no account needed, limited per IP address by `REVIEWS_LIMIT` in `wrangler.toml`.

| Request | Result |
| --- | --- |
| `GET /reviews/movie/tt0111161?lang=nl` | `summary`, `points`, `reviews`, `pending` |
| `GET /reviews/show/tt0903747?lang=nl` | the same for a series |
| `GET /reviews/show/tt0903747/1/1?lang=nl` | the same for one episode |

Reviews come from Trakt, most liked first, and from TMDB when Trakt has fewer than three. `text` can hold `[spoiler]...[/spoiler]`, which the app hides until the person asks for it. `pending: true` means there is something to translate: the app asks again with `&translate=1` once the reviews are on screen. Claude Haiku 5.5 translates them once per title and language, and the result is kept in KV for everyone. `REVIEWS_MONTHLY_BUDGET_USD` caps what that may cost per month; past it, or without `ANTHROPIC_API_KEY`, reviews stay in their own language. `TRAKT_CLIENT_ID` and `TMDB_API_KEY` are needed for the reviews themselves.

## Assistant (optional)

Settings, Assistant in the apps, included with ARVIO Premium: a member writes which catalog they want or how Live TV should look, and the Worker (`src/assistant.ts`) turns that into a proposal with Claude Haiku 5.5. It changes nothing itself: the app shows the proposal and makes the change after a tap. The same stream ticket as for AI subtitles is needed.

| Route | Body | Reply |
| --- | --- | --- |
| `GET /ai/assistant` | none | `available`, `used`, `limit`, `resetsAt` |
| `POST /ai/assistant` | `message`, `locale`, `turns`, `catalogs`, `playlists`, `groups` and, after a `lookup`, `channels` | `reply`, `memo`, `catalogs`, `changes`, `lookup`, plus the count |

Without Premium the assistant runs on the person's own AI key, the one they saved for AI subtitles. The app calls their provider itself, so the key never reaches this Worker. `POST /ai/assistant/own` takes the same body and answers with `system` and `user`, the question for their model; the same body plus `answer` (what the model wrote) gives the normal reply without a count. It needs `TMDB_API_KEY` but no account and no `ANTHROPIC_API_KEY`, and is limited per IP address by the `ASSISTANT_OWN_LIMIT` rate limit in `wrangler.toml`.

Catalogs come back as an ordinary TMDB `sourceRef` (`src/assistantCatalogs.ts`), looked up on TMDB and, to sort by rating, on the ratings service the apps already use. The Worker sees names only, each under a short reference: no playlist addresses, logins or provider ids. Nothing of it is stored or logged, only the counts.

Errors: 401 no Premium, 429 allowance used up, 400/413 bad or too large request, 422 unreadable `answer`, 502 Claude failed (not counted), 503 switched off or this month's budget spent.

- `ASSISTANT_MONTHLY_REQUESTS` is the allowance per account and calendar month (UTC).
- `ASSISTANT_MONTHLY_BUDGET_USD` caps what all accounts together may cost in a month.
- `ASSISTANT_IMDB_LOOKUPS` (default 100) is how many titles one catalog may look up to sort by rating. Each lookup is a subrequest, so a Worker on Cloudflare's free plan needs a lower number.

```bash
npx wrangler secret put ANTHROPIC_API_KEY
```

Use a key from its own Console workspace with a monthly spend limit. A key for the whole organization works too: the Worker then looks up the default workspace and runs there. Without the secret the route answers 503 and the apps say the assistant isn't available.
