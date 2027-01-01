"use client";
import { useTranslation } from "@/lib/i18n";


import { ArrowRight, BadgeCheck, Bookmark, Home, LogIn, Music2, Search, Settings, Trophy, Tv } from "lucide-react";
import { useEffect, useLayoutEffect, useRef, useState } from "react";
import { useAppPick } from "@/lib/store";
import { kidsLevelOf } from "@/lib/kids";
import { navigationSectionVisible } from "@/lib/navigationVisibility";
import { ProfileAvatarVisual } from "@/components/profile/ProfileAvatar";
import type { NavSection } from "@/lib/types";
import { useEntitlement } from "@/lib/entitlementContext";
import { trialRemainingLabel } from "@/lib/entitlementPolicy";
import { MembershipCheckout } from "./MembershipCheckout";
import { NavSearch } from "./NavSearch";
import { useBarSearch, usePcLayout } from "@/lib/pcLayout";
import { screenTitle } from "@/lib/screenTitle";
import { navRevealAt, nextNavReveal } from "@/lib/navReveal";
import { pageScrollIsAutomatic } from "@/lib/pageScroll";
import { GUEST_SECTIONS } from "@/lib/guestBrowsing";
import { isRemoteUsed } from "@/lib/remote";
import "@/app/topnav.css";

const nav = [
  { id: "home", label: "Home", icon: Home },
  { id: "search", label: "Search", icon: Search },
  { id: "watchlist", label: "Library", icon: Bookmark },
  { id: "tv", label: "TV", icon: Tv },
  { id: "sports", label: "Sports", icon: Trophy },
  { id: "music", label: "Music", icon: Music2 }
] satisfies Array<{ id: NavSection; label: string; icon: typeof Home }>;

/** The remote for ARVIO on a TV: always there for members, for others once they have used it. */
function RemoteLink({ size, className }: { size: number; className: string }) {
  const translateUi = useTranslation();
  const [used] = useState(isRemoteUsed);
  if (!useEntitlement()?.entitled && !used) return null;
  return <a className={className} href="/remote" aria-label={translateUi("TV remote")} title={translateUi("TV remote")}>
    <svg width={size} height={size} viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><rect x="7" y="2.5" width="10" height="19" rx="3" /><circle cx="12" cy="8" r="2" /><path d="M12 14h.01M12 17.5h.01" /></svg>
  </a>;
}

/** `guest`: no account yet (guest browsing). Home and Search only, and Sign in in place of the profile and settings. */
export function TopNav({ guest = false }: { guest?: boolean }) {
  const translateUi = useTranslation();
  const pc = usePcLayout();
  const barSearch = useBarSearch();
  const { view, section, setSection, switchProfile, goToLogin, activeProfile, avatarImages, settings, closeDetails, selected } = useAppPick("view", "section", "setSection", "switchProfile", "goToLogin", "activeProfile", "avatarImages", "settings", "closeDetails", "selected");
  // Per-screen tab titles ("Home · ARVIO"), so history, tabs and screen
  // readers say where the user is.
  useEffect(() => {
    document.title = screenTitle(section, selected?.title, translateUi);
  }, [section, selected?.title, translateUi]);
  const skipToContent = (event: React.MouseEvent<HTMLAnchorElement>) => {
    const target = document.querySelector<HTMLElement>(".content");
    if (!target) return;
    event.preventDefault();
    if (!target.hasAttribute("tabindex")) target.setAttribute("tabindex", "-1");
    target.focus();
  };
  const [scrolled, setScrolled] = useState(false);
  const [away, setAway] = useState(false);
  const reveal = useRef(navRevealAt(0));
  const barRef = useRef<HTMLElement>(null);
  // Live TV carries no age ratings: a kids profile loses the tab (Android KidsNavigation).
  const visibleNav = nav.filter((item) => guest ? GUEST_SECTIONS.includes(item.id) : navigationSectionVisible(item.id, settings.hiddenNavigationSections, Boolean(kidsLevelOf(activeProfile))));
  const navFocus = useRef<{ button: HTMLButtonElement; container: HTMLElement } | null>(null);
  const visibleNavKey = visibleNav.map((item) => item.id).join("|");
  const rememberNavFocus = (event: React.FocusEvent<HTMLButtonElement>) => {
    if (event.currentTarget.parentElement) navFocus.current = { button: event.currentTarget, container: event.currentTarget.parentElement };
  };
  useEffect(() => {
    const previous = navFocus.current;
    if (previous && !previous.button.isConnected && document.activeElement === document.body) {
      previous.container.querySelector<HTMLButtonElement>('[data-nav-section="home"]')?.focus();
    }
  }, [visibleNavKey]);
  const entitlement = useEntitlement();
  const [now, setNow] = useState(Date.now);
  const trialLabel = trialRemainingLabel(entitlement, now);
  const trialActive = trialLabel !== null;
  const trialTitle = trialActive ? `${trialLabel}. ${translateUi("Keep Premium - $2.99/month")}` : translateUi("Keep Premium - $2.99/month");

  useEffect(() => {
    setNow(Date.now());
    if (!entitlement?.entitled || entitlement.reason !== "trial") return;
    const timer = setInterval(() => setNow(Date.now()), 60_000);
    return () => clearInterval(timer);
  }, [entitlement?.entitled, entitlement?.reason, entitlement?.expiresAt]);

  // Publish where the bar's controls end (--topnav-bottom), so pages that put
  // their own controls under it (the details Back button and title) never
  // collide with the profile or the tabs, whatever the window size or zoom.
  useEffect(() => {
    const bar = barRef.current;
    if (!bar) return;
    const root = document.documentElement;
    const measure = () => {
      if (getComputedStyle(bar).display === "none") { root.style.removeProperty("--topnav-bottom"); return; }
      const top = bar.getBoundingClientRect().top;
      let bottom = 0;
      for (const child of Array.from(bar.children)) bottom = Math.max(bottom, child.getBoundingClientRect().bottom - top);
      if (bottom > 0) root.style.setProperty("--topnav-bottom", `${Math.round(bottom)}px`);
    };
    measure();
    const observer = typeof ResizeObserver === "undefined" ? null : new ResizeObserver(measure);
    observer?.observe(bar);
    for (const child of Array.from(bar.children)) observer?.observe(child);
    window.addEventListener("resize", measure);
    return () => { observer?.disconnect(); window.removeEventListener("resize", measure); root.style.removeProperty("--topnav-bottom"); };
  }, [pc]);

  useEffect(() => {
    const onScroll = () => {
      // iOS bounces past both ends of the page; that is not a change of direction.
      const y = Math.max(0, Math.min(window.scrollY, document.documentElement.scrollHeight - window.innerHeight));
      setScrolled(y > 24);
      const focused = document.activeElement;
      // A page switch or Back moves the page by itself, and a bar in use by the keyboard or remote stays.
      reveal.current = pageScrollIsAutomatic() || (focused && barRef.current?.contains(focused) && focused.matches(":focus-visible"))
        ? navRevealAt(y) : nextNavReveal(reveal.current, y);
      setAway(reveal.current.hidden);
    };
    onScroll();
    window.addEventListener("scroll", onScroll, { passive: true });
    return () => window.removeEventListener("scroll", onScroll);
  }, []);
  const showBar = () => { reveal.current = navRevealAt(window.scrollY); setAway(false); };
  // Every page starts with the bar in view.
  useLayoutEffect(showBar, [section, selected?.id, selected?.mediaType]);
  const profileButton = <button type="button" className="brand" data-profile-place onClick={switchProfile} aria-label={translateUi("Switch profile")}
    title={pc ? activeProfile?.name : undefined}>
    {activeProfile ? <ProfileAvatarVisual profile={activeProfile} avatarImages={avatarImages} /> : <img src="/arvio-logo.svg" alt="" />}
  </button>;


  return (
    <>
      <a className="skip-link" href="#main-content" onClick={skipToContent}>{translateUi("Skip to content")}</a>
      {/* Desktop/Tablet top bar: a banner landmark with the main navigation. */}
      <header ref={barRef} className={`sidebar ${pc ? "is-pc" : ""} ${scrolled ? "is-scrolled" : ""} ${away ? "is-away" : ""}`} onFocus={showBar}>
        {pc ? <button type="button" className="nav-logo" aria-label="ARVIO" onClick={() => { closeDetails(); setSection("home"); }}>
          <img src="/arvio-logo.svg" alt="" width="30" height="30" />
          <img src="/arvio-wordmark.svg" alt="" className="nav-wordmark" width="74" height="16" />
        </button> : guest ? <div className="profile-cluster guest-brand">
          <img src="/arvio-logo.svg" alt="" width="34" height="34" />
          <img src="/arvio-wordmark.svg" alt="ARVIO" className="guest-wordmark" width="92" height="20" />
        </div> : <div className="profile-cluster">
          {profileButton}
          <span className="profile-name-text">{activeProfile?.name ?? ""}</span>
        </div>}
        <nav aria-label={translateUi("ARVIO navigation")}>
          {/* A wide window has the search field beside the menu instead. */}
          {visibleNav.filter((item) => !(barSearch && item.id === "search")).map((item) => {
            const Icon = item.icon;
            const current = !selected && section === item.id;
            return (
              <button
                type="button"
                key={item.id}
                className={`nav-item ${current ? "is-active" : ""}`}
                data-nav-section={item.id}
                onFocus={rememberNavFocus}
                // The labels are hidden at 681-980px: the name must not depend on them.
                aria-label={translateUi(item.label)}
                aria-current={current ? "page" : undefined}
                onClick={() => {
                  closeDetails();
                  setSection(item.id);
                }}
              >
                {!pc && <Icon size={22} />}
                <span>{translateUi(item.label)}</span>
              </button>
            );
          })}
        </nav>
        {barSearch && visibleNav.some((item) => item.id === "search") && <NavSearch />}
        <div className="top-right">
          {guest && <button type="button" className="guest-signin" onClick={goToLogin}>{translateUi("Sign in")} <ArrowRight size={16} aria-hidden /></button>}
          {!guest && trialActive && (
            <MembershipCheckout
              className="trial-membership-link"
              iconOnly={pc && !barSearch}
              entry="trial_nav"
              title={trialTitle}
            >
              <BadgeCheck size={18} />
              <span>{translateUi("Keep Premium")}</span>
            </MembershipCheckout>
          )}
          {!guest && <RemoteLink size={pc ? 21 : 26} className="settings-gear" />}
          {!guest && <button
            type="button"
            className={`settings-gear ${!selected && section === "settings" ? "is-active" : ""}`}
            onClick={() => {
              closeDetails();
              setSection("settings");
            }}
            aria-label={translateUi("Settings")}
            aria-current={!selected && section === "settings" ? "page" : undefined}
          >
            <Settings size={pc ? 21 : 26} />
          </button>}
          {pc && !guest && profileButton}
        </div>
      </header>

      {/* Mobile Top Header (screen <= 680px) */}
      <header className={`mobile-header ${scrolled ? "is-scrolled" : ""} ${away ? "is-away" : ""}`} onFocus={showBar}>
        <div className="mobile-brand">
          <img src="/arvio-logo.svg" alt="" className="mobile-brand-logo" />
          <img src="/arvio-wordmark.svg" alt="ARVIO" className="mobile-wordmark" />
        </div>
        <div className="mobile-header-actions">
          {guest && <button type="button" className="guest-signin" onClick={goToLogin}>{translateUi("Sign in")} <ArrowRight size={15} aria-hidden /></button>}
          {!guest && trialActive && (
            <MembershipCheckout
              className="mobile-premium-link"
              iconOnly
              entry="trial_mobile_nav"
              title={trialTitle}
            >
              <BadgeCheck size={20} />
            </MembershipCheckout>
          )}
          {!guest && <RemoteLink size={22} className="mobile-remote-link" />}
          {!guest && <button
            type="button"
            className={`mobile-profile-btn ${!selected && view === "profiles" ? "is-active" : ""}`}
            onClick={switchProfile}
            aria-label={translateUi("Switch profile")}
          >
            <div className="mobile-avatar-container" data-profile-place>
              {activeProfile ? (
                <ProfileAvatarVisual profile={activeProfile} avatarImages={avatarImages} />
              ) : (
                <img src="/arvio-logo.svg" alt="" />
              )}
            </div>
          </button>}
        </div>
      </header>

      {/* Mobile Bottom Navigation (screen <= 680px) */}
      <nav className="mobile-bottom-nav" aria-label={translateUi("Mobile navigation")}>
        {visibleNav.map((item) => {
          const Icon = item.icon;
          return (
            <button
              type="button"
              key={item.id}
              aria-current={!selected && section === item.id ? "page" : undefined}
              className={`mobile-nav-item ${!selected && section === item.id ? "is-active" : ""}`}
              data-nav-section={item.id}
              onFocus={rememberNavFocus}
              onClick={() => {
                closeDetails();
                setSection(item.id);
              }}
            >
              <Icon size={22} />
              <span>{translateUi(item.label)}</span>
            </button>
          );
        })}
        {/* Settings tab at bottom right; guests get Sign in there instead. */}
        {guest ? <button type="button" className="mobile-nav-item" onClick={goToLogin}>
          <LogIn size={22} />
          <span>{translateUi("Sign in")}</span>
        </button> : <button
          type="button"
          className={`mobile-nav-item ${!selected && section === "settings" ? "is-active" : ""}`}
          aria-current={!selected && section === "settings" ? "page" : undefined}
          onClick={() => {
            closeDetails();
            setSection("settings");
          }}
          aria-label={translateUi("Settings")}
        >
          <Settings size={22} />
          <span>{translateUi("Settings")}</span>
        </button>}
      </nav>
    </>
  );
}
