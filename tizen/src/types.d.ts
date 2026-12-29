declare module "icon:*" { const markup: string; export default markup; }
declare module "worker:*" { const source: string; export default source; }
declare module "arvio:news" {
  type Source = { feeds?: string[]; paths?: string[]; narrow?: string };
  const lists: { topics: string[]; presets: Array<{ id: string; name: string; country: string; language: string; url: string; topics: Record<string, Source>; plain?: boolean }>; defaults: Record<string, string[]>; filmWords: string[]; keywords: Record<string, string[]>; climateWords: string[] };
  export default lists;
}
declare module "*.css";
// Browser-only packages of the web app that this app leaves out.
declare module "hls.js"; declare module "dashjs"; declare module "mpegts.js"; declare module "mediabunny"; declare module "@mediabunny/*"; declare module "mp4box"; declare module "telegram"; declare module "telegram/*"; declare module "big-integer"; declare module "next/dynamic"; declare module "ts-ebml/*"; declare module "@netlify/blobs"; declare module "next/server";
