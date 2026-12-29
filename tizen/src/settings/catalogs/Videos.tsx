// The videos of the YouTube row: add, move, remove (Android's YouTubeCollectionModal.kt).
import { useState } from "react";
import type { CatalogConfig } from "@/lib/types";
import { decodeYouTubeVideos, YOUTUBE_SOURCE_REF_PREFIX } from "@/lib/youtubeCollection";
import { F, focusElement, Overlay, type Press } from "~/ui/focus";
import { Icon, Img, useT } from "~/ui/kit";
import { toast } from "~/ui/Toast";

const ACTIONS = ["arrowUpward", "arrowDownward", "del"] as const, SAYS = ["%1$d • OK: move up", "%1$d • OK: move down", "%1$d • OK: remove"];
export function Videos({ catalog, onChange, onAdd, onRename, onClose }: { catalog: CatalogConfig; onChange: (sourceRef: string) => void; onAdd: () => void; onRename: () => void; onClose: () => void }) {
  const t = useT();
  const videos = decodeYouTubeVideos(catalog.sourceRef);
  const [on, setOn] = useState<string | null>(null), [action, setAction] = useState(2), [armed, setArmed] = useState<string | null>(null);
  const put = (next: typeof videos) => onChange(YOUTUBE_SOURCE_REF_PREFIX + JSON.stringify(next));
  const run = (at: number) => {
    const video = videos[at];
    if (action < 2) {
      const to = at + (action === 0 ? -1 : 1);
      setArmed(null);
      if (to < 0 || to >= videos.length) return;
      const next = [...videos];
      next.splice(to, 0, next.splice(at, 1)[0]);
      put(next);
    } else if (armed === video.id) { setArmed(null); window.setTimeout(() => focusElement(document.querySelectorAll<HTMLElement>(".video-row")[Math.min(at + 2, videos.length)]), 0); put(videos.filter((item) => item.id !== video.id)); toast(t("Removed %1$s", video.title), "success"); }
    else setArmed(video.id);
  };
  const keys = ({ key }: Press) => { if (key !== "left" && key !== "right") return false; if (on) { setArmed(null); setAction((now) => Math.min(2, Math.max(0, now + (key === "right" ? 1 : -1)))); } return true; };
  const enter = (id: string | null) => { setOn(id); setArmed(null); };
  return <Overlay onClose={onClose} className="scrim" level={11} onKey={keys}><div className="videos">
    <h2>{catalog.name}</h2>
    <small>{videos.length ? t("Videos: %1$d • shown on Home in this order • Left/Right: move or remove", videos.length) : t("No videos yet. Add a YouTube link.")}</small>
    <div className="videos-list" data-scroll="y" data-edge="30" data-group="" data-lock="all">
      <F className="video-row" auto onFocus={() => enter(null)} onOk={onAdd}><span className="grow"><b>{t("Add YouTube link")}</b><small>{t("Paste a youtu.be or youtube.com video link")}</small></span><i className="is-row"><Icon name="add" size={20} /></i></F>
      <F className="video-row" onFocus={() => enter(null)} onOk={onRename}><span className="grow"><b>{t("Rename row")}</b><small>{catalog.name}</small></span><i className="is-row"><Icon name="edit" size={20} /></i></F>
      {videos.map((video, index) => <F key={video.id} className={`video-row ${armed === video.id ? "is-danger" : ""}`} onFocus={() => enter(video.id)} onOk={() => run(index)}>
        <span className="video-picture"><Img src={`https://i.ytimg.com/vi/${video.id}/hqdefault.jpg`} /></span>
        <span className="grow"><b>{video.title}</b><small>{armed === video.id ? t("Press OK again to remove") : on === video.id ? t(SAYS[action], index + 1) : index + 1}</small></span>
        {ACTIONS.map((icon, at) => <i key={icon} className={`${on === video.id && action === at ? "is-now" : ""} ${(at === 0 && index === 0) || (at === 1 && index === videos.length - 1) ? "is-off" : ""}`}><Icon name={icon} size={20} /></i>)}
      </F>)}
    </div>
  </div></Overlay>;
}
