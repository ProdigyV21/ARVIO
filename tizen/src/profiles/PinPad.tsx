// The PIN pad. With `storedPin` it checks the PIN: the right one goes to `onPin` at the fourth digit,
// a wrong one shakes the dots, and after several wrong ones the pad waits. Without it the pad asks
// for a new PIN, twice.
import { useEffect, useRef, useState } from "react";
import { glowOf } from "@/lib/avatars";
import { pinAttempts } from "@/lib/pinAttempts";
import type { Profile } from "@/lib/types";
import { F, Overlay } from "~/ui/focus";
import { Avatar, Icon, useStable, useT } from "~/ui/kit";
import { Glow, Heading, Pill } from "./parts";

/** New PINs have four digits. Older ones may have five and keep working. */
const PIN_LENGTH = 4;
/** After four digits that do not fit: long enough to type the fifth of an older PIN unnoticed. */
const WRONG_PIN_DELAY_MS = 450;

export function PinPad({ title, hint, storedPin, profile, onPin, onClose, onForgot }: {
  title: string;
  hint?: string;
  storedPin?: string | null;
  profile?: Profile | null;
  onPin: (pin: string) => void;
  onClose: () => void;
  /** Left out when there is no account that could prove who is asking. */
  onForgot?: () => void;
}) {
  const t = useT();
  const setup = !storedPin;
  const [digits, setDigits] = useState("");
  const [first, setFirst] = useState<string | null>(null);
  const [error, setError] = useState("");
  const [shakes, setShakes] = useState(0);
  const [wait, setWait] = useState(() => setup ? 0 : pinAttempts.secondsLeft());
  // The keys act on this at once; four wrong digits stay, one more can complete an older, longer PIN.
  const entry = useRef({ digits: "", rejected: false });
  // The check of the fourth digit, which a quickly typed fifth one waits for.
  const checking = useRef<Promise<boolean>>(Promise.resolve(false));
  const open = useRef(true);
  useEffect(() => { open.current = true; return () => { open.current = false; }; }, []);
  const show = (value: string, rejected = false) => { entry.current = { digits: value, rejected }; setDigits(value); };
  useEffect(() => {
    if (wait <= 0) return undefined;
    const timer = window.setInterval(() => setWait(pinAttempts.secondsLeft()), 500);
    return () => window.clearInterval(timer);
  }, [wait]);
  const fail = (message: string) => { setError(message); setShakes((count) => count + 1); };
  const accept = (pin: string) => { if (open.current) { open.current = false; onPin(pin); } };

  const type = useStable(async (digit: string) => {
    if (wait > 0) return;
    setError("");
    const next = entry.current.digits + digit;
    if (next.length > PIN_LENGTH) {
      if (setup || await checking.current || !entry.current.rejected) return;
      if (await pinAttempts.checkLonger(next, storedPin)) { accept(next); return; }
      // Not an older PIN, so this is the first digit of another try.
      show(digit);
      return;
    }
    show(next);
    if (next.length < PIN_LENGTH) return;
    if (setup) {
      show("");
      if (first === null) setFirst(next);
      else if (first === next) accept(next);
      // Start over: which of the two was the typo is anyone's guess.
      else { setFirst(null); fail(t("The PINs were different. Choose one again.")); }
      return;
    }
    checking.current = pinAttempts.check(next, storedPin);
    if (await checking.current) { accept(next); return; }
    entry.current.rejected = true;
    window.setTimeout(() => {
      setWait(pinAttempts.secondsLeft());
      if (entry.current.rejected && entry.current.digits === next) fail(t("Incorrect PIN"));
    }, WRONG_PIN_DELAY_MS);
  });
  const erase = () => { setError(""); show(entry.current.rejected ? "" : entry.current.digits.slice(0, -1)); };

  const bad = wait > 0 || Boolean(error);
  const message = wait > 0 ? t("Too many tries. Wait %1$s s.", wait) : error || (first !== null ? t("Re-enter PIN to confirm") : hint ?? (setup ? t("Choose 4 digits.") : ""));
  const length = Math.max(PIN_LENGTH, digits.length);
  return <Overlay onClose={onClose} className="profile-page pin-pad" onKey={(press) => { if (press.key !== "digit") return false; void type(String(press.digit ?? 0)); return true; }}>
    {profile && <Glow color={glowOf(profile)} x={0.3} y={0.45} strength={0.45} />}
    <div className="pin-head">
      {profile ? <div className="pin-picture"><div className="avatar-visual"><Avatar profile={profile} letter={48} /></div><span className="pin-lock"><Icon name="lock" size={17} /></span></div> : <Icon name="lock" size={36} />}
      <Heading>{first !== null ? t("Repeat the PIN") : title}</Heading>
      <div key={shakes} className={`pin-dots ${bad ? "is-bad" : ""} ${shakes ? "is-shaking" : ""}`}>{Array.from({ length }, (_, index) => <i key={index} className={index < digits.length ? "is-on" : ""} />)}</div>
      <p className={bad ? "is-bad" : ""}>{message}</p>
    </div>
    <div className="pin-side"><div className="pin-keys">
      {["1", "2", "3", "4", "5", "6", "7", "8", "9"].map((key) => <F key={key} className="pin-key" auto={key === "5"} start={key === "5"} onOk={() => void type(key)}>{key}</F>)}
      <span className="pin-key is-empty" />
      <F className="pin-key" onOk={() => void type("0")}>0</F>
      <F className="pin-key" onOk={erase}><Icon name="erase" size={22} /></F>
      {onForgot && !setup && <Pill label={t("Forgot PIN?")} onOk={onForgot} />}
      <Pill label={t("Cancel")} onOk={onClose} />
    </div></div>
  </Overlay>;
}
