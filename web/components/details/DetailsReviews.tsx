"use client";

import { ChevronDown, Minus, Plus, ThumbsUp } from "lucide-react";
import { useEffect, useMemo, useRef, useState } from "react";
import { useLanguage, useTranslation } from "@/lib/i18n";
import type { EpisodeInfo, MediaItem, ReviewInfo, ReviewPage } from "@/lib/types";
import { uiLocales } from "@/lib/uiLocale";
import { loadReviews, translateReviews, type ReviewRequest } from "./detailsLoaders";
import { formatDate, reviewParts } from "./detailsText";

export type SeasonInView = { season: number; episodes: EpisodeInfo[] };

const REVIEW_LIMIT = 6;
const LONG_REVIEW = 320;

export function ReviewsSection({ item, season }: { item: MediaItem; season: SeasonInView | null }) {
  const translateUi = useTranslation();
  const language = useLanguage();
  const sectionRef = useRef<HTMLElement | null>(null);
  const [titlePage, setTitlePage] = useState<ReviewPage | null>(null);
  const [page, setPage] = useState<ReviewPage | null>(null);
  const [episode, setEpisode] = useState<{ season: number; episode: number } | null>(null);
  const [seen, setSeen] = useState(false);
  const [translating, setTranslating] = useState(false);
  const [showOriginal, setShowOriginal] = useState(false);
  const [showAll, setShowAll] = useState(false);

  const { mediaType, id, imdbId } = item;
  const title = useMemo<ReviewRequest>(() => ({ mediaType, id, imdbId, language }), [mediaType, id, imdbId, language]);
  const request = useMemo<ReviewRequest>(() => ({ ...title, ...episode }), [title, episode]);

  useEffect(() => {
    let active = true;
    void loadReviews(title).then((loaded) => { if (active) setTitlePage(loaded); }).catch(() => undefined);
    return () => { active = false; };
  }, [title]);

  useEffect(() => {
    let active = true;
    setPage(null);
    setShowAll(false);
    void loadReviews(request).then((loaded) => { if (active) setPage(loaded); }).catch(() => undefined);
    return () => { active = false; };
  }, [request]);

  // Another season above: back to the reviews of the whole series.
  useEffect(() => { setEpisode(null); }, [season?.season]);

  const visible = Boolean(titlePage?.reviews.length);
  useEffect(() => {
    const node = sectionRef.current;
    if (!visible || seen || !node) return undefined;
    if (typeof IntersectionObserver === "undefined") { setSeen(true); return undefined; }
    const observer = new IntersectionObserver((entries) => {
      if (entries.some((entry) => entry.isIntersecting)) setSeen(true);
    }, { rootMargin: "200px 0px" });
    observer.observe(node);
    return () => observer.disconnect();
  }, [visible, seen]);

  // Translated only once somebody gets to the reviews.
  useEffect(() => {
    if (!seen || !page?.pending) return undefined;
    let active = true;
    setTranslating(true);
    void translateReviews(request, page).then((translated) => { if (active) setPage(translated); }).catch(() => undefined)
      .finally(() => { if (active) setTranslating(false); });
    return () => { active = false; setTranslating(false); };
  }, [seen, page, request]);

  if (!visible) return null;
  const reviews = page?.reviews ?? [];
  const shown = showAll ? reviews : reviews.slice(0, REVIEW_LIMIT);
  return (
    <section className="detail-section detail-wide detail-reviews" ref={sectionRef}>
      <div className="reviews-head">
        <h2 className="detail-section-title">{translateUi("Reviews")}</h2>
        {season?.episodes.length ? (
          <label className="season-select">
            <span className="sr-only">{translateUi("Reviews")}</span>
            <select
              value={episode?.episode ?? ""}
              onChange={(event) => setEpisode(event.target.value ? { season: season.season, episode: Number(event.target.value) } : null)}
              aria-label={translateUi("Reviews")}
            >
              <option value="">{translateUi("Whole series")}</option>
              {season.episodes.map((entry) => (
                <option key={entry.id} value={entry.episodeNumber}>{`S${season.season} E${entry.episodeNumber}`}</option>
              ))}
            </select>
            <ChevronDown size={16} aria-hidden="true" />
          </label>
        ) : null}
        <span className="reviews-status" role="status">{translating ? translateUi("Translating…") : ""}</span>
        {reviews.some((review) => review.translation) ? (
          <button type="button" className="review-more" onClick={() => setShowOriginal((value) => !value)}>
            {showOriginal ? translateUi("Show translation") : translateUi("Show original")}
          </button>
        ) : null}
      </div>
      {page ? <ReviewOverview page={page} /> : null}
      {page && !reviews.length ? <p className="empty">{translateUi("No reviews for this episode yet")}</p> : null}
      {!page ? <div className="review-list is-loading" aria-busy="true" /> : null}
      <div className="review-list">
        {shown.map((review) => <ReviewCard key={review.id} review={review} showOriginal={showOriginal} />)}
      </div>
      {reviews.length > REVIEW_LIMIT ? (
        <button type="button" className="secondary text-button review-all" onClick={() => setShowAll((value) => !value)}>
          {showAll ? translateUi("Show fewer reviews") : translateUi("All {value0} reviews", { value0: reviews.length })}
        </button>
      ) : null}
    </section>
  );
}

function ReviewOverview({ page }: { page: ReviewPage }) {
  const translateUi = useTranslation();
  const { summary, points } = page;
  if (!summary && !points) return null;
  const highest = Math.max(1, ...(summary?.distribution ?? []));
  return (
    <div className="review-overview">
      {summary ? (
        <div className="review-score">
          <strong>{(summary.positive / 100).toLocaleString(uiLocales(), { style: "percent" })}</strong>
          <span className="review-bars" aria-hidden="true">
            {summary.distribution.map((votes, index) => (
              <i key={index} className={index >= 6 ? "is-good" : ""} style={{ height: `${Math.max(5, Math.round((votes / highest) * 100))}%` }} />
            ))}
          </span>
          <span>{translateUi("gave it a 7 or higher")}</span>
          <span>{translateUi("{value0} ratings on Trakt", { value0: summary.votes.toLocaleString(uiLocales()) })}</span>
        </div>
      ) : null}
      {points?.good.length ? <ReviewPoints title={translateUi("What people like")} points={points.good} good /> : null}
      {points?.bad.length ? <ReviewPoints title={translateUi("What people criticise")} points={points.bad} /> : null}
    </div>
  );
}

function ReviewPoints({ title, points, good = false }: { title: string; points: string[]; good?: boolean }) {
  return (
    <div className={`review-points ${good ? "is-good" : ""}`}>
      <h3>{title}</h3>
      <ul>
        {points.map((point, index) => <li key={index}>{good ? <Plus size={15} aria-hidden="true" /> : <Minus size={15} aria-hidden="true" />}<span>{point}</span></li>)}
      </ul>
    </div>
  );
}

const scoreClass = (rating: number) => (rating >= 7 ? "is-good" : rating >= 5 ? "is-mixed" : "is-bad");

function ReviewCard({ review, showOriginal }: { review: ReviewInfo; showOriginal: boolean }) {
  const translateUi = useTranslation();
  const language = useLanguage();
  const [open, setOpen] = useState(false);
  const [revealed, setRevealed] = useState(false);
  const translated = Boolean(review.translation) && !showOriginal;
  const text = translated ? review.translation! : review.content;
  const parts = useMemo(() => reviewParts(text), [text]);
  const hidden = !revealed && (review.spoiler || parts.some((part) => part.spoiler));
  const covered = review.spoiler && !revealed;
  const long = !covered && text.length > LONG_REVIEW;
  return (
    <article className="review-card">
      <div className="review-head">
        {review.rating ? <span className={`review-grade ${scoreClass(review.rating)}`}>{Math.round(review.rating)}</span> : null}
        <strong dir="auto">{review.author}</strong>
        <span className="review-facts">
          {review.likes ? <span><ThumbsUp size={13} aria-hidden="true" /> {review.likes.toLocaleString(uiLocales())}</span> : null}
          {review.createdAt ? <time dateTime={review.createdAt}>{formatDate(review.createdAt)}</time> : null}
        </span>
      </div>
      {covered ? <p className="review-text is-open is-covered">{translateUi("This review gives away the plot")}</p> : (
        <p className={`review-text ${open || !long ? "is-open" : ""}`} dir="auto" lang={translated ? language : review.language}>
          {parts.map((part, index) => (part.spoiler && !revealed
            ? <span className="review-hidden" key={index}>{translateUi("spoiler")}</span>
            : <span key={index}>{part.text}</span>))}
        </p>
      )}
      <div className="review-actions">
        {long ? (
          <button type="button" className="review-more" aria-expanded={open} onClick={() => setOpen((value) => !value)}>
            {open ? translateUi("Show less") : translateUi("Read more")}
          </button>
        ) : null}
        {hidden ? <button type="button" className="review-more" onClick={() => setRevealed(true)}>{translateUi("Show spoilers")}</button> : null}
        {translated && review.language ? <span>{translateUi("Translated from {value0}", { value0: languageName(review.language) })}</span> : null}
      </div>
    </article>
  );
}

function languageName(code: string) {
  try {
    return new Intl.DisplayNames(uiLocales() ?? ["en"], { type: "language" }).of(code) ?? code;
  } catch {
    return code;
  }
}
