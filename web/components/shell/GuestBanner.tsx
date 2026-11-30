"use client";

import { ArrowRight, ShieldCheck } from "lucide-react";
import { useTranslation } from "@/lib/i18n";
import "@/app/premium.css";

/** Home, for guests: they are looking around; playing needs an account and Premium. */
export function GuestBanner({ onSignIn }: { onSignIn: () => void }) {
  const translateUi = useTranslation();
  return <aside className="guest-banner" data-testid="guest-banner">
    <p><ShieldCheck size={17} aria-hidden /><span>{translateUi("Look around for free. Premium is needed to play.")}</span></p>
    <button type="button" className="guest-banner-signin" onClick={onSignIn}>{translateUi("Sign in")} <ArrowRight size={15} aria-hidden /></button>
  </aside>;
}
