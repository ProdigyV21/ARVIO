import { useAppSelector } from "@/lib/store";
import { genresOf, isInCinema, useFacts, useImdb } from "~/data/facts";
import { ImdbBadge, Img, sized, useDate, useT } from "~/ui/kit";
import { Story, type HeroShown } from "./Hero";
import { lengthOf } from "./Meta";
import type { OwnItem } from "~/data/ownRows";

const money = (value: number) => value >= 1e9 ? `$${(value / 1e9).toFixed(1)}B` : value >= 1e6 ? `$${Math.round(value / 1e6)}M` : `$${Math.round(value / 1e3)}K`;

export function ClassicHero({ shown, compact }: { shown: HeroShown; compact: boolean }) {
  const t = useT(), date = useDate();
  const { item } = shown;
  const budgets = useAppSelector((state) => state.settings.showBudget);
  const facts = useFacts(item, 60);
  const rating = useImdb(item, facts);
  const { comingUp, because } = (item ?? {}) as Partial<OwnItem>;
  const release = comingUp ? comingUp : item ? date(item.releaseDate || facts?.releaseDate) || item.year || "" : "";
  const parts = item ? [release, genresOf(item, facts).slice(0, 2).map((genre) => t(genre)).join(" / "), lengthOf(item, facts, t)].filter(Boolean) : shown.subtitle ? [shown.subtitle] : [];
  const provider = item?.networkLogos?.[0] ?? item?.providerLogos?.[0];
  const budget = budgets && item?.mediaType === "movie" ? facts?.budget || item.budget || 0 : 0;
  const logo = provider?.logo ?? facts?.networkLogo;
  const brands = [
    logo && <img src={sized(logo, 104, "logo")} alt={provider?.name ?? ""} className={provider ? "" : "is-white"} />,
    rating && <ImdbBadge rating={rating} />,
    budget > 0 && <small>{t("Budget")} {money(budget)}</small>
  ].filter(Boolean);
  return <div className={`classic-hero ${compact ? "is-compact" : ""}`} key={item ? `${item.mediaType}${item.id}` : shown.title}>
    <div className="classic-name">
      <Img key={facts?.logo ?? "none"} src={facts?.logo ? sized(facts.logo, 640, "logo") : null} className="classic-logo" fallback={<h1>{shown.title}</h1>} />
      {item && isInCinema(item) && <span className="cinema">{t("In cinema")}</span>}
    </div>
    {shown.live && <div className="live-line is-classic"><b>{t("Live").toUpperCase()}</b>{shown.subtitle && <span>{shown.subtitle}</span>}</div>}
    {!shown.live && parts.length > 0 && <div className="classic-meta">{parts.map((part, index) => <span key={index}>{index > 0 && <i>|</i>}{part}</span>)}</div>}
    {brands.length > 0 && <div className="classic-meta is-second">{brands.map((part, index) => <span key={index}>{index > 0 && <i>|</i>}{part}</span>)}</div>}
    {because && <p className="because classic-because">{t("Because you watched %1$s", because)}</p>}
    <Story text={shown.overview || facts?.overview || ""} className={`classic-text ${shown.live ? "is-lines" : ""}`} lines={(compact ? 2 : 3) - (because ? 1 : 0)} />
  </div>;
}
