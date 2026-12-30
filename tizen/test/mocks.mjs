// Stand-ins for the internet: twelve real titles with their pictures, and everything a screen asks about them.
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const art = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "../../app/src/androidTest/assets/library");
export const titles = JSON.parse(fs.readFileSync(path.join(art, "titles.json"), "utf8")).map((title, index) => ({ ...title, tv: title.mediaType === "TV", index }));
const STORY = {
  693134: "Paul Atreides unites with Chani and the Fremen while seeking revenge against the conspirators who destroyed his family. Facing a choice between the love of his life and the fate of the known universe, he endeavors to prevent a terrible future only he can foresee.",
  95396: "Mark leads a team of office workers whose memories have been surgically divided between their work and personal lives. When a mysterious colleague appears outside of work, it begins a journey to discover the truth about their jobs."
};
const story = (id) => STORY[id] ?? "A quiet life is turned upside down when an old promise comes back to be kept. What follows is a journey none of them asked for. Along the way they find out who they really are, and what they are willing to give up for it.";
const genres = [[28, "Action"], [18, "Drama"], [878, "Science Fiction"]];
export const summary = (title) => ({ id: title.id, media_type: title.tv ? "tv" : "movie", [title.tv ? "name" : "title"]: title.title, overview: story(title.id), [title.tv ? "first_air_date" : "release_date"]: `${title.year}-03-01`, poster_path: `/${title.poster}`, backdrop_path: `/${title.backdrop}`, vote_average: 8.2, vote_count: 5000, popularity: 100 - title.index, genre_ids: genres.map(([id]) => id), original_language: "en" });
const people = ["Timothée Chalamet", "Zendaya", "Rebecca Ferguson", "Javier Bardem", "Josh Brolin", "Austin Butler", "Florence Pugh", "Dave Bautista"];
const list = (items) => ({ page: 1, total_pages: 1, total_results: items.length, results: items.map(summary) });
const turned = (by, filter = () => true) => { const all = titles.filter(filter); return [...all.slice(by % all.length), ...all.slice(0, by % all.length)]; };
const PNG = Buffer.from("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==", "base64");

function detail(title) {
  const base = summary(title);
  return {
    ...base, genres: genres.map(([id, name]) => ({ id, name })), runtime: title.tv ? undefined : 166, episode_run_time: title.tv ? [52] : undefined, status: title.tv ? "Returning Series" : "Released", tagline: "Long live the fighters.", budget: title.tv ? 0 : 190000000, revenue: title.tv ? 0 : 714000000,
    number_of_seasons: title.tv ? 2 : undefined, number_of_episodes: title.tv ? 19 : undefined, last_air_date: "2025-03-20",
    next_episode_to_air: title.tv ? { id: 8000 + title.index, season_number: 3, episode_number: 1, name: "Return", air_date: new Date(Date.now() + (title.index % 9 + 1) * 86_400_000).toISOString().slice(0, 10), still_path: null } : null, production_companies: [{ name: "Legendary Pictures" }], networks: title.tv ? [{ name: "Apple TV+", logo_path: `/${title.logo}` }] : undefined,
    seasons: title.tv ? [1, 2].map((season) => ({ id: title.id * 10 + season, season_number: season, name: `Season ${season}`, episode_count: 9, poster_path: base.poster_path })) : undefined,
    external_ids: { imdb_id: `tt${String(1000000 + title.id).slice(-7)}` }, imdb_id: `tt${String(1000000 + title.id).slice(-7)}`,
    images: { logos: [{ file_path: `/${title.logo}`, iso_639_1: "en", vote_average: 6 }], backdrops: [{ file_path: `/${title.backdrop}`, iso_639_1: null, vote_average: 6, vote_count: 9 }, { file_path: `/${titles[(title.index + 3) % 12].backdrop}`, iso_639_1: null, vote_average: 5, vote_count: 5 }], posters: [] },
    release_dates: { results: [{ iso_3166_1: "US", release_dates: [{ certification: "PG-13", type: 3, release_date: `${title.year}-03-01` }] }] }, content_ratings: { results: [{ iso_3166_1: "US", rating: "TV-MA" }] },
    credits: { cast: people.map((name, index) => ({ id: 500 + index, name, character: `Role ${index + 1}`, profile_path: null, order: index })), crew: [{ id: 600, name: "Denis Villeneuve", job: "Director", department: "Directing" }] },
    videos: { results: [{ key: "Way9Dexny3w", site: "YouTube", type: "Trailer", official: true, name: "Official Trailer", iso_639_1: "en" }] },
    similar: list(turned(title.index + 2)), recommendations: list(turned(title.index + 1)), "watch/providers": { results: { US: { flatrate: [{ provider_id: 8, provider_name: "Netflix", logo_path: null }] } } }, reviews: { results: [] }, keywords: { keywords: [], results: [] }
  };
}

function tmdb(route, query) {
  if (/^(movie|tv)\/-/.test(route)) return null; // TMDB knows no such id: a film only the home server has
  const one = route.match(/^(movie|tv)\/(\d+)$/);
  if (one) { const title = titles.find((entry) => entry.id === Number(one[2])); return title ? detail(title) : null; }
  const single = route.match(/^tv\/\d+\/season\/(\d+)\/episode\/(\d+)$/);
  if (single) return { season_number: Number(single[1]), episode_number: Number(single[2]), air_date: "2025-01-10", external_ids: { imdb_id: `tt770000${single[2]}` } };
  const season = route.match(/^tv\/(\d+)\/season\/(\d+)$/);
  if (season) { const title = titles.find((entry) => entry.id === Number(season[1])); return { id: 1, season_number: Number(season[2]), name: `Season ${season[2]}`, episodes: Array.from({ length: 9 }, (_, index) => ({ id: 9000 + index, episode_number: index + 1, season_number: Number(season[2]), name: ["Good News About Hell", "Half Loop", "In Perpetuity", "The You You Are", "The Grim Barbarity", "Hide and Seek", "Defiant Jazz", "What's for Dinner?", "The We We Are"][index], overview: story(title?.id), still_path: `/${titles[(index + (title?.index ?? 0)) % 12].backdrop}`, vote_average: 8.4, air_date: `2025-0${1 + (index % 3)}-1${index}`, runtime: 48 + index })) }; }
  if (/^(movie|tv)\/\d+\/(similar|recommendations)/.test(route)) return list(turned(3));
  if (/^(movie|tv)\/\d+\/credits|aggregate_credits/.test(route)) return detail(titles[0]).credits;
  if (/^(movie|tv)\/\d+\/videos/.test(route)) return detail(titles[0]).videos;
  if (/^(movie|tv)\/\d+\/images/.test(route)) return detail(titles.find((entry) => entry.id === Number(route.split("/")[1])) ?? titles[0]).images;
  if (/^(movie|tv)\/\d+\/external_ids/.test(route)) return detail(titles.find((entry) => entry.id === Number(route.split("/")[1])) ?? titles[0]).external_ids;
  if (/^person\//.test(route)) return { id: 500, name: people[0], biography: "An actor known for film and stage work.", birthday: "1995-12-27", place_of_birth: "New York City, USA", profile_path: null, combined_credits: { cast: titles.map((title) => ({ ...summary(title), character: "Lead" })), crew: [] } };
  if (/^search\//.test(route)) { const text = (query.get("query") ?? "").toLowerCase(); return list(titles.filter((title) => title.title.toLowerCase().includes(text) && (!/search\/(movie|tv)/.test(route) || title.tv === route.endsWith("tv")))); }
  if (/genre\/.*list/.test(route)) return { genres: genres.map(([id, name]) => ({ id, name })) };
  const by = [...`${route}${query}`].reduce((sum, char) => sum + char.charCodeAt(0), 0);
  if (/^(trending|discover)\/(movie|tv)/.test(route)) return list(turned(by, (title) => title.tv === /\/tv/.test(route)));
  if (/^(movie|tv)\//.test(route)) return list(turned(by, (title) => title.tv === route.startsWith("tv")));
  return list(turned(by));
}

const FILES = [["Dune.Part.Two.2024.2160p.UHD.BluRay.REMUX.DV.HDR10.HEVC.TrueHD.7.1.Atmos-FraMeSToR.mkv", "78.4 GB", true], ["Dune.Part.Two.2024.2160p.WEB-DL.DDP5.1.Atmos.DV.HDR10+.H.265-FLUX.mkv", "27.1 GB", true], ["Dune.Part.Two.2024.1080p.BluRay.x264.DTS-HD.MA.5.1.MULTi.FRENCH.ENGLISH-GRP.mkv", "14.9 GB", false], ["Dune.Part.Two.2024.1080p.WEBRip.AAC5.1.x265-YTS.mp4", "3.1 GB", false], ["Dune.Part.Two.2024.720p.HDTV.x264.mkv", "1.4 GB", false]];
export const manifest = { id: "test.addon", name: "Test Add-on", version: "1.0.0", description: "Test", resources: ["stream", "subtitles"], types: ["movie", "series"], idPrefixes: ["tt"], catalogs: [] };
export const addon = { ...manifest, manifestUrl: "https://addon.test/manifest.json", enabled: true };

/** Answers one request, or null when nothing is known about it. */
export async function answer(request, state) {
  const url = new URL(request.url);
  for (const extra of state.answers ?? []) { const reply = await extra(url, request); if (reply) return reply; }
  if (url.hostname === "image.tmdb.org") { const file = path.join(art, path.basename(url.pathname)); return fs.existsSync(file) ? { type: file.endsWith("png") ? "image/png" : "image/jpeg", body: fs.readFileSync(file) } : { type: "image/png", body: PNG }; }
  if (url.pathname.startsWith("/api/tmdb/")) { const body = tmdb(url.pathname.slice(10), url.searchParams); return body ? { body } : { status: 404, body: {} }; }
  const target = url.searchParams.get("url") ?? request.url;
  if (/mdblist\.com\/lists\/.*\/json/.test(target)) { const shows = /show|series|tv|anime/i.test(target); return { body: turned(target.length, (title) => title.tv === shows).concat(turned(target.length, (title) => title.tv !== shows)).map((title, rank) => ({ id: title.id, rank, title: title.title, mediatype: title.tv ? "show" : "movie", release_year: Number(title.year), imdb_id: `tt${1000000 + title.id}` })) }; }
  if (/\/reviews\/(show|movie)\//.test(url.pathname)) return { body: { reviews: ["A towering achievement that rewards patience. The scale is overwhelming, and yet every quiet scene lands. I have not stopped thinking about it since.", "Beautiful, but it keeps you at arm's length. [spoiler]The ending[/spoiler] felt rushed to me.", "Not for everyone. Two people walked out halfway, I would have stayed for another hour."].map((text, index) => ({ id: `r${index}`, author: ["mireille", "bobthebuilder", "Jan de Vries"][index], text, rating: [9, 6, 4][index], likes: [212, 40, 8][index], date: "2024-03-04", language: "en", spoiler: false })), summary: { votes: 41230, positive: 88, distribution: [2, 1, 2, 3, 6, 12, 30, 60, 55, 48] }, points: { good: ["Breathtaking pictures and sound", "A cast without a weak link"], bad: ["Asks for your full attention", "Ends in the middle of the story"] }, pending: false } };
  if (/addon\.test\/stream\//.test(target)) return { body: { streams: FILES.map(([name, size, cached], index) => ({ name: `Test\n${/2160p/.test(name) ? "4K" : "1080p"}`, title: `${name}\n💾 ${size}`, url: `https://files.test/${index}/${name}`, behaviorHints: { filename: name, videoSize: Number.parseFloat(size) * 1e9, cached } })) } };
  if (/addon\.test\/subtitles\//.test(target)) return { body: { subtitles: [["1", "eng", "Dune.Part.Two.2024.2160p.UHD.BluRay.REMUX.DV.HDR10-FraMeSToR"], ["2", "eng", "Dune.Part.Two.2024.720p.WEB"], ["3", "dut", "Dune.Part.Two.2024.1080p.WEBRip.x265-YTS"], ["4", "fre", "Dune.Part.Two.2024.VOSTFR"], ["5", "ger", "Dune.Part.Two.2024.German"]].map(([id, lang, name]) => ({ id: name, lang, url: `https://files.test/subs/${id}-${lang}.srt` })) } };
  if (/files\.test\/subs\//.test(target)) return { type: "text/plain", body: Array.from({ length: 100 }, (_, index) => `${index + 1}\n00:${String(Math.floor(index * 3 / 60)).padStart(2, "0")}:${String(index * 3 % 60).padStart(2, "0")},000 --> 00:${String(Math.floor((index * 3 + 2) / 60)).padStart(2, "0")}:${String((index * 3 + 2) % 60).padStart(2, "0")},800\n${/dut/.test(target) ? "Wie het kruid beheerst," : "He who controls the spice"}\n<i>${/dut/.test(target) ? "beheerst het universum." : "controls the universe."}</i> ${index + 1}\n`).join("\n") };
  if (/agregarr/.test(target)) return { body: url.searchParams.getAll("id").map((id, index) => ({ imdbId: id, rating: 6.4 + (index * 7 % 30) / 10 })) };
  if (/addon\.test\/manifest/.test(target)) return { body: manifest };
  if (/cinemeta/.test(target)) return { body: { meta: { imdbRating: "8.5", videos: [] } } };
  return null;
}
