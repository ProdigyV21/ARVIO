// Builds ARVIO for Samsung TVs into dist/ (a plain folder with index.html) and,
// with --package, into dist-package/ARVIO.wgt (unsigned; sign it with Tizen Studio,
// see README.md). --serve starts a local preview for a desktop browser.
//
// One classic script, no modules or chunks: a packaged Samsung app runs from
// file://, where the engine refuses module scripts. Everything is compiled down
// to Chromium 76, the engine of 2021 TVs (Tizen 6.0).
import fs from "node:fs";
import path from "node:path";
import http from "node:http";
import { fileURLToPath } from "node:url";
import { createRequire } from "node:module";
import * as esbuild from "esbuild";
import { zipSync } from "fflate";
import { buildDictionaries } from "./strings.mjs";
import { transformCss } from "./css.mjs";
import { patches } from "./patches.mjs";
import { newsLists } from "./news.mjs";

const here = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
const repo = path.resolve(here, "..");
const web = path.join(repo, "web");
const dist = path.join(here, "dist");
const require = createRequire(path.join(here, "package.json"));
const args = new Set(process.argv.slice(2));
const serve = args.has("--serve");
const TARGET = "chrome76";
const version = JSON.parse(fs.readFileSync(path.join(here, "package.json"), "utf8")).version;

// Parts of the web app that only make sense in a browser are swapped for the
// Samsung version (src/shims) or left out.
const shims = path.join(here, "src/shims");
const replaced = new Map(Object.entries({
  "lib/prepareBrowserStream.ts": "prepareStream.ts",
  "lib/browserAutoplay.ts": "autoplayOrder.ts",
  "lib/streamCompatibility.ts": "streamCompatibility.ts",
  "lib/autoplayVerify.ts": "autoplayVerify.ts",
  "lib/capabilities.ts": "capabilities.ts",
  "lib/remux.ts": "none.ts",
  "lib/dolbyVisionProbeClient.ts": "none.ts",
  "lib/telegram/index.ts": "none.ts",
  "lib/gamepadNav.ts": "none.ts",
  "lib/sportsGuide.ts": "sportsGuide.ts",
  "lib/appServiceWorker.ts": "none.ts",
  "components/settings/ui.tsx": "settingsUi.tsx",
  "components/ui/VirtualList.tsx": "virtualList.tsx"
}).map(([from, to]) => [path.join(web, from), path.join(shims, to)]));
const absentPackages = /^(hls\.js|dashjs|mpegts\.js|mediabunny|@mediabunny\/.*|mp4box|ts-ebml(\/.*)?|telegram(\/.*)?|big-integer)$/;

function resolveFile(base) {
  for (const candidate of [base, `${base}.ts`, `${base}.tsx`, `${base}.json`, path.join(base, "index.ts"), path.join(base, "index.tsx")]) {
    if (fs.existsSync(candidate) && fs.statSync(candidate).isFile()) return candidate;
  }
  return null;
}

const arvio = {
  name: "arvio",
  setup(build) {
    build.onResolve({ filter: /.*/ }, (item) => {
      if (item.kind === "entry-point" || item.pluginData === "done") return undefined;
      let file = null;
      if (item.path.startsWith("@/")) file = resolveFile(path.join(web, item.path.slice(2)));
      else if (item.path.startsWith("~/")) file = resolveFile(path.join(here, "src", item.path.slice(2)));
      else if (item.path.startsWith(".") && item.importer.startsWith(web + path.sep) && !item.importer.includes("node_modules")) {
        file = resolveFile(path.resolve(path.dirname(item.importer), item.path));
      }
      if (file) {
        // A shim may import the file it stands in for.
        const shim = replaced.get(file);
        if (shim && item.importer !== shim) return { path: shim };
        return { path: file };
      }
      if (absentPackages.test(item.path)) return { path: path.join(shims, "none.ts") };
      if (item.path === "next/dynamic") return { path: path.join(shims, "dynamic.tsx") };
      // One copy of React and friends, whichever folder asks for it.
      if (/^[a-z@]/i.test(item.path) && item.importer.startsWith(web + path.sep) && !item.importer.includes("node_modules")) {
        return build.resolve(item.path, { resolveDir: here, kind: item.kind, pluginData: "done" });
      }
      return undefined;
    });
    // `new Worker(new URL("./x.worker.ts", import.meta.url))` becomes a worker
    // started from its own bundled text: file:// pages cannot load worker files.
    build.onLoad({ filter: /\.(ts|tsx)$/ }, async (item) => {
      if (item.path.includes("node_modules")) return undefined;
      let source = await fs.promises.readFile(item.path, "utf8");
      const changes = item.path.startsWith(web + path.sep) ? patches[path.relative(web, item.path)] : undefined;
      for (const [from, to] of changes ?? []) {
        if (source.split(from).length !== 2) throw new Error(`${path.relative(web, item.path)}: expected this once: ${from}`);
        source = source.replace(from, (found) => to.split("$&").join(found));
      }
      if (changes && !/new Worker\(new URL\(/.test(source)) return { contents: source, loader: item.path.endsWith("x") ? "tsx" : "ts" };
      if (!/new Worker\(new URL\(/.test(source)) return undefined;
      const imports = [];
      source = source.replace(/new Worker\(new URL\(\s*["']([^"']+)["']\s*,\s*import\.meta\.url\s*\)(\s*,[^)]*)?\)/g, (_, file) => {
        const name = `__workerSource${imports.length}`;
        imports.push(`import ${name} from "worker:${path.resolve(path.dirname(item.path), file)}";`);
        return `new Worker(URL.createObjectURL(new Blob([${name}], { type: "text/javascript" })))`;
      });
      return { contents: `${imports.join("\n")}\n${source}`, loader: item.path.endsWith("x") ? "tsx" : "ts" };
    });
    build.onResolve({ filter: /^worker:/ }, (item) => ({ path: item.path.slice(7), namespace: "worker" }));
    build.onLoad({ filter: /.*/, namespace: "worker" }, async (item) => {
      const built = await esbuild.build({ ...common(), entryPoints: [item.path], write: false, plugins: [arvio] });
      return { contents: built.outputFiles[0].text, loader: "text" };
    });
    build.onResolve({ filter: /^arvio:news$/ }, () => ({ path: "news", namespace: "news" }));
    build.onLoad({ filter: /.*/, namespace: "news" }, () => ({ contents: JSON.stringify(newsLists(repo)), loader: "json" }));
    // Material icons, by name: import icon from "icon:outlined/search". The Android app's own
    // drawings: "icon:android/ic_trakt".
    build.onResolve({ filter: /^icon:/ }, (item) => ({ path: item.path.slice(5), namespace: "icon" }));
    build.onLoad({ filter: /.*/, namespace: "icon" }, async (item) => {
      if (item.path.startsWith("android/")) {
        const vector = await fs.promises.readFile(path.join(repo, "app/src/main/res/drawable", `${item.path.slice(8)}.xml`), "utf8");
        return { contents: `export default ${JSON.stringify(Array.from(vector.matchAll(/<path[^>]*>/g), ([tag]) => {
          const value = (name) => new RegExp(`android:${name}="([^"]+)"`).exec(tag)?.[1], line = value("strokeWidth");
          return `<path d="${value("pathData")}"${line ? ` stroke="currentColor" stroke-width="${line}"` : ""}/>`;
        }).join(""))}`, loader: "js" };
      }
      const svg = await fs.promises.readFile(path.join(here, "node_modules/@material-design-icons/svg", `${item.path}.svg`), "utf8");
      return { contents: `export default ${JSON.stringify(svg.replace(/^<svg[^>]*>|<\/svg>$/g, "").trim())}`, loader: "js" };
    });
    build.onLoad({ filter: /\.css$/ }, async (item) => ({ contents: transformCss(await fs.promises.readFile(item.path, "utf8")), loader: "css" }));
  }
};

function env(name, fallback = "") {
  const value = process.env[name];
  return JSON.stringify(value && !value.startsWith("$") ? value : fallback);
}

function common() {
  return {
    bundle: true,
    format: "iife",
    target: TARGET,
    platform: "browser",
    jsx: "automatic",
    minify: !serve && !args.has("--dev"),
    legalComments: "none",
    logLevel: "warning",
    define: {
      "process.env.NODE_ENV": serve ? '"development"' : '"production"',
      "process.env.NEXT_PUBLIC_SELF_HOSTED": '"false"',
      "process.env.NEXT_PUBLIC_TELEGRAM_ENABLED": '"false"',
      // Like the Android app: everything free on the TV stays free.
      "process.env.NEXT_PUBLIC_PAYWALL_ENABLED": '"false"',
      "process.env.NEXT_PUBLIC_ARVIO_APP_ANON_KEY": env("APP_ANON_KEY"),
      "process.env.NEXT_PUBLIC_TRAKT_CLIENT_ID": env("TRAKT_CLIENT_ID"),
      "process.env.NEXT_PUBLIC_MDBLIST_CLIENT_ID": env("MDBLIST_CLIENT_ID"),
      "process.env.NEXT_PUBLIC_ARVIO_RESOLVER_URL": env("ARVIO_RESOLVER_URL", "https://resolve.arvio.tv"),
      "process.env.ARVIO_TV_VERSION": JSON.stringify(version),
      "process.env.ARVIO_WEB_ORIGIN": env("ARVIO_WEB_ORIGIN", "https://web.arvio.tv"),
      "process.env.ARVIO_YOUTUBE_PAGE": env("ARVIO_YOUTUBE_PAGE", "https://arvio.tv/tv/youtube.html"),
      "process.env": "{}",
      "import.meta.url": '""'
    },
    loader: { ".json": "json" }
  };
}

function copy(from, to) {
  fs.cpSync(from, path.join(dist, to), { recursive: true });
}

async function build() {
  fs.rmSync(dist, { recursive: true, force: true });
  fs.mkdirSync(dist, { recursive: true });
  const options = {
    ...common(),
    entryPoints: { app: path.join(here, "src/main.tsx") },
    outdir: dist,
    external: ["/fonts/*", "/images/*", "fonts/*", "images/*"],
    plugins: [arvio],
    metafile: true
  };
  const result = await esbuild.build(options);
  fs.writeFileSync(path.join(here, "dist-meta.json"), JSON.stringify(result.metafile));

  copy(path.join(here, "app"), "");
  for (const folder of ["avatars", "badges", "data", "images", "logos", "packs", "packs.json", "tmdb-logo.svg", "arvio-logo.svg", "arvio-wordmark.svg"]) {
    copy(path.join(web, "public", folder), folder);
  }
  const font = path.join(repo, "app/src/main/res/font");
  fs.mkdirSync(path.join(dist, "fonts"), { recursive: true });
  for (const file of fs.readdirSync(font).filter((name) => name.endsWith(".ttf") && !name.startsWith("inter_italic"))) {
    fs.copyFileSync(path.join(font, file), path.join(dist, "fonts", file));
  }
  // Inter at the one optical size Android draws; engines before 79 mix the sizes up.
  fs.rmSync(path.join(dist, "fonts/inter_variablefont_opsz_wght.ttf"));
  fs.copyFileSync(path.join(here, "assets/inter.woff2"), path.join(dist, "fonts/inter.woff2"));
  // The TV's own font for the menu bar and the clock.
  const roboto = path.join(here, "node_modules/@fontsource-variable/roboto/files");
  for (const set of ["latin", "latin-ext", "cyrillic", "cyrillic-ext", "greek"]) fs.copyFileSync(path.join(roboto, `roboto-${set}-wght-normal.woff2`), path.join(dist, "fonts", `roboto-${set}.woff2`));
  const drawables = path.join(repo, "app/src/main/res/drawable-nodpi");
  fs.mkdirSync(path.join(dist, "drawable"), { recursive: true });
  for (const file of fs.readdirSync(drawables)) fs.copyFileSync(path.join(drawables, file), path.join(dist, "drawable", file));
  buildDictionaries(repo, path.join(dist, "i18n"));
  const config = path.join(dist, "config.xml");
  fs.writeFileSync(config, fs.readFileSync(config, "utf8").replace(/__VERSION__/g, version));
  const size = fs.statSync(path.join(dist, "app.js")).size;
  console.log(`dist/ ready, version ${version}, app.js ${(size / 1024).toFixed(0)} kB`);
}

function files(root, folder = "") {
  return fs.readdirSync(path.join(root, folder), { withFileTypes: true }).flatMap((entry) => {
    const name = path.posix.join(folder, entry.name);
    return entry.isDirectory() ? files(root, name) : [name];
  });
}

export function packageWidget() {
  const out = path.join(here, "dist-package");
  fs.mkdirSync(out, { recursive: true });
  const content = {};
  for (const name of files(dist)) content[name] = new Uint8Array(fs.readFileSync(path.join(dist, name)));
  const target = path.join(out, "ARVIO.wgt");
  fs.writeFileSync(target, zipSync(content, { level: 9 }));
  console.log(`${path.relative(here, target)} ${(fs.statSync(target).size / 1048576).toFixed(1)} MB (unsigned)`);
}

const types = { ".html": "text/html", ".js": "text/javascript", ".css": "text/css", ".json": "application/json", ".svg": "image/svg+xml", ".webp": "image/webp", ".png": "image/png", ".jpg": "image/jpeg", ".ttf": "font/ttf", ".woff2": "font/woff2", ".xml": "text/xml" };
export function serveFolder(port = 4173) {
  return http.createServer((request, response) => {
    const name = decodeURIComponent(new URL(request.url, "http://localhost").pathname);
    const file = path.join(dist, name === "/" ? "index.html" : name);
    if (!file.startsWith(dist) || !fs.existsSync(file) || fs.statSync(file).isDirectory()) { response.writeHead(404); response.end(); return; }
    response.writeHead(200, { "content-type": types[path.extname(file)] ?? "application/octet-stream" });
    fs.createReadStream(file).pipe(response);
  }).listen(port, "127.0.0.1", () => console.log(`http://localhost:${port}`));
}

await build();
if (args.has("--package")) packageWidget();
if (serve) serveFolder();
void require;
