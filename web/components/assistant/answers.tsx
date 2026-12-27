"use client";
// What an answer of the assistant shows: titles, TV programmes, changes to confirm.
import { Bell, BellRing, Play } from "lucide-react";
import { assistantNameOf, waitsForYes, type AssistantCatalog, type AssistantChange, type AssistantProposal } from "@/lib/assistant";
import type { AssistantProgramme } from "@/lib/assistantGuide";
import { useTranslation } from "@/lib/i18n";
import { formatGuideDay, formatGuideTime } from "@/lib/iptvGuide";
import { formatGuideOffset } from "@/lib/iptvGuideFixes";
import { programmeReminder, remindedProgrammeIds, withProgrammeReminder } from "@/lib/programmeReminders";
import { useSportsPreferences } from "@/lib/sportsPreferences";
import { authClient, useAppPick } from "@/lib/store";
import type { MediaItem } from "@/lib/types";
import type { Exchange } from "./conversation";

const POSTER_URL = "https://image.tmdb.org/t/p/w185";
const MAX_NAMES = 6;

/** Fills the %1$s and %2$d places in texts shared with the Android app. */
export const fill = (text: string, ...values: Array<string | number>) => text.replace(/%(\d)\$[sd]/g, (place, index) => String(values[Number(index) - 1] ?? place));

/**
 * Nothing has changed until the first button here is pressed; afterwards it offers the way back.
 * Under suggestions to watch now the button is an extra: keep them as a row on Home.
 */
export function Decision({ exchange, current, disabled, onApply, onUndo }: {
  exchange: Exchange; current: boolean; disabled: boolean; onApply: (suggestion?: AssistantCatalog) => void; onUndo: () => void;
}) {
  const translateUi = useTranslation();
  const { catalogs, changes } = exchange.proposal!;
  const suggestion = waitsForYes(exchange.proposal!) ? undefined : catalogs.find((catalog) => catalog.count > 0);
  if (!suggestion && !waitsForYes(exchange.proposal!)) return null;
  const { applied } = exchange;
  return (
    <div className="st-assistant-actions">
      {applied && <span className="st-assistant-soft" role="status">{translateUi("Done")}</span>}
      {current && (applied
        ? <button type="button" className="st-btn" disabled={disabled} onClick={onUndo}>{translateUi("Undo")}</button>
        : suggestion ? <button type="button" className="st-btn" disabled={disabled} onClick={() => onApply(suggestion)}>{translateUi("Add as a row on Home")}</button>
        : <button type="button" className="st-btn is-primary" disabled={disabled} onClick={() => onApply()}>{changes.length ? translateUi("Save") : translateUi("Add")}</button>)}
    </div>
  );
}

function shortList(names: string[]) {
  const shown = names.slice(0, MAX_NAMES).join(", ");
  return names.length > MAX_NAMES ? `${shown} +${names.length - MAX_NAMES}` : shown;
}

export function CatalogCard({ catalog, onOpen }: { catalog: AssistantCatalog; onOpen: (item: MediaItem) => void }) {
  const translateUi = useTranslation();
  return (
    <div className="st-assistant-card">
      <strong dir="auto">{catalog.title}</strong>
      {catalog.show !== "titles" && <span className="st-assistant-soft">{catalog.count} {translateUi("titles")}</span>}
      {catalog.preview.length > 0 && (
        <ul className="st-assistant-titles">
          {catalog.preview.map((title) => (
            <li key={`${title.type}:${title.id}`}>
              <button type="button" onClick={() => onOpen({
                id: title.id, mediaType: title.type, title: title.title, year: title.year ? String(title.year) : "", image: title.poster ? POSTER_URL + title.poster : ""
              })}>
                {title.poster ? <img src={POSTER_URL + title.poster} alt="" loading="lazy" width={92} height={138} /> : <span className="st-assistant-poster" />}
                <span className="st-assistant-name">{title.title}</span>
                <small>{[title.year || "", title.rating && `★ ${title.rating}`].filter(Boolean).join(" ")}</small>
                {title.why && <small className="st-assistant-why" dir="auto">{title.why}</small>}
              </button>
            </li>
          ))}
        </ul>
      )}
      {catalog.notFound.length > 0 && <span className="st-assistant-soft">{fill(translateUi("Not found: %1$s"), shortList(catalog.notFound))}</span>}
    </div>
  );
}

/** Programmes from the TV guide: what is on now plays, what comes later can remind. */
export function Programmes({ programmes }: { programmes: AssistantProgramme[] }) {
  const translateUi = useTranslation();
  const { settings, activeProfile, iptvSnapshot, playChannel } = useAppPick("settings", "activeProfile", "iptvSnapshot", "playChannel");
  const { reminders, updateReminders } = useSportsPreferences(authClient, activeProfile?.id);
  const reminded = remindedProgrammeIds(reminders);
  const channels = iptvSnapshot.allChannels ?? iptvSnapshot.channels;
  const now = Date.now();
  return (
    <ul className="st-assistant-card st-assistant-programmes">
      {programmes.map(({ ref, program, channelIds, channelName }) => {
        const channel = channels.find((item) => channelIds.includes(item.id));
        const later = program.startUtcMillis > now;
        const reminder = programmeReminder(channelIds, program);
        const on = Boolean(reminder && reminded.has(reminder.eventId));
        const time = (ms: number) => formatGuideTime(ms, settings.clockFormat);
        const today = new Date(program.startUtcMillis).toDateString() === new Date(now).toDateString();
        return (
          <li key={ref}>
            <div>
              <strong dir="auto">{program.title}</strong>
              <span className="st-assistant-soft">
                {today ? time(program.startUtcMillis) : formatGuideDay(program.startUtcMillis, true, settings.clockFormat)}–{time(program.endUtcMillis)} · <bdi>{channelName}</bdi>
              </span>
            </div>
            {later ? reminder && (
              <button type="button" className="st-btn" aria-pressed={on} onClick={() => updateReminders((list) => withProgrammeReminder(list, reminder, !on))}>
                {on ? <BellRing size={16} aria-hidden="true" /> : <Bell size={16} aria-hidden="true" />}{on ? translateUi("Reminder on") : translateUi("Remind me")}
              </button>
            ) : channel && program.endUtcMillis > now && (
              <button type="button" className="st-btn" onClick={() => playChannel(channel)}><Play size={16} aria-hidden="true" />{translateUi("Watch now")}</button>
            )}
          </li>
        );
      })}
    </ul>
  );
}

export function Changes({ proposal }: { proposal: AssistantProposal }) {
  const translateUi = useTranslation();
  const nameOf = (ref: string) => assistantNameOf(proposal.context, ref);
  const describe = (change: AssistantChange) => {
    const names = shortList(change.targets.map(nameOf));
    switch (change.type) {
      case "group_hide": return `${translateUi("Hide")}: ${names}`;
      case "group_show": return `${translateUi("Show")}: ${names}`;
      case "group_show_only": return fill(translateUi("Show only: %1$s"), names);
      case "group_rename": case "catalog_rename": return `${translateUi("Rename")}: ${names} → ${change.name}`;
      case "catalog_remove": return `${translateUi("Remove")}: ${names}`;
      case "catalog_move": return `${translateUi("Move to position…").replace(/\s*(…|\.{3})/, "")} ${change.position}: ${names}`;
      case "group_order": case "channel_order": return `${translateUi("Move to top")}: ${names}`;
      case "group_favorite": case "channel_favorite": return `${translateUi("Add to favourites")}: ${names}`;
      case "group_unfavorite": case "channel_unfavorite": return `${translateUi("Remove from favourites")}: ${names}`;
      case "guide_use": return `${names} · ${translateUi("Use the guide of")} ${nameOf(change.source)}`;
      case "guide_none": return `${translateUi("No guide")}: ${names}`;
      case "guide_reset": return `${translateUi("The guide your provider matched")}: ${names}`;
      // The mark keeps the sign in front in Arabic and Hebrew.
      case "guide_offset": return `${translateUi("Guide times")}: ${names} \u200e${formatGuideOffset(change.minutes)}`;
      case "setting_set": {
        const before = proposal.context.settings.find((setting) => setting.ref === change.targets[0])?.value;
        return before ? fill(translateUi("%1$s: from %2$s to %3$s"), names, before, change.name) : `${names}: ${change.name}`;
      }
      default: return names;
    }
  };
  return <ul className="st-assistant-card">{proposal.changes.map((change, index) => <li key={index} dir="auto">{describe(change)}</li>)}</ul>;
}
