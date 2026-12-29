// App Update and Privacy & Data (Android's AccountsSettings.kt). The TV updates its apps itself and
// this app sends no statistics or crash reports, so there is less to choose than on Android.
import { useState } from "react";
import { openLink } from "~/platform/tv";
import { Qr } from "~/profiles/CloudSignIn";
import { F, Overlay } from "~/ui/focus";
import { useT } from "~/ui/kit";
import { Above, Single } from "../rows";

export function UpdatesPage() {
  const t = useT();
  return <div className="set-singles"><Single title={t("App Update")} about={t("ARVIO V%1$s", process.env.ARVIO_TV_VERSION ?? "")} /></div>;
}

const PRIVACY = "https://arvio.tv/privacy", DELETION = "https://auth.arvio.tv/delete";
export function PrivacyPage() {
  const t = useT(), open = t("Open");
  const [link, setLink] = useState<[string, string] | null>(null), [credits, setCredits] = useState(false);
  return <div className="set-singles">
    <Single title={t("Privacy policy")} about={t("Read how ARVIO processes data, retention policies, data providers, and your privacy rights")} value={open} onOk={() => setLink([t("Privacy policy"), PRIVACY])} />
    <Single title={t("Delete cloud account and data")} about={t("Open the secure ARVIO Cloud account deletion page")} value={open} onOk={() => setLink([t("Delete cloud account and data"), DELETION])} />
    <Single title={t("About & Credits")} about={t("Metadata attribution and copyright information")} value={open} onOk={() => setCredits(true)} />
    <Above>{link && <LinkWindow title={link[0]} url={link[1]} onClose={() => setLink(null)} />}
    {credits && <Credits onClose={() => setCredits(false)} />}</Above>
  </div>;
}

/** A page for the phone: the code to scan, the address, or the browser of the TV. */
export function LinkWindow({ title, about, url, onClose }: { title: string; about?: string; url: string; onClose: () => void }) {
  const t = useT();
  return <Overlay onClose={onClose} className="scrim" level={13}><div className="link-window">
    <h2>{title}</h2>{about && <p>{about}</p>}<div className="setup-qr"><Qr text={url} /></div><b>{url.replace(/^https?:\/\//, "")}</b>
    <div data-group=""><F className="grey-button" onOk={() => openLink(url, () => undefined)}>{t("Open")}</F><F className="grey-button is-white" auto onOk={onClose}>{t("Close")}</F></div>
  </div></Overlay>;
}
function Credits({ onClose }: { onClose: () => void }) {
  const t = useT();
  const [link, setLink] = useState<[string, string] | null>(null);
  return <Overlay onClose={onClose} className="scrim"><div className="storage is-credits" data-scroll="y" data-edge="40">
    <h1>ARVIO</h1><h2>{t("About & Credits")}</h2>
    <img src="tmdb-logo.svg" alt="TMDB" />
    <p>{t("This product uses the TMDB API but is not endorsed or certified by TMDB.")}</p>
    <p>{t("Sports data and artwork provided by TheSportsDB.")}</p>
    <F className="grey-button" onOk={() => setLink(["TheSportsDB", "https://www.thesportsdb.com"])}>TheSportsDB</F>
    <p>{t("Contains skip times from IntroHater (introhater.com), available under the ODbL.")}</p>
    <p>{t("Contains movie skip times from SkipDB (skipdb.tv), available under the Open Database License (opendatacommons.org/licenses/odbl/1-0).")}</p>
    <p>{t("ARVIO is a media hub for sources you configure. A catalog entry does not grant viewing rights. Connect only services and media you are authorized to use.")}</p>
    <F className="grey-button" onOk={() => setLink([t("Credits & copyright reports"), "https://arvio.tv/credits/"])}>{t("Credits & copyright reports")}</F>
    <F className="grey-button is-white" auto onOk={onClose}>{t("Close")}</F>
    {link && <LinkWindow title={link[0]} url={link[1]} onClose={() => setLink(null)} />}
  </div></Overlay>;
}
