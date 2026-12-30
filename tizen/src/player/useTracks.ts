// The subtitles and sound of what plays: which there are, which are on, and translation by AI.
import { useEffect, useMemo, useRef, useState } from "react";
import { fetchSubtitlesForItem } from "@/lib/addons";
import { languageCode, sameLanguage } from "@/lib/languages";
import { premiumAiOffered } from "@/lib/premiumAi";
import { loadTitleSubtitleDelay, saveTitleSubtitleDelay } from "@/lib/playerSubtitles";
import { SubtitleTranslator, ownAiKey, subtitleLanguageName } from "@/lib/subtitleAi";
import type { AppSettings, InstalledAddon, MediaItem, StreamSource } from "@/lib/types";
import type { Prefs } from "~/data/prefs";
import { cuesOf, fetchAll, readyCues } from "./cueFiles";
import type { Engine, MediaTrack } from "./engine";
import { useSubtitleLines, type Cue, type Subtitle } from "./subtitles";
import { firstAudio, firstSubtitle, groupsOf, type Choice } from "./tracks";
import { useBestMatch } from "./useBestMatch";

function useCues(choice: Choice | null): Cue[] | null {
  const [loaded, setLoaded] = useState<{ url: string; cues: Cue[] } | null>(null);
  const url = choice?.url ?? "";
  useEffect(() => {
    if (!url) return undefined;
    let on = true;
    cuesOf(url).then((cues) => { if (on) setLoaded({ url, cues }); }, () => undefined);
    return () => { on = false; };
  }, [url]);
  return !url ? null : loaded?.url === url ? loaded.cues : readyCues(url) ?? NONE;
}
/** "Remove Hearing Impaired Text": [door slams] and music notes are not translated. */
const spoken = (text: string) => text.replace(/\[.*?\]/g, "").replace(/[♪♫]+/g, "").trim();

export function useTracks({ engine, started, stream, item, episode, addons, settings, prefs, titleKey, onProblem, onNotice }: { engine: Engine; started: boolean; stream: StreamSource | null; item: MediaItem | null; episode: { season: number; episode: number } | null; addons: InstalledAddon[]; settings: AppSettings; prefs: Prefs; titleKey: string; onProblem: (text: string) => void; onNotice: (words: [string, ...Array<string | number>]) => void }) {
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
    const url = stream?.url ?? "", key = `${url} ${built.audio.map((track) => track.language).join()}`;
    // Chosen once for a film, and again when its languages come in late. Not after someone's own choice.
    if (!started || !built.audio.length || soundFor.current === key || soundFor.current === url) return;
    soundFor.current = key;
    const id = firstAudio(built.audio, settings, item?.originalLanguage);
    if (id !== null && id !== engine.audioId()) { engine.selectAudio(id); setBuilt((all) => ({ ...all, audioId: id })); }
  }, [started, built.audio, stream?.url, settings, item?.originalLanguage, engine]);
  const pickAudio = (id: number) => { soundFor.current = stream?.url ?? ""; engine.selectAudio(id); setBuilt((all) => ({ ...all, audioId: id })); };

  // ── Which subtitle is on. Until someone chooses, the best one that has come in. ──
  const [picked, setPicked] = useState<{ title: string; key: string | null; ai: boolean; match?: { url: string; offset: number } } | null>(null);
  // What was found to fit belongs to one file of the film; the person's own choice to all of them.
  const own = picked?.title === titleKey && (!picked.match || picked.match.url === stream?.url) ? picked : null;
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
  const fitting = useMemo(() => target ? all.filter((choice) => choice.url && !choice.forced && sameLanguage(choice.language, target)) : [], [all, target]);
  const present = useMemo(() => all.some((choice) => choice.built !== null && !choice.forced && sameLanguage(choice.language, target)), [all, target]);
  const [asked, setAsked] = useState<{ url: string; manual: boolean } | null>(null);
  const url = stream?.url ?? "";
  // By itself once for every file that plays; never over a choice of the person.
  const auto = Boolean(settings.aiFindBestMatch && started && url && fitting.length && !present && !own && !(settings.useForcedSubtitles && sameLanguage(audioLanguage, target)));
  const matchedFor = useRef("");
  useEffect(() => { if (auto && matchedFor.current !== url) { matchedFor.current = url; setAsked({ url, manual: false }); } }, [auto, url]);
  const matching = asked?.url === url && started && Boolean(url) && !(own && !asked.manual);
  const ai = own ? own.ai && Boolean(aiSource) : Boolean(settings.aiAutoSelect && aiSource && (missing || matching));
  const chosen = ai ? aiSource : own ? all.find((choice) => choice.key === own.key) ?? null : first;
  const pick = (choice: Choice | null) => { setAsked(null); setPicked({ title: titleKey, key: choice?.key ?? null, ai: false }); if (choice?.key !== chosen?.key) setOffset(0); };
  const pickAi = () => { setAsked(null); setPicked({ title: titleKey, key: null, ai: true }); };
  const findMatch = () => { setPicked(null); setAsked({ url, manual: true }); };
  const reference = useBestMatch({
    engine, on: matching, files: fitting, tracks: all, shown: ai ? chosen : null, language: target,
    onDone: (fit, words) => { setAsked(null); if (fit) setPicked({ title: titleKey, key: fit.choice.key, ai: false, match: { url, offset: fit.offset } }); onNotice(words); },
    kept: ai ? "ai" : chosen && chosen.url && sameLanguage(chosen.language, target) ? chosen : null
  });
  useEffect(() => {
    if (!settings.subtitlePreload || !started || !fitting.length) return undefined;
    let on = true;
    void fetchAll(fitting.slice(0, 15).map((choice) => choice.url), () => on);
    return () => { on = false; };
  }, [settings.subtitlePreload, started, fitting]);

  useEffect(() => { if (started) engine.selectText(chosen?.built ?? reference); }, [engine, started, chosen?.built, reference, stream?.url]);

  // ── The words ──
  const [offset, setOffsetState] = useState(0);
  useEffect(() => { setOffsetState(loadTitleSubtitleDelay(titleKey, settings.subtitleOffsetMs ?? 0)); }, [titleKey, settings.subtitleOffsetMs]);
  const setOffset = (value: number) => { const next = Math.max(-120_000, Math.min(120_000, value)); setOffsetState(next); saveTitleSubtitleDelay(titleKey, next); };
  const file = useCues(chosen), strip = ai && settings.removeHearingImpaired !== false;
  const cues = useMemo(() => strip && file ? file.flatMap((cue) => { const text = spoken(cue.text); return text ? [{ ...cue, text }] : []; }) : file, [file, strip]);
  const lines = useSubtitleLines(started && chosen ? engine : null, cues, offset + (own?.match && chosen?.key === own.key ? own.match.offset * 1000 : 0));
  const raw = useMemo(() => strip ? lines.map(spoken).filter(Boolean) : lines, [lines, strip]);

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
    groups, chosen, ai, aiReady: Boolean(aiSource), target, pick, pickAi, findMatch, matching, canMatch: fitting.length > 0, translating, offset, setOffset,
    audio: built.audio, audioId: built.audioId, pickAudio, languages: useMemo(() => Array.from(new Map(all.filter((choice) => choice.url).map((choice) => [choice.group, choice.language])).entries()), [all]),
    lines: ai ? raw.map((line) => done.get(line) ?? line) : raw, secondLines: second ? secondLines : NO_LINES
  };
}
const NONE: Cue[] = [];
const NO_LINES: string[] = [];
