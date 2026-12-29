// Finds the games in the TV guide and joins them with the schedule, away from the remote.
import { gamesOf, type Question } from "./catalogue";

self.onmessage = ({ data }: MessageEvent<Question & { id: number }>) => { (self as unknown as Worker).postMessage({ id: data.id, games: gamesOf(data) }); };
