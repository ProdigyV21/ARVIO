// The words of the calendar (Android's CalendarUpcomingText.kt).
import { useMemo } from "react";
import { useLanguage } from "@/lib/i18n";
import { calendarRegion } from "@/lib/calendar";
import { timeText, useClockFormat, useT } from "~/ui/kit";
import { addDays, asDate, type Card, type Release } from "./agenda";
import { episodeMark } from "./reminders";

export function useWords(today: string) {
  const t = useT(), language = useLanguage(), clock = useClockFormat();
  return useMemo(() => {
    const region = calendarRegion(language);
    const format = (options: Intl.DateTimeFormatOptions) => { try { return new Intl.DateTimeFormat(language, options); } catch { return new Intl.DateTimeFormat("en", options); } };
    const monthShort = format({ month: "short" }), monthLong = format({ month: "long" }), week = format({ weekday: "long" }), weekShort = format({ weekday: "short" });
    const capital = (text: string) => text.charAt(0).toLocaleUpperCase(language) + text.slice(1);
    const date = (day: string) => { const at = asDate(day); return `${at.getDate()} ${monthShort.format(at)}`; };
    const day = (value: string) => value === today ? t("Today") : value === addDays(today, 1) ? t("Tomorrow") : capital(week.format(asDate(value)));
    const time = (release: Release) => release.timestamp ? timeText(Date.parse(release.timestamp), clock) : null;
    const since = (value: string) => t("since %1$s", value > addDays(today, -7) ? week.format(asDate(value)) : date(value));
    const kindOf = (kind: Release["kind"]) => t(kind === "cinema" ? "In cinemas" : kind === "digital" ? "Digital" : kind === "physical" ? "Physical" : "Release");
    // The user's own region needs no label.
    const kinds = (card: Card) => Array.from(new Set(card.releases.map((release) => [kindOf(release.kind), release.region && release.region.toUpperCase() !== region.toUpperCase() ? release.region : ""].filter(Boolean).join(" ")))).join(" · ");
    const mark = (release: Release) => episodeMark(release.season, release.episode);
    const episodes = (card: Card) => {
      const first = mark(card.lead) ?? "", last = card.releases[card.releases.length - 1];
      return card.releases.length === 1 ? first : last.season === card.lead.season ? `${first}–${String(last.episode).padStart(2, "0")}` : `${first}–${mark(last)}`;
    };
    /** "New episode", "New season", "8 new episodes", "Digital". */
    const headline = (card: Card) => !card.isEpisode ? card.outNow ? t("Out now") : kinds(card)
      : card.newSeason ? t("New season") : card.newSeries ? t("New series") : card.episodes > 1 ? t("%1$d new episodes", card.episodes) : t("New episode");
    return {
      date, day, time, mark, week: (at: Date) => week.format(at),
      month: (at: Date) => `${monthLong.format(at)} ${at.getFullYear()}`,
      /** "Friday 25 December" */
      fullDay: (value: string) => { const at = asDate(value); return `${week.format(at)} ${at.getDate()} ${monthLong.format(at)}`; },
      /** "Fri 25 Dec" */
      shortDay: (at: number) => { const when = new Date(at); return `${weekShort.format(when)} ${when.getDate()} ${monthShort.format(when)}`; },
      weekShort: (at: number) => weekShort.format(new Date(at)), clock: (at: number) => timeText(at, clock),
      /** "New episode · Tomorrow 03:00", the first line under the title of the focused card. */
      moment: (card: Card) => {
        const when = card.lead.date;
        // A weekday alone says nothing about a day three weeks away.
        const moment = card.outNow ? since(when) : when > addDays(today, 6) ? `${day(when)} ${date(when)}` : day(when);
        return `${headline(card)} · ${[moment, card.outNow ? null : time(card.lead)].filter(Boolean).join(" ")}`;
      },
      /** "S03 E04 · Episode title · 52 min", or the season and its number of episodes. */
      details: (card: Card) => {
        const runtime = card.lead.runtime ? t("%1$d min", card.lead.runtime) : null;
        return (!card.isEpisode ? [kinds(card), runtime]
          : card.episodes > 1 ? [card.wholeSeason ? t("Season %1$d", card.lead.season ?? 0) : episodes(card), t("%1$d episodes", card.episodes)]
            : [mark(card.lead), card.lead.episodeTitle, runtime]).filter((part) => part?.trim()).join(" · ");
      },
      /** The line on a card: what it is, and when if the day above it does not say so. */
      subtitle: (card: Card, withDate = false) => [!card.isEpisode ? kinds(card) : card.wholeSeason ? t("Whole season") : episodes(card),
        card.outNow ? since(card.lead.date) : withDate ? date(card.lead.date) : time(card.lead)].filter(Boolean).join(" · "),
      badge: (card: Card) => card.watched ? null : card.episodes > 1 ? t("%1$d episodes", card.episodes) : card.newSeason ? t("New season") : card.newSeries ? t("New series") : card.outNow ? t("Not watched") : null,
      /** The line of the month view: "S03 E04 · 21:00 · Episode title". */
      release: (release: Release, options: { concise?: boolean; title?: boolean } = {}) => {
        const at = time(release) ?? (release.kind === "episode" ? t("Time TBA") : null);
        if (options.concise) return at ?? "";
        const label = release.kind === "episode" ? mark(release) ?? t("Episode")
          : [t(release.kind === "cinema" ? "Cinema" : release.kind === "digital" ? "Digital" : release.kind === "physical" ? "Physical" : release.kind === "tv" ? "TV release" : "Release"), release.region].filter(Boolean).join(" · ");
        return [label, at, options.title ? release.episodeTitle?.trim() : null].filter(Boolean).join(" · ");
      }
    };
  }, [t, language, clock, today]);
}
export type Words = ReturnType<typeof useWords>;
