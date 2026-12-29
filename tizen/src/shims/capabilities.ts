// What Samsung's own player decodes, instead of what a browser's <video> claims.
import type { BrowserMediaCapabilities } from "@/lib/capabilities";
export type { BrowserMediaCapabilities };
export function mediaSourceConstructor(): typeof MediaSource | undefined { return window.MediaSource; }
export function getMediaCapabilities(): BrowserMediaCapabilities {
  // Samsung TVs have no Dolby Vision; DV files with an HDR10 base play as HDR10.
  return { mse: true, nativeHls: true, h264: true, hevc: true, hevc10: true, dolbyVision: false, av1: true, vp9: true, aac: true, ac3: true, eac3: true, opus: true, flac: true };
}
