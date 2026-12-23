import { test } from "node:test";
import assert from "node:assert/strict";
import { Script } from "node:vm";
import { TOKEN, mkLink, put, setup, tick } from "./setup.ts";

type Call = ReturnType<typeof setup>["call"];

const HTML = { headers: { accept: "text/html,application/xhtml+xml,*/*;q=0.8" } };
const note = async (call: Call, body: string) =>
  (await call("/api/realms/main/items", { method: "POST", body })).json();
const open = async (call: Call, link: object) => {
  const { url, token } = await mkLink(call, link);
  const path = new URL(url).pathname;
  const res = await call(path, HTML);
  return { path, token, res, html: await res.text() };
};
const usesOf = async (call: Call, token: string) =>
  (await (await call("/api/links")).json()).links.find((l: { token: string }) => l.token === token).uses;
const ids = (html: string) => [...html.matchAll(/<article data-id="([^"]+)"/g)].map((m) => m[1]);
const HOSTILE = `"><script>alert(1)</script><img src=x onerror=alert(1)>`;

test("a feed runs oldest to newest, and older items come as part of the page", async () => {
  const { call } = setup();
  const made: string[] = [];
  for (let i = 0; i < 60; i++) {
    made.push((await note(call, `n${i}`)).id);
    await tick();
  }
  const { path, html } = await open(call, { scope: "read" });
  assert.deepEqual(ids(html), made.slice(10));
  const before = html.match(/id=older [^>]*data-before="([^"]+)"/)![1];
  const part = await (await call(`${path}?part&before=${before}`, HTML)).text();
  assert.deepEqual(ids(part), made.slice(0, 10));
  assert.doesNotMatch(part, /id=older|<style|<script/);
});

test("the page asks for what came since it loaded, and for one item it sent", async () => {
  const { call } = setup();
  await note(call, "first");
  const { path, html } = await open(call, { scope: "full" });
  const since = html.match(/data-since="(\d+)"/)![1];
  const second = await note(call, "second");
  await tick();
  const third = await note(call, "third");
  assert.deepEqual(ids(await (await call(`${path}?part&since=${since}`, HTML)).text()), [second.id, third.id]);
  assert.deepEqual(ids(await (await call(`${path}?part&item=${third.id}`, HTML)).text()), [third.id]);
});

test("names, captions, notes, labels and searches from people never become markup", async () => {
  const { call } = setup();
  await note(call, HOSTILE);
  await call(
    `/api/realms/main/files/${encodeURIComponent(HOSTILE.replaceAll("/", ""))}?text=${encodeURIComponent(HOSTILE)}`,
    {
      method: "PUT",
      body: "x",
      headers: { "content-length": "1", "content-type": "image/png" },
    },
  );
  const drop = await mkLink(call, { scope: "drop", label: `<b onclick=x>"` });
  await call(new URL(drop.url).pathname, { method: "POST", body: "hi" });
  const trip = await call("/api/realms/main", {
    method: "PATCH",
    headers: { "content-type": "application/json" },
    body: JSON.stringify({ name: `</title>${HOSTILE.slice(0, 40)}` }),
  });
  assert.equal(trip.status, 200);
  const { path, html } = await open(call, { scope: "full" });
  const search = await (
    await call(`${path}?q=${encodeURIComponent(HOSTILE)}&kind=${encodeURIComponent(HOSTILE)}`, HTML)
  ).text();
  const none = await (await call(`${path}/${encodeURIComponent(HOSTILE)}`, HTML)).text();
  for (const page of [html, search, none]) {
    assert.doesNotMatch(page, /<script>|<img src=x|<b onclick|onerror=alert\(1\)>/);
    assert.equal(page.match(/<\/title>/g)!.length, 1);
  }
  assert.ok(html.includes("&lt;script&gt;alert(1)&lt;/script&gt;"));
});

test("a link that was edited into something else is not shown as one", async () => {
  const { call } = setup();
  const { id } = await note(call, "https://example.com/a?b=1&c=2");
  assert.match(
    (await open(call, { items: [id] })).html,
    /<a class=site href="[^"]+"[^>]*>example\.com<\/a><p><a href="https:\/\/example\.com\/a\?b=1&amp;c=2"/,
  );
  await call(`/api/realms/main/items/${id}`, {
    method: "PATCH",
    headers: { "content-type": "application/json" },
    body: '{"text":"javascript:alert(1)"}',
  });
  assert.doesNotMatch((await open(call, { items: [id] })).html, /href="javascript|class=site/);
});

test("pages run only their own script, and it parses", async () => {
  const { call } = setup();
  await note(call, "x");
  const seen = new Set<string>();
  for (const scope of ["read", "full", "drop"]) {
    const { res, html } = await open(call, { scope });
    const csp = res.headers.get("content-security-policy")!;
    const nonce = csp.match(/script-src 'nonce-([^']+)'/)![1];
    seen.add(nonce);
    assert.match(csp, /default-src 'none'.*base-uri 'none'.*frame-ancestors 'none'/);
    assert.doesNotMatch(csp, /unsafe/);
    assert.equal(res.headers.get("x-content-type-options"), "nosniff");
    assert.equal(res.headers.get("referrer-policy"), "no-referrer");
    const scripts = [...html.matchAll(/<script([^>]*)>([\s\S]*?)<\/script>/g)];
    assert.equal(scripts.length, 1);
    assert.equal(scripts[0][1], ` nonce="${nonce}"`);
    assert.doesNotThrow(() => new Script(scripts[0][2]));
  }
  assert.equal(seen.size, 3);
});

test("opening and paging a link with counted uses takes none, and no file loads by itself", async () => {
  const { call } = setup();
  await put(call, "/api/realms/main/files/a.png", "png", "image/png");
  await put(call, "/api/realms/main/files/a.mp4", "mp4", "video/mp4");
  await note(call, "plain");
  const { path, token, html } = await open(call, { scope: "read", uses: 1 });
  assert.doesNotMatch(html, /<(img|video|audio)[^>]* src="[^"]*\/raw/);
  assert.match(html, /1 use left/);
  await call(`${path}?part&since=0`, HTML);
  assert.equal(await usesOf(call, token), 0);
});

test("a counted link to one note holds its text back until a use is spent", async () => {
  const { call } = setup();
  const n = await note(call, "the door code is 4711");
  const { path, token, html } = await open(call, { items: [n.id], uses: 1 });
  assert.doesNotMatch(html, /4711/);
  for (const q of ["?part", "?q=door", "?kind=note"])
    assert.doesNotMatch(await (await call(path + q, HTML)).text(), /4711/);
  assert.equal(await usesOf(call, token), 0);
  const raw = html.match(/href="([^"]+\/raw)" data-do=load/)![1];
  assert.equal(await (await call(new URL(raw).pathname)).text(), "the door code is 4711");
  assert.equal((await call(path, HTML)).status, 410);
});

test("a link to one item is a page in a browser and the item itself to everything else", async () => {
  const { call } = setup();
  const f = await (await put(call, "/api/realms/main/files/a.mp3", "mp3!", "audio/mpeg")).json();
  const { path, res, html } = await open(call, { items: [f.id] });
  assert.match(res.headers.get("content-type")!, /text\/html/);
  assert.match(html, /<h1 class=skip>a\.mp3<\/h1>/);
  assert.match(html, /class="row sound"><a class=round href="[^"]+\/raw" data-do=play/);
  assert.equal(await (await call(path)).text(), "mp3!");
  assert.equal(await (await call(path, { headers: { accept: "image/avif,*/*;q=0.8" } })).text(), "mp3!");
  assert.equal(await (await call(`${path}?dl`, HTML)).text(), "mp3!");
});

test("each scope offers only what it allows", async () => {
  const { call } = setup();
  await note(call, "x");
  const read = (await open(call, { scope: "read" })).html;
  const full = (await open(call, { scope: "full" })).html;
  const drop = (await open(call, { scope: "drop" })).html;
  const has = (html: string) => [/<textarea/, /<article[^>]* data-edits/, /<article/].map((r) => r.test(html));
  assert.deepEqual(has(read), [false, false, true]);
  assert.deepEqual(has(full), [true, true, true]);
  assert.deepEqual(has(drop), [true, false, false]);
});

test("people get a page for dead links and bare addresses; programs get what they always got", async () => {
  const { call } = setup();
  const n = await note(call, "x");
  const used = await mkLink(call, { items: [n.id], uses: 1 });
  const usedPath = new URL(used.url).pathname;
  await call(usedPath);
  for (const [path, status, says] of [
    ["/s/nope", 404, /This link doesn't work/],
    [usedPath, 410, /used up/],
    ["/nowhere", 404, /Nothing here/],
    ["/", 200, /Notes and files on your own server/],
  ] as const) {
    const res = await call(path, HTML);
    assert.equal(res.status, status, path);
    assert.match(res.headers.get("content-type")!, /text\/html/);
    assert.match(await res.text(), says);
  }
  assert.deepEqual(await (await call("/s/nope")).json(), { error: "link not found or expired" });
  assert.deepEqual(await (await call(usedPath)).json(), { error: "link used up" });
  assert.equal(await (await call("/")).text(), "realm\n");
  const api = await call("/api/info", { auth: false, ...HTML });
  assert.deepEqual([api.status, await api.json()], [401, { error: "bad token" }]);
  assert.match(await (await call("/api")).text(), /owner access/);
});

test("libraries come from this server, by names that change with their content", async () => {
  const { call } = setup();
  const { res, html } = await open(call, { scope: "read" });
  assert.match(res.headers.get("content-security-policy")!, /script-src 'nonce-[^']+' https:\/\/realm\.test\/lib\/;/);
  const paths: string[] = JSON.parse(html.match(/data-libs="([^"]+)"/)![1].replaceAll("&quot;", '"')) as never;
  for (const path of Object.values(paths)) {
    const lib = await call(path);
    assert.equal(lib.status, 200);
    assert.match(lib.headers.get("content-type")!, /^text\/javascript/);
    assert.match(lib.headers.get("cache-control")!, /immutable/);
    assert.doesNotMatch(await lib.text(), /<style>/);
  }
  assert.equal((await call("/lib/film-000000000000.js")).status, 404);
});

test("names a camera or a recorder made up are left out, and names people gave are kept", async () => {
  const { call } = setup();
  for (const [name, shown] of [
    ["voice_20261030_1142.m4a", false],
    ["AUD-20261223-WA0004.mp3", false],
    ["Recording (3).m4a", false],
    ["Fado de Alfama.mp3", true],
    ["Voices of spring.mp3", true],
  ] as const) {
    const f = await (await put(call, `/api/realms/main/files/${encodeURIComponent(name)}`, "x", "audio/mpeg")).json();
    const { html } = await open(call, { items: [f.id] });
    assert.equal(html.includes(`<b>${name.replace(/\.\w+$/, "")}</b>`), shown, name);
  }
});

test("raw notes can't be sniffed into a page", async () => {
  const { call } = setup();
  const n = await note(call, "<script>alert(1)</script>");
  const r = await call(`/api/realms/main/items/${n.id}/raw`, { headers: { authorization: `Bearer ${TOKEN}` } });
  assert.match(r.headers.get("content-type")!, /text\/plain/);
  assert.equal(r.headers.get("x-content-type-options"), "nosniff");
  assert.match(r.headers.get("content-security-policy")!, /sandbox/);
});
