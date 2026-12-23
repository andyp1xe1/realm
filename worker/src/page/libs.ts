// Serves the browser libraries, from this worker and never from a CDN.
import { LIBS } from "./libs.gen.js";

/** Where a page finds each library. */
export const LIB_PATHS = Object.fromEntries(Object.entries(LIBS).map(([name, { path }]) => [name, path]));

/** The library at a path. Its name has a hash of its content, so a browser can keep it for good. */
export function libFile(path: string): Response | null {
  const lib = Object.values(LIBS).find((l) => l.path === path);
  if (!lib) return null;
  return new Response(lib.code, {
    headers: {
      "content-type": "text/javascript; charset=utf-8",
      "cache-control": "public, max-age=31536000, immutable",
      "x-content-type-options": "nosniff",
    },
  });
}
