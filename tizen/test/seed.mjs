import { titles } from "./mocks.mjs";
export const profile = { id: "p1", name: "Sam", avatarColor: 0xff3b82f6, avatarId: 0, isKidsProfile: false, createdAt: 1, lastUsedAt: 2 };
export const media = (title, extra = {}) => ({ id: title.id, title: title.title, mediaType: title.tv ? "tv" : "movie", year: title.year, image: `https://image.tmdb.org/t/p/w780/${title.poster}`, backdrop: `https://image.tmdb.org/t/p/w1280/${title.backdrop}`, overview: "", genreIds: [18, 878], ...extra });
export const signedIn = { "arvio.web.profiles": [profile], "arvio.web.activeProfileId": "p1" };

const at = Date.now();
export const continuing = [
  media(titles[1], { seasonNumber: 1, episodeNumber: 3, episodeTitle: "In Perpetuity", progress: 42, timeRemainingLabel: "31m left", resumePositionSeconds: 1300, durationSeconds: 3100, activityAt: at }),
  media(titles[0], { progress: 65, timeRemainingLabel: "58m left", resumePositionSeconds: 6400, durationSeconds: 9900, activityAt: at - 1000 }),
  media(titles[2], { seasonNumber: 2, episodeNumber: 1, episodeTitle: "Beef", progress: 0, activityAt: at - 2000 })
];
export const watchlist = [titles[3], titles[6], titles[8], titles[5]].map((title) => media(title));
export const home = (settings = {}) => ({ ...signedIn, "arvio.web.settings": { skipProfileSelection: true, ...settings }, "arvio.web.cw.v4:p1": { at, items: continuing }, "arvio.web.watchlist.v1:p1": { at, items: watchlist } });
