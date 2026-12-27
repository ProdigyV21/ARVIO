"use client";
import "./profiles.css";
import { useTranslation } from "@/lib/i18n";

import { useEffect, useRef, useState } from "react";

/** Signing in to the account in use proves that it is the owner, who may then choose a new PIN. */
export function ForgotPinDialog({ email, verify, onVerified, onClose }: {
  email: string;
  verify: (password: string) => Promise<boolean>;
  onVerified: () => void;
  onClose: () => void;
}) {
  const translateUi = useTranslation();
  const dialog = useRef<HTMLDialogElement>(null);
  const [password, setPassword] = useState("");
  const [checking, setChecking] = useState(false);
  const [error, setError] = useState("");
  useEffect(() => { dialog.current?.showModal(); }, []);
  return (
    <dialog ref={dialog} className="forgot-pin" aria-labelledby="forgot-pin-title" onCancel={(event) => { event.preventDefault(); onClose(); }}
      onKeyDown={(event) => { if (event.key === "Escape" && !(event.target instanceof HTMLInputElement)) { event.preventDefault(); event.stopPropagation(); onClose(); } }}>
      <form onSubmit={async (event) => {
        event.preventDefault();
        if (checking || !password) return;
        setChecking(true); setError("");
        try {
          if (await verify(password)) { onVerified(); return; }
          setError(translateUi("That is not the account used on this device."));
        } catch (cause) { setError(cause instanceof Error && cause.message ? cause.message : translateUi("Sign in failed")); }
        finally { setChecking(false); }
      }}>
        <h2 id="forgot-pin-title">{translateUi("Forgot PIN?")}</h2>
        <p>{translateUi("Sign in to your ARVIO account to choose a new PIN.")}</p>
        <input className="profile-name-input" type="email" value={email} readOnly autoComplete="username" aria-label={translateUi("Email")} />
        <input className="profile-name-input" type="password" value={password} onChange={(event) => setPassword(event.target.value)} autoFocus
          autoComplete="current-password" placeholder={translateUi("Password")} aria-label={translateUi("Password")} />
        {error && <p className="pin-message is-bad" role="alert">{error}</p>}
        <div>
          <button type="button" className="profile-pill" onClick={onClose}>{translateUi("Cancel")}</button>
          <button type="submit" className="profile-pill is-primary" disabled={checking || !password}>{checking ? translateUi("Checking…") : translateUi("Sign in")}</button>
        </div>
      </form>
    </dialog>
  );
}
