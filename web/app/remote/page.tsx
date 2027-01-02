import type { Metadata } from "next";
import { RemoteScreen } from "@/components/remote/RemoteScreen";

export const dynamic = "force-static";
export const metadata: Metadata = { title: "ARVIO remote", description: "Control ARVIO on your TV", referrer: "no-referrer" };

/** Outside the app shell: a guest with a link has no account, and a remote has to open at once. */
export default function RemotePage() {
  return <RemoteScreen />;
}
