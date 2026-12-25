import type { CalendarRelease } from "./calendar";

/** Releases of one month grouped by day, in date order (the agenda/list view). */
export function agendaDays(releases: CalendarRelease[], monthPrefix: string) {
  const days = new Map<string, CalendarRelease[]>();
  for (const release of [...releases].sort((a, b) => a.date.localeCompare(b.date) || (a.timestamp ?? "~").localeCompare(b.timestamp ?? "~"))) {
    if (!release.date.startsWith(monthPrefix)) continue;
    days.set(release.date, [...(days.get(release.date) ?? []), release]);
  }
  return [...days.entries()].map(([date, entries]) => ({ date, entries }));
}

/** The current month's list starts at today. Days before it stay one tap away,
    and a month with nothing left to come is shown whole. */
export function splitAgenda<T extends { date: string }>(days: T[], today: string) {
  const upcoming = days.filter(day => day.date >= today);
  if (!today.startsWith(days[0]?.date.slice(0, 7) ?? "-") || !upcoming.length) return { earlier: [], shown: days };
  return { earlier: days.slice(0, days.length - upcoming.length), shown: upcoming };
}
