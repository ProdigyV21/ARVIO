"use client";
import "./premium-plans.css";

import { useEffect, useState, type ReactNode } from "react";
import { Captions, Check, Smartphone, Sparkles } from "lucide-react";
import { useTranslation } from "@/lib/i18n";
import { kofiLifetimeUrl, kofiSubscribeUrl, kofiYearlyUrl } from "@/lib/entitlement";
import { PREMIUM_AI_HOURS, PREMIUM_ASSISTANT_REQUESTS } from "@/lib/premiumAi";
import { isTvBrowser } from "@/lib/tvNav";
import type { PremiumPurchasePlan } from "@/lib/premiumPurchaseIntent";
import { PLAN_NAMES, PLAN_TERMS, premiumPurchaseOffer } from "@/lib/premiumPurchaseOffer";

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

/** The refund promise, on every surface that sells Premium. */
function RefundLine() {
  const translateUi = useTranslation();
  return <p className="premium-offer-refund">{translateUi("Doesn't work on your device? Message us within 7 days for a full refund.")} <a href={DISCORD_URL} target="_blank" rel="noopener noreferrer">Discord</a></p>;
}

/** The plans on the signed-out landing page: prices only, that page has its own button. */
export function PremiumPlans() {
  const translateUi = useTranslation();
  return <div className="premium-plans">
    <PremiumAiHighlights />
    <div className="premium-offer-plans">
      {availablePlans().map((plan) => {
        const offer = premiumPurchaseOffer(plan, null);
        return <div className={`premium-offer-plan${plan === "yearly" ? " best" : ""}`} key={plan}>
          {offer.saving && <p className="premium-offer-badge">{translateUi("Best value · save {value0}", { value0: offer.saving })}</p>}
          {plan === "lifetime" && <p className="premium-offer-badge">{translateUi("Lifetime Premium")}</p>}
          <p className="premium-offer-price"><strong>{offer.total}</strong> <span>{translateUi(offer.period)}</span></p>
          <p className="premium-offer-terms">{translateUi(PLAN_TERMS[plan], { value0: offer.monthlyEquivalent ?? "" })}</p>
        </div>;
      })}
    </div>
    <RefundLine />
  </div>;
}

/** Ko-fi page for a plan; empty means the monthly membership page. */
export function checkoutUrlFor(plan: PremiumPurchasePlan): string {
  return plan === "yearly" ? kofiYearlyUrl() : plan === "lifetime" ? kofiLifetimeUrl() : "";
}

/** Plans that can be bought right now; the first one is the suggested one. */
export function availablePlans(): PremiumPurchasePlan[] {
  return [...(kofiYearlyUrl() ? ["yearly" as const] : []), "monthly", ...(kofiLifetimeUrl() ? ["lifetime" as const] : [])];
}

/**
 * The plan choice in the Premium offer: one short row per plan and one button
 * below for the chosen plan, so the whole offer fits on a laptop or phone
 * screen. Only the chosen plan explains its terms.
 */
export function PlanPicker({ plan, onChange, children }: { plan: PremiumPurchasePlan; onChange: (plan: PremiumPurchasePlan) => void; children: ReactNode }) {
  const translateUi = useTranslation();
  const chosen = premiumPurchaseOffer(plan, null);
  return <div className="premium-picker">
    <div className="premium-picker-plans" role="group" aria-label={translateUi("Plan")}>
      {availablePlans().map((value) => {
        const offer = premiumPurchaseOffer(value, null);
        return <button type="button" key={value} aria-pressed={plan === value} onClick={() => onChange(value)}>
          <span className="premium-picker-dot" aria-hidden />
          <span className="premium-picker-name">{translateUi(PLAN_NAMES[value])}
            {offer.saving && <small>{translateUi("Best value · save {value0}", { value0: offer.saving })}</small>}</span>
          <span className="premium-picker-price"><strong>{offer.total}</strong> <small>{translateUi(offer.period)}</small></span>
        </button>;
      })}
    </div>
    <p className="premium-picker-terms" aria-live="polite">{translateUi(PLAN_TERMS[plan], { value0: chosen.monthlyEquivalent ?? "" })}</p>
    {children}
    <RefundLine />
  </div>;
}

/** What Premium adds, in four lines. */
export function PremiumBenefits() {
  const translateUi = useTranslation();
  return <ul className="premium-benefits" aria-label={translateUi("Included with ARVIO Premium")}>
    <li><Check size={17} aria-hidden /><span>{translateUi("Browser playback and one-click VLC")}<small>{[translateUi("Live TV"), translateUi("Sports"), translateUi("Music"), translateUi("Downloads")].join(" · ")}</small></span></li>
    <li><Check size={17} aria-hidden /><span>{translateUi("Lightning-fast AI live subtitles")}<small>{translateUi("Up to {value0} hours of films and series every month", { value0: PREMIUM_AI_HOURS })}</small></span></li>
    <li><Check size={17} aria-hidden /><span>{translateUi("Your own AI assistant")}<small>{translateUi("{value0} requests a month", { value0: PREMIUM_ASSISTANT_REQUESTS })}</small></span></li>
    <li><Check size={17} aria-hidden /><span>{translateUi("Same profiles, libraries and watch progress")}</span></li>
  </ul>;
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

/** A QR code that opens the chosen plan's Ko-fi checkout on a phone. */
export function PayOnPhone({ email, plan }: { email?: string | null; plan: PremiumPurchasePlan }) {
  const translateUi = useTranslation();
  const [qr, setQr] = useState("");
  const url = checkoutUrlFor(plan) || kofiSubscribeUrl();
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
