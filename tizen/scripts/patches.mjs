// Small changes to the web app's own code for the TV, made while building so the web app itself
// stays as it is. Every text must be found, or the build stops: then the web app changed there
// and the line below needs another look.
export const patches = {
  // A Samsung TV plays nearly everything itself. The home server only converts what it cannot
  // (DTS and TrueHD sound, interlaced and 10-bit H.264).
  "lib/homeServerPlayback.ts": [
    ['return [caps.h264 && "h264", caps.hevc && "hevc", caps.av1 && "av1"].filter((codec): codec is string => !!codec);', 'return ["h264", "hevc", ...(caps.av1 ? ["av1"] : []), "vp9", "mpeg2video", "vc1", "mpeg4"];'],
    ['return [caps.aac && "aac", caps.ac3 && "ac3", caps.eac3 && "eac3"].filter((codec): codec is string => !!codec);', 'return ["aac", "ac3", "eac3", "mp3", "opus", "flac", "vorbis", "pcm", "pcm_s16le", "pcm_s24le"];'],
    ['Container: "mp4,m4v", VideoCodec', 'Container: "mp4,m4v,mkv,webm,ts,m2ts,mpegts,mov,avi", VideoCodec'],
    ['CodecProfiles: video.map((codec) => ({', 'CodecProfiles: ([] as string[]).map((codec) => ({'],
    ['return !!media && ["mp4", "m4v"].includes(media.container ?? "") && sdr(media)', 'return !!media'],
    ['(video.Level ?? 0) > 40', '(video.Level ?? 0) > 52'],
    ['Client="ARVIO Web", Device="Browser", DeviceId="${encodeURIComponent(deviceId)}"', 'Client="ARVIO", Device="Samsung TV", DeviceId="${encodeURIComponent(deviceId)}"'],
    ['Client="ARVIO Web", Device="Browser", DeviceId="${deviceId}"', 'Client="ARVIO", Device="Samsung TV", DeviceId="${deviceId}"'],
    ['Name: "ARVIO Browser"', 'Name: "ARVIO Samsung TV"']
  ],
  // The names and sizes of an add-on's sources as the Android app reads them.
  "lib/addons.ts": [
    ['import { jsonRequest, proxiedUrl } from "./http";', '$&\nimport { withNames } from "~/details/streamNames";'],
    ["    iosPlayable: isIosPlayableStream(normalized)\n  };\n  return normalized;", "    iosPlayable: isIosPlayableStream(normalized)\n  };\n  return withNames(normalized, stream);"]
  ],
  // An address at home works from the TV: it stands in that home.
  "lib/homeserver.ts": [
    ["export function isHomeNetworkAddress(url: string): boolean {", "$&\n  if (url) return false;"],
    [`const AUTH_HEADER = 'MediaBrowser Client="ARVIO Web", Device="Web", DeviceId="arvio-web", Version="1.0.0"';`, 'import { mediaBrowser } from "~/platform/device";\nconst AUTH_HEADER = mediaBrowser();']
  ],
  // An app on the TV may load pictures from a server at home without https.
  "lib/trickplay.ts": [['return base.protocol === "https:" &&', 'return /^https?:$/.test(base.protocol) &&']],
  // The TV app sells nothing, but an account with Premium gets its AI allowance here too.
  "lib/premiumAi.ts": [["return config.paywallEnabled && Boolean(config.resolverUrl);", "return Boolean(config.resolverUrl);"]],
  // Without an account this list is the only record of what someone was watching.
  "lib/store/listCache.ts": [["export const LIST_CACHE_TTL_MS = 7 *", "export const LIST_CACHE_TTL_MS = 365 *"]],
  // "Coming Up on Home": a choice of the Android app that the web app does not know.
  "lib/cloud.ts": [
    ["...(settings.watchlistOnHome !== undefined ? {", "...((settings as { comingUpOnHome?: boolean }).comingUpOnHome !== undefined ? { comingUpOnHome: (settings as { comingUpOnHome?: boolean }).comingUpOnHome } : {}),\n    $&"],
    ['if (typeof state.watchlistOnHome === "boolean")', 'if (typeof state.comingUpOnHome === "boolean") (partial as { comingUpOnHome?: boolean }).comingUpOnHome = state.comingUpOnHome;\n  $&']
  ],
  // The calendar also says how long something takes and whether the episode before it was seen
  // (src/calendar). An episode's still is told apart from the picture of the title.
  "lib/calendarLoader.ts": [
    ["name: episode.name, still_path: episode.still_path });", "name: episode.name, still_path: episode.still_path, runtime: (episode as { runtime?: number }).runtime } as Episode);"],
    ["season: episode.season_number, episode: episode.episode_number, episodeTitle: episode.name,", `$& ...{
      runtime: (episode as { runtime?: number }).runtime || undefined,
      still: Boolean(episode.still_path),
      previous: episode.season_number < 1 ? undefined : episode.episode_number > 1 ? [episode.season_number, episode.episode_number - 1]
        : details.seasons?.filter((row) => row.season_number === episode.season_number - 1 && row.season_number > 0 && (row.episode_count ?? 0) > 0).map((row) => [row.season_number, row.episode_count])[0]
    },`],
    ["{ movieCalendarReleases(hydrated, details, options.region).forEach(publish); return { failed: false }; }", "{ movieCalendarReleases(hydrated, details, options.region).map((row) => ({ ...row, runtime: (details as { runtime?: number }).runtime || undefined })).forEach(publish); return { failed: false }; }"]
  ],
  // Programmes from the archive of any kind of list, not only an Xtream one (src/livetv/catchup.ts).
  "lib/store/playback.ts": [["mergeStreams(rows); choose(rows);", "mergeStreams(rows); choose((globalThis as unknown as { arvioShownOnly: <S>(rows: S, settings: unknown) => S }).arvioShownOnly(rows, settingsRef.current));"], ["const url = buildXtreamCatchupUrl(settingsRef.current.iptvPlaylists, channel, program);", "const url = (globalThis as unknown as { arvioCatchupUrl: (...from: unknown[]) => string | null }).arvioCatchupUrl(settingsRef.current, channel, program);"]],
  // The guides a playlist names itself (src/settings/lists/check.ts).
  "lib/iptv.ts": [["const guidesFromPlaylists = new Map<string, string[]>();", "$&\n(globalThis as Record<string, unknown>).arvioListGuides = guidesFromPlaylists;"]],
  // "Show Music on phones and tablets" is a choice of the Android app; without it here every
  // change to the menu would switch that one back on.
  "lib/navigationVisibility.ts": [['"news", "music", "sports"] as const', '"news", "music", "sports", "music_phone"] as const']],
  // "IPTV VOD streams": whether films of the TV lists count as sources (src/data/prefs.ts).
  "lib/store/details.ts": [["if (!playlists?.length) return Promise.resolve([] as StreamSource[]);", "if (!playlists?.length || (globalThis as { arvioListFilms?: () => boolean }).arvioListFilms?.() === false) return Promise.resolve([] as StreamSource[]);"],
    ["const playlists = settingsRef.current.iptvPlaylists;", 'const playlists = (globalThis as any).arvioSearched("iptv_playlist", settingsRef.current.iptvPlaylists, settingsRef.current) as typeof settingsRef.current.iptvPlaylists;'],
    ["const servers = settingsRef.current.homeServers;", 'const servers = (globalThis as any).arvioSearched("homeserver", settingsRef.current.homeServers, settingsRef.current) as typeof settingsRef.current.homeServers;'],
    // "Hide qualities" (src/data/hiddenQualities.ts).
    ["setSelectedEpisode, setStreams, setToast, settingsRef, sourceGeneration } = store;", "setSelectedEpisode, setStreams: setAllStreams, setToast, settingsRef, sourceGeneration } = store;\n  const setStreams = (globalThis as unknown as { arvioShown: <S>(set: S, settings: unknown) => S }).arvioShown(setAllStreams, settingsRef);"]],
  // Signing in happens in the app, with a code; and "Who's watching?" says when the account's
  // profiles could not be read (src/profiles).
  "lib/store/profiles.ts": [
    ["const goToLogin = useCallback(() => {", '$& setView("login"); if (!config.selfHosted) return;'],
    [".catch(() => {\n        if (!cancelled && authClient.session?.userId === accountId)", ".catch(() => {\n        (globalThis as Record<string, unknown>).arvioRestoreFailed = true;\n        if (!cancelled && authClient.session?.userId === accountId)"]
  ],
  // The step from "Who's watching?" to Home, in the sizes of a TV; Home settles while it appears.
  "lib/profileChoose.ts": [
    ["Math.sin(Math.PI * p) * 52", "Math.sin(Math.PI * p) * 104"],
    ["Math.min(300, ", "Math.min(460, "],
    ["const ringSize = big + 28;", "const ringSize = big + 55;"],
    ["const length = calm ? CALM_MS : LEAVE_MS;", '$&\n        if (!calm) document.querySelector(".shell")?.animate([{ transform: "scale(1.05)" }, { transform: "none" }], { duration: LEAVE_MS, easing: "cubic-bezier(.33, 1, .68, 1)" });']
  ],
  // Lets the TV app update lists the store keeps to itself (src/data/localProgress.ts).
  "lib/store/library.ts": [["const { activeProfileIdRef, setCategories, setContinueWatching, setWatchedKeys, settingsRef, watchedKeys } = store;", "$&\n  (globalThis as Record<string, unknown>).arvioStore = store;"],
    ["setWatchedKeys((prev) => {", "(globalThis as { arvioWatched?: (key: string, watched: boolean, profile: string | null) => void }).arvioWatched?.(key, watched, activeProfileIdRef.current);\n    $&"]],
  "lib/store/refresh.ts": [["...homeServer.watched.map(({ key }) => key)]);", "...homeServer.watched.map(({ key }) => key), ...((globalThis as { arvioWatchedKeys?: (profile: string | null) => string[] }).arvioWatchedKeys?.(activeProfileIdRef.current) ?? [])]);"]],
  // The song itself for "Jump back in" on Music, next to its artist (src/music/engine.ts).
  "lib/music/library.ts": [["recordPlay(t, artist, Date.now())", "(globalThis as unknown as { arvioHeard: <V>(taste: V) => V }).arvioHeard($&)"]]
};
