# ARVIO for Samsung TVs

A Samsung TV app (Tizen 6.0, TVs from 2021 on) that looks and works like the Android TV app.
The data layer is the web app's (`../web`, imported as `@/…`); every screen, the remote control
and the player are this folder's own (`~/…`), cloned from the Kotlin sources. Nothing in `../web`
is changed for the TV: files are swapped (`src/shims`) or patched (`scripts/patches.mjs`) while
building, so a change here never deploys the web app.

## Build and test

```sh
npm ci
node scripts/build.mjs --dev      # dist/
node scripts/build.mjs --package  # dist-package/ARVIO.wgt, unsigned
npx tsc --noEmit -p . | grep -v '^\.\./web'
```

`test/browser.mjs` drives `dist/` in a real Chromium 76, the engine of 2021 TVs (set `CHROME` to
its binary): `open({ storage, state, before })` gives `press`, `hold`, `type`, `shot`, `eval`,
`focus`, `errors` and `missed` (requests nothing answered). `test/mocks.mjs` answers requests,
`test/seed.mjs` fills the storage (`home(settings)`), `test/avplay.mjs` stands in for Samsung's
player and throws on every call in a wrong state. Films from the test add-on are one local file
(`FILM`, default `/tmp/film.webm`, VP8 + Opus).

Environment for a real build: `APP_ANON_KEY`, `TRAKT_CLIENT_ID`, `MDBLIST_CLIENT_ID`.
The "Samsung TV app" workflow builds the package with them on every change here.

## Install on a TV

1. TV: Apps > type 12345 on the remote > Developer mode on > IP address of the computer > restart.
2. Computer: Tizen Studio with the Samsung TV extension. Certificate Manager > Samsung certificate
   (author + distributor, needs a Samsung account and the TV's DUID from Device Manager).
3. `tizen package -t wgt -s <profile> -- ARVIO.wgt`, `tizen install -n ARVIO.wgt -t <tv>`.

## How the screens are made

- **Size.** Android TV is 960 x 540 dp, this page 1920 x 1080: 1 dp = 2 px. In CSS write `12dp`,
  in inline styles and code twice the number.
- **Engine.** Chromium 76 has no flex `gap`, `inset`, `aspect-ratio`, `:is`, `clamp/min/max`,
  `overflow-wrap: anywhere` or `:focus-visible`. `scripts/css.mjs` adds `hgap:`, `vgap:` and
  `box: t r b l`; rules must be flat. Code is compiled down, so `?.` and `??` are fine in `src`.
- **Text.** Android draws all ArvioSkin and ArflixTypography styles at weight 400, whatever they
  say; only `InterHeadingFontFamily` has real weights. Sizes: heroTitle 48-50, sectionTitle 20/26,
  cardTitle 15/20, body 14/20, caption 11/14, label 12/16, button 14/20, badge 9/12.
  A Text without a lineHeight of its own depends on its import: `androidx.compose.material3.Text` takes the
  font's height (`line-height: 1.172`) and no spacing, `androidx.tv.material3.Text` 24dp and .5dp spacing.
  Texts are the exact English of `app/src/main/res/values/*.xml` through `useT()`, which finds the
  translation for all languages by that English text and fills `%1$s`, `%d`.
- **Focus** (`src/ui/focus.tsx`). `<F onOk onKey>` can be focused; `useKeys(handler, active, level)`
  hears keys, higher level first, `true` means handled (pages 0-5, overlays 10, player 20).
  `<Overlay onClose>` holds the focus and gives it back. Attributes: `data-group` (`data-keep`
  remembers the last spot, `data-lock` keeps the focus in), `data-scroll="y|x"` with `data-edge`,
  `data-anchor` (place of the item in the list, 0 to 1), `data-pivot` (30%, Android TV's rule for lists),
  `data-default`. `data-web` around a web component makes its plain buttons and inputs focusable.
- **Kit** (`src/ui/kit.tsx`): `useT Icon Img sized Button Dialog Picker TextField Spinner Avatar
  useAccent useNow timeText useStable useDebounced`; `~/ui/Toast` `toast(text, "success"|"error"|"info", top)`; `~/ui/Strip` a row of
  title cards; `~/ui/Menu`; `~/ui/nav` `usePage nav`; `~/ui/motion` for smooth held keys;
  `~/ui/Lanes` a page of rows under a headline (News, Music); `~/ui/Choices` Android's TvChoiceDialog
  and TvPillButton; `~/ui/Oled` OledControl; `~/ui/TextModal` TextInputModal; `~/ui/CardGrid` a grid with
  a painted focus (`anchor`: the chosen line is the first on screen); `~/collections/Spotlight` the title above
  such a grid and its picture behind the page.
- **Folders** (`src/collections`): `service.ts` decides a folder's rows and loads them, `ServiceHome` is the page of
  rows, `GridPage` a grid with tabs and genres (also "View all"). `CardGrid`'s `before` is a header that scrolls along.
- **Accounts** (`src/profiles`): `<PinPad>` asks for or sets a PIN, `<CloudSignIn>` is the QR code and
  password sign-in; `goToLogin()` of the store opens it over "Who's watching?".
- **Data.** `useAppPick(...)` from `@/lib/store`; TV-only choices in `~/data/prefs` (per profile;
  fields named in `CLOUD_FIELDS` follow the account under Android's names, `prefsSync.ts`).
  News outlets and topic words are read from the Kotlin lists while building (`arvio:news`).
  Requests need no proxy: `src/platform/net.ts` sends `/api/...` of the web app the right way.
- **Playing.** `startSession({ item, episode, seconds, auto, search: true })` opens the player and
  lets it find a source; `playStream(stream, { forceBrowser: true })` plays a chosen one.
  `createEngine()` is AVPlay on a TV and `<video>` elsewhere; only one can exist on a TV.
  `useBestMatch.ts` finds the subtitle file that fits by listening to a built-in track; `data/hiddenQualities.ts`
  keeps sources with a hidden quality out of every list.
- **Live TV** (`src/livetv`): `LiveTv.tsx` is the page, `guideState.ts` and `surface.ts` the guide that
  draws only the rows in view, `Full.tsx` the whole screen with its key plan, `livePlayer.ts` opens and
  reopens the stream, `catchup.ts` finds a programme in the archive. A Samsung app gets
  one video decoder, so in `Multiview.tsx` only the tile with the sound plays.
- **Settings** (`src/settings`): `registry.tsx` lists every row (Android's row numbers) with its page, value and
  setter; choice panels, "Find a setting" and the assistant are built from it. `Setup.tsx` is the step-by-step
  form for lists, servers and add-ons, `SourceMenu.tsx` the menu of one, `ChoicePanel.tsx` a list of choices.
  A page of its own goes in `pages/`. Rows that can do nothing on a Samsung TV are left out.
- **Music** (`src/music`): `engine.ts` plays (one `<audio>`, stops for a film), `rows.ts` decides the start page,
  `store.ts` holds sources and lists per profile, `Host.tsx` keeps the player alive on every page. `List.tsx` is a
  long list with a painted focus; `opened.from` and `data-part` bring the focus back to the card a page came from.
- **Pages.** `src/App.tsx` mounts them and passes `hidden` while a title page or the player covers
  them. The menu bar is 82 dp high, content starts at 98 dp.
  A title page keeps the menu bar as well.
- **Text heights.** Compose trims the space a `lineHeight` adds above the first and below the last line, so one line
  of text is 1.21 times its size high, whatever the style's `lineHeight` says. The letter spacing does count:
  0.3 dp for captions, 0.4 dp for buttons, badges and section titles (`ArflixTypography`, used by Settings: 0.4 and 0.5).
  This holds for `androidx.tv.material3.Text`
  and for any text with a style of `ArflixTypography`, `ArvioSkin` or `LiveType`. `androidx.compose.material3.Text`
  without a style (Music, the calendar, Sports) keeps the full `lineHeight`. Roboto's own height is 1.17.
- **Pictures of the Android app** at 1920 x 1080 to lay next to a page: `tv-screens/` and the review folders in the
  project's files (library, calendar, guide, sports, title page, Home, news, music).

- Video on a TV lies on a layer of its own. Inside rounded corners, or anything with `opacity` below 1, it stays black: `src/home/Trailer.tsx` keeps the frame square and lets the picture above the film fade away instead (`data-film`).
  Samsung's 2021 emulator also starts no YouTube film in a frame wider than about 800 pixels, so a large one that does not start within 8 seconds is tried again small and blown up.
- What moves or fades on Home has a `will-change` of its own (end of `home.css`): layers that come and go make the TV paint the whole screen again. What is soft over the whole screen (`shade`, `glow` in `Hero.tsx`) is a small picture, stretched; as a canvas it cost the TV more, not less. Count painted pixels with `LayerTree.layerPainted` before and after a change here.

## Other than on Android

Samsung TVs cannot: play DTS or TrueHD sound or Dolby Vision (the HDR10 layer plays), send headers
other than User-Agent and Cookie with a film, run a torrent engine (a TorrServer at home works),
record or keep films on disk, cast, open other player apps, or stream from Usenet or Telegram.
