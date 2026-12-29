// What stands for a team: its badge, its country's flag, or its first letters.
import { useEffect, useState } from "react";
import { teamInitials } from "./hub";
import { lookOf, onLook, teamColor, type Look } from "./pictures";

export function useLook(name: string, badge?: string | null, sport?: string | null): Look {
  const [, again] = useState(0);
  useEffect(() => onLook((changed) => { if (changed === name) again((count) => count + 1); }), [name]);
  return lookOf(name, badge, sport);
}
export function useTeamColor(look: Look, name: string, avoid?: string) { return teamColor(look, name, avoid); }

export function Mark({ name, badge, sport, size, className = "" }: { name: string; badge?: string | null; sport?: string | null; /** In dp. */ size: number; className?: string }) {
  const look = useLook(name, badge, sport), url = size > 30 ? look.badge : look.small;
  const [failed, setFailed] = useState("");
  return <span className={`mark ${className}`} style={{ width: size * 2, height: size * 2 }}>
    {url && failed !== url ? <img src={url} alt="" onError={() => setFailed(url)} /> : look.flag ? <em style={{ fontSize: size * 1.6, lineHeight: `${size * 2}px` }}>{look.flag}</em> : <u style={{ fontSize: size * 0.68 }}>{teamInitials(name)}</u>}
  </span>;
}
