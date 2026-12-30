"use client";

import { useLayoutEffect, useRef } from "react";
import { RailScroller } from "@/components/media/RailScroller";

// A row is drawn anew when its list changes; the tab in use keeps the focus.
let focused: string | null = null;

/** The tabs beside a row's title. Long lists scroll sideways, with arrows for the mouse. */
export function RowTabs({ label, tabs, active, onSelect }: {
  label: string;
  tabs: Array<{ id: string; label: string }>;
  active: string;
  onSelect: (id: string) => void;
}) {
  const box = useRef<HTMLDivElement | null>(null);
  useLayoutEffect(() => {
    const node = box.current;
    if (focused === label) node?.querySelector<HTMLElement>('[aria-selected="true"]')?.focus({ preventScroll: true });
    focused = null;
    return () => { if (node?.contains(document.activeElement)) focused = label; };
  }, [label]);
  return (
    <div ref={box} className="row-tabs">
      <RailScroller className="row-tabs-strip" ariaLabel={label} role="tablist">
        {tabs.map((tab) => (
          <button key={tab.id} type="button" role="tab" aria-selected={tab.id === active}
            onFocus={(event) => event.currentTarget.scrollIntoView({ block: "nearest", inline: "nearest" })}
            onClick={() => onSelect(tab.id)}>{tab.label}</button>
        ))}
      </RailScroller>
    </div>
  );
}
