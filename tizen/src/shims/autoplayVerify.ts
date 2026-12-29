// No decoder probe on the TV: the player tries a source and moves on when it fails.
import type { StreamSource } from "@/lib/types";
export { checkReachable, reachabilityUrlFor } from "@/lib/autoplayVerify";
export const probeUrlFor = () => null;
export const needsAudioConversion = () => false;
export const canProbeDecoders = () => false;
export async function verifyAutoplayCandidates(): Promise<Map<StreamSource, boolean | null>> { return new Map(); }
