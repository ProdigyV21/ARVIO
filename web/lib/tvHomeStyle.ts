import type { AppSettings, TvHomeStyle } from "./types";

/** Android `TvHomeStyle.id`. */
export const TV_HOME_STYLES: readonly TvHomeStyle[] = ["cards_hero", "cards", "classic"];

export const isTvHomeStyle = (value: unknown): value is TvHomeStyle => TV_HOME_STYLES.includes(value as TvHomeStyle);

/**
 * The style the TV shows. The two older fields come along for apps that have not updated yet,
 * and because a partner configuration sets `netflixHomeStyle`.
 */
export function tvHomeStyleOf(settings: Pick<AppSettings, "tvHomeStyle" | "netflixHomeStyle" | "netflixHomeBackdrop">): TvHomeStyle {
  if (settings.netflixHomeStyle === false) return "classic";
  if (settings.tvHomeStyle && settings.tvHomeStyle !== "classic") return settings.tvHomeStyle;
  return settings.netflixHomeBackdrop === false ? "cards" : "cards_hero";
}

export function withTvHomeStyle(style: TvHomeStyle) {
  return { tvHomeStyle: style, netflixHomeStyle: style !== "classic", netflixHomeBackdrop: style === "cards_hero" };
}
