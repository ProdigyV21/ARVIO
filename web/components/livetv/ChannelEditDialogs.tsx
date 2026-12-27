"use client";
import { useTranslation } from "@/lib/i18n";
import { ArrowDown, ArrowUp, Check, FolderPlus, RotateCcw, Trash2, X } from "lucide-react";
import { useEffect, useRef, useState, type ReactNode } from "react";
import { MAX_CHANNEL_FOLDERS, MAX_CHANNEL_NAME_LENGTH, channelListName, cleanChannelEditName, isInFolder } from "@/lib/iptvChannelEdits";
import type { IptvChannel, IptvChannelFolder } from "@/lib/types";

/** The dialogs behind "Rename channel", "Folders" and a folder's pencil. All of it syncs to every ARVIO app. */
function EditDialog({ title, subtitle, onClose, children }: { title: string; subtitle?: string; onClose: () => void; children: ReactNode }) {
  const translateUi = useTranslation();
  const dialog = useRef<HTMLDialogElement>(null);
  useEffect(() => {
    const element = dialog.current;
    if (!element) return;
    if (!element.open) element.showModal();
    element.querySelector<HTMLElement>("[data-first-focus]")?.focus();
  }, []);
  return (
    <dialog ref={dialog} className="livetv-channel-menu livetv-guidefix" aria-label={title}
      onCancel={(event) => { event.preventDefault(); onClose(); }}
      onClick={(event) => { if (event.target === event.currentTarget) onClose(); }}>
      <header>
        <div className="livetv-guidefix-title"><strong>{title}</strong>{subtitle && <small>{subtitle}</small>}</div>
        <button type="button" onClick={onClose} aria-label={translateUi("Close")}><X size={18} /></button>
      </header>
      {children}
    </dialog>
  );
}

function NameForm({ value, label, first, onSave }: { value: string; label: string; first?: boolean; onSave: (name: string) => void }) {
  const translateUi = useTranslation();
  const [name, setName] = useState(value);
  return (
    <form className="livetv-edit-name" onSubmit={(event) => { event.preventDefault(); if (cleanChannelEditName(name)) { onSave(name); setName(value); } }}>
      <input data-first-focus={first ? "" : undefined} value={name} maxLength={MAX_CHANNEL_NAME_LENGTH} placeholder={label} aria-label={label}
        onFocus={(event) => event.currentTarget.select()} onChange={(event) => setName(event.target.value)} />
      <button type="submit" className="primary" disabled={!cleanChannelEditName(name)}>{translateUi("Save")}</button>
    </form>
  );
}

export function RenameChannelDialog({ channel, onSave, onClose }: { channel: IptvChannel; onSave: (name: string) => void; onClose: () => void }) {
  const translateUi = useTranslation();
  const original = channelListName(channel);
  return (
    <EditDialog title={translateUi("Rename channel")} subtitle={original} onClose={onClose}>
      <NameForm value={channel.name} label={translateUi("Rename channel")} first onSave={onSave} />
      {channel.name !== original && <button type="button" className="livetv-guidefix-option" onClick={() => onSave("")}>
        <RotateCcw size={17} />{translateUi("Restore original name")}</button>}
    </EditDialog>
  );
}

export function ChannelFoldersDialog({ channel, folders, onToggle, onCreate, onClose }: {
  channel: IptvChannel;
  folders: IptvChannelFolder[];
  onToggle: (id: string, inside: boolean) => void;
  onCreate: (name: string) => void;
  onClose: () => void;
}) {
  const translateUi = useTranslation();
  const [creating, setCreating] = useState(!folders.length);
  return (
    <EditDialog title={translateUi("Folders")} subtitle={channel.name} onClose={onClose}>
      {folders.length > 0 && <div className="livetv-guidefix-list" role="group" aria-label={translateUi("Folders")}>
        {folders.map((folder, index) => {
          const inside = isInFolder(folder, channel);
          return (
            <button key={folder.id} type="button" role="checkbox" aria-checked={inside} className="livetv-guidefix-option"
              data-first-focus={index === 0 ? "" : undefined} onClick={() => onToggle(folder.id, !inside)}>
              <span className="livetv-edit-box" aria-hidden="true">{inside && <Check size={14} />}</span>
              <span className="livetv-guidefix-text"><strong>{folder.name}</strong></span>
            </button>
          );
        })}
      </div>}
      {creating
        ? <NameForm key={folders.length} value="" label={translateUi("Name of the folder")} first={!folders.length} onSave={(name) => { onCreate(name); setCreating(false); }} />
        : folders.length < MAX_CHANNEL_FOLDERS && <button type="button" className="livetv-guidefix-option" onClick={() => setCreating(true)}>
          <FolderPlus size={17} />{translateUi("New folder")}</button>}
    </EditDialog>
  );
}

export function FolderDialog({ folder, canMoveUp, canMoveDown, onRename, onMove, onDelete, onClose }: {
  folder: IptvChannelFolder;
  canMoveUp: boolean;
  canMoveDown: boolean;
  onRename: (name: string) => void;
  onMove: (direction: -1 | 1) => void;
  onDelete: () => void;
  onClose: () => void;
}) {
  const translateUi = useTranslation();
  const [deleting, setDeleting] = useState(false);
  if (deleting) return (
    <EditDialog key="delete" title={translateUi("Delete folder")} subtitle={folder.name} onClose={onClose}>
      <p className="livetv-guidefix-empty">{translateUi("Only the folder goes. The channels stay in your lists.")}</p>
      <div className="livetv-edit-actions">
        <button type="button" className="secondary" data-first-focus="" onClick={() => setDeleting(false)}>{translateUi("Cancel")}</button>
        <button type="button" className="danger" onClick={onDelete}>{translateUi("Delete folder")}</button>
      </div>
    </EditDialog>
  );
  return (
    <EditDialog key="edit" title={folder.name} onClose={onClose}>
      <NameForm key={folder.name} value={folder.name} label={translateUi("Name of the folder")} first onSave={(name) => { onRename(name); onClose(); }} />
      <button type="button" className="livetv-guidefix-option" disabled={!canMoveUp} onClick={() => onMove(-1)}><ArrowUp size={17} />{translateUi("Move folder up")}</button>
      <button type="button" className="livetv-guidefix-option" disabled={!canMoveDown} onClick={() => onMove(1)}><ArrowDown size={17} />{translateUi("Move folder down")}</button>
      <button type="button" className="livetv-guidefix-option" onClick={() => setDeleting(true)}><Trash2 size={17} />{translateUi("Delete folder")}</button>
    </EditDialog>
  );
}
