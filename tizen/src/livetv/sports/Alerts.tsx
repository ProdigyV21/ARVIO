// Over every screen: the banner a minute before a reminded game or programme (SportsReminderBanner.kt)
// and the scores of the teams someone follows (SportsScoreAlerts.kt).
import { useEffect, useMemo, useState } from "react";
import { loadSportsScores } from "@/lib/sportsArtwork";
import { anyActiveGame, detectScoreAlerts, followedScores, SPORTS_SCORE_POLL_IDLE_MS, SPORTS_SCORE_POLL_LIVE_MS, type SportsScoreAlert, type SportsScoreState } from "@/lib/sportsExtras";
import { dueReminder, nextReminderAt, SPORTS_REMINDER_COUNTDOWN_S, type SportsReminder } from "@/lib/sportsFollows";
import { sportsWatchingEventId, useSportsPreferences } from "@/lib/sportsPreferences";
import { authClient, useAppPick } from "@/lib/store";
import { F, Overlay } from "~/ui/focus";
import { Icon, useStable, useT } from "~/ui/kit";
import { useOpenLive } from "../open";

const NO_CHANNEL_MS = 20_000, ALERT_MS = 8_000, MAX_ALERTS = 4;

export function SportsAlerts() {
  const { activeProfile } = useAppPick("activeProfile");
  const prefs = useSportsPreferences(authClient, activeProfile?.id);
  return <><Scores follows={prefs.follows} on={prefs.scoreAlerts} /><Reminders reminders={prefs.reminders} update={prefs.updateReminders} /></>;
}

type Preferences = ReturnType<typeof useSportsPreferences>;

function Reminders({ reminders, update }: { reminders: SportsReminder[]; update: Preferences["updateReminders"] }) {
  // Handled since the app opened; also saved as dismissed, so a restart does not repeat it.
  const [handled, setHandled] = useState<ReadonlySet<string>>(() => new Set());
  const [due, setDue] = useState<SportsReminder>();
  useEffect(() => {
    let timer = 0;
    const check = () => {
      const now = Date.now(), reminder = dueReminder(reminders, now, handled);
      setDue((current) => current?.eventId === reminder?.eventId ? current : reminder);
      if (reminder) return;
      const next = nextReminderAt(reminders, now, handled);
      if (next !== undefined) timer = window.setTimeout(check, Math.min(30_000, Math.max(500, next - now)));
    };
    check();
    return () => window.clearTimeout(timer);
  }, [reminders, handled]);
  if (!due) return null;
  return <Banner key={due.eventId} reminder={due} onDone={() => {
    setHandled((current) => new Set(Array.from(current).concat(due.eventId)));
    setDue(undefined);
    update((list) => list.map((entry) => entry.eventId === due.eventId ? { ...entry, dismissed: true } : entry));
  }} />;
}

/** The focus starts on Cancel, so a stray OK never switches early. */
function Banner({ reminder, onDone }: { reminder: SportsReminder; onDone: () => void }) {
  const t = useT();
  const open = useOpenLive();
  const hasChannel = reminder.channelIds.length > 0;
  const [left, setLeft] = useState(SPORTS_REMINDER_COUNTDOWN_S);
  const done = useStable(onDone);
  const change = useStable(() => { open.watch(reminder.title, reminder.channelIds, reminder.eventId); done(); });
  useEffect(() => {
    // Nothing to switch to: the note stays for a while.
    if (!hasChannel) { const timer = window.setTimeout(done, NO_CHANNEL_MS); return () => window.clearTimeout(timer); }
    const began = Date.now();
    const timer = window.setInterval(() => {
      const rest = SPORTS_REMINDER_COUNTDOWN_S - Math.floor((Date.now() - began) / 1000);
      if (rest > 0) return setLeft(rest);
      window.clearInterval(timer);
      return change();
    }, 250);
    return () => window.clearInterval(timer);
  }, [hasChannel, done, change]);
  return <Overlay className="sports-reminder" level={50} onClose={onDone}><div className="sports-reminder-card">
    <p><Icon name="bell" size={18} /><span>{t(Date.now() >= reminder.startsAt ? "Has started" : "Starts in a minute")}</span></p>
    <b>{reminder.title}</b>
    <small>{hasChannel ? t("Switching to %1$s in %2$d s", reminder.title, left) : t("No channel found for this game yet.")}</small>
    <div data-group="" data-lock="all"><F className="is-first" onOk={change}>{t(hasChannel ? "Watch now" : "Open Sports")}</F><F auto onOk={onDone}>{t("Cancel")}</F></div>
  </div></Overlay>;
}

/** A card in the corner for a few seconds. It never takes the focus. */
function Scores({ follows, on }: { follows: Preferences["follows"]; on: boolean }) {
  const t = useT();
  const [queue, setQueue] = useState<SportsScoreAlert[]>([]);
  const teams = useMemo(() => follows.some(({ kind }) => kind === "team"), [follows]);
  useEffect(() => {
    if (!on || !teams) return undefined;
    let stop = false, timer = 0, seen: Map<string, SportsScoreState> | null = null;
    const poll = async () => {
      let wait = SPORTS_SCORE_POLL_IDLE_MS;
      if (document.hidden) wait = SPORTS_SCORE_POLL_LIVE_MS;
      else {
        const items = await loadSportsScores();
        if (stop) return;
        if (items) {
          const current = followedScores(items, follows), alerts = detectScoreAlerts(seen, current, sportsWatchingEventId());
          if (alerts.length) setQueue((list) => list.concat(alerts).slice(-MAX_ALERTS));
          seen = new Map(Array.from(current, ([id, { state }]): [string, SportsScoreState] => [id, state]));
          if (anyActiveGame(current, Date.now())) wait = SPORTS_SCORE_POLL_LIVE_MS;
        } else wait = 2 * SPORTS_SCORE_POLL_LIVE_MS;
      }
      timer = window.setTimeout(() => void poll(), wait);
    };
    void poll();
    return () => { stop = true; window.clearTimeout(timer); };
  }, [on, teams, follows]);
  const alert = queue[0];
  // Kept through the fade-out, so the card does not empty while it leaves.
  const [shown, setShown] = useState<SportsScoreAlert>();
  useEffect(() => {
    if (!alert) return undefined;
    setShown(alert);
    const timer = window.setTimeout(() => setQueue((list) => list.slice(1)), ALERT_MS);
    return () => window.clearTimeout(timer);
  }, [alert]);
  return shown ? <div className={`sports-score ${alert ? "is-on" : ""}`}>
    <p><Icon name="trophy" size={16} /><span>{t(shown.final ? "Full time" : "Score update")}</span></p>
    <b>{`${shown.homeTeam}  ${shown.homeScore} – ${shown.awayScore}  ${shown.awayTeam}`}</b>
  </div> : null;
}
