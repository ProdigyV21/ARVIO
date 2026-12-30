"use client";
import { useTranslation } from "@/lib/i18n";
import { ArrowDown, ArrowUp, Bell, CalendarClock, ExternalLink, EyeOff, Folder, FolderMinus, Pencil, Play, Star, X } from "lucide-react";
import { useEffect, useRef } from "react";
import type { IptvChannel } from "@/lib/types";

export type ChannelMenuState = { channel: IptvChannel; anchor: HTMLElement | null };

/**
 * Channel context menu (long-press / right-click / menu key), like Android's
 * ChannelContextMenu: favourite, reorder favourites, hide the channel's group.
 */
export function ChannelMenu({ state, groupName, favorite, canMoveUp, canMoveDown, nextShowTitle, onNextShow, onPlay, onOpenInVlc, onToggleFavorite, onMove, onHideGroup, onFixGuide, onRename, onFolders, folder, onClose }: {
  state: ChannelMenuState;
  /** The channel's category as shown on the Live TV page (the user's own name when set). */
  groupName?: string;
  favorite: boolean;
  canMoveUp: boolean;
  canMoveDown: boolean;
  /** The channel's next show: opens its details with Remind me. */
  nextShowTitle?: string;
  onNextShow?: () => void;
  onPlay: () => void;
  onOpenInVlc: () => void;
  onToggleFavorite: () => void;
  onMove: (direction: -1 | 1) => void;
  onHideGroup: () => void;
  /** Opens "Fix guide": another channel's guide, none, or a time correction. */
  onFixGuide?: () => void;
  onRename: () => void;
  /** Opens the list of folders to put the channel in. */
  onFolders: () => void;
  /** Set while a folder is open: the channel's place in it. */
  folder?: { canMoveUp: boolean; canMoveDown: boolean; onMove: (direction: -1 | 1) => void; onRemove: () => void };
  onClose: () => void;
}) {
  const translateUi = useTranslation();
  const dialog = useRef<HTMLDialogElement>(null);
  useEffect(() => {
    const element = dialog.current;
    if (!element) return undefined;
    if (!element.open) element.showModal();
    element.querySelector<HTMLButtonElement>("button:not(:disabled)")?.focus();
    const anchor = state.anchor;
    return () => { if (anchor?.isConnected) anchor.focus({ preventScroll: true }); };
  }, [state]);
  const run = (action: () => void) => () => { action(); onClose(); };
  const group = groupName || state.channel.group?.trim() || translateUi("Ungrouped");
  return (
    <dialog ref={dialog} className="livetv-channel-menu" aria-label={translateUi("Channel options for {value0}", { value0: state.channel.name })}
      onCancel={(event) => { event.preventDefault(); onClose(); }}
      onClick={(event) => { if (event.target === event.currentTarget) onClose(); }}>
      <header><strong>{state.channel.name}</strong><button type="button" onClick={onClose} aria-label={translateUi("Close")}><X size={18} /></button></header>
      <div role="menu" aria-label={translateUi("Channel options")}>
        <button type="button" role="menuitem" onClick={run(onPlay)}><Play size={17} fill="currentColor" />{translateUi("Watch")}</button>
        <button type="button" role="menuitem" onClick={run(onOpenInVlc)}><ExternalLink size={17} />{translateUi("Open in VLC")}</button>
        {nextShowTitle && onNextShow && <button type="button" role="menuitem" onClick={() => { onClose(); onNextShow(); }}><Bell size={17} /><span className="livetv-menu-next">{nextShowTitle}</span></button>}
        <button type="button" role="menuitem" onClick={run(onToggleFavorite)}><Star size={17} fill={favorite ? "currentColor" : "none"} />{favorite ? translateUi("Remove favorite") : translateUi("Add favorite")}</button>
        {favorite && <button type="button" role="menuitem" disabled={!canMoveUp} onClick={run(() => onMove(-1))}><ArrowUp size={17} />{translateUi("Move favorite up")}</button>}
        {favorite && <button type="button" role="menuitem" disabled={!canMoveDown} onClick={run(() => onMove(1))}><ArrowDown size={17} />{translateUi("Move favorite down")}</button>}
        {folder && <button type="button" role="menuitem" disabled={!folder.canMoveUp} onClick={run(() => folder.onMove(-1))}><ArrowUp size={17} />{translateUi("Move up in folder")}</button>}
        {folder && <button type="button" role="menuitem" disabled={!folder.canMoveDown} onClick={run(() => folder.onMove(1))}><ArrowDown size={17} />{translateUi("Move down in folder")}</button>}
        {folder && <button type="button" role="menuitem" onClick={run(folder.onRemove)}><FolderMinus size={17} />{translateUi("Remove from folder")}</button>}
        <button type="button" role="menuitem" onClick={() => { onClose(); onFolders(); }}><Folder size={17} />{translateUi("Folders")}</button>
        <button type="button" role="menuitem" onClick={() => { onClose(); onRename(); }}><Pencil size={17} />{translateUi("Rename channel")}</button>
        {onFixGuide && <button type="button" role="menuitem" onClick={() => { onClose(); onFixGuide(); }}><CalendarClock size={17} />{translateUi("Fix guide")}</button>}
        <button type="button" role="menuitem" onClick={run(onHideGroup)}><EyeOff size={17} />{translateUi("Hide category {value0}", { value0: group })}</button>
      </div>
    </dialog>
  );
}
