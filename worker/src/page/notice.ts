// Pages for when there are no items to show: a link that stopped working, a wrong address, and the server's own address.
import { FORK } from "../common.ts";
import { esc, page } from "./html.ts";

const ABOUT = { href: "/", label: "What is this server?" };
const PROJECT = `https://github.com/${FORK ?? "andyp1xe1/realm"}`;

function notice(title: string, paragraphs: string[], status: number, link?: { href: string; label: string }): Response {
  const body =
    `<main class=notice><h1>${title}</h1>${paragraphs.map((p) => `<p>${p}</p>`).join("")}` +
    `${link ? `<a class=pill href="${esc(link.href)}" rel=noreferrer>${link.label}</a>` : ""}</main>`;
  return page({ title, description: "Notes and files, shared by link.", body }, status);
}

/** What a person sees at the server's bare address. */
export function homePage(host: string): Response {
  return notice(
    "This is someone's private realm server",
    [
      "realm is an app for keeping notes and files on a server of your own. What's kept here only opens through a link its owner shares.",
      `<b>Did someone send you a link?</b> Open all of it. It looks like <code>${esc(host)}/s/</code> followed by a long code.`,
      `<b>Is this your server?</b> Log in from the realm app to see your things.`,
    ],
    200,
    { href: PROJECT, label: "Get the app" },
  );
}

/** An error as a person can act on it, with the status the API gives it. */
export function errorPage(status: number, path: string): Response {
  const inLink = /^\/s\/[^/]+/.exec(path)?.[0];
  const root = inLink && path.replace(/\/$/, "") === inLink;
  if (status === 410)
    return notice(
      "This link has been used up",
      ["It could only be used a set number of times. Ask whoever sent it to you for a new one."],
      status,
      ABOUT,
    );
  if (status === 404 && root)
    return notice(
      "This link doesn't work",
      [
        "It has expired, its owner turned it off, or part of the address is missing.",
        "Check that you opened the whole link, or ask whoever sent it to you for a new one.",
      ],
      status,
      ABOUT,
    );
  if (status >= 500)
    return notice("Something went wrong on this server", ["Wait a minute, then try again."], status, {
      href: "",
      label: "Try again",
    });
  const back = inLink ? { href: inLink, label: "See what this link opens" } : ABOUT;
  const [title, why] =
    status === 404
      ? [
          "There's nothing at this address",
          inLink ? "It may have been deleted, or the link to it stopped working." : "",
        ]
      : status === 403
        ? ["This link doesn't allow that", ""]
        : status === 401
          ? ["This address is for the realm app", "People can open only links the owner shares."]
          : ["This address can't be opened", ""];
  return notice(title, why ? [why] : [], status, back);
}
