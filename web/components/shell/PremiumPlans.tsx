"use client";
import "./premium-plans.css";

import { useEffect, useState, type ReactNode } from "react";
import { Captions, Smartphone, Sparkles } from "lucide-react";
import { useTranslation } from "@/lib/i18n";
import { kofiLifetimeUrl, kofiSubscribeUrl, kofiYearlyUrl } from "@/lib/entitlement";
import { PREMIUM_AI_HOURS, PREMIUM_ASSISTANT_REQUESTS } from "@/lib/premiumAi";
import { isTvBrowser } from "@/lib/tvNav";
import { LIFETIME_PRICE, MONTHLY_PRICE, YEARLY_PER_MONTH, YEARLY_PRICE, YEARLY_SAVING } from "@/lib/premiumPrices";
import type { PremiumPurchasePlan } from "@/lib/premiumPurchaseIntent";

export const DISCORD_URL = "https://discord.gg/UavuEYMfQ4";
export const ANDROID_APP_URL = "https://arvio.tv/";

/** The AI features every plan includes, shown right above the prices. */
function PremiumAiHighlights() {
  const translateUi = useTranslation();
  return <section className="premium-ai" aria-label={translateUi("Included with ARVIO Premium")}>
    <p className="premium-ai-badge">{translateUi("Included with ARVIO Premium")}</p>
    <ul>
      <li>
        <span className="premium-ai-icon"><Captions size={20} aria-hidden /></span>
        <div><strong>{translateUi("Lightning-fast AI live subtitles")}</strong>
          <p>{translateUi("Up to {value0} hours of films and series every month", { value0: PREMIUM_AI_HOURS })}</p></div>
      </li>
      <li>
        <span className="premium-ai-icon is-assistant"><Sparkles size={20} aria-hidden /></span>
        <div><strong>{translateUi("Your own AI assistant")}</strong>
          <p>{translateUi("Say what you want to see. The assistant makes the catalog or arranges Live TV for you.")} <span className="premium-ai-limit">{translateUi("{value0} requests a month", { value0: PREMIUM_ASSISTANT_REQUESTS })}</span></p></div>
      </li>
    </ul>
    <p className="premium-ai-note">{translateUi("In ARVIO Web now. In the Android and TV app with the next update.")}</p>
  </section>;
}

/**
 * The one plan card used by the landing page and the Premium offer: the
 * 12-month pass, the monthly membership and lifetime, with the refund promise.
 * `action` renders each plan's button (the offer's Ko-fi checkout); without
 * it the card is informational and the caller shows one shared button.
 */
export function PremiumPlans({ action, compact = false }: { action?: (plan: PremiumPurchasePlan) => ReactNode; compact?: boolean }) {
  const translateUi = useTranslation();
  const yearly = Boolean(kofiYearlyUrl());
  return <div className={`premium-plans${compact ? " is-compact" : ""}`}>
    <PremiumAiHighlights />
    <div className={`premium-offer-plans${yearly ? "" : " single"}`}>
      {yearly && <div className="premium-offer-plan best">
        <p className="premium-offer-badge">{translateUi("Best value · save {value0}", { value0: YEARLY_SAVING })}</p>
        <p className="premium-offer-price"><strong>{YEARLY_PRICE}</strong> <span>{translateUi("/ 12 months")}</span></p>
        <p className="premium-offer-terms">{translateUi("One payment, no automatic renewal. About {value0} a month.", { value0: YEARLY_PER_MONTH })}</p>
        {action?.("yearly")}
      </div>}
      <div className="premium-offer-plan">
        <p className="premium-offer-price"><strong>{MONTHLY_PRICE}</strong> <span>{translateUi("/ month")}</span></p>
        <p className="premium-offer-terms">{translateUi("Monthly membership. Cancel anytime through Ko-fi.")}</p>
        {action?.("monthly")}
      </div>
      {kofiLifetimeUrl() && <div className="premium-offer-plan lifetime">
        <p className="premium-offer-badge">{translateUi("Lifetime Premium")}</p>
        <p className="premium-offer-price"><strong>{LIFETIME_PRICE}</strong> <span>{translateUi("once")}</span></p>
        <p className="premium-offer-terms">{translateUi("One payment, for as long as ARVIO Web exists. First 200 members only.")}</p>
        {action?.("lifetime")}
      </div>}
    </div>
    <p className="premium-offer-refund">{translateUi("Doesn't work on your device? Message us within 7 days for a full refund.")} <a href={DISCORD_URL} target="_blank" rel="noopener noreferrer">Discord</a></p>
  </div>;
}

/** Smart-TV browsers: a remote can't type card details, so pay on a phone. */
export function isTvClassBrowser(): boolean {
  if (typeof window === "undefined") return false;
  if (isTvBrowser()) return true;
  try {
    return window.matchMedia("(hover: none)").matches && navigator.maxTouchPoints === 0 && window.innerWidth >= 960;
  } catch { return false; }
}

export function isAndroidBrowser(): boolean {
  return typeof navigator !== "undefined" && /Android/i.test(navigator.userAgent) && !isTvBrowser();
}

/** A QR code that opens the same Ko-fi checkout on a phone. */
export function PayOnPhone({ email }: { email?: string | null }) {
  const translateUi = useTranslation();
  const yearly = kofiYearlyUrl();
  const [plan, setPlan] = useState<PremiumPurchasePlan>(yearly ? "yearly" : "monthly");
  const [qr, setQr] = useState("");
  const lifetime = kofiLifetimeUrl();
  const url = (plan === "yearly" && yearly) || (plan === "lifetime" && lifetime) || kofiSubscribeUrl();
  useEffect(() => {
    let active = true;
    void import("qrcode").then((QRCode) => QRCode.toDataURL(url, { margin: 1, width: 440 }))
      .then((dataUrl) => { if (active) setQr(dataUrl); }).catch(() => { if (active) setQr(""); });
    return () => { active = false; };
  }, [url]);
  return <section className="premium-pay-on-phone" aria-label={translateUi("Pay on your phone")}>
    <div className="premium-qr">{qr ? <img src={qr} width={220} height={220} alt={translateUi("QR code for the Ko-fi checkout")} /> : <span>{url.replace(/^https?:\/\//, "")}</span>}</div>
    <div>
      <p className="premium-pay-title"><Smartphone size={17} /> {translateUi("Pay on your phone")}</p>
      <p>{translateUi("Scan with your phone camera to open Ko-fi. This TV unlocks by itself after you pay.")}</p>
      {email && <p className="premium-pay-email">{translateUi("Use this email at checkout")} <strong>{email}</strong></p>}
      <p className="premium-pay-currency">{translateUi("Ko-fi charges in US dollars; your bank converts the amount automatically.")}</p>
      {yearly && <div className="premium-pay-plans" role="group" aria-label={translateUi("Plan")}>
        <button type="button" aria-pressed={plan === "yearly"} onClick={() => setPlan("yearly")}>{translateUi("12-month pass · {value0}", { value0: YEARLY_PRICE })}</button>
        <button type="button" aria-pressed={plan === "monthly"} onClick={() => setPlan("monthly")}>{translateUi("Monthly · $2.99")}</button>
        {lifetime && <button type="button" aria-pressed={plan === "lifetime"} onClick={() => setPlan("lifetime")}>{translateUi("Lifetime Premium")} · {LIFETIME_PRICE}</button>}
      </div>}
    </div>
  </section>;
}

/** Android visitors: the free Android app is the better fit on that device. */
export function AndroidAppNote() {
  const translateUi = useTranslation();
  const [android, setAndroid] = useState(false);
  useEffect(() => setAndroid(isAndroidBrowser()), []);
  if (!android) return null;
  return <p className="premium-android-note"><Smartphone size={16} />
    <span>{translateUi("On Android, the ARVIO app is free.")} <a href={ANDROID_APP_URL} target="_blank" rel="noopener noreferrer">{translateUi("Get the Android app")}</a></span>
  </p>;
}
