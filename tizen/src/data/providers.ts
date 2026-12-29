// The streaming service of a title with its logo (Android's getStreamingServices).
import { useEffect, useState } from "react";
import { regionOf } from "@/lib/kids";
import { canonicalServiceName, serviceClearLogo } from "@/lib/serviceLogos";
import { useAppSelector } from "@/lib/store";
import { tmdb } from "@/lib/tmdb";
import type { MediaItem } from "@/lib/types";

interface Raw { provider_name?: string; logo_path?: string | null; display_priority?: number }
type Region = Partial<Record<"flatrate" | "free" | "ads" | "rent" | "buy", Raw[]>>;
export interface Service { name: string; logo: string | null }
const known = new Map<string, Promise<Service[]>>();

function servicesIn(region: Region | undefined): Service[] {
  const found = new Map<string, Service>();
  for (const list of [region?.flatrate, region?.free, region?.ads, region?.rent, region?.buy]) {
    for (const raw of (list ?? []).slice().sort((a, b) => (a.display_priority ?? 0) - (b.display_priority ?? 0))) {
      const name = canonicalServiceName(raw.provider_name), key = name.toLowerCase();
      // Bundled logos are files of the app itself.
      if (name && !found.has(key)) found.set(key, { name, logo: serviceClearLogo(name)?.replace(/^\//, "") ?? (raw.logo_path ? `https://image.tmdb.org/t/p/w92${raw.logo_path}` : null) });
    }
  }
  return Array.from(found.values()).slice(0, 10);
}

export function loadServices(item: Pick<MediaItem, "mediaType" | "id">, language: string): Promise<Service[]> {
  if (!(item.id > 0)) return Promise.resolve([]);
  const region = regionOf(language), key = `${item.mediaType}:${item.id}:${region}`;
  let answer = known.get(key);
  if (!answer) {
    answer = tmdb<{ results?: Record<string, Region> }>(`${item.mediaType}/${item.id}/watch/providers`).then(({ results = {} }) => {
      for (const code of [region, "US", ...Object.keys(results)]) { const services = servicesIn(results[code]); if (services.length) return services; }
      return [];
    });
    if (known.size > 200) known.delete(known.keys().next().value!);
    known.set(key, answer);
    answer.catch(() => known.delete(key));
  }
  return answer.catch(() => []);
}

/** The logo of the service that has the title, once it is known. */
export function useServiceLogo(item: MediaItem | null): string | null {
  const language = useAppSelector((state) => state.settings.language);
  const [logo, setLogo] = useState<{ key: string; logo: string | null } | null>(null);
  const key = item ? `${item.mediaType}:${item.id}` : "";
  useEffect(() => {
    if (!item) return undefined;
    let active = true;
    void loadServices(item, language).then((services) => { if (active) setLogo({ key, logo: services[0]?.logo ?? null }); });
    return () => { active = false; };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [key, language]);
  return logo?.key === key ? logo.logo : null;
}
