// The page a share link opens in a browser: a feed like the app's, a page about picked items, or a place to send things.
import { SCOPES, type Item, type RealmCtx } from "./common.ts";
import { getItem, list } from "./items.ts";
import { BROWSE } from "./page/browse.ts";
import { EDIT } from "./page/edit.ts";
import { esc, fmtSize, fragment, page, time } from "./page/html.ts";
import { SPRITE, svg } from "./page/icons.ts";
import { called, isLimited, itemHtml } from "./page/item.ts";
import { LIB_PATHS } from "./page/libs.ts";
import { MENU } from "./page/menu.ts";
import { PLAY } from "./page/play.ts";
import { SEND } from "./page/send.ts";
import { VIEW } from "./page/view.ts";

const FILTERS: [string, string][] = [
  ["", "All"],
  ["note", "Notes"],
  ["link", "Links"],
  ["image", "Photos"],
  ["audio,video", "Media"],
  ["file", "Files"],
];

interface Found {
  items: Item[];
  next: string | null;
  since: number | null;
}

/** Oldest first, though the API lists the newest first unless asked what came `since`. */
async function find(ctx: RealmCtx): Promise<Found> {
  const url = new URL(`${ctx.baseUrl}/items`);
  for (const k of ["q", "kind", "before", "since"]) {
    const v = ctx.url.searchParams.get(k);
    if (v) url.searchParams.set(k, v);
  }
  if (ctx.link?.selection) url.searchParams.set("limit", "200");
  const found = (await (await list({ ...ctx, url })).json()) as Found;
  if (!url.searchParams.has("since") || url.searchParams.has("before")) found.items.reverse();
  return found;
}

function query(params: Record<string, string>): string {
  return "?" + new URLSearchParams(Object.entries(params).filter(([, v]) => v)).toString();
}

/** A counted link to one note costs a use to read, so the page waits to show the note until its visitor asks. */
const isSealed = (ctx: RealmCtx, { items }: Found) =>
  !!ctx.link?.selection && isLimited(ctx) && items.length === 1 && items[0].name === null;

function listHtml(ctx: RealmCtx, found: Found): string {
  const q = ctx.url.searchParams.get("q") || "";
  const kind = ctx.url.searchParams.get("kind") || "";
  const older = found.next
    ? `<a id=older href="${esc(query({ q, kind, before: found.next }))}" data-before="${esc(found.next)}"><span>Older</span></a>`
    : "";
  const inView = (n: number) => (ctx.link?.selection ? n < 4 : n >= found.items.length - 4);
  const articles = found.items.map((i, n) => itemHtml(ctx, i, { sealed: isSealed(ctx, found), eager: inView(n) }));
  const empty = found.items.length
    ? ""
    : q || kind
      ? `<div class=empty><p>Nothing found</p><a class=pill href="?" data-do=all>Show all</a></div>`
      : `<div class=empty><p>Nothing here yet</p></div>`;
  return `<div id=list data-since="${found.since ?? ""}">${older}${articles.join("")}${empty}</div>`;
}

function limits(ctx: RealmCtx): string {
  const l = ctx.link;
  const parts: string[] = [];
  if (l?.expires) parts.push(`until ${time(l.expires, " data-day")}`);
  if (l?.max_uses != null) {
    const left = l.max_uses - l.uses;
    parts.push(`<span id=uses>${left} use${left === 1 ? "" : "s"} left</span>`);
  }
  if (l?.max_bytes != null && l.scope !== "read")
    parts.push(`<span id=room>${fmtSize(Math.max(0, l.max_bytes - l.bytes))}</span> left`);
  return parts.join(" · ");
}

function searchHtml(q: string, kind: string): string {
  const chips = FILTERS.map(
    ([k, label]) =>
      `<a href="${esc(query({ q, kind: k }))}" data-do=kind data-kind="${k}"${k === kind ? " aria-current=true" : ""}>${label}</a>`,
  ).join("");
  return (
    `<details class=find${q || kind ? " open" : ""}><summary class=icon aria-label=Search>${svg("search")}</summary>` +
    `<form id=find role=search><input type=search name=q value="${esc(q)}" placeholder=Search aria-label=Search autocomplete=off enterkeyhint=search></form>` +
    `<nav class=chips aria-label=Filter>${chips}</nav></details>`
  );
}

const COMPOSER =
  `<form id=composer aria-label="New item"><ul id=tray aria-label="Files to send"></ul><p id=refused role=alert></p><div class=bar>` +
  `<label class=icon title="Add files">${svg("attach")}<input type=file id=files multiple aria-label="Add files"></label>` +
  `<textarea id=text rows=1 placeholder=Note aria-label=Note></textarea>` +
  `<button class=go title=Send aria-label=Send disabled>${svg("send")}</button></div>` +
  `<noscript>Sending needs JavaScript</noscript></form>`;

const MENU_SHEET = `<dialog id=menu><div class=mhead><b id=mname></b><small id=mabout></small></div><div id=mlist role=menu aria-labelledby=mname></div></dialog>`;

const CONFIRM =
  `<dialog id=confirm aria-labelledby=ctitle><h2 id=ctitle></h2>` +
  `<form method=dialog><button value="">Cancel</button><button value=yes class=danger>Delete</button></form></dialog>`;

function heading(ctx: RealmCtx, sole: Item | null): string {
  if (sole) return called(sole).replace(/^[a-z]/, (c) => (sole.name === called(sole) ? c : c.toUpperCase()));
  if (ctx.link?.selection) return "Shared with you";
  return ctx.scope === "drop" ? `Send to ${ctx.realm.name}` : ctx.realm.name;
}

/**
 * The page for one share link. The script asks for parts of it: `part` with `before`, `since`, `q` or `kind` answers with
 * the list alone, and with `item` that item alone. Showing any of it takes none of the link's uses.
 */
export async function htmlPage(ctx: RealmCtx): Promise<Response> {
  const params = ctx.url.searchParams;
  const canRead = SCOPES.read.includes(ctx.scope);
  const canWrite = SCOPES.write.includes(ctx.scope);
  const canModify = SCOPES.modify.includes(ctx.scope);
  const picked = !!ctx.link?.selection;

  const id = params.get("item");
  if (params.has("part") && id && canWrite) return fragment(itemHtml(ctx, await getItem(ctx, id, "read")));
  const found = canRead ? await find(ctx) : { items: [], next: null, since: null };
  if (params.has("part")) return fragment(canRead ? listHtml(ctx, found) : "");

  const q = params.get("q") || "";
  const kind = params.get("kind") || "";
  const sole = picked && found.items.length === 1 && !found.next && !q && !kind ? found.items[0] : null;
  const title = heading(ctx, sole);
  const searchable = canRead && (q || kind || (picked ? found.items.length > 8 : found.items.length > 0));

  const main = canRead
    ? listHtml(ctx, found)
    : `<div id=list></div><div class=empty id=invite><button type=button class=choose data-do=choose>${svg("attach")}<span>Choose files</span></button></div>`;
  const shape = sole ? "one" : picked ? "few" : "feed";
  const room = ctx.link?.max_bytes != null ? ctx.link.max_bytes - ctx.link.bytes : null;
  const flags = [
    canRead ? " data-read" : "",
    canWrite ? " data-write" : "",
    room === null ? "" : ` data-room=${Math.max(0, room)}`,
  ].join("");
  return page({
    title,
    description: "Shared from realm",
    libs: `${ctx.url.origin}/lib/`,
    preview: sole?.kind === "image" && !isLimited(ctx) ? `${ctx.baseUrl}/items/${sole.id}/raw` : undefined,
    attrs: `class=${canRead ? shape : "drop"} data-base="${esc(ctx.baseUrl)}" data-libs="${esc(JSON.stringify(LIB_PATHS))}"${flags}`,
    body:
      SPRITE +
      (canWrite && canRead ? `<a class=skip href="#text">Write a note</a>` : "") +
      `<header${sole && !limits(ctx) ? " class=skip" : ""}><h1${sole ? " class=skip" : ""}>${esc(title)}</h1><p id=limits>${limits(ctx)}</p>${searchable ? searchHtml(q, kind) : ""}</header>` +
      `<main>${main}<div id=sending></div></main>` +
      (picked || !canRead
        ? ""
        : `<button type=button id=fresh class=icon aria-label="New items" hidden>${svg("back")}</button>`) +
      (canWrite ? COMPOSER : "") +
      `<p id=say role=status></p>${MENU_SHEET}${canModify ? CONFIRM : ""}`,
    script: [BROWSE, MENU, PLAY, canRead ? VIEW : "", canWrite ? SEND : "", canModify ? EDIT : "", "start();"]
      .filter(Boolean)
      .join("\n"),
  });
}
