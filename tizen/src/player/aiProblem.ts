// What to say when AI subtitles fail. The web app only knows "not available"; the Android app also
// tells whether someone has to sign in or has no Premium (PremiumAiSubtitles.kt).
import { fetchStreamTicket } from "@/lib/entitlement";
import { HttpError } from "@/lib/http";
import { PremiumAiError } from "@/lib/premiumAi";
import { authClient } from "@/lib/store";
import { currentStreamTicket } from "@/lib/streamTicket";

const UNKNOWN = new PremiumAiError("unavailable").message;
export async function aiProblem(message: string): Promise<string> {
  if (message !== UNKNOWN || currentStreamTicket()) return message;
  if (!authClient.session) return "AI subtitles: sign in to your ARVIO account to use ARVIO Premium";
  const refused = await fetchStreamTicket(authClient).then(() => false, (error: unknown) => error instanceof HttpError && error.status === 403);
  return refused ? "AI subtitles: your account doesn't have ARVIO Premium yet. See arvio.tv" : message;
}
