// "Add to list": the own lists of Trakt and MDBList, ticked when the title is on them.
import { useEffect, useState } from "react";
import { mdblistClient } from "@/lib/mdblist";
import { useAppPick } from "@/lib/store";
import { traktClient } from "@/lib/store/clients";
import type { MediaItem } from "@/lib/types";
import { toast } from "~/ui/Toast";
import { F } from "~/ui/focus";
import { Dialog, Icon, Spinner, useT } from "~/ui/kit";

interface List { id: string; name: string; provider: "Trakt" | "MDBList"; has: boolean }
type Row = Record<string, any>;
// Both clients sign their own requests; the lists only need two more paths.
const trakt = <R,>(path: string, body?: unknown): Promise<R> => (traktClient as any).refreshIfNeeded().then((token: { access_token: string }) => (traktClient as any).trakt(path, { headers: { "x-user-token": token.access_token }, ...(body ? { method: "POST", body: JSON.stringify(body) } : {}) }));
const mdblist = <R,>(path: string, body?: unknown): Promise<R> => (mdblistClient as any).request(path, body ? { method: "POST", body: JSON.stringify(body) } : undefined);

export function useCanAddToList(): boolean {
  useAppPick("traktConnected", "mdblistConnected");
  return traktClient.isConnected || mdblistClient.isConnected;
}

async function listsFor(item: MediaItem): Promise<List[]> {
  const kind = item.mediaType === "movie" ? "movie" : "show";
  const fromTrakt = async (): Promise<List[]> => {
    if (!traktClient.isConnected) return [];
    const lists = await traktClient.userLists() as Row[];
    return Promise.all(lists.map(async (list) => {
      const id = String(list.ids?.trakt ?? list.ids?.slug);
      const items = await traktClient.listItems(id).catch(() => []) as Row[];
      return { id, name: String(list.name), provider: "Trakt" as const, has: items.some((entry) => entry[kind]?.ids?.tmdb === item.id) };
    }));
  };
  const fromMdblist = async (): Promise<List[]> => {
    if (!mdblistClient.isConnected) return [];
    const lists = await mdblist<Row[]>("/lists/user");
    return Promise.all(lists.filter((list) => !list.dynamic).map(async (list) => {
      const items = await mdblist<Row[] | Row>(`/lists/${list.id}/items?limit=1000&unified=true`).catch(() => []);
      return { id: String(list.id), name: String(list.name), provider: "MDBList" as const, has: (Array.isArray(items) ? items : []).some((entry) => (entry.ids?.tmdb ?? entry.id) === item.id && entry.mediatype === kind) };
    }));
  };
  return (await Promise.all([fromTrakt().catch(() => []), fromMdblist().catch(() => [])])).flat();
}

export function AddToList({ item, onClose }: { item: MediaItem; onClose: () => void }) {
  const t = useT();
  const [lists, setLists] = useState<List[] | null>(null);
  useEffect(() => { let active = true; void listsFor(item).then((found) => { if (active) setLists(found); }); return () => { active = false; }; }, [item]);
  const change = async (list: List) => {
    const add = !list.has, movie = item.mediaType === "movie";
    try {
      if (list.provider === "Trakt") await trakt(`/users/me/lists/${list.id}/items${add ? "" : "/remove"}`, { [movie ? "movies" : "shows"]: [{ ids: { tmdb: item.id } }] });
      else await mdblist(`/lists/${list.id}/items/${add ? "add" : "remove"}`, { [movie ? "movies" : "shows"]: [{ tmdb: item.id }] });
      setLists((all) => all!.map((entry) => entry === list ? { ...entry, has: add } : entry));
      toast(t(add ? "Added to %1$s" : "Removed from %1$s", list.name));
    } catch { toast(t("Could not update %1$s", list.name)); }
  };
  return <Dialog title={t("Add to list")} text={item.title} onClose={onClose} className="picker">
    {!lists ? <div className="dialog-wait"><Spinner />{t("Loading your lists…")}</div> : !lists.length ? <p>{t("No lists on your connected services")}</p>
      : <div className="picker-list" data-scroll="y" data-group="" data-lock="all">{lists.map((list, index) => <F key={`${list.provider}${list.id}`} auto={index === 0} className="picker-row" onOk={() => void change(list)}><span className="grow"><b>{list.name}</b><small>{list.provider}</small></span>{list.has && <Icon name="check" size={18} />}</F>)}</div>}
  </Dialog>;
}
