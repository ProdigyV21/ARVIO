"use client";

import { Search, X } from "lucide-react";
import { useEffect, useRef, useState } from "react";
import { useTranslation } from "@/lib/i18n";
import { useAppPick } from "@/lib/store";

/** The search field in the menu bar on wide windows. Clicking it, "/" or typing opens the Search page; Tab only passes through. */
export function NavSearch() {
  const translateUi = useTranslation();
  const { query, setQuery, section, setSection, selected, closeDetails } = useAppPick("query", "setQuery", "section", "setSection", "selected", "closeDetails");
  const input = useRef<HTMLInputElement>(null);
  const searching = section === "search";
  // The field keeps its own text (uncontrolled). While the Search page is still loading React cannot
  // commit, and a controlled field then drops every letter but the last. `sent` = typed, not back from
  // the store yet; `text` only decides between the clear button and the "/" hint.
  const [text, setText] = useState(searching ? query : "");
  const sent = useRef<string | null>(null);
  useEffect(() => {
    if (sent.current !== null) {
      if (!searching || query !== sent.current) return;
      sent.current = null;
    }
    const value = searching ? query : "";
    if (input.current && input.current.value !== value) input.current.value = value;
    setText(value);
  }, [searching, query]);
  const change = (value: string) => {
    sent.current = value;
    if (input.current && input.current.value !== value) input.current.value = value;
    setText(value);
    setQuery(value);
  };
  const open = () => {
    if (selected) closeDetails();
    if (!searching) setSection("search");
  };
  /** Opening it from another page starts a new search: the field was empty there. */
  const start = () => {
    if (!searching && sent.current === null) setQuery("");
    open();
  };
  const startRef = useRef(start);
  startRef.current = start;

  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      if (event.key !== "/" || event.ctrlKey || event.metaKey || event.altKey) return;
      const target = event.target as HTMLElement | null;
      if (target && (/^(INPUT|TEXTAREA|SELECT)$/.test(target.tagName) || target.isContentEditable)) return;
      if (document.querySelector("dialog[open], [aria-modal='true']")) return;
      event.preventDefault();
      input.current?.focus();
      startRef.current();
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, []);

  return (
    <div className="nav-search" role="search">
      <Search size={18} aria-hidden />
      <input ref={input} type="search" data-nav-search data-nav-section="search" defaultValue={searching ? query : ""} enterKeyHint="search" autoComplete="off"
        placeholder={translateUi("Search titles and people")} aria-label={translateUi("Search movies, series and people")}
        onClick={start}
        onChange={(event) => { change(event.target.value); open(); }}
        onBlur={() => { sent.current = null; }}
        onKeyDown={(event) => {
          if (event.key === "Enter") start();
          if (event.key !== "Escape") return;
          // First the words, then the field itself.
          event.preventDefault();
          if (event.currentTarget.value) change("");
          else input.current?.blur();
        }} />
      {text ? <button type="button" className="nav-search-clear" aria-label={translateUi("Clear search")} onClick={() => { change(""); input.current?.focus(); }}><X size={16} aria-hidden /></button>
        : <kbd aria-hidden>/</kbd>}
    </div>
  );
}
