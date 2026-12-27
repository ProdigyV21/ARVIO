"use client";
import { useTranslation } from "@/lib/i18n";
import type { ReactNode } from "react";
import { PinDialog } from "@/components/profile/PinDialog";
import { isGuarded } from "@/lib/parentGate";
import { useAppPick } from "@/lib/store";

/** Settings of a kids profile with a parent PIN: shown once that PIN is given. */
export function ParentGate({ unlockedFor, onUnlock, children }: {
  unlockedFor: string | null;
  onUnlock: (profileId: string) => void;
  children: ReactNode;
}) {
  const translateUi = useTranslation();
  const { activeProfile, avatarImages, setSection } = useAppPick("activeProfile", "avatarImages", "setSection");
  if (!activeProfile || !isGuarded(activeProfile) || unlockedFor === activeProfile.id) return children;
  return <PinDialog
    title={translateUi("Ask a grown-up for the parent PIN")}
    storedPin={activeProfile.parentPin}
    profile={activeProfile}
    avatarImages={avatarImages}
    onPin={() => onUnlock(activeProfile.id)}
    onClose={() => setSection("home")}
  />;
}
