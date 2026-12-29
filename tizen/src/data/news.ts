// The headlines on the Home banner: a few of every outlet the profile follows.
import { decodeSelection, findProvider, interleave, providersOf, type Article } from "~/news/model";
import { headlines } from "~/news/feeds";
import { readPrefs } from "./prefs";

export interface NewsArticle { link: string; title: string; summary: string; image: string | null; source: string; at: number | null; article: Article }
export async function newsHeadlines(profile: string): Promise<NewsArticle[]> {
  const selection = decodeSelection(readPrefs(profile).newsSourcesJson);
  const feeds = await Promise.all(providersOf(selection).map((provider) => headlines(provider, selection.topics).catch(() => [] as Article[])));
  return interleave(feeds).filter((article) => article.image).map((article) => ({ link: article.link, title: article.title, summary: article.summary, image: article.image, source: findProvider(selection, article.provider)?.name ?? "", at: article.at, article }));
}
