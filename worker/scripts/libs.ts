// Bundles the browser libraries in browser/ into src/page/libs.gen.js, which the worker serves as files that never change.
import { createHash } from "node:crypto";
import { readFile, writeFile } from "node:fs/promises";
import { join } from "node:path";
import { gzipSync } from "node:zlib";
import { build, transform, type Plugin } from "esbuild";

const root = join(import.meta.dirname, "..");
const PACKAGES = { sound: "wavesurfer.js", photo: "photoswipe", film: "media-chrome" };

/** Gives media-chrome's inline style sheets the page's nonce, so that the page's policy can go on refusing any other. */
const nonced: Plugin = {
  name: "nonced",
  setup({ onLoad }) {
    onLoad({ filter: /media-chrome[\\/]dist[\\/].*\.js$/ }, async ({ path }) => {
      const source = await readFile(path, "utf8");
      return { contents: source.replaceAll("<style>", '<style nonce="${globalThis.realmNonce}">'), loader: "js" };
    });
    onLoad({ filter: /\.css$/ }, async ({ path }) => {
      const { code } = await transform(await readFile(path, "utf8"), { loader: "css", minify: true });
      return { contents: code, loader: "text" };
    });
  },
};

const libs: Record<string, { path: string; code: string }> = {};
for (const [name, from] of Object.entries(PACKAGES)) {
  const license = await readFile(join(root, "node_modules", from, "LICENSE"), "utf8");
  const { outputFiles } = await build({
    entryPoints: [join(root, "browser", `${name}.js`)],
    bundle: true,
    minify: true,
    write: false,
    format: "esm",
    target: "es2022",
    legalComments: "none",
    banner: { js: `/*! ${from}\n${license.trim()}\n*/` },
    plugins: [nonced],
  });
  const code = outputFiles[0].text;
  const hash = createHash("sha256").update(code).digest("hex").slice(0, 12);
  libs[name] = { path: `/lib/${name}-${hash}.js`, code };
  if (process.argv.includes("--sizes")) console.log(name, code.length, "bytes,", gzipSync(code).length, "gzipped");
}
await writeFile(join(root, "src/page/libs.gen.js"), `export const LIBS = ${JSON.stringify(libs)};\n`);
