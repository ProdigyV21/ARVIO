// arvio.tv/apk: a permanent address for the newest signed APK.
// The Downloader code on the homepage points here, so neither changes with a release.
const RELEASES = "https://github.com/ProdigyV21/ARVIO/releases";
const LATEST = `${RELEASES}/latest`;

async function latestApkUrl(fetchImpl) {
  // github.com redirects /latest to /tag/<tag>. Unlike the API this has no hourly limit.
  const options = { method: "HEAD", redirect: "manual", signal: AbortSignal.timeout(6000) };
  const latest = await fetchImpl(LATEST, options);
  const tag = (latest.headers.get("location") ?? "").match(/\/releases\/tag\/([\w.-]+)$/u)?.[1];
  if (!tag) return null;
  const url = `${RELEASES}/download/${tag}/ARVIO-${tag}-sideload-release.apk`;
  // An existing asset answers with a redirect to its storage; a missing one with 404.
  const asset = await fetchImpl(url, options);
  return asset.status >= 200 && asset.status < 400 ? url : null;
}

export async function handleApk(fetchImpl = fetch) {
  let url = null;
  try {
    url = await latestApkUrl(fetchImpl);
  } catch (error) {
    console.warn(`Latest APK lookup failed: ${error.message}`);
  }
  return new Response(null, {
    status: 302,
    headers: {
      Location: url ?? LATEST,
      "Cache-Control": "public, max-age=0, must-revalidate",
      // Netlify answers repeat visits itself; the release page fallback is retried sooner.
      "Netlify-CDN-Cache-Control": url ? "public, durable, max-age=600" : "public, max-age=30"
    }
  });
}

export default () => handleApk();

export const config = { path: ["/apk", "/apk/"] };
