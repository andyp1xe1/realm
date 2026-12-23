// The parts every page is built from: escaping, sizes, times, and the document with its security headers.
import { text } from "../common.ts";
import { STYLE } from "./style.ts";

/** Escapes text for HTML, inside double-quoted attributes too. */
export function esc(s: string): string {
  return s.replace(/[&<>"]/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" })[c]!);
}

/** Escaped text with its URLs as links. */
export function linkify(text: string): string {
  return text
    .split(/(https?:\/\/[^\s<>"']+(?<![.,;:!?)\]]))/)
    .map((part, i) => (i % 2 ? `<a href="${esc(part)}" rel=noreferrer target=_blank>${esc(part)}</a>` : esc(part)))
    .join("");
}

export function fmtSize(n: number): string {
  const u = ["B", "KB", "MB", "GB"];
  let i = 0;
  for (; n >= 1024 && i < u.length - 1; i++) n /= 1024;
  return `${n.toFixed(i ? 1 : 0)} ${u[i]}`;
}

/** A moment in UTC, which the page's script rewrites in the visitor's own time. */
export function time(ms: number, attrs = ""): string {
  const iso = new Date(ms).toISOString();
  return `<time datetime="${iso}"${attrs}>${iso.slice(0, 16).replace("T", " ")} UTC</time>`;
}

const FAVICON =
  "data:image/svg+xml," +
  encodeURIComponent(
    `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 32 32"><rect width="32" height="32" rx="9" fill="#5b48e8"/><path d="M9 11h14M9 16h14M9 21h8" stroke="#fff" stroke-width="2.6" stroke-linecap="round"/></svg>`,
  );

export interface Page {
  title: string;
  description: string;
  /** Escaped HTML, for everything inside body. */
  body: string;
  /** Attributes for body, escaped. */
  attrs?: string;
  script?: string;
  /** Where the script may load libraries from. */
  libs?: string;
  /** The picture chat apps preview the link with. */
  preview?: string;
}

/** A whole document that runs only its own script and loads only from this server. */
export function page(p: Page, status = 200): Response {
  const nonce = btoa(String.fromCharCode(...crypto.getRandomValues(new Uint8Array(16))));
  const html =
    `<!doctype html><html lang=en><head><meta charset=utf-8>` +
    `<meta name=viewport content="width=device-width,initial-scale=1,viewport-fit=cover,interactive-widget=resizes-content">` +
    `<title>${esc(p.title)}</title><meta name=description content="${esc(p.description)}">` +
    `<meta property="og:title" content="${esc(p.title)}"><meta property="og:description" content="${esc(p.description)}">` +
    (p.preview ? `<meta property="og:image" content="${esc(p.preview)}">` : "") +
    `<meta name=color-scheme content="dark light"><link rel=icon href="${FAVICON}">` +
    `<style nonce="${nonce}">${STYLE}</style></head><body ${p.attrs ?? ""}>${p.body}` +
    (p.script ? `<script nonce="${nonce}">(()=>{"use strict";\n${p.script}\n})()</script>` : "") +
    `</body></html>`;
  const res = fragment(html, status);
  res.headers.set(
    "content-security-policy",
    `default-src 'none'; script-src 'nonce-${nonce}'${p.libs ? ` ${p.libs}` : ""}; style-src 'nonce-${nonce}'; img-src 'self' blob: data:; ` +
      `media-src 'self' blob:; connect-src 'self'; form-action 'self'; base-uri 'none'; frame-ancestors 'none'`,
  );
  return res;
}

/** Part of a page, for its script to place. */
export function fragment(html: string, status = 200): Response {
  const res = text(html, status, "text/html; charset=utf-8");
  const headers = {
    "cache-control": "private, no-cache",
    "content-security-policy": "default-src 'none'; frame-ancestors 'none'",
    "referrer-policy": "no-referrer",
    vary: "accept",
    "x-content-type-options": "nosniff",
    "x-robots-tag": "noindex",
  };
  for (const [k, v] of Object.entries(headers)) res.headers.set(k, v);
  return res;
}
