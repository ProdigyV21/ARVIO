declare module "icon:*" { const markup: string; export default markup; }
declare module "worker:*" { const source: string; export default source; }
declare module "*.css";
// Browser-only packages of the web app that this app leaves out.
declare module "hls.js"; declare module "dashjs"; declare module "mpegts.js"; declare module "mediabunny"; declare module "@mediabunny/*"; declare module "mp4box"; declare module "telegram"; declare module "telegram/*"; declare module "big-integer"; declare module "next/dynamic"; declare module "ts-ebml/*"; declare module "@netlify/blobs"; declare module "next/server";
