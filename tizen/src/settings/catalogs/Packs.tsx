// The windows of a catalog pack: what is in it before it is added, and removing it (Android's CatalogPackDialogs.kt).
import { F, Overlay } from "~/ui/focus";
import { Icon, Spinner, useT } from "~/ui/kit";
import type { Pack } from "./add";

export function PackWindow({ pack, busy, problem, onInstall, onClose }: { pack: Pack | null; busy: boolean; problem: string; onInstall: () => void; onClose: () => void }) {
  const t = useT();
  return <Overlay onClose={onClose} className="scrim" level={13}><div className="pack-window">
    {busy ? <div className="pack-busy"><Spinner ring size={40} /><p>{t("Loading catalog pack details...")}</p><F className="pack-button is-hidden" auto>{""}</F></div>
      : problem ? <><h2 className="is-danger">{t("Import Failed")}</h2><p>{problem}</p><div className="pack-buttons"><F className="pack-button" auto onOk={onClose}>{t("Close")}</F></div></>
        : pack && <><h2>{t("Import Catalog Pack / Collections")}</h2><h3>{pack.name}</h3>
          {pack.author && <small>{t("Author: %1$s • v%2$s", pack.author, pack.version || "1.0.0")}</small>}
          {pack.description && <p>{pack.description}</p>}
          <small className="pack-count">{t("Catalogs included (%1$d):", pack.catalogs.length)}</small>
          <div className="pack-list">{pack.catalogs.map((item) => <span key={item.url}><Icon name="widgets" size={16} /><b>{item.name}</b></span>)}</div>
          <Buttons yes={t("Install Pack")} onYes={onInstall} onClose={onClose} /></>}
  </div></Overlay>;
}
export function RemovePack({ name, onYes, onClose }: { name: string; onYes: () => void; onClose: () => void }) {
  const t = useT();
  return <Overlay onClose={onClose} className="scrim" level={13}><div className="pack-window is-small"><h2 className="is-danger">{t("Delete Catalog Pack")}</h2><p>{t('Do you want to delete the pack "%1$s"? This will remove all catalogs that were imported with this pack.', name)}</p><Buttons yes={t("Delete Pack")} onYes={() => { onClose(); onYes(); }} onClose={onClose} /></div></Overlay>;
}
function Buttons({ yes, onYes, onClose }: { yes: string; onYes: () => void; onClose: () => void }) {
  const t = useT();
  return <div className="pack-buttons" data-group=""><F className="pack-button" auto onOk={onYes}>{yes}</F><F className="pack-button" onOk={onClose}>{t("Cancel")}</F></div>;
}
