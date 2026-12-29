export interface NewsArticle { link: string; title: string; summary: string; image: string | null; source: string; at: number }
export async function newsHeadlines(_profile: string): Promise<NewsArticle[]> { return []; }
