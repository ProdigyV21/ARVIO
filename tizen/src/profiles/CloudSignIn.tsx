// The windows that sign this TV in to ARVIO Cloud: a QR code first, or an email address and password.
import { useEffect, useMemo, useRef, useState } from "react";
import QRCode from "qrcode";
import { decodeJwtPayload } from "@/lib/auth";
import { authClient } from "@/lib/store";
import { openLink } from "~/platform/tv";
import { F, Overlay } from "~/ui/focus";
import { Icon, Spinner, TextField, useStable, useT } from "~/ui/kit";
import { toast } from "~/ui/Toast";
import { adoptSession, emailProblem, pairingStatus, sessionOf, startPairing, type Pairing } from "./signIn";

export function Qr({ text }: { text: string }) {
  const { size, path } = useMemo(() => {
    const { modules } = QRCode.create(text, { errorCorrectionLevel: "M" });
    let path = "";
    for (let y = 0; y < modules.size; y++) for (let x = 0; x < modules.size; x++) if (modules.get(y, x)) path += `M${x} ${y}h1v1h-1z`;
    return { size: modules.size, path };
  }, [text]);
  return <svg className="qr" viewBox={`0 0 ${size} ${size}`} shapeRendering="crispEdges"><path d={path} /></svg>;
}

/**
 * `onDone` when the sign-in worked and the account's profiles were read. With `onVerified` nobody is
 * signed in: it only tells whether it was the account this TV already uses ("Forgot PIN?").
 */
export function CloudSignIn({ reason, onDone, onVerified, onClose }: { reason?: string; onDone?: (restored: boolean) => void; onVerified?: (same: boolean) => void; onClose: () => void }) {
  const t = useT();
  const [pairing, setPairing] = useState<Pairing | null>(null);
  const [password, setPassword] = useState(false);
  const [working, setWorking] = useState(false);
  const open = useRef(true), busy = useRef(false);
  const finish = useStable(async (session: { accessToken: string; refreshToken: string; email?: string }) => {
    busy.current = true;
    setWorking(true);
    if (onVerified) { onVerified(decodeJwtPayload(session.accessToken).sub === authClient.session?.userId); return; }
    const restored = await adoptSession(sessionOf(session.accessToken, session.refreshToken, session.email));
    if (restored) toast(t("Cloud sync complete"), "success", true);
    else toast(t("Signed in, but cloud restore failed"), "error", true);
    onDone?.(restored);
  });
  const fail = useStable((message: string) => { toast(t(message), "error", true); onClose(); });
  useEffect(() => {
    open.current = true;
    let timer = 0;
    const poll = async (current: Pairing) => {
      const status = await pairingStatus(current.deviceCode);
      if (!open.current || busy.current) return;
      if (status?.status === "approved") {
        if (status.accessToken && status.refreshToken) void finish({ accessToken: status.accessToken, refreshToken: status.refreshToken, email: status.email });
        else toast(t(status.message ?? "Approved, but tokens were missing. Try again."), "error", true);
        return;
      }
      if (status && status.status !== "pending") return fail(status.message ?? "Failed to link TV");
      if (Date.now() > current.expiresAt) return fail("Sign-in did not complete. Try again.");
      timer = window.setTimeout(() => void poll(current), current.every);
    };
    startPairing().then((started) => {
      if (!open.current) return;
      setPairing(started);
      timer = window.setTimeout(() => void poll(started), started.every);
    }).catch((error: Error) => { if (open.current) fail(error instanceof TypeError ? "Failed to start cloud login" : error.message); });
    return () => { open.current = false; window.clearTimeout(timer); };
  }, [fail, finish, t]);
  if (password) return <PasswordWindow reason={reason} canCreate={!onVerified} onClose={onClose} onSession={finish} onVerified={onVerified} />;
  if (!pairing) return null;
  return <Overlay onClose={onClose} className="cloud-scrim">
    <div className="cloud-window">
      <h2>{t("ARVIO Cloud Pairing")}</h2>
      <p>{reason ?? t("Scan this QR code to sign in and link this TV.")}</p>
      <div className="cloud-qr"><div><Qr text={pairing.url} /></div></div>
      <div className="cloud-code"><Icon name="paste" size={16} /><span>{t("Code: %1$s", pairing.userCode)}</span></div>
      {working && <div className="cloud-wait"><Spinner ring size={20} stroke={4} /><span>{t("Waiting for approval...")}</span></div>}
      <div className="cloud-buttons">
        <F className="cloud-button" onOk={onClose}><Icon name="linkOff" size={16} /><span>{t("Cancel")}</span></F>
        <F className="cloud-button is-main" auto start onOk={() => setPassword(true)}><Icon name="link" size={16} /><span>{t("Use Email/Password")}</span></F>
      </div>
    </div>
  </Overlay>;
}

function PasswordWindow({ reason, canCreate, onClose, onSession, onVerified }: { reason?: string; canCreate: boolean; onClose: () => void; onSession: (session: { accessToken: string; refreshToken: string; email?: string }) => Promise<void>; onVerified?: (same: boolean) => void }) {
  const t = useT();
  const [email, setEmail] = useState(""), [password, setPassword] = useState("");
  const busy = useRef(false);
  const send = async (create: boolean) => {
    if (busy.current) return;
    const address = email.trim().toLowerCase();
    const wrong = emailProblem(address, create) ?? (password.trim() ? null : "Password is required");
    if (wrong) return toast(t(wrong), "error", true);
    busy.current = true;
    const before = authClient.session;
    try {
      if (onVerified) return onVerified(await authClient.verifyAccount(address, password));
      const session = create ? await authClient.signUp(address, password) : await authClient.signIn(address, password);
      // Only used once the old account's lists are gone (adoptSession).
      authClient.session = before;
      await onSession(session);
    } catch (error) {
      authClient.session = before;
      const message = error instanceof Error && !(error instanceof TypeError) && error.message ? error.message : "Sign in failed";
      // A new account waits for the emailed link; Android shows the same line.
      toast(t(/confirm/i.test(message) ? "Please verify your email to continue." : message), "error", true);
    } finally { busy.current = false; }
  };
  // OK in the email field goes on to the password, OK there signs in.
  const next = (at: number) => window.setTimeout(() => document.querySelectorAll<HTMLElement>(".cloud-window .field")[at]?.focus(), 0);
  return <Overlay onClose={onClose} className="cloud-scrim">
    <div className="cloud-window is-password">
      <h2>{t("ARVIO Cloud Sign-in")}</h2>
      {reason && <p>{reason}</p>}
      <label><small>{t("Email")}</small><TextField value={email} onChange={setEmail} type="email" auto start onDone={() => next(1)} /></label>
      <label><small>{t("Password")}</small><TextField value={password} onChange={setPassword} type="password" /></label>
      <div className="cloud-buttons" data-group="" data-keep="">
        <F className="cloud-button" start onOk={onClose}><span>{t("Cancel")}</span></F>
        <F className="cloud-button is-main" onOk={() => void send(false)}><span>{t("Sign In")}</span></F>
        {canCreate && <F className="cloud-button is-new" onOk={() => void send(true)}><span>{t("Create")}</span></F>}
      </div>
      <small className="cloud-notice">{t("Creating an account stores your email and the cloud data you choose to sync.")}</small>
      <F className="cloud-privacy" onOk={() => openLink("https://arvio.tv/privacy", (address) => toast(address))}>{t("Read Privacy Policy")}</F>
      <small className="cloud-tip">{t("Tip: Use TV keyboard. D-pad to navigate.")}</small>
    </div>
  </Overlay>;
}
