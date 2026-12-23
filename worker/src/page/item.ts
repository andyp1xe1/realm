// One item as a visitor sees it, with what they can do with it.
import { SCOPES, type Item, type RealmCtx } from "../common.ts";
import { opensInline } from "../items.ts";
import { esc, fmtSize, linkify, svg, time, type Icon } from "./html.ts";

const MAX_INLINE_IMAGE = 15 * 1024 * 1024;

/** Whether each file or note opened through this link takes one of its uses. */
export const isLimited = (ctx: RealmCtx) => ctx.link?.max_uses != null;

const isMedia = (kind: string): kind is "image" | "audio" | "video" => ["image", "audio", "video"].includes(kind);

const action = (name: string, label: string, of: string) =>
  `<button type=button data-do=${name} aria-label="${label} ${esc(of)}">${label}</button>`;

function fileRow(item: Item, name: string): string {
  const ext = name.includes(".") ? name.split(".").pop()! : "";
  const icon: Icon = isMedia(item.kind) ? item.kind : "file";
  return (
    `<div class=file><span class=tile>${svg(icon)}</span><span><b>${esc(name)}</b>` +
    `<small>${fmtSize(item.size || 0)}${ext && ext.length <= 5 ? " · " + esc(ext.toUpperCase()) : ""}</small></span></div>`
  );
}

/**
 * An item as an article. Through a link with counted uses, files wait for a press, since loading one takes a use;
 * `sealed` holds a note's text back the same way.
 */
export function itemHtml(ctx: RealmCtx, item: Item, sealed = false): string {
  const raw = esc(`${ctx.baseUrl}/items/${encodeURIComponent(item.id)}/raw`);
  const name = item.name;
  const what = name ?? (item.kind === "link" ? "this link" : "this note");
  const limited = isLimited(ctx);
  const download = (main = false) =>
    `<a${main ? " class=main" : ""} href="${raw}?dl" data-do=download aria-label="Download ${esc(what)}">Download</a>`;
  let body = "";
  const inCard: string[] = [];
  const below: string[] = [];

  if (name !== null) {
    if (isMedia(item.kind)) {
      const big = item.kind === "image" && (item.size || 0) > MAX_INLINE_IMAGE;
      if (limited || big) {
        const verb = item.kind === "image" ? "Show" : "Play";
        body = fileRow(item, name);
        inCard.push(
          `<a class=main href="${raw}" data-do=load aria-label="${verb} ${esc(name)}">${verb}</a>`,
          download(),
        );
      } else if (item.kind === "image") {
        body = `<a class=pic href="${raw}" data-do=view aria-label="Open picture ${esc(name)}"><img src="${raw}" alt="${esc(name)}" loading=lazy></a>`;
        below.push(download());
      } else {
        const label = `aria-label="${esc(name)}"`;
        body =
          item.kind === "video"
            ? `<video src="${raw}" controls playsinline preload=none ${label}></video>${fileRow(item, name)}`
            : `${fileRow(item, name)}<audio src="${raw}" controls preload=none ${label}></audio>`;
        below.push(download());
      }
    } else {
      body = fileRow(item, name);
      const opens = !limited && opensInline(item.mime || "");
      if (opens)
        inCard.push(`<a class=main href="${raw}" target=_blank aria-label="Open ${esc(name)} in a new tab">Open</a>`);
      inCard.push(download(!opens));
    }
  } else if (sealed) {
    inCard.push(`<a class=main href="${raw}" data-do=load aria-label="Show ${what}">Show ${what}</a>`);
  }
  if (item.text && !sealed) {
    body += `<div class=text><p>${linkify(item.text)}</p></div>`;
    const url = item.text.trim();
    if (name === null && /^https?:\/\/\S+$/.test(url))
      below.push(
        `<a href="${esc(url)}" rel=noreferrer target=_blank aria-label="Open this link in a new tab">Open</a>`,
      );
    if (name === null) below.push(action("copy", "Copy", what));
  }
  if (SCOPES.modify.includes(ctx.scope)) {
    below.push(action("edit", name === null || item.text ? "Edit" : "Add caption", what));
    below.push(action("delete", "Delete", what));
  }
  const from = item.src?.startsWith("link:") ? ` · from ${esc(item.src.slice(5))}` : "";
  return (
    `<article data-id="${esc(item.id)}" data-kind="${esc(item.kind)}" data-size=${item.size || 0} data-name="${esc(name ?? "")}">` +
    `<div class=card>${body}${inCard.length ? `<div class=acts>${inCard.join("")}</div>` : ""}</div>` +
    `<div class=meta><span>${time(item.created)}${from}</span>${below.join("")}</div></article>`
  );
}
