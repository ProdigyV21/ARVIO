"use client";

import { Search, X } from "lucide-react";
import { useEffect, useRef } from "react";
import { useTranslation } from "@/lib/i18n";
import { useAppPick } from "@/lib/store";

/** The search field in the menu bar on a computer. Clicking it, "/" or typing opens the Search page; Tab only passes through. */
export function NavSearch() {
  const translateUi = useTranslation();
  const { query, setQuery, section, setSection, selected, closeDetails } = useAppPick("query", "setQuery", "section", "setSection", "selected", "closeDetails");
  const input = useRef<HTMLInputElement>(null);
  const searching = section === "search";
  const open = () => {
    if (selected) closeDetails();
    if (!searching) setSection("search");
  };
  const openRef = useRef(open);
  openRef.current = open;

  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      if (event.key !== "/" || event.ctrlKey || event.metaKey || event.altKey) return;
      const target = event.target as HTMLElement | null;
      if (target && (/^(INPUT|TEXTAREA|SELECT)$/.test(target.tagName) || target.isContentEditable)) return;
      if (document.querySelector("dialog[open], [aria-modal='true']")) return;
      event.preventDefault();
      input.current?.focus();
      openRef.current();
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, []);

  const value = searching ? query : "";
  return (
    <div className="nav-search" role="search">
      <Search size={18} aria-hidden />
      <input ref={input} type="search" data-nav-search data-nav-section="search" value={value} enterKeyHint="search" autoComplete="off"
        placeholder={translateUi("Search titles and people")} aria-label={translateUi("Search movies, series and people")}
        onClick={open}
        onChange={(event) => { setQuery(event.target.value); open(); }}
        onKeyDown={(event) => {
          if (event.key === "Enter") open();
          if (event.key !== "Escape") return;
          // First the words, then the field itself.
          event.preventDefault();
          if (value) setQuery("");
          else input.current?.blur();
        }} />
      {value ? <button type="button" className="nav-search-clear" aria-label={translateUi("Clear search")} onClick={() => { setQuery(""); input.current?.focus(); }}><X size={16} aria-hidden /></button>
        : <kbd aria-hidden>/</kbd>}
    </div>
  );
}
