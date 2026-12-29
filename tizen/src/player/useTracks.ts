// The subtitles and sound of what plays: which there are, which are on, and translation by AI.
import { useEffect, useMemo, useRef, useState } from "react";
import { fetchSubtitlesForItem } from "@/lib/addons";
import { languageCode, sameLanguage } from "@/lib/languages";
import { premiumAiOffered } from "@/lib/premiumAi";
import { fetchSubtitleText, loadTitleSubtitleDelay, saveTitleSubtitleDelay } from "@/lib/playerSubtitles";
import { SubtitleTranslator, ownAiKey, subtitleLanguageName } from "@/lib/subtitleAi";
import type { AppSettings, InstalledAddon, MediaItem, StreamSource } from "@/lib/types";
import type { Prefs } from "~/data/prefs";
import type { Engine, MediaTrack } from "./engine";
import { parseCues, useSubtitleLines, type Cue, type Subtitle } from "./subtitles";
import { firstAudio, firstSubtitle, groupsOf, type Choice } from "./tracks";

function useCues(choice: Choice | null): Cue[] | null {
  const [loaded, setLoaded] = useState<{ url: string; cues: Cue[] } | null>(null);
  const url = choice?.url ?? "";
  useEffect(() => {
    if (!url) return undefined;
    const controller = new AbortController();
    const load = (left: number) => void fetchSubtitleText(url, controller.signal).then((text) => setLoaded({ url, cues: parseCues(text) })).catch(() => { if (left && !controller.signal.aborted) window.setTimeout(() => load(left - 1), 1500); });
    load(2);
    return () => controller.abort();
  }, [url]);
  return !url ? null : loaded?.url === url ? loaded.cues : [];
}

export function useTracks({ engine, started, stream, item, episode, addons, settings, prefs, titleKey, onProblem }: { engine: Engine; started: boolean; stream: StreamSource | null; item: MediaItem | null; episode: { season: number; episode: number } | null; addons: InstalledAddon[]; settings: AppSettings; prefs: Prefs; titleKey: string; onProblem: (text: string) => void }) {
  // ── What there is ──
  const [found, setFound] = useState<{ key: string; files: Subtitle[] }>({ key: "", files: [] });
  const filmKey = item ? `${titleKey}:${item.imdbId ?? ""}` : "";
  const live = useRef({ item, addons });
  live.current = { item, addons };
  useEffect(() => {
    const { item: film, addons: from } = live.current;
    if (!film || !filmKey || !started) return undefined;
    let on = true;
    void fetchSubtitlesForItem(from, film, episode?.season, episode?.episode).then((files) => { if (on) setFound({ key: filmKey, files: files as Subtitle[] }); }).catch(() => undefined);
    return () => { on = false; };
  }, [filmKey, started, episode?.season, episode?.episode]);
  const [built, setBuilt] = useState<{ audio: MediaTrack[]; text: MediaTrack[]; audioId: number }>({ audio: [], text: [], audioId: -1 });
  useEffect(() => {
    const read = () => setBuilt({ audio: engine.audioTracks(), text: engine.textTracks(), audioId: engine.audioId() });
    engine.addEventListener("tracks", read); engine.addEventListener("loadedmetadata", read);
    return () => { engine.removeEventListener("tracks", read); engine.removeEventListener("loadedmetadata", read); };
  }, [engine]);
  const playing = stream?.behaviorHints?.filename || stream?.source || "";
  const files = useMemo(() => {
    const seen = new Set<string>();
    return [...(stream?.subtitles ?? []), ...(found.key === filmKey ? found.files : [])].filter((file) => file.url && !seen.has(file.url) && Boolean(seen.add(file.url)));
  }, [stream?.subtitles, found, filmKey]);
  const groups = useMemo(() => groupsOf(files, built.text, settings, playing), [files, built.text, settings, playing]);

  // ── Sound ──
  const soundFor = useRef("");
  useEffect(() => {
    const key = stream?.url ?? "";
    if (!started || !built.audio.length || soundFor.current === key) return;
    soundFor.current = key;
    const id = firstAudio(built.audio, settings, item?.originalLanguage);
    if (id !== null && id !== engine.audioId()) { engine.selectAudio(id); setBuilt((all) => ({ ...all, audioId: id })); }
  }, [started, built.audio, stream?.url, settings, item?.originalLanguage, engine]);
  const pickAudio = (id: number) => { engine.selectAudio(id); setBuilt((all) => ({ ...all, audioId: id })); };

  // ── Which subtitle is on. Until someone chooses, the best one that has come in. ──
  const [picked, setPicked] = useState<{ title: string; key: string | null; ai: boolean } | null>(null);
  const own = picked?.title === titleKey ? picked : null;
  const audioLanguage = built.audio.find((track) => track.id === built.audioId)?.language ?? "";
  const all = useMemo(() => groups.flatMap((group) => group.choices), [groups]);
  const first = useMemo(() => started ? firstSubtitle(groups, settings, audioLanguage) : null, [started, groups, settings, audioLanguage]);
  const target = settings.defaultSubtitle && !/^(off|none|disabled)$/i.test(settings.defaultSubtitle) ? settings.defaultSubtitle : "";
  const key = ownAiKey(settings);
  const premium = Boolean(settings.aiPremium && premiumAiOffered());
  const aiReady = Boolean(settings.aiSubtitlesEnabled && (key || premium) && target && languageCode(target));
  /** What AI translates from: English if there is any, else the best text subtitle in another language. */
  const aiSource = useMemo(() => aiReady ? (() => { const other = all.filter((choice) => !choice.forced && !sameLanguage(choice.language, target)); return other.find((choice) => sameLanguage(choice.language, "en")) ?? other[0] ?? null; })() : null, [aiReady, all, target]);
  const missing = Boolean(first && !sameLanguage(first.language, target)) || (!first && Boolean(target) && !(settings.useForcedSubtitles && sameLanguage(audioLanguage, target)));
  const ai = own ? own.ai && Boolean(aiSource) : Boolean(settings.aiAutoSelect && aiSource && missing);
  const chosen = ai ? aiSource : own ? all.find((choice) => choice.key === own.key) ?? null : first;
  const pick = (choice: Choice | null) => { setPicked({ title: titleKey, key: choice?.key ?? null, ai: false }); if (choice?.key !== chosen?.key) setOffset(0); };
  const pickAi = () => setPicked({ title: titleKey, key: null, ai: true });

  useEffect(() => { if (started) engine.selectText(chosen?.built ?? null); }, [engine, started, chosen?.built, stream?.url]);

  // ── The words ──
  const [offset, setOffsetState] = useState(0);
  useEffect(() => { setOffsetState(loadTitleSubtitleDelay(titleKey, settings.subtitleOffsetMs ?? 0)); }, [titleKey, settings.subtitleOffsetMs]);
  const setOffset = (value: number) => { const next = Math.max(-120_000, Math.min(120_000, value)); setOffsetState(next); saveTitleSubtitleDelay(titleKey, next); };
  const cues = useCues(chosen);
  const raw = useSubtitleLines(started && chosen ? engine : null, cues, offset);

  const [done, setDone] = useState<Map<string, string>>(() => new Map());
  const [translating, setTranslating] = useState(false);
  const translator = useMemo(() => ai && aiReady ? new SubtitleTranslator(key?.key ?? "", key?.provider ?? "gemini", subtitleLanguageName(target), premium) : null, [ai, aiReady, key?.key, key?.provider, target, premium]);
  const complain = useRef(onProblem);
  complain.current = onProblem;
  useEffect(() => {
    if (!translator) return undefined;
    let on = true, last = 0;
    translator.onTranslatingChanged = (busy) => { if (on) setTranslating(busy); };
    translator.onError = (error) => { if (on && Date.now() - last > 20_000) { last = Date.now(); complain.current(error.message); } };
    const ask = (text: string) => { void translator.translate(text).then((words) => { if (on && words !== text) setDone((old) => old.get(text) === words ? old : new Map(old).set(text, words)); }); };
    askRef.current = ask;
    // A few minutes ahead in one go, so a line is ready before it shows.
    const ahead = () => { if (!cues) return; const now = engine.currentTime; const next = cues.filter((cue) => cue.end > now && cue.start < now + (premium ? 300 : 40)).slice(0, premium ? 40 : 10); if (next.slice(0, next.length / 2 + 1).some((cue) => !asked.has(cue.text))) next.forEach((cue) => { asked.add(cue.text); ask(cue.text); }); };
    const asked = new Set<string>();
    ahead();
    const timer = window.setInterval(ahead, 1000);
    return () => { on = false; window.clearInterval(timer); setTranslating(false); askRef.current = null; };
  }, [translator, cues, engine, premium]);
  const askRef = useRef<((text: string) => void) | null>(null);
  useEffect(() => { if (translator) raw.forEach((line) => askRef.current?.(line)); }, [raw, translator]);

  // ── A second language above it ──
  const second = useMemo(() => prefs.secondLine && chosen && !sameLanguage(chosen.language, prefs.secondLine) ? all.find((choice) => choice.url && !choice.forced && sameLanguage(choice.language, prefs.secondLine)) ?? null : null, [prefs.secondLine, chosen, all]);
  const secondCues = useCues(second);
  const secondLines = useSubtitleLines(started && second ? engine : null, secondCues ?? NONE, offset);

  return {
    groups, chosen, ai, aiReady: Boolean(aiSource), target, pick, pickAi, translating, offset, setOffset,
    audio: built.audio, audioId: built.audioId, pickAudio, languages: useMemo(() => Array.from(new Map(all.filter((choice) => choice.url).map((choice) => [choice.group, choice.language])).entries()), [all]),
    lines: ai ? raw.map((line) => done.get(line) ?? line) : raw, secondLines: second ? secondLines : NO_LINES
  };
}
const NONE: Cue[] = [];
const NO_LINES: string[] = [];
