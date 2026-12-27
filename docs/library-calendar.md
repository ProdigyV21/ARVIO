# Library release calendar

Library has a Calendar tab on Android TV, phones/tablets and the web app. It uses a
"Coming up" list and a
borderless month grid with artwork in release days, a white selected day, and a
horizontal release strip beneath the month. Existing Library tabs remain available.

## Watchlists and dates

- ARVIO's own local/cloud watchlist works without a connected tracking account.
- Connected Trakt, SIMKL and MDBList watchlists can be combined or filtered by service.
  Trakt and SIMKL also include shows currently being watched. Trakt hidden-progress
  shows are excluded; all watched-show and hidden-list pages are read without
  downloading per-episode viewing history.
- Without a tracker, series watched in ARVIO itself join the ARVIO list, so the next
  episode shows without adding the series to the watchlist.
- Matching titles are deduplicated by media type and TMDB identity, retaining every
  contributing service as provenance. Reading the calendar does not modify lists.
- TMDB supplies movie releases and episode dates/stills. Public Trakt episode
  metadata supplies confirmed air timestamps when available; no Trakt user login is
  needed for that metadata.
- Confirmed timestamps are converted to the device's timezone. Date-only releases
  retain their published date and display **Time TBA**. Movie release regions are
  labelled, including a US fallback when no release is listed for the chosen region.
  Many regions never list a digital date; the US digital date then fills the gap.
- Missing metadata is reported as a partial result with a retry action, not as a
  confirmed empty day. The incomplete empty-day state respects the selected
  service. A title that TMDB does not have (404) is not a failure: a retry cannot
  fix it. An artwork failure must not discard a confirmed release date.
- Releases sort by date, confirmed local time, title and episode identity, with
  unknown times last. Movie release types include TV premieres. A nonempty US
  release list is used when the requested region has no usable dates.

## Coming up

The app opens the calendar on **Coming up**; **Month** is the second view and both
share the filter for type and list. The view starts with what is out and not watched
(episodes of the last 14 days, films of the last 30; a cinema release never counts as
out), then lists the days from today on, across month ends. Films more than two weeks
away have their own row. Several episodes of one title on one day are one card.
`CalendarAgenda.kt` holds these rules as plain data.

On TV the cards have the size of Home's Continue Watching cards. The focused title
fills the page with its backdrop, logo, release moment and episode details; holding
OK opens the options. Phones and tablets list the releases per day with a play button
or a reminder bell.

Reminders are kept per profile on the device (`CalendarReminderRepository`). A series
reminder follows every new episode and moves along when a date moves. Phones and
tablets show a notification through WorkManager, also with ARVIO closed. A TV shows a
card inside ARVIO while it is open. A release without a time reminds at 09:00.

On the web the list view continues for 30 days past today in the current month.

## Interaction and responsiveness

The month starts on Monday. Previous/next month controls work across year
boundaries and keep the selected day where possible. On TV, left/right
moves one day, up/down moves a week, and OK enters the selected day's release strip.
OK on a release opens its details with the exact season and episode selected.
Episode captions include the episode name. Up returns from that strip to the selected day.
Remote day navigation stays inside the displayed month; adjacent-month cells are
not remote focus targets. Use the month controls to change months. Up from the
first week enters those controls, and Down returns to the selected date, rather
than relying on geometric focus search across spillover days.

Phone layouts retain the month artwork and expose the larger selected-day cards
below it. Short landscape windows scroll vertically instead of clipping the month
or captions. The web grid supports arrows, Home/End and Page Up/Down, with a single
tab stop for the selected day.

Today has a marker independent of the selected date. An empty day offers **Next
release** when a later loaded release exists for the chosen filter, also in a later month;
the calendar never changes the selected day just because data arrives. On TV, OK on
an empty day focuses this action (or Retry on a failed load), and Up returns to the
day. Dense six-week months retain their extra-release counts.

The Calendar uses the same full-size shared top bar as every other TV page. The
toolbar contains month navigation, a Today button while another day is selected and,
where the page has no filter of its own, the watchlist filter with connected-service
branding; it has no timezone caption, refresh button or navigation
instruction footer. Retry remains available when a source fails. Phone date cells prioritize artwork
and release counts; complete titles and times remain in the selected-day strip.
Calendar uses the same Library tab typography, shape, padding and vertical position
as Watchlists, My lists and Homeserver. The tab row has a stable minimum height,
including when other sections expose additional controls. Normal TV windows keep
the month toolbar and release strip in view while navigating dates; only compact
or genuinely short windows scroll the entire month surface.
The TV Library tabs start at 74 dp, just below the visible topbar controls, rather
than reserving the full 98 dp gradient area as empty space. This tighter spacing
is shared by all four Library sections; topbar bounds and touch spacing stay unchanged.
Dates with multiple releases show up to three distinct-title portrait posters and a
`+N` count for further titles, both focused and unfocused. Release counts still
include every episode, including batch releases. Single-release cells retain
their title and time. The wide web layout follows the same poster-strip design.
Touch toolbar controls have 44 dp minimum targets. Loading states do not imply an
empty watchlist while sources are still being read.

The watchlist-source menu uses compact rows with service artwork and title counts.
The focused row is white with black content; a checkmark denotes actual selection,
not focus. Escape/Back closes the menu and restores the trigger's focus.

### Service artwork

Calendar bundles official assets without recoloring: the purple Trakt favicon from
`https://app.trakt.tv/favicon.svg`, the MDBList homepage logo from
`https://mdblist.com/static/android-chrome-512x512.png`, and the white SIMKL wordmark
used by `https://docs.simkl.org/how-to-use-simkl`. The Trakt SVG paths are preserved
in an Android vector; PNG artwork retains its original colors and aspect ratio.

## Loading and isolation

Metadata requests use bounded concurrency and expiring caches. Android keeps active,
future and unknown public metadata for 30 minutes in memory/on disk; older movie,
completed show and fully historical season metadata can be reused for 24 hours.
Upcoming regional releases or undated episodes retain the short refresh interval.
Android restores a private month preview for
up to 24 hours, scoped to profile, connection identity, local watchlist membership,
language, region, month and timezone. Encoding, parsing and file access run off the
UI thread. Home starts warming the selected Calendar month after six seconds with
no remote/touch input, only while resumed. Input, leaving Home or backgrounding
cancels idle work. Opening Library promotes an in-flight load rather than restarting
it; incomplete cancelled work resumes on entry. The activity-scoped ViewModel
shares results between Home and Library, while private state remains profile-scoped.
The production Library route also starts loading before the Calendar tab opens.
The web client restores scoped month snapshots before
refreshing. Successfully removed source memberships are reconciled into the saved
preview even when an unrelated service fails; retained fallback data keeps its
original expiry. New, uncached remote data still requires a network response.

Completed titles appear progressively, before slower sources and optional logos finish.
Both loaders start titles as each watchlist arrives and publish confirmed episode
dates before optional air-time enrichment. Separate request limits prevent a
stalled tracker from hiding available ARVIO dates or blocking healthy artwork.
Optional time enrichment has a bounded budget including queue time. The web
coalesces progress updates while publishing the first available release promptly;
pending, empty and failed sources remain distinct. On Android, a private source
snapshot becomes reusable only after all source reads finish.
Historical season requests have their own bounded slots and start with recent
seasons, allowing newly arriving titles to publish dates without waiting for a
complete season walk. Metadata for an identical request is coalesced; no titles or
potentially relevant seasons are silently omitted.
Both clients batch up to 20 missing seasons per TMDB request using
`append_to_response`, preserving the normal per-season cache keys. Specials and
overlapping seasons remain included. Missing or malformed appended blocks retry
independently through the ordinary season endpoint. Android batch decoding runs off
the UI thread; its five-request global limit and two-season-request limit still apply.
Current shows and recent movie releases are prioritized without excluding other
titles. Completed per-title month projections, including verified empty results,
survive process recreation. Adding one watchlist title only computes that title;
saved results acquire current source memberships and cannot restore removed titles.
Projection keys include profile, media identity, month, language, region, timezone
and optional Trakt identity. Expiry never exceeds the freshness of the metadata
used to compute the result. Errors are not saved as successful empty schedules;
missing optional artwork receives a short recovery interval. Explicit Retry rereads
failed services and bypasses metadata/projection caches only for failed titles;
healthy service snapshots and completed title results remain reusable. Private
full-month previews remain available for outage fallback.
After idle warming, adjacent months reuse already fetched metadata without issuing
extra HTTP requests. Normal month entry still fills every missing title/season.
Caches are bounded in memory and on disk (4,096 files / 48 MiB maximum).
Progress parsing/mapping runs off Main; UI updates are coalesced at 100 ms while
the first available release and final complete result remain immediate.
Older movies have a bounded title queue so later-arriving tracker shows do
not wait behind hundreds of pending requests. Confirmed HTTP 404 responses are
remembered for fifteen minutes to avoid repeated failed reads on date/month changes;
explicit Retry bypasses this negative cache for failed titles. Other network errors
are not hidden by it.
Changing month, profile or language cancels/replaces the old request. Private
watchlists are scoped to the current account/profile; public metadata may be cached.
Android refreshes stale lists on tab entry/resume and reacts to cloud watchlist and
connection changes.

The web client also persists per-title results, including verified empty months,
for 30 minutes. Keys partition profiles, connections, locale, region, timezone and
date range. Current memberships are reapplied when reading cached projections, so
cached metadata cannot restore removed titles. Storage is bounded to 1,024 records
and approximately 2 MB. Reads do not renew expiry. Planned Trakt titles can load
before the watching-show read finishes; a failed read preserves useful partial data.

## Verification fixtures

`LibraryCalendarDeviceTest` renders the real Android Library shell and Calendar UI
using local artwork and synthetic October 2026 release dates. The web Calendar UI
fixture exercises the production component and loader with offline metadata
adapters at desktop, tablet and phone sizes, including ARVIO-only mode. These fixture
dates are for repeatable navigation and visual tests and are never production data.

Repository/mapping tests cover timezone boundaries, date-only releases, regional
movie types, provider deduplication/failures, profile isolation, caching and bounded
requests. Emulator screenshots are saved under `artifacts/calendar` during QA.

### Validation on 4 October 2026

- Android: 23 repository/mapping tests passed; the x86 sideload debug app and
  instrumentation APK assembled successfully.
- Emulator: all eight TV Calendar scenarios and both phone-layout scenarios
  passed. Phone checks ran at 390 × 780 dp on the same TV-system emulator and
  verified six-week scrolling and caption clearance; its TV display size was
  restored afterward. Two existing top-bar scenarios passed in the initial
  implementation check. No physical TV was used.
- Web: strict TypeScript and 43 focused unit tests passed on the refined version
  (18 Calendar and 25 translation/Library/TV regressions). Calendar, existing
  Library and translation browser checks passed at desktop, tablet and phone sizes.
- Live public TMDB responses parsed with the production models. A public Trakt
  smoke request received an HTML/403 challenge in this environment, so live exact
  times were not verified; the date-only fallback and timestamp mapping are tested.
- Two existing non-Calendar landscape scrolling scenarios hit Compose idle
  timeouts. One reproduced in isolation; those broader checks are not counted as
  passing and their relation to this change has not been established.

### Validation on 5 October 2026

- Android: 36 Calendar repository, mapping and persistent-cache unit tests passed.
  The final x86 sideload debug app and instrumentation APK assembled successfully.
  Regressions cover slow historical seasons, process recreation, cache isolation,
  healthy removals during provider outages, shared-title provenance and navigating
  cached months while a provider is unavailable.
- TV emulator: nine Calendar scenarios, two shared-topbar scenarios and the disk
  cache scenario passed at 1280 x 720. The Calendar topbar retains identical bounds
  when changing Library tabs. Five- and six-week month screenshots keep release
  artwork, captions and provenance visible. The removed controls are absent and
  all three official provider assets are displayed.
- Both phone-layout scenarios passed at 390 x 780 dp on the same TV-system emulator;
  the original TV display was restored. This verifies layout, not a separate phone
  operating-system image. No physical TV was used.
- Web: 26 focused unit tests and TypeScript checks passed. Browser fixtures cover
  TV 720p/1080p, desktop, tablet, phone, six-week months and cached releases while
  metadata is held pending. These use synthetic dates and controlled data adapters.
- Device cache timing measures restoration of 250 saved releases without network
  requests, not first-ever provider loading or complete artwork rendering. New
  remote metadata still requires network responses. Evidence, timing and build
  logs are in `artifacts/calendar-oct5`; web screenshots are in `artifacts/calendar`.

The subsequent spacing/poster refinement passed all nine TV Calendar and two
shared-topbar emulator scenarios. Assertions check unchanged topbar bounds, no
overlap with the closer Calendar tabs, three posters within five-/six-week cells,
and correct overflow. Web browser checks passed at all five existing viewport
sizes, along with TypeScript. Evidence is in `artifacts/calendar-posters-oct5`.

### Validation on 8 October 2026

- Android: all 42 Calendar repository, mapping and persistent-cache unit tests
  passed. Regressions cover season batching, malformed/missing batch blocks,
  specials, unchanged release results, late-arriving shows and confirmed 404s.
- Physical TV: ten Calendar UI scenarios passed on an Android 14 TV at
  1920 x 1080. The two phone-only scenarios were skipped on this landscape device.
  Checks cover identical Library tab bounds, month boundaries, repeated native
  remote keys, toolbar/grid transitions, filtering and opening release details.
- The configured account benchmark checked 459 watchlist titles and found 45
  releases. Cold first release: 3.276 seconds; last newly discovered release:
  21.673 seconds; complete cold scan: 26.291 seconds. Cached first release:
  0.199 seconds; complete cached scan: 2.130 seconds, with the identical release
  ID set. These are repository delivery times, not complete image-render times.
- The account still produced one provider warning and 28 metadata warnings.
  Two sampled unavailable movie records returned confirmed HTTP 404 responses;
  the remaining warnings were not individually diagnosed. Partial results and
  Retry remain visible rather than silently discarding unavailable records.
- The optimized sideload release APK was installed as a signed update with the
  existing certificate and retained profiles/settings. A release-app check
  confirmed both month boundaries after 35 presses in each direction, consistent
  tabs, populated real-account artwork and opening a Calendar title. No playback
  was started during Calendar checks. The full cold scan is not instant.
- Evidence is saved locally in `artifacts/calendar-tv-*.log` and
  `artifacts/calendar-*-release*.png`. This change was tested on Android; the web
  Calendar implementation was not modified or revalidated in this pass.

The subsequent tab-spacing refinement passed the same ten physical-TV scenarios
(two portrait-phone scenarios skipped). Checks now switch between all four Library
sections and require a gap of at most 12 dp below visible topbar controls, with no
overlap when those controls are focused. Topbar bounds and touch spacing are unchanged.

### Incremental loading validation on 8 October 2026

- All 58 Calendar unit tests passed, including persistent per-title results,
  incremental additions/removals, source reconciliation, metadata/projection expiry,
  process recreation, locale/timezone/profile isolation and cache-only adjacent months.
- The ten physical-TV Calendar UI scenarios passed again (two portrait-only checks
  skipped). Both additional ViewModel lifecycle tests passed: no eager network load,
  foreground promotion surviving idle cancellation, and resuming an incomplete
  cancelled load even after provider reads completed. An initial fixture callback
  incorrectly selected the coroutine continuation; the corrected tests were rerun.
- The same real account retained all 45 releases from 459 titles. First cached release:
  90 ms; complete cached result: 1.040 seconds versus the earlier 2.130 seconds.
  Full cold scan: 31.969 seconds, first release 4.156 seconds and last new release
  23.554 seconds. Network conditions and new cache writes affect cold timing;
  first-ever network loading is not instant. These measure repository delivery,
  not complete artwork rendering.
- One provider warning and 28 metadata warnings remained; the two sampled movies
  again returned HTTP 404. Partial results and explicit Retry remain available.
- Evidence: `artifacts/calendar-incremental-*.log` and
  `artifacts/calendar-preload-tv-tests-fixed.log`. No private account data is committed.

### Validation on 11 October 2026

- Android: all 64 Calendar repository, mapping, incremental-loading and cache unit
  tests passed. The final x86 sideload debug and instrumentation APKs assembled.
- A 2 GB Android TV emulator passed all 13 TV Calendar UI scenarios and all three
  ViewModel lifecycle/retry scenarios. The runner also reported two portrait-only
  scenarios as skipped; those both passed separately on a 2 GB Android phone
  emulator. No physical TV was used.
- Checks cover repeated native remote input, month boundaries, stable selection
  during loading, five-/six-week layouts, source filtering, focus versus selected
  checkmarks, episode titles and exact episode-opening callbacks, distinct-title
  day posters, incomplete metadata, idle cancellation and selective retry recovery.
- Web: all 1,006 unit tests passed. The production build, including TypeScript
  validation, succeeded. Edge browser checks passed at 1672 x 940, 1280 x 720,
  1920 x 1080, 1024 x 768 and 390 x 844, including reduced motion, RTL, empty and
  failed sources, watching-only accounts, cached loads and selective metadata retry.
  Existing Library regression checks also passed at desktop, tablet and phone sizes.
- Emulator and browser UI tests use deterministic artwork/dates and controlled
  provider adapters; they do not verify this account's current live Trakt results or
  guarantee instant first-ever network loading. Unit regressions cover fully
  paginated Trakt watching/hidden lists, season batching, unchanged successful
  results on retry, persistent empty projections and profile/connection isolation.
- Final logs are `artifacts/calendar-*-final.log` and
  `artifacts/calendar-final-confirmed-build.log`. Inspected screenshots are under
  `artifacts/calendar`, including `android-tv-calendar-final.png`,
  `android-tv-source-menu-final.png` and `android-phone-final.png`. No production
  deployment or release APK installation is part of this validation pass.
