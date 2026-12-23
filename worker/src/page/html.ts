// The parts every page is built from: escaping, icons, sizes, and the document with its security headers.
import { text } from "../common.ts";
import { STYLE } from "./style.ts";

const ICON = {
  attach:
    "M16.5 6v11.5a4 4 0 0 1-8 0V5a2.5 2.5 0 0 1 5 0v10.5a1 1 0 0 1-2 0V6H10v9.5a2.5 2.5 0 0 0 5 0V5a4 4 0 0 0-8 0v12.5a5.5 5.5 0 0 0 11 0V6h-1.5z",
  send: "M3.4 20.4l17.45-7.48a1 1 0 0 0 0-1.84L3.4 3.6a.993.993 0 0 0-1.39.91L2 9.12c0 .5.37.93.87.99L17 12 2.87 13.88c-.5.07-.87.5-.87 1l.01 4.61c0 .71.73 1.2 1.39.91z",
  file: "M14 2H6c-1.1 0-2 .9-2 2v16c0 1.1.9 2 2 2h12c1.1 0 2-.9 2-2V8l-6-6zm4 18H6V4h7v5h5v11z",
  image:
    "M19 5v14H5V5h14m0-2H5c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h14c1.1 0 2-.9 2-2V5c0-1.1-.9-2-2-2zm-4.86 8.86l-3 3.87L9 13.14 6 17h12l-3.86-5.14z",
  audio:
    "M12 3v9.28a4.39 4.39 0 0 0-1.5-.28C8.01 12 6 14.01 6 16.5S8.01 21 10.5 21c2.31 0 4.2-1.75 4.45-4H15V6h4V3h-7z",
  video:
    "M18 4l2 4h-3l-2-4h-2l2 4h-3l-2-4H8l2 4H7L5 4H4c-1.1 0-1.99.9-1.99 2L2 18c0 1.1.9 2 2 2h16c1.1 0 2-.9 2-2V4h-4zm2 14H4V10h16v8z",
  search:
    "M15.5 14h-.79l-.28-.27A6.471 6.471 0 0 0 16 9.5 6.5 6.5 0 1 0 9.5 16c1.61 0 3.09-.59 4.23-1.57l.27.28v.79l5 4.99L20.49 19l-4.99-5zm-6 0C7.01 14 5 11.99 5 9.5S7.01 5 9.5 5 14 7.01 14 9.5 11.99 14 9.5 14z",
  close: "M19 6.41L17.59 5 12 10.59 6.41 5 5 6.41 10.59 12 5 17.59 6.41 19 12 13.41 17.59 19 19 17.59 13.41 12z",
  previous: "M15.41 7.41L14 6l-6 6 6 6 1.41-1.41L10.83 12z",
  next: "M8.59 16.59L10 18l6-6-6-6-1.41 1.41L13.17 12z",
};

/** An icon's name, one per file kind among them. */
export type Icon = keyof typeof ICON;

export const svg = (name: Icon) => `<svg viewBox="0 0 24 24" aria-hidden=true><path d="${ICON[name]}"/></svg>`;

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
    `default-src 'none'; script-src 'nonce-${nonce}'; style-src 'nonce-${nonce}'; img-src 'self' blob: data:; ` +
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
