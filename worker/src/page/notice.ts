// Pages for when there is nothing to show: a link that stopped working, a wrong address, and the server's own address.
import { FORK } from "../common.ts";
import { esc, page } from "./html.ts";

const PROJECT = `https://github.com/${FORK ?? "andyp1xe1/realm"}`;

interface Way {
  href: string;
  label: string;
}

function notice(title: string, line: string, status: number, way?: Way): Response {
  const body =
    `<main class=notice><h1>${title}</h1>${line ? `<p>${line}</p>` : ""}` +
    `${way ? `<a class=pill href="${esc(way.href)}" rel=noreferrer>${way.label}</a>` : ""}</main>`;
  return page({ title, description: "Shared from realm", body }, status);
}

/** What a person sees at the server's bare address. */
export function homePage(): Response {
  return notice("realm", "Notes and files on your own server", 200, { href: PROJECT, label: "Get the app" });
}

/** An error as a person can act on it, with the status the API gives it. */
export function errorPage(status: number, path: string): Response {
  const link = /^\/s\/[^/]+/.exec(path)?.[0];
  if (status === 410) return notice("This link is used up", "Ask for a new one", status);
  if (status >= 500) return notice("Something went wrong", "", status, { href: "", label: "Try again" });
  if (link && path.replace(/\/$/, "") === link)
    return notice("This link doesn't work", "It may have expired. Ask for a new one", status);
  const way = link ? { href: link, label: "Open the link" } : { href: "/", label: "Go to realm" };
  return notice(status === 403 ? "Not allowed" : "Nothing here", "", status, way);
}
