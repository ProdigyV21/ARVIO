// The ways into Live TV from the rest of the app: a favorite channel on Home, a reminder, a game on
// the billboard, a programme in the calendar.
import { useAppPick } from "@/lib/store";
import type { IptvChannel } from "@/lib/types";
import { endSession, useSession } from "~/player/session";
import { useStable } from "~/ui/kit";
import { usePage } from "~/ui/nav";
import { stage } from "./stage";

export function useOpenLive() {
  const { playChannel, closePlayer, closeDetails, activeStream, activeChannel } = useAppPick("playChannel", "closePlayer", "closeDetails", "activeStream", "activeChannel");
  const session = useSession();
  const [, go] = usePage();
  /** A film or a title page lies over the pages: it makes place. */
  const clear = () => {
    if (session.open || (activeStream && !activeChannel && activeStream.addonName !== "Catch-up")) { closePlayer(); endSession(); }
    closeDetails();
  };
  return {
    /** Live TV plays the first of these channels it has, over the whole screen; the others take over when it fails. With none of them it opens Sports. */
    watch: useStable((title: string, channelIds: string[], eventId?: string) => { clear(); stage.set({ wanted: { title, channelIds, eventId: eventId ?? "", at: Date.now() } }); go("tv"); }),
    /** Over the whole screen, and Back returns to Home. */
    fromHome: useStable((channel: IptvChannel) => { stage.set({ full: true, multi: false, from: "home" }); go("tv"); void playChannel(channel); })
  };
}
