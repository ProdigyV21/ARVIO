// The games of the TV guide and the schedule together. In a worker, or here when the TV refuses one.
import { buildSportsCatalogue } from "@/lib/sportsCatalogue";
import type { SportsEventArtwork } from "@/lib/sportsArtwork";
import type { IptvChannel, IptvNowNext } from "@/lib/types";
import { buildSportsGuideEvents } from "~/shims/sportsGuide";
import type { Game } from "./hub";

export interface Question { channels: IptvChannel[]; guide: Record<string, IptvNowNext>; artwork: SportsEventArtwork[]; now: number }
export const gamesOf = ({ channels, guide, artwork, now }: Question): Game[] => buildSportsCatalogue(buildSportsGuideEvents(channels, guide, now), artwork, channels, now);
