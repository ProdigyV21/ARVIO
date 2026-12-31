# ARVIO Browser Helper

A small extension for Chrome, Edge and other Chromium browsers on a computer. With it, web.arvio.tv
plays what a web page may not open by itself, without a server in between:

- video on an `http://` address (a secure page may not load it),
- hosts that don't allow other websites to read them (CORS),
- hosts that only answer with a certain `Referer`, `Origin`, `User-Agent` or `Cookie`.

The video goes straight from its host to the browser. The extension has no server, collects nothing
and answers only pages of `https://web.arvio.tv`.

## How it works

| File | What it does |
| --- | --- |
| `announce.js` | Runs on web.arvio.tv and tells the page where the helper's frame is (`data-arvio-helper` on `<html>`). |
| `bridge.html`, `bridge.js` | A hidden frame in the page. The page sends it a `MessagePort`; every request and its answer go over that port. |
| `background.js` | The service worker. It fetches, and sets the headers a page can't set with a temporary rule for that one host. |

Messages from the page: `{ type: "open", id, url, headers }`, `{ type: "stop", id }` and
`{ type: "connect" }` with another port (for a worker). Answers: `{ id, status, url, headers, body }`,
where `body` is a stream, or `{ id, error }`.

The web app's side is in `web/lib/browserHelper.ts`, `web/lib/helperFetch.ts` and
`web/lib/helperLoaders.ts`. A film or channel tries its own host first and uses the helper only
where that can't work.

## Install without a store

1. Unpack `arvio-browser-helper.zip` (or use this folder).
2. Open `chrome://extensions` (Edge: `edge://extensions`) and turn on **Developer mode**.
3. Choose **Load unpacked** and pick the folder.

## After a change

Raise `version` in `manifest.json` and run `node scripts/pack-browser-helper.mjs` in `web/`. That
writes the download on web.arvio.tv; a test fails when it is out of date. The same zip goes to the
Chrome Web Store and Edge Add-ons.

Firefox: the code has a path for it, but nobody has tried it there yet, so the web app doesn't offer it.
