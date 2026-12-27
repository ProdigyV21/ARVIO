"use client";
import "./profiles.css";
import { useTranslation } from "@/lib/i18n";

import { Delete, LockKeyhole } from "lucide-react";
import { useCallback, useEffect, useRef, useState } from "react";
import { glowOf } from "@/lib/avatars";
import { pinAttempts } from "@/lib/pinAttempts";
import type { Profile } from "@/lib/types";
import { ProfileAvatarVisual } from "./ProfileAvatar";

/** New PINs have four digits. Older ones may have five and keep working. */
const PIN_LENGTH = 4;
/** After four digits that do not fit: long enough to type the fifth of an older PIN unnoticed. */
const WRONG_PIN_DELAY_MS = 450;

/**
 * The PIN pad, for a remote, a keyboard and touch. With [storedPin] it checks the PIN: the right one
 * goes to [onPin] at the fourth digit, a wrong one shakes the dots, and after several wrong ones the
 * pad waits. Without it the pad asks for a new PIN, twice.
 */
export function PinDialog({ title, hint, storedPin, profile, avatarImages, onPin, onClose, onForgot }: {
  title: string;
  hint?: string;
  storedPin?: string | null;
  profile?: Profile | null;
  avatarImages?: Record<string, string>;
  onPin: (pin: string) => void;
  onClose: () => void;
  /** Left out when there is no account that could prove who is asking. */
  onForgot?: () => void;
}) {
  const translateUi = useTranslation();
  const setup = !storedPin;
  const dialog = useRef<HTMLDialogElement>(null);
  const middleKey = useRef<HTMLButtonElement>(null);
  const [digits, setDigits] = useState("");
  const [first, setFirst] = useState<string | null>(null);
  const [error, setError] = useState("");
  const [shakes, setShakes] = useState(0);
  const [wait, setWait] = useState(() => setup ? 0 : pinAttempts.secondsLeft());
  // The keys act on this at once; four wrong digits stay, one more can complete an older, longer PIN.
  const entry = useRef({ digits: "", rejected: false });
  // The check of the fourth digit, which a quickly typed fifth one waits for.
  const checking = useRef<Promise<boolean>>(Promise.resolve(false));
  const show = (value: string, rejected = false) => { entry.current = { digits: value, rejected }; setDigits(value); };

  // showModal() focuses the first button; a remote is quickest from the middle of the pad.
  useEffect(() => { dialog.current?.showModal(); middleKey.current?.focus(); }, []);
  useEffect(() => {
    if (wait <= 0) return undefined;
    const timer = window.setInterval(() => setWait(pinAttempts.secondsLeft()), 500);
    return () => window.clearInterval(timer);
  }, [wait]);

  const fail = useCallback((message: string) => { setError(message); setShakes((count) => count + 1); }, []);

  const type = async (digit: string) => {
    if (wait > 0) return;
    setError("");
    const next = entry.current.digits + digit;
    if (next.length > PIN_LENGTH) {
      if (setup || await checking.current || !entry.current.rejected) return;
      if (await pinAttempts.checkLonger(next, storedPin)) { onPin(next); return; }
      // Not an older PIN, so this is the first digit of another try.
      show(digit);
      return;
    }
    show(next);
    if (next.length < PIN_LENGTH) return;
    if (setup) {
      show("");
      if (first === null) setFirst(next);
      else if (first === next) onPin(next);
      // Start over: which of the two was the typo is anyone's guess.
      else { setFirst(null); fail(translateUi("The PINs were different. Choose one again.")); }
      return;
    }
    checking.current = pinAttempts.check(next, storedPin);
    if (await checking.current) { onPin(next); return; }
    entry.current.rejected = true;
    window.setTimeout(() => {
      setWait(pinAttempts.secondsLeft());
      if (entry.current.rejected && entry.current.digits === next) fail(translateUi("Incorrect PIN"));
    }, WRONG_PIN_DELAY_MS);
  };
  const erase = () => { setError(""); show(entry.current.rejected ? "" : entry.current.digits.slice(0, -1)); };

  const bad = wait > 0 || Boolean(error);
  const message = wait > 0 ? translateUi("Too many tries. Wait {value0} s.", { value0: wait })
    : error || (first !== null ? translateUi("Re-enter PIN to confirm") : hint ?? (setup ? translateUi("Choose 4 digits.") : ""));
  const heading = first !== null ? translateUi("Repeat the PIN") : title;
  const length = Math.max(PIN_LENGTH, digits.length);

  return (
    <dialog ref={dialog} className="pin-dialog" aria-labelledby="profile-pin-title"
      style={profile ? { ["--glow" as string]: glowOf(profile) } : undefined}
      onCancel={(event) => { event.preventDefault(); onClose(); }}
      onKeyDown={(event) => {
        // TV Back is a synthetic Escape (no "cancel").
        if (event.key === "Escape") { event.preventDefault(); event.stopPropagation(); onClose(); }
        else if (/^\d$/.test(event.key)) { event.preventDefault(); void type(event.key); }
        else if (event.key === "Backspace") { event.preventDefault(); erase(); }
      }}>
      <div className="pin-layout">
        <div className="pin-head">
          {profile ? <div className="pin-picture"><ProfileAvatarVisual profile={profile} avatarImages={avatarImages} /><span className="pin-lock"><LockKeyhole size={17} /></span></div>
            : <LockKeyhole size={36} aria-hidden="true" />}
          <h2 id="profile-pin-title">{heading}</h2>
          <div key={shakes} className={`pin-dots ${bad ? "is-bad" : ""} ${shakes ? "is-shaking" : ""}`} role="img" aria-label={`${translateUi("PIN Entry")} ${digits.length}/${length}`}>
            {Array.from({ length }, (_, index) => <i key={index} className={index < digits.length ? "is-on" : ""} />)}
          </div>
          <p className={`pin-message ${bad ? "is-bad" : ""}`} role={bad ? "alert" : undefined}>{message}</p>
        </div>
        <div className="pin-keys">
          {["1", "2", "3", "4", "5", "6", "7", "8", "9"].map((key) => (
            <button type="button" key={key} ref={key === "5" ? middleKey : undefined} onClick={() => void type(key)}>{key}</button>
          ))}
          <span />
          <button type="button" onClick={() => void type("0")}>0</button>
          <button type="button" aria-label={translateUi("Clear")} onClick={erase}><Delete size={24} /></button>
          {onForgot && !setup && <button type="button" className="profile-pill pin-wide" onClick={onForgot}>{translateUi("Forgot PIN?")}</button>}
          <button type="button" className="profile-pill pin-wide" onClick={onClose}>{translateUi("Cancel")}</button>
        </div>
      </div>
    </dialog>
  );
}
