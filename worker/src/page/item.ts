// One item as a bubble, the way a messenger shows it: a photo, a video, a sound, a file, or a note.
import { SCOPES, type Item, type RealmCtx } from "../common.ts";
import { opensInline } from "../items.ts";
import { esc, fmtSize, linkify, time } from "./html.ts";
import { svg } from "./icons.ts";

const MAX_INLINE_IMAGE = 15 * 1024 * 1024;

const NOISE =
  /^((img|vid|pxl|dsc|dscn|mvi|gopr|aud|ptt|signal|photo|image|video|screen[ _-]?shot|screen[ _-]?recording|whatsapp|telegram|voice|audio|recording|record|rec|memo|new recording|note)s?([\d\W_]|wa\d+|image|video|audio|ptt|at|am|pm|utc|mp|edited|copy)*|[\d\W_]+|[\da-f-]{16,})$/i;

const TYPES: [string, RegExp][] = [
  ["pdf", /^pdf$/],
  ["archive", /^(zip|rar|7z|tar|gz|tgz|xz|bz2|zst|jar|apk|iso|dmg)$/],
  ["sheet", /^(csv|tsv|xls|xlsx|ods|numbers)$/],
  ["code", /^(js|ts|jsx|tsx|json|html|htm|css|kt|java|py|go|rs|c|h|cpp|sh|sql|xml|yml|yaml|toml)$/],
  ["slides", /^(ppt|pptx|odp|key)$/],
  ["doc", /^(txt|md|doc|docx|odt|rtf|pages|epub)$/],
];

/** Whether each file or note opened through this link takes one of its uses. */
export const isLimited = (ctx: RealmCtx) => ctx.link?.max_uses != null;

const extension = (name: string) => (/\.([a-z\d]{1,5})$/i.exec(name)?.[1] ?? "").toLowerCase();
const stem = (name: string) => name.replace(/\.[a-z\d]{1,5}$/i, "");

/** A file's name if a person gave it one, and not a camera, a recorder or a chat app. */
export const givenName = (name: string) => (NOISE.test(stem(name)) ? null : name);

/** What to call an item in a sentence: its name, or what it is. */
export function called(item: Item): string {
  if (item.name === null) return item.kind === "link" ? "link" : "note";
  const what = { image: "photo", audio: "recording", video: "video" }[item.kind] ?? "file";
  return givenName(item.name) ?? what;
}

function frame(item: Item, raw: string, waits: boolean, eager: boolean): string {
  const name = esc(called(item));
  const film = item.kind === "video";
  if (waits)
    return `<a class="frame waits" href="${raw}" data-do=load aria-label="${film ? "Play" : "Show"} ${name}"><span class=round>${svg("down")}</span><span class="pill length">${fmtSize(item.size || 0)}</span></a>`;
  return film
    ? `<a class=frame href="${raw}" data-do=view aria-label="Play ${name}"><video src="${raw}#t=0.1" muted loop playsinline preload=none tabindex=-1></video><span class=round>${svg("play")}</span><span class="pill length"></span></a>`
    : `<a class=frame href="${raw}" data-do=view aria-label="Open ${name}"><img src="${raw}" alt="${name}"${eager ? "" : " loading=lazy"}></a>`;
}

function sound(item: Item, name: string, raw: string, waits: boolean, at: string, tools: string): string {
  const what = esc(called(item));
  const title = givenName(name) ? `<b>${esc(stem(name))}</b>` : "";
  return (
    `<div class="row sound"><a class=round href="${raw}" data-do=${waits ? "load" : "play"} aria-label="Play ${what}">${svg(waits ? "down" : "play")}</a>` +
    `${title}<div class=seek><div class=wave></div><input type=range min=0 max=1 step=any value=0 disabled aria-label="Position in ${what}"></div>` +
    `<div class=details><span class=length>${waits ? fmtSize(item.size || 0) : ""}</span>${at}</div>${tools}</div>`
  );
}

function file(item: Item, name: string, raw: string, opens: boolean, at: string, tools: string): string {
  const ext = extension(name);
  const type = TYPES.find(([, r]) => r.test(ext))?.[0] ?? "other";
  const letters = esc(ext.slice(0, 4).toUpperCase()) || svg("file");
  const button = opens
    ? `<a class="round tile ${type}" href="${raw}" target=_blank aria-label="Open ${esc(name)}">${letters}</a>`
    : `<a class="round tile ${type}" href="${raw}?dl" data-do=get aria-label="Download ${esc(name)}">${letters}<i>${svg("down")}</i></a>`;
  return (
    `<div class="row file">${button}<b>${esc(name)}</b>` +
    `<div class=details><span class=length>${fmtSize(item.size || 0)}</span>${at}</div>${tools}</div>`
  );
}

/** How to show an item: `sealed` holds a note's text back until the visitor asks, `eager` loads a photo at once. */
export interface Look {
  sealed?: boolean;
  eager?: boolean;
}

/** An item as an article. Through a link with counted uses, files wait for a press, since loading one takes a use. */
export function itemHtml(ctx: RealmCtx, item: Item, { sealed = false, eager = false }: Look = {}): string {
  const raw = esc(`${ctx.baseUrl}/items/${encodeURIComponent(item.id)}/raw`);
  const { name, kind } = item;
  const framed = name !== null && (kind === "image" || kind === "video");
  const counted = isLimited(ctx);
  const waits = counted || (kind === "image" && (item.size || 0) > MAX_INLINE_IMAGE);
  const opens = name !== null && !counted && opensInline(item.mime || "");
  const at = time(item.created, framed && !item.text ? ` class="pill at"` : "");
  const above = item.text ? "" : at;
  const what = esc(called(item));

  const share =
    name !== null && !counted
      ? `<button type=button data-do=share aria-label="Share ${what}">${svg("share")}</button>`
      : "";
  const tools =
    `<div class=tools>${share}` +
    `<button type=button class=dots data-do=menu aria-haspopup=menu aria-label="More for ${what}">${svg("dots")}</button></div>`;

  let body = "";
  if (framed) body = frame(item, raw, waits, eager) + above + tools;
  else if (name !== null)
    body = kind === "audio" ? sound(item, name, raw, waits, above, tools) : file(item, name, raw, opens, above, tools);

  if (sealed) {
    body = `<div class=text><a class=round href="${raw}" data-do=load aria-label="Show this ${what}">${svg("eye")}</a>${at}</div>`;
  } else if (item.text) {
    const url = name === null ? /^https?:\/\/[^\s/?#]+\S*$/.exec(item.text.trim())?.[0] : undefined;
    const site = url
      ? `<a class=site href="${esc(url)}" rel=noreferrer target=_blank tabindex=-1>${esc(url.split(/[/?#]/)[2].replace(/^www\./, ""))}</a>`
      : "";
    body += `<div class=text>${site}<p>${linkify(item.text)}</p>${at}</div>`;
  }

  const data = {
    id: item.id,
    kind,
    size: item.size || 0,
    name: name ?? "",
    called: called(item),
    mime: item.mime ?? "",
    from: item.src?.startsWith("link:") ? item.src.slice(5) : "",
  };
  const attrs = Object.entries(data)
    .map(([k, v]) => ` data-${k}="${esc(String(v))}"`)
    .join("");
  const flags = [
    opens ? " data-opens" : "",
    SCOPES.modify.includes(ctx.scope) ? " data-edits" : "",
    counted ? " data-counted" : "",
    sealed ? " data-sealed" : "",
  ].join("");
  if (name === null) body += tools;
  return `<article${attrs}${flags}><div class="card${framed ? " media" : ""}">${body}</div></article>`;
}
