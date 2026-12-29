// Moving a row: it is picked up, follows Up and Down, and lands with OK. Back puts it back.
import { useLayoutEffect, useMemo, useState } from "react";
import { focusElement, type Press } from "~/ui/focus";
import { useStable } from "~/ui/kit";

export const settingRow = (id: string) => document.querySelector<HTMLElement>(`.set-content [data-setting="${CSS.escape(id)}"]`);

/** `mayPass` says which rows a row can change places with; the others are stepped over by nobody. */
export function useHeld<T>(items: T[], idOf: (item: T) => string, save: (items: T[]) => void, mayPass: (held: T, other: T) => boolean = () => true) {
  const [held, setHeld] = useState<{ id: string; order: string[] } | null>(null);
  const shown = useMemo(() => {
    if (!held) return items;
    const byId = new Map(items.map((item) => [idOf(item), item]));
    return held.order.map((id) => byId.get(id)).filter((item): item is T => item !== undefined);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [items, held]);
  const position = held?.order.indexOf(held.id);
  // The browser drops the focus of a row that changes places.
  useLayoutEffect(() => { if (held) focusElement(settingRow(held.id)); }, [held, position]);
  const hold = useStable((id: string) => setHeld({ id, order: items.map(idOf) }));
  const onKey = useStable(({ key }: Press): boolean => {
    if (!held) return false;
    if (key === "up" || key === "down") {
      const by = key === "up" ? -1 : 1, at = shown.findIndex((item) => idOf(item) === held.id), other = shown[at + by];
      if (other && mayPass(shown[at], other)) { const order = shown.map(idOf); order.splice(at, 1); order.splice(at + by, 0, held.id); setHeld({ id: held.id, order }); }
    } else if (key === "ok") { save(shown); setHeld(null); }
    else if (key === "back") setHeld(null);
    return true;
  });
  return { held: held?.id ?? null, shown, hold, onKey };
}
