// The page a share link opens in a browser: a feed like the app's, a page about picked items, or a place to send things.
import { SCOPES, type Item, type RealmCtx } from "./common.ts";
import { getItem, list } from "./items.ts";
import { BROWSE } from "./page/browse.ts";
import { EDIT } from "./page/edit.ts";
import { esc, fmtSize, fragment, page, svg, time } from "./page/html.ts";
import { isLimited, itemHtml } from "./page/item.ts";
import { SEND } from "./page/send.ts";

const FILTERS: [string, string][] = [
  ["", "All"],
  ["note", "Notes"],
  ["link", "Links"],
  ["image", "Pictures"],
  ["audio,video", "Audio and video"],
  ["file", "Files"],
];

const KIND: Record<string, string> = {
  note: "note",
  link: "link",
  image: "picture",
  audio: "recording",
  video: "video",
};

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
    ? `<a id=older class=pill href="${esc(query({ q, kind, before: found.next }))}" data-before="${esc(found.next)}">Show older</a>`
    : "";
  let empty = "";
  if (!found.items.length && (q || kind)) {
    empty = `<div class=empty><h2>Nothing matches${q ? ` “${esc(q)}”` : ""}</h2><p><a class=pill href="?" data-do=all>Show everything</a></p></div>`;
  } else if (!found.items.length) {
    const add = SCOPES.write.includes(ctx.scope);
    empty = `<div class=empty><h2>Nothing here yet</h2><p>${add ? "Write a note or add a file below." : "New notes and files will show up on this page."}</p></div>`;
  }
  return `<div id=list data-since="${found.since ?? ""}">${older}${found.items.map((i) => itemHtml(ctx, i, isSealed(ctx, found))).join("")}${empty}</div>`;
}

function limits(ctx: RealmCtx, sole: boolean): string {
  const l = ctx.link;
  if (!l) return "";
  const parts: string[] = [];
  if (l.expires) parts.push(`This link works until ${time(l.expires, " data-full")}`);
  if (l.max_uses != null) {
    const left = l.max_uses - l.uses;
    const takes = sole
      ? "each time you open or download it"
      : {
          drop: "each thing you send",
          full: "each file you open and each thing you add",
          read: "each file you open or download",
          owner: "",
        }[l.scope];
    parts.push(`<span id=uses>${left} use${left === 1 ? "" : "s"} left</span>, one for ${takes}`);
  }
  if (l.max_bytes != null && l.scope !== "read")
    parts.push(`Room for <span id=room>${fmtSize(Math.max(0, l.max_bytes - l.bytes))}</span> of files`);
  return `<p id=limits>${parts.join(" · ")}</p>`;
}

function searchHtml(q: string, kind: string): string {
  const chips = FILTERS.map(
    ([k, label]) =>
      `<a href="${esc(query({ q, kind: k }))}" data-do=kind data-kind="${k}"${k === kind ? " aria-current=true" : ""}>${label}</a>`,
  ).join("");
  return (
    `<details class=find${q || kind ? " open" : ""}><summary aria-label="Search and filter">${svg("search")}<span>Search</span></summary>` +
    `<form id=find role=search><input type=search name=q value="${esc(q)}" placeholder="Search notes and file names" aria-label="Search notes and file names" autocomplete=off enterkeyhint=search></form>` +
    `<nav class=chips aria-label="Show only">${chips}</nav></details>`
  );
}

const COMPOSER =
  `<form id=composer aria-label="Add a note or files"><ul id=tray aria-label="Files to send"></ul><p id=refused role=alert></p><div class=bar>` +
  `<label class=icon title="Add files">${svg("attach")}<input type=file id=files multiple aria-label="Add files"></label>` +
  `<textarea id=text rows=1 placeholder="Write a note" aria-label="Write a note"></textarea>` +
  `<button class=go title=Send aria-label=Send disabled>${svg("send")}</button></div>` +
  `<noscript><p>Sending needs JavaScript, which is off in this browser.</p></noscript></form>` +
  (["close", "file", "image", "audio", "video"] as const)
    .map((name) => `<template id=icon-${name}>${svg(name)}</template>`)
    .join("");

const VIEWER =
  `<dialog id=viewer aria-label="Picture"><div class=vbar><b id=vname></b><button type=button id=vzoom aria-pressed=false>Full size</button><a id=vsave>Download</a>` +
  `<button type=button id=vclose class=icon aria-label=Close>${svg("close")}</button></div><div class=stage><img id=vimg alt=""></div>` +
  `<button type=button id=vprev class=icon aria-label="Previous picture">${svg("previous")}</button>` +
  `<button type=button id=vnext class=icon aria-label="Next picture">${svg("next")}</button></dialog>`;

const CONFIRM =
  `<dialog id=confirm aria-labelledby=ctitle><h2 id=ctitle>Delete this for everyone?</h2><p id=cwhat></p>` +
  `<form method=dialog><button value="">Keep it</button><button value=yes class=danger>Delete</button></form></dialog>`;

function heading(ctx: RealmCtx, items: Item[], more: boolean): { title: string; about: string } {
  const name = ctx.realm.name;
  if (ctx.link?.selection) {
    const what = items.length === 1 ? (KIND[items[0].kind] ?? "file") : "";
    if (what) return { title: items[0].name ?? `A ${what} for you`, about: `Someone shared this ${what} with you.` };
    return {
      title: more ? "Things shared with you" : `${items.length} things shared with you`,
      about: "Someone picked these for you. You can open, play and download them.",
    };
  }
  switch (ctx.scope) {
    case "drop":
      return {
        title: "Send notes and files",
        about: `They go to “${name}”, kept by whoever gave you this link. You won't see what others sent.`,
      };
    case "read":
      return { title: name, about: "Notes and files someone shared with you. You can open, play and download them." };
    default:
      return { title: name, about: "Notes and files someone shares with you. You can add, edit and delete them too." };
  }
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
  const { title, about } = heading(ctx, found.items, !!found.next || !!q || !!kind);
  const searchable = canRead && (q || kind || (picked ? found.items.length > 8 : found.items.length > 0));

  const main = sole
    ? `<div id=list>${itemHtml(ctx, sole, isSealed(ctx, found))}</div>`
    : canRead
      ? listHtml(ctx, found)
      : `<div id=list></div><div class=empty id=invite><h2>Choose files, or write a note below</h2><p class=mouse>You can also drop files anywhere on this page.</p><p><button type=button class=pill data-do=choose>Choose files</button></p></div>`;
  const shape = sole ? "one" : picked ? "few" : "feed";
  const room = ctx.link?.max_bytes != null ? ctx.link.max_bytes - ctx.link.bytes : null;
  const flags = [
    canRead ? " data-read" : "",
    canWrite ? " data-write" : "",
    room === null ? "" : ` data-room=${Math.max(0, room)}`,
  ].join("");
  return page({
    title: sole || picked || !canRead ? title : `${title}, shared with you`,
    description: about,
    preview: sole?.kind === "image" && !isLimited(ctx) ? `${ctx.baseUrl}/items/${sole.id}/raw` : undefined,
    attrs: `class=${shape} data-base="${esc(ctx.baseUrl)}"${flags}`,
    body:
      (canWrite && canRead ? `<a class=skip href="#text">Skip to writing a note</a>` : "") +
      `<header><div><h1>${esc(title)}</h1><p>${esc(about)}</p>${limits(ctx, !!sole)}</div>${searchable ? searchHtml(q, kind) : ""}</header>` +
      `<main>${main}<div id=sending></div></main>` +
      (picked ? "" : `<button type=button id=fresh class=pill hidden>Show new items</button>`) +
      (canWrite ? COMPOSER : "") +
      `<p id=say role=status></p>${canRead ? VIEWER : ""}${canModify ? CONFIRM : ""}`,
    script: [BROWSE, canWrite ? SEND : "", canModify ? EDIT : ""].filter(Boolean).join("\n"),
  });
}
