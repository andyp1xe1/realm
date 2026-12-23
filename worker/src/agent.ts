// What curl gets at a link or the API: markdown that tells an agent how to use the access it has.
import { SCOPES, type Ctx } from "./common.ts";

export function agentHelp(ctx: Ctx): string {
  const realm = "realm" in ctx ? ctx.realm : null;
  const B = realm ? ctx.baseUrl : `${ctx.baseUrl}/realms/<realm>`;
  const auth = ctx.scope === "owner" ? ` -H "Authorization: Bearer $REALM_TOKEN"` : "";
  const exp = ctx.link?.expires ? `Expires ${new Date(ctx.link.expires).toISOString()}.` : "Does not expire.";
  const uses = ctx.link?.max_uses != null ? ` ${ctx.link.max_uses - ctx.link.uses} uses left.` : "";
  const picked = ctx.link?.selection ? " This link sees only the items picked for it." : "";
  const out = [
    `# realm — ${realm ? `"${realm.name}", ` : ""}${ctx.scope} access`,
    ``,
    `realm is a personal dump of notes and files, kept in realms.${picked} ${ctx.link ? exp + uses : ""}`,
    `Base URL: ${B}`,
    `No login needed beyond this URL${auth ? " plus the bearer token" : ""}. All responses are JSON unless noted.`,
    `curl -s${auth} "${B}/info"   # what this access allows, without spending a use`,
    ``,
  ];
  if (!realm) {
    out.push(
      `## Realms`,
      `curl -s${auth} "${ctx.baseUrl}/realms"   → {"realms": [{id, name, created, count, updated}]}`,
      `curl -s${auth} -X POST "${ctx.baseUrl}/realms" -H 'content-type: application/json' -d '{"name":"Trip"}'`,
      `curl -s${auth} -X PATCH "${ctx.baseUrl}/realms/<realm>" -H 'content-type: application/json' -d '{"name":"Holiday"}'`,
      `curl -s${auth} -X DELETE "${ctx.baseUrl}/realms/<realm>"   # deletes everything in it`,
      `The routes below work per realm.`,
      ``,
    );
  }
  const item = `Item: {id, kind: note|link|image|audio|video|file, text, name, mime, size, realm, src, created(epoch ms)}`;
  if (SCOPES.read.includes(ctx.scope)) {
    out.push(
      `## Find things`,
      `curl -s${auth} "${B}/items?limit=20"                   # newest first`,
      `curl -s${auth} "${B}/items?q=invoice+march"            # full-text search over text and file names`,
      `curl -s${auth} "${B}/items?kind=image,file&limit=50"   # filter by kind`,
      `curl -s${auth} "${B}/items?before=<id>"                # next page (response has "next")`,
      `curl -s${auth} "${B}/items?since=<n>"                  # what was added after a list's "since"`,
      `→ {"items": [Item...], "next": "<id>"|null}`,
      item,
      ``,
      `## Fetch an item`,
      `curl -s${auth} "${B}/items/<id>"                       # metadata`,
      `curl -sLo out.bin${auth} "${B}/items/<id>/raw"         # file bytes (or note text). Supports Range.`,
      ``,
    );
  }
  if (SCOPES.write.includes(ctx.scope)) {
    out.push(
      `## Add things`,
      `curl -s${auth} -X POST "${B}/items" --data-binary "some text"          # a note`,
      `curl -s${auth} -T ./report.pdf "${B}/files/report.pdf"                 # a file (≤ 95 MB), ?text=caption optional`,
      `curl -s${auth} -F file=@a.png -F file=@b.png -F text=caption "${B}/items"  # form upload`,
      ``,
      `Bigger files: multipart, parts of equal size (e.g. 32 MiB, last may be smaller):`,
      `curl -s${auth} -X POST "${B}/uploads" -H 'content-type: application/json' -d '{"name":"big.mkv"}'   → {"upload": U}`,
      `curl -s${auth} -T part1 "${B}/uploads/U/1"     → {"part":1,"etag":E1}   (repeat for 2..N)`,
      `curl -s${auth} -X POST "${B}/uploads/U/complete" -H 'content-type: application/json' -d '{"parts":[{"part":1,"etag":"E1"}]}'`,
      ``,
    );
  }
  if (SCOPES.modify.includes(ctx.scope)) {
    out.push(
      `## Edit / remove`,
      `curl -s${auth} -X PATCH "${B}/items/<id>" -H 'content-type: application/json' -d '{"text":"new text"}'`,
      `curl -s${auth} -X DELETE "${B}/items/<id>"`,
      ``,
    );
  }
  if (ctx.scope === "owner") {
    out.push(
      `## Share links`,
      `curl -s${auth} -X POST "${B}/links" -H 'content-type: application/json' -d '{"scope":"drop","ttl":86400,"label":"bob"}'`,
      `curl -s${auth} -X POST "${B}/links" -H 'content-type: application/json' -d '{"items":["<id>","<id>"],"uses":3}'   # just these items`,
      `scope: drop | read | full · items: ids to share only those (read only; one item downloads at the link itself)`,
      `ttl seconds (omit = forever) · uses (omit = unlimited) · max_bytes upload budget`,
      `curl -s${auth} "${B}/links"  ·  curl -s${auth} -X DELETE "${B}/links/<token>"`,
      `curl -s${auth} -X PATCH "${B}/links/<token>" -H 'content-type: application/json' -d '{"items":["<id>"]}'   # change what it shares`,
      ``,
    );
  }
  return out.join("\n");
}
