import { genresOf, isInCinema, useFacts, useImdb } from "~/data/facts";
import { ImdbBadge, Img, sized, useDate, useT } from "~/ui/kit";
import { Story, type HeroShown } from "./Hero";
import { lengthOf } from "./Meta";
import type { OwnItem } from "~/data/ownRows";

const money = (value: number) => value >= 1e9 ? `$${(value / 1e9).toFixed(1)}B` : value >= 1e6 ? `$${Math.round(value / 1e6)}M` : `$${Math.round(value / 1e3)}K`;

export function ClassicHero({ shown }: { shown: HeroShown }) {
  const t = useT(), date = useDate();
  const { item } = shown;
  const facts = useFacts(item, 60);
  const rating = useImdb(item, facts);
  const { comingUp, because } = (item ?? {}) as Partial<OwnItem>;
  const release = comingUp ? comingUp : item ? date(item.releaseDate || facts?.releaseDate) || item.year || "" : "";
  const meta = item ? [genresOf(item, facts).slice(0, 2).map((genre) => t(genre)).join(" / "), lengthOf(item, facts, t), release].filter(Boolean) : shown.subtitle ? [shown.subtitle] : [];
  const provider = item?.networkLogos?.[0] ?? item?.providerLogos?.[0];
  const budget = item?.mediaType === "movie" ? facts?.budget || item.budget || 0 : 0;
  return <div className="classic-hero" key={item ? `${item.mediaType}${item.id}` : shown.title}>
    <Img key={facts?.logo ?? "none"} src={facts?.logo ? sized(facts.logo, 460, "logo") : null} className="classic-logo" fallback={<h1>{shown.title}</h1>} />
    <div className="classic-meta">
      {item && isInCinema(item) && <span className="cinema">{t("In cinema")}</span>}
      {meta.map((part, index) => <span key={index}>{index > 0 && <i>|</i>}{part}</span>)}
    </div>
    <div className="classic-meta">
      {provider ? <img src={sized(provider.logo, 104, "logo")} alt={provider.name} /> : facts?.networkLogo && <img src={sized(facts.networkLogo, 104, "logo")} alt="" className="is-white" />}
      {rating && <ImdbBadge rating={rating} />}
      {budget > 0 && <span>{t("Budget")}: {money(budget)}</span>}
    </div>
    {because && <p className="because classic-because">{t("Because you watched %1$s", because)}</p>}
    <Story text={shown.overview || facts?.overview || ""} className="classic-text" lines={because ? 2 : 3} />
  </div>;
}
