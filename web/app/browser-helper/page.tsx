"use client";
import { ArrowLeft, Check, Download } from "lucide-react";
import { useEffect, useState } from "react";
import { helperInstalled, helperSupported } from "@/lib/browserHelper";
import { LanguageProvider, useTranslation } from "@/lib/i18n";
import "./browser-helper.css";

/** Filled in once the extension is in the Chrome Web Store: one click instead of the steps below. */
const STORE_URL: string = "";
const FILE = "/downloads/arvio-browser-helper.zip";

export default function BrowserHelperPage() {
  const [language, setLanguage] = useState("en");
  useEffect(() => setLanguage(navigator.language || "en"), []);
  return <LanguageProvider language={language}><BrowserHelper /></LanguageProvider>;
}

function BrowserHelper() {
  const translateUi = useTranslation();
  const [state, setState] = useState<"checking" | "installed" | "available" | "unsupported">("checking");
  useEffect(() => {
    // The helper announces itself on the page before scripts run.
    setState(helperInstalled() ? "installed" : helperSupported() ? "available" : "unsupported");
  }, []);
  return <main className="browser-helper">
    <img src="/arvio-wordmark.svg" alt="ARVIO" width={130} height={32} />
    <h1>{translateUi("Browser Helper")}</h1>
    <p>{translateUi("A small free extension for Chrome, Edge and similar browsers on a computer. It lets ARVIO open films and channels that a web page may not open by itself. The video goes straight from its source to your computer.")}</p>
    {state === "installed" && <p className="browser-helper-ready" role="status"><Check size={18} aria-hidden="true" /> {translateUi("The Browser Helper is on. Films and channels use it by themselves.")}</p>}
    {state === "unsupported" && <p role="status">{translateUi("This browser can't use it. Open web.arvio.tv in Chrome or Edge on a computer.")}</p>}
    {state === "available" && (STORE_URL
      ? <a className="primary" href={STORE_URL}><Download size={18} aria-hidden="true" /> {translateUi("Add to browser")}</a>
      : <>
        <a className="primary" href={FILE} download><Download size={18} aria-hidden="true" /> {translateUi("Download")}</a>
        <ol>
          <li>{translateUi("Unpack the downloaded file.")}</li>
          <li>{translateUi("Type {value0} in the address bar and turn on Developer mode there.", { value0: /Edg\//.test(navigator.userAgent) ? "edge://extensions" : "chrome://extensions" })}</li>
          <li>{translateUi("Choose Load unpacked and pick the unpacked folder. ARVIO then reloads by itself.")}</li>
        </ol>
      </>)}
    <a className="secondary" href="/"><ArrowLeft size={18} aria-hidden="true" /> {translateUi("Back to ARVIO")}</a>
  </main>;
}
