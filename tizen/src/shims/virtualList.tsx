// The web app's long lists, moved with the TV's own focus instead of a scroll bar.
import { useCallback, useRef, type ReactNode } from "react";
import { useVirtualizer } from "@tanstack/react-virtual";

export function VirtualList<T>({ items, itemKey, renderItem, estimate = 80, className = "", header }: { items: T[]; itemKey: (item: T) => string; renderItem: (item: T, index: number) => ReactNode; estimate?: number; label?: string; className?: string; contentWidth?: string; header?: ReactNode; preserveHorizontalFocus?: boolean; focusTarget?: unknown }) {
  const parent = useRef<HTMLDivElement>(null);
  const rows = useVirtualizer({ count: items.length, getScrollElement: () => parent.current, estimateSize: useCallback(() => estimate * 2, [estimate]), overscan: 6, getItemKey: useCallback((index: number) => itemKey(items[index]), [itemKey, items]) });
  return <div ref={parent} className={`virtual-list ${className}`} data-scroll="y">
    {header}
    <div style={{ height: rows.getTotalSize(), position: "relative" }}>
      {rows.getVirtualItems().map((row) => <div key={row.key} ref={rows.measureElement} data-index={row.index} style={{ position: "absolute", left: 0, right: 0, top: 0, transform: `translateY(${row.start}px)` }}>{renderItem(items[row.index], row.index)}</div>)}
    </div>
  </div>;
}
