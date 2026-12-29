// The windows of Live TV: the menu of a channel, its folders and name, its guide, one programme
// (ChannelContextMenu, ChannelEditDialogs, GuideFixDialog, ProgrammeInfo).
import { useMemo, useState, type ReactNode } from "react";
import { channelListName, isInFolder, MAX_CHANNEL_FOLDERS } from "@/lib/iptvChannelEdits";
import { formatGuideOffset, GUIDE_OFFSET_STEP_MINUTES, GUIDE_SOURCE_NONE, guideChannelOf, guidePlaylistIdOf, MAX_GUIDE_OFFSET_MINUTES, prepareGuideCandidates, rankGuideCandidates, type GuideFixes } from "@/lib/iptvGuideFixes";
import type { IptvChannel, IptvChannelFolder, IptvNowNext, IptvProgram } from "@/lib/types";
import { F, Overlay } from "~/ui/focus";
import { Icon, TextField, useDebounced, useT } from "~/ui/kit";
import type { IconName } from "~/ui/icons";
import { rangeText } from "./model";
import { startsIn } from "./Guide";

export interface Action { label: string; icon: IconName; run: () => void }

export function ChannelMenu({ title, actions, onClose }: { title: string; actions: Action[]; onClose: () => void }) {
  const t = useT();
  return <Overlay className="live-menu" onClose={onClose} onKey={(press) => { if (press.key === "menu") { onClose(); return true; } return press.key === "okLong"; }}>
    <div className="live-menu-card" data-scroll="y" data-edge="12" data-group="" data-lock="all">
      <h3>{title}</h3>
      {actions.map((action, index) => <F key={action.label} className="live-menu-row" auto={index === 0} onOk={() => { onClose(); action.run(); }}><Icon name={action.icon} size={16} /><span>{t(action.label)}</span></F>)}
    </div>
  </Overlay>;
}

function Options({ title, text, onClose, className = "", children }: { title: string; text: string; onClose: () => void; className?: string; children: ReactNode }) {
  return <Overlay className="scrim is-light" onClose={onClose}>
    <div className={`live-options ${className}`}><h2>{title}</h2><p>{text}</p>{children}</div>
  </Overlay>;
}
function Option({ title, text, selected = false, icon, auto, onOk }: { title: string; text?: string; selected?: boolean; icon?: IconName; auto?: boolean; onOk: () => void }) {
  return <F className="live-option" auto={auto} onOk={onOk}>
    <span className="live-option-box">{selected ? <Icon name="check" size={20} className="is-accent" /> : icon && <Icon name={icon} size={18} />}</span>
    <span className="grow"><b>{title}</b>{text && <small>{text}</small>}</span>
  </F>;
}

export type Edit = { kind: "rename"; channel: IptvChannel } | { kind: "folders"; channel: IptvChannel } | { kind: "newFolder"; channel: IptvChannel } | { kind: "folder"; id: string } | { kind: "renameFolder"; id: string };

export function NameDialog({ title, hint, value, onClose, onName }: { title: string; hint: string; value: string; onClose: () => void; onName: (name: string) => void }) {
  const t = useT();
  const [name, setName] = useState(value);
  return <Overlay className="name-scrim" onClose={onClose}>
    <div className="name-dialog">
      <h2>{title}</h2>
      <TextField value={name} onChange={setName} onDone={onName} placeholder={hint} auto />
      <div data-group=""><F className="name-button" onOk={onClose}>{t("Cancel").toUpperCase()}</F><F className="name-button" onOk={() => onName(name)}>{t("OK")}</F></div>
    </div>
  </Overlay>;
}

export function EditDialogs({ edit, folders, onOpen, change, rename }: {
  edit: Edit; folders: IptvChannelFolder[]; onOpen: (next: Edit | null) => void;
  change: { toggle: (id: string, channel: IptvChannel, inside: boolean) => void; create: (name: string, channel: IptvChannel) => void; rename: (id: string, name: string) => void; move: (id: string, by: -1 | 1) => void; numbers: (id: string, own: boolean) => void; remove: (id: string) => void };
  rename: (channel: IptvChannel, name: string) => void;
}) {
  const t = useT();
  const close = () => onOpen(null);
  const [deleting, setDeleting] = useState(false);
  const folder = "id" in edit ? folders.find(({ id }) => id === edit.id) : undefined;
  if (edit.kind === "rename") return <NameDialog title={t("Rename channel")} hint={channelListName(edit.channel)} value={edit.channel.name} onClose={close} onName={(name) => { rename(edit.channel, name.trim() === channelListName(edit.channel).trim() ? "" : name); close(); }} />;
  if (edit.kind === "newFolder") return <NameDialog title={t("New folder")} hint={t("Name of the folder")} value="" onClose={close} onName={(name) => { if (name.trim()) change.create(name, edit.channel); close(); }} />;
  if (edit.kind === "folders") return <Options title={t("Folders")} text={edit.channel.name} onClose={close}>
    <div className="live-options-list" data-scroll="y" data-edge="12" data-group="" data-lock="all">
      {folders.map((item, index) => { const inside = isInFolder(item, edit.channel); return <Option key={item.id} auto={index === 0} title={item.name} text={t(item.channels.length === 1 ? "%1$d channel" : "%1$d channels", item.channels.length)} selected={inside} onOk={() => change.toggle(item.id, edit.channel, !inside)} />; })}
      {folders.length < MAX_CHANNEL_FOLDERS && <Option auto={!folders.length} title={t("New folder")} icon="add" onOk={() => onOpen({ kind: "newFolder", channel: edit.channel })} />}
    </div>
  </Options>;
  if (!folder) return null;
  if (edit.kind === "renameFolder") return <NameDialog title={t("Rename folder")} hint={folder.name} value={folder.name} onClose={close} onName={(name) => { change.rename(folder.id, name); close(); }} />;
  return deleting ? <Options key="delete" title={t("Delete %1$s?", folder.name)} text={t("Only the folder goes. The channels stay in your lists.")} onClose={close}>
    <Option auto title={t("Cancel")} icon="close" onOk={() => setDeleting(false)} />
    <Option title={t("Delete folder")} icon="del" onOk={() => { change.remove(folder.id); close(); }} />
  </Options> : <Options key="folder" title={folder.name} text={t("To add a channel, hold OK or press long on it and choose Folders.")} onClose={close}>
    <Option auto title={t("Rename folder")} icon="edit" onOk={() => onOpen({ kind: "renameFolder", id: folder.id })} />
    {folders.length > 1 && <Option title={t("Move folder up")} icon="keyUp" onOk={() => change.move(folder.id, -1)} />}
    {folders.length > 1 && <Option title={t("Move folder down")} icon="keyDown" onOk={() => change.move(folder.id, 1)} />}
    <Option title={t("Number channels 1, 2, 3")} selected={!folder.listNumbers} onOk={() => change.numbers(folder.id, !folder.listNumbers)} />
    <Option title={t("Delete folder")} icon="del" onOk={() => setDeleting(true)} />
  </Options>;
}

/** Shows another channel's guide for this one, and moves the times of a whole playlist. */
export function GuideFix({ channel, channels, guide, fixes, sourceName, onPick, onOffset, onClose }: { channel: IptvChannel; channels: IptvChannel[]; guide: Record<string, IptvNowNext>; fixes: GuideFixes; sourceName: (id: string) => string | undefined; onPick: (id: string | null) => void; onOffset: (playlist: string, minutes: number) => void; onClose: () => void }) {
  const t = useT();
  const [query, setQuery] = useState("");
  const typed = useDebounced(query, 150);
  const prepared = useMemo(() => prepareGuideCandidates(channels.filter((item) => item.id !== channel.id), channelListName), [channels, channel.id]);
  const ranked = useMemo(() => rankGuideCandidates(channelListName(channel), typed, prepared, (item) => Boolean(guide[item.id]?.now)), [channel, typed, prepared, guide]);
  const current = fixes.sources[channel.id];
  const chosen = current && current !== GUIDE_SOURCE_NONE ? channels.find((item) => item.id === current) : undefined;
  const shown = chosen && !ranked.some((item) => item.id === chosen.id) ? [chosen, ...ranked] : ranked;
  const from = guideChannelOf(fixes, channel.id), playlist = from ? guidePlaylistIdOf(from) : "", name = playlist ? sourceName(playlist) : undefined;
  const offset = fixes.offsets[playlist] ?? 0;
  const step = (by: number) => onOffset(playlist, Math.max(-MAX_GUIDE_OFFSET_MINUTES, Math.min(MAX_GUIDE_OFFSET_MINUTES, offset + by)));
  return <Options className="is-wide" title={t("Fix guide")} text={channel.name} onClose={onClose}>
    {name && <F className="live-option live-offset" auto onKey={(press) => { if (press.key !== "left" && press.key !== "right") return false; step(press.key === "left" ? -GUIDE_OFFSET_STEP_MINUTES : GUIDE_OFFSET_STEP_MINUTES); return true; }}>
      <span className="live-option-box"><Icon name="schedule" size={20} className="is-accent" /></span>
      <span className="grow"><b>{t("Guide times")}</b><small>{t("Moves every programme of %1$s. Use it when shows start earlier or later than listed.", name)}</small></span>
      <span className="live-offset-step"><Icon name="remove" size={18} /></span><span className={`live-offset-value ${offset ? "" : "is-zero"}`}>{formatGuideOffset(offset)}</span><span className="live-offset-step"><Icon name="add" size={18} /></span>
    </F>}
    <p className="live-options-label">{t("Use the guide of")}</p>
    <TextField className="live-options-search" icon="search" value={query} onChange={setQuery} placeholder={t("Search for a channel")} />
    <div className="live-options-list" data-scroll="y" data-edge="12" data-group="">
      <Option auto={!name} title={t("Automatic")} text={t("The guide your provider matched")} selected={!current} onOk={() => onPick(null)} />
      <Option title={t("No guide")} text={t("Hide a guide that is wrong")} selected={current === GUIDE_SOURCE_NONE} onOk={() => onPick(GUIDE_SOURCE_NONE)} />
      {shown.map((item) => { const now = guide[item.id]?.now?.title; return <Option key={item.id} title={item.name} text={[now && `▶ ${now}`, sourceName(guidePlaylistIdOf(item.id))].filter(Boolean).join("  ·  ")} selected={item.id === current} onOk={() => onPick(item.id)} />; })}
      {!shown.length && <p className="live-options-empty">{t(typed.trim() ? "No channels found" : "No similar channels. Search for one by name.")}</p>}
    </div>
  </Options>;
}

export function ProgrammeDialog({ channel, program, now, reminded, onRemind, onWatch, onClose }: { channel: IptvChannel; program: IptvProgram; now: number; reminded: boolean; onRemind: () => void; onWatch: () => void; onClose: () => void }) {
  const t = useT();
  const category = (program as { category?: string }).category?.trim();
  return <Overlay className="scrim" onClose={onClose}>
    <div className="dialog programme-dialog">
      <h2>{program.title}</h2>
      <h4>{[channel.name, `${rangeText(program.startUtcMillis, program.endUtcMillis)}`, startsIn(t, program.startUtcMillis, now)].filter(Boolean).join("  ·  ")}</h4>
      {category && <h4>{category}</h4>}
      {program.description?.trim() && <p>{program.description.trim()}</p>}
      <div className="programme-actions" data-group="">
        <F className="text-button" auto={program.startUtcMillis <= now} onOk={() => { onClose(); onWatch(); }}>{t("Watch Live")}</F>
        {program.startUtcMillis > now && <F className="text-button is-accent" auto onOk={() => { onClose(); onRemind(); }}>{t(reminded ? "Reminder on" : "Remind me")}</F>}
      </div>
    </div>
  </Overlay>;
}

/** The programme on now is also a film or series: watch the channel, or that. */
export function FilmDialog({ channel, program, onWatch, onFilm, onClose }: { channel: IptvChannel; program: IptvProgram; onWatch: () => void; onFilm: () => void; onClose: () => void }) {
  const t = useT();
  return <Overlay className="scrim" onClose={onClose}>
    <div className="dialog programme-dialog">
      <h2>{program.title}</h2><h4>{channel.name}</h4><h4 className="is-large">{rangeText(program.startUtcMillis, program.endUtcMillis)}</h4>
      <span className="live-badge">{t("LIVE")}</span>
      <div className="programme-actions" data-group=""><F className="text-button" auto onOk={() => { onClose(); onWatch(); }}>{t("Watch Live")}</F><F className="text-button is-accent" onOk={() => { onClose(); onFilm(); }}>{t("Stream Now")}</F></div>
    </div>
  </Overlay>;
}

export function Notice({ title, text, onClose }: { title: string; text: string; onClose: () => void }) {
  const t = useT();
  return <Overlay className="scrim" onClose={onClose}><div className="dialog"><h2>{title}</h2><p>{text}</p><div className="programme-actions"><F className="text-button" auto onOk={onClose}>{t("OK")}</F></div></div></Overlay>;
}
