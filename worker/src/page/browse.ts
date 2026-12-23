// The script of every link's page: local times, days, paging, search, new items, the picture viewer, copying, and loading files that take a use.
import { compact } from "./compact.ts";

export const BROWSE = compact(String.raw`
const body = document.body, base = body.dataset.base, root = document.documentElement;
const canRead = 'read' in body.dataset, isFeed = body.classList.contains('feed'), isOne = body.classList.contains('one');
const $ = (id) => document.getElementById(id);
const make = (tag, props, ...kids) => { const e = Object.assign(document.createElement(tag), props); e.append(...kids); return e; };
const say = (t) => { $('say').textContent = ''; setTimeout(() => { $('say').textContent = t; }, 50); };
const filter = { q: new URLSearchParams(location.search).get('q') || '', kind: new URLSearchParams(location.search).get('kind') || '' };
let ended = false;
body.classList.add('js');

const PROBLEMS = {
  0: "Can't reach the server. Check your connection and try again.",
  403: "This link doesn't allow that.",
  404: 'This is gone. It was deleted, or the link stopped working.',
  410: 'This link has been used up.',
  413: "There isn't enough room left on this link.",
};
function problem(status) {
  const e = new Error(PROBLEMS[status] || 'The server had a problem. Try again.');
  e.status = status;
  return e;
}
async function ask(url, options) {
  let r;
  try { r = await fetch(url, options); } catch { throw problem(0); }
  if (!r.ok) throw problem(r.status);
  return r;
}
async function part(params) {
  const all = Object.entries({ ...filter, ...params }).filter(([, v]) => v);
  const r = await ask(base + '?part&' + new URLSearchParams(all), { headers: { accept: 'text/html' } });
  return new DOMParser().parseFromString(await r.text(), 'text/html').body.firstElementChild;
}

function size(n) {
  const units = ['B', 'KB', 'MB', 'GB'];
  let i = 0;
  while (n >= 1024 && i < 3) { n /= 1024; i++; }
  return (i ? n.toFixed(1) : n) + ' ' + units[i];
}
function day(d) {
  const midnight = new Date(); midnight.setHours(0, 0, 0, 0);
  const ago = Math.ceil((midnight - d) / 864e5);
  if (ago <= 0) return 'Today';
  if (ago === 1) return 'Yesterday';
  const year = d.getFullYear() === midnight.getFullYear() ? {} : { year: 'numeric' };
  return d.toLocaleDateString([], { weekday: 'short', month: 'short', day: 'numeric', ...year });
}
function tidy() {
  for (const t of document.querySelectorAll('time:not([title])')) {
    const d = new Date(t.dateTime), full = 'full' in t.dataset || isOne;
    t.title = d.toLocaleString();
    t.textContent = full
      ? d.toLocaleString([], { weekday: 'short', month: 'short', day: 'numeric', hour: 'numeric', minute: '2-digit' })
      : d.toLocaleTimeString([], { hour: 'numeric', minute: '2-digit' });
  }
  for (const h of document.querySelectorAll('.day')) h.remove();
  let last = isOne ? null : '';
  for (const a of document.querySelectorAll('#list>article')) {
    const name = day(new Date(a.querySelector('time').dateTime));
    if (last !== null && name !== last) a.before(make('h2', { className: 'day', textContent: name }));
    if (last !== null) last = name;
  }
  for (const p of document.querySelectorAll('.text p:not([data-seen])')) {
    p.dataset.seen = '';
    if (p.scrollHeight > p.clientHeight + 4) p.after(make('button', { type: 'button', className: 'more', textContent: 'Show all' }));
  }
  for (const m of document.querySelectorAll('#list :is(video,audio)[preload=none]')) near.observe(m);
  for (const i of document.querySelectorAll('.pic img')) if (i.complete && i.src && !i.naturalWidth) broken(i);
}
const near = new IntersectionObserver((seen) => {
  for (const { target, isIntersecting } of seen) if (isIntersecting) { near.unobserve(target); target.preload = 'metadata'; }
}, { rootMargin: '300px' });

const atEnd = () => root.scrollHeight - innerHeight - scrollY < 160;
const toEnd = (behavior = 'instant') => scrollTo({ top: root.scrollHeight, behavior });
function place(article) {
  const list = $('list'), id = article.dataset.id;
  const same = [...list.children].find((a) => a.dataset.id === id);
  if (same) return false;
  const before = [...list.querySelectorAll('article')].reverse().find((a) => a.dataset.id < id);
  if (before) before.after(article);
  else if ($('older')) $('older').after(article);
  else list.prepend(article);
  list.querySelector('.empty')?.remove();
  return true;
}

async function older() {
  const link = $('older');
  if (!link || link.ariaBusy === 'true') return;
  link.ariaBusy = 'true';
  try {
    const got = await part({ before: link.dataset.before });
    if (!link.isConnected) return;
    const from = root.scrollHeight - scrollY;
    link.replaceWith(...got.children);
    tidy();
    scrollTo({ top: root.scrollHeight - from, behavior: 'instant' });
    if ($('older')) above.observe($('older'));
  } catch (e) {
    link.ariaBusy = null;
    link.textContent = 'Try again to show older';
    say(e.message);
    if (e.status === 404 || e.status === 410) end(e);
  }
}
const above = new IntersectionObserver((seen) => { if (seen.some((s) => s.isIntersecting)) older(); }, { rootMargin: '800px 0px 0px' });

let turn = 0;
async function show(change) {
  const mine = ++turn, was = { ...filter };
  Object.assign(filter, change);
  try {
    const got = await part({});
    if (mine !== turn) return;
    $('list').replaceWith(got);
  } catch (e) {
    if (mine === turn) Object.assign(filter, was);
    return e.status === 404 || e.status === 410 ? end(e) : notice(e.message);
  }
  if (!ended) notice('');
  const set = new URLSearchParams(Object.entries(filter).filter(([, v]) => v)).toString();
  history.replaceState(null, '', set ? '?' + set : location.pathname);
  for (const c of document.querySelectorAll('.chips a')) {
    if (c.dataset.kind === filter.kind) c.setAttribute('aria-current', 'true'); else c.removeAttribute('aria-current');
    c.href = '?' + new URLSearchParams(Object.entries({ q: filter.q, kind: c.dataset.kind }).filter(([, v]) => v));
  }
  if ($('find') && document.activeElement !== $('find').q) $('find').q.value = filter.q;
  $('fresh') && ($('fresh').hidden = true);
  tidy();
  if (isFeed) toEnd();
  if ($('older')) above.observe($('older'));
  const n = document.querySelectorAll('#list>article').length;
  say(n ? n + ($('older') ? ' or more' : '') + (n === 1 ? ' item' : ' items') : 'Nothing matches');
}
function notice(t) {
  let p = $('trouble');
  if (!t) return p?.remove();
  if (!p) {
    p = make('p', { id: 'trouble' });
    p.setAttribute('role', 'alert');
    document.querySelector('header>div').append(p);
  }
  p.textContent = t;
}
function end(e) {
  if (ended) return;
  ended = true;
  body.classList.add('ended');
  $('limits').hidden = true;
  notice(e.status !== 410 ? 'This link has stopped working. Ask whoever sent it to you for a new one.'
    : canRead ? "This link is used up now. What you've opened stays here until you close the page."
    : "This link is used up now, so you can't send anything more.");
}

async function poll() {
  if (ended || document.hidden || !isFeed || !canRead) return;
  const list = $('list');
  try {
    const got = await part({ since: list.dataset.since });
    if (!list.isConnected) return;
    const follow = atEnd();
    const added = [...got.querySelectorAll('article')].filter(place).length;
    if (got.dataset.since) list.dataset.since = got.dataset.since;
    if (!added) return;
    tidy();
    if (follow) toEnd('smooth'); else $('fresh').hidden = false;
    say(added === 1 ? 'One new item' : added + ' new items');
  } catch (e) {
    if (e.status === 404 || e.status === 410) end(e);
  }
}
async function budget(took) {
  if (!$('uses') && !$('room')) return;
  if (took && parseInt($('uses')?.textContent) === 1) return end(problem(410));
  try {
    const i = await (await ask(base + '/info')).json();
    if ($('uses')) $('uses').textContent = i.uses_left + (i.uses_left === 1 ? ' use left' : ' uses left');
    if ($('room')) $('room').textContent = size(Math.max(0, i.bytes_left));
    body.dataset.room = i.bytes_left ?? '';
  } catch (e) {
    if (e.status === 404 || e.status === 410) end(e);
  }
}

function oops(article, t) {
  article.querySelector('.card>.oops')?.remove();
  if (!t) return;
  article.querySelector('.card').append(make('p', { className: 'oops', textContent: t }));
  say(t);
}
function broken(img) {
  const article = img.closest('article');
  if (!article) return;
  img.closest('.pic').replaceWith(make('div', { className: 'pic unshown', textContent: "This browser can't show " + article.dataset.name + '. Download it to open it.' }));
}
addEventListener('error', (e) => {
  if (e.target.matches?.('.pic img')) broken(e.target);
  if (e.target.matches?.('article :is(video,audio)')) oops(e.target.closest('article'), "This can't be played here. Download it to open it.");
}, true);
addEventListener('play', (e) => {
  for (const m of document.querySelectorAll('video,audio')) if (m !== e.target) m.pause();
}, true);

function linkify(text) {
  return text.split(/(https?:\/\/[^\s<>"']+[^\s<>"'.,;:!?)\]])/).map((t, i) => i % 2 ? make('a', { href: t, rel: 'noreferrer', target: '_blank', textContent: t }) : t);
}
async function load(link) {
  const article = link.closest('article'), { kind, name, size: total } = article.dataset, label = link.textContent;
  link.ariaBusy = 'true';
  oops(article, '');
  try {
    const r = await ask(link.href);
    const reader = r.body.getReader(), chunks = [];
    for (let n = 0; ;) {
      const { done, value } = await reader.read().catch(() => { throw problem(0); });
      if (done) break;
      chunks.push(value);
      n += value.length;
      if (+total) link.textContent = Math.min(100, Math.round(100 * n / total)) + '%';
    }
    const blob = new Blob(chunks, { type: r.headers.get('content-type') });
    const card = article.querySelector('.card');
    if (kind === 'note' || kind === 'link') {
      card.replaceChildren(make('div', { className: 'text' }, make('p', {}, ...linkify(await blob.text()))));
      const copy = make('button', { type: 'button', textContent: 'Copy' });
      copy.dataset.do = 'copy';
      article.querySelector('.meta').append(copy);
      copy.focus();
    } else {
      const src = URL.createObjectURL(blob);
      const save = article.querySelector('[data-do=download]');
      Object.assign(save, { href: src, download: name, className: '' });
      article.querySelector('.meta').append(save);
      link.parentElement.remove();
      let shown;
      if (kind === 'image') {
        shown = make('button', { type: 'button', className: 'pic' }, make('img', { src, alt: name }));
        shown.dataset.do = 'view';
        shown.ariaLabel = 'Open picture ' + name;
        card.querySelector('.file').replaceWith(shown);
      } else {
        shown = make(kind, { src, controls: true, playsInline: true, ariaLabel: name });
        if (kind === 'video') card.prepend(shown); else card.querySelector('.file').after(shown);
        shown.play().catch(() => {});
      }
      shown.focus();
    }
    tidy();
    budget(true);
  } catch (e) {
    link.textContent = label;
    link.ariaBusy = null;
    oops(article, e.message);
    budget(false);
  }
}

async function copy(button) {
  const p = button.closest('article').querySelector('.text p');
  let done = true;
  try { await navigator.clipboard.writeText(p.textContent); } catch {
    getSelection().selectAllChildren(p);
    done = document.execCommand('copy');
  }
  button.textContent = done ? 'Copied' : 'Press Ctrl+C';
  say(done ? 'Copied' : 'The text is selected. Press Ctrl+C to copy it.');
  setTimeout(() => { button.textContent = 'Copy'; }, 2000);
}

const viewer = $('viewer');
let shown = null;
const pictures = () => [...document.querySelectorAll('#list .pic:not(.unshown)')];
function view(pic) {
  shown = pic;
  const article = pic.closest('article'), save = article.querySelector('[data-do=download]'), all = pictures(), at = all.indexOf(pic);
  viewer.classList.remove('full');
  $('vzoom').ariaPressed = 'false';
  $('vimg').src = pic.querySelector('img').src;
  $('vimg').alt = $('vname').textContent = article.dataset.name;
  $('vsave').href = save.href;
  if (save.download) $('vsave').download = save.download; else $('vsave').removeAttribute('download');
  $('vprev').hidden = at === 0;
  $('vnext').hidden = at === all.length - 1;
  if (!viewer.open) viewer.showModal();
}
function step(by) {
  const next = pictures()[pictures().indexOf(shown) + by];
  if (!next) return;
  view(next);
  if (document.activeElement === body || document.activeElement.hidden) $('vclose').focus();
}
function zoom() {
  $('vzoom').ariaPressed = String(viewer.classList.toggle('full'));
}
if (viewer) {
  $('vprev').onclick = () => step(-1);
  $('vnext').onclick = () => step(1);
  $('vclose').onclick = () => viewer.close();
  $('vzoom').onclick = $('vimg').onclick = zoom;
  viewer.onclick = (e) => { if (e.target.matches('.stage')) viewer.close(); };
  viewer.onkeydown = (e) => { if (e.key === 'ArrowLeft') step(-1); if (e.key === 'ArrowRight') step(1); };
  viewer.onclose = () => { shown?.scrollIntoView({ block: 'nearest' }); shown?.focus({ preventScroll: true }); };
}

const actions = {
  view, load, copy,
  kind: (a) => show({ kind: a.dataset.kind }),
  all: () => show({ q: '', kind: '' }),
  download: (a) => { if (!a.download) setTimeout(budget, 1500, true); },
};
addEventListener('click', (e) => {
  if (e.defaultPrevented || e.ctrlKey || e.metaKey || e.shiftKey) return;
  const hit = e.target.closest('[data-do],#older,.more,.file');
  if (!hit) return;
  if (hit.id === 'older') { e.preventDefault(); return older(); }
  if (hit.matches('.more')) {
    const open = hit.parentElement.classList.toggle('whole');
    hit.textContent = open ? 'Show less' : 'Show all';
    if (!open) hit.closest('article').scrollIntoView({ block: 'nearest' });
    return;
  }
  if (hit.matches('.file')) {
    const media = hit.parentElement.querySelector('video,audio');
    if (media) media.paused ? media.play().catch(() => {}) : media.pause();
    return;
  }
  const name = hit.dataset.do;
  if (name !== 'download') e.preventDefault();
  actions[name]?.(hit);
});
if ($('find')) {
  let wait;
  $('find').onsubmit = (e) => { e.preventDefault(); clearTimeout(wait); show({ q: $('find').q.value.trim() }); };
  $('find').q.oninput = () => { clearTimeout(wait); wait = setTimeout(() => show({ q: $('find').q.value.trim() }), 250); };
  document.querySelector('.find').ontoggle = (e) => { if (e.target.open) $('find').q.focus(); else if (filter.q || filter.kind) show({ q: '', kind: '' }); };
}
if ($('fresh')) {
  $('fresh').onclick = () => { $('fresh').hidden = true; toEnd('smooth'); };
  addEventListener('scroll', () => { if (atEnd()) $('fresh').hidden = true; }, { passive: true });
}

tidy();
if (isFeed) {
  history.scrollRestoration = 'manual';
  toEnd();
  if ($('older')) above.observe($('older'));
  setInterval(poll, 30000);
  document.addEventListener('visibilitychange', poll);
}
`);
