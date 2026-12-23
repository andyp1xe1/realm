// The script every link's page starts with: helpers, local times and days, photos taking their own shape, paging, search and new items.
import { compact } from "./compact.ts";

export const BROWSE = compact(String.raw`
const nonce = globalThis.realmNonce = document.currentScript.nonce;
const body = document.body, base = body.dataset.base, root = document.documentElement;
const canRead = 'read' in body.dataset, isFeed = body.classList.contains('feed'), isOne = body.classList.contains('one');
const touch = matchMedia('(pointer:coarse)').matches;
const $ = (id) => document.getElementById(id);
const all = (q, from = document) => [...from.querySelectorAll(q)];
const make = (tag, props, ...kids) => { const e = Object.assign(document.createElement(tag), props); e.append(...kids); return e; };
const SVG = 'http://www.w3.org/2000/svg';
const icon = (name) => {
  const s = document.createElementNS(SVG, 'svg'), u = document.createElementNS(SVG, 'use');
  s.setAttribute('aria-hidden', 'true');
  u.setAttribute('href', '#i-' + name);
  s.append(u);
  return s;
};
const filter = { q: new URLSearchParams(location.search).get('q') || '', kind: new URLSearchParams(location.search).get('kind') || '' };
let ended = false;
body.classList.add('js');

function say(t) {
  $('say').textContent = '';
  setTimeout(() => { $('say').textContent = t; }, 50);
}
let toasting;
function toast(t) {
  let p = $('toast');
  if (!p) { p = make('p', { id: 'toast', popover: 'manual' }); body.append(p); }
  p.textContent = t;
  p.hidePopover?.();
  p.showPopover?.();
  clearTimeout(toasting);
  toasting = setTimeout(() => p.hidePopover?.(), 2500);
  say(t);
}

const PROBLEMS = { 0: 'No connection', 403: 'Not allowed', 404: "It's gone", 410: 'Link used up', 413: 'No room left' };
function problem(status) {
  const e = new Error(PROBLEMS[status] || 'Server error');
  e.status = status;
  return e;
}
const isEnd = (e) => e.status === 404 || e.status === 410;
async function ask(url, options) {
  let r;
  try { r = await fetch(url, options); } catch (e) { throw e.name === 'AbortError' ? e : problem(0); }
  if (!r.ok) throw problem(r.status);
  return r;
}
async function part(params) {
  const set = Object.entries({ ...filter, ...params }).filter(([, v]) => v);
  const r = await ask(base + '?part&' + new URLSearchParams(set), { headers: { accept: 'text/html' } });
  return new DOMParser().parseFromString(await r.text(), 'text/html').body.firstElementChild;
}

function size(n) {
  const units = ['B', 'KB', 'MB', 'GB'];
  let i = 0;
  while (n >= 1024 && i < 3) { n /= 1024; i++; }
  return (i ? n.toFixed(1) : n) + ' ' + units[i];
}
const clock = (s) => {
  if (!isFinite(s)) return '';
  s = Math.floor(s + 0.05);
  const m = Math.floor(s / 60), h = Math.floor(m / 60), two = (n) => String(n).padStart(2, '0');
  return (h ? h + ':' + two(m % 60) : m) + ':' + two(s % 60);
};
function day(d) {
  const midnight = new Date(); midnight.setHours(0, 0, 0, 0);
  const ago = Math.ceil((midnight - d) / 864e5);
  if (ago === 0) return 'Today';
  if (ago === 1) return 'Yesterday';
  const year = d.getFullYear() === midnight.getFullYear() ? {} : { year: 'numeric' };
  return d.toLocaleDateString([], { month: 'short', day: 'numeric', ...year });
}
const hour = (d) => d.toLocaleTimeString([], { hour: 'numeric', minute: '2-digit' });

/** What a look inside a file told, kept so that it's done once: its proportions, length and waveform. */
const LOOKS = 'realm-looks';
let looks = {};
try { looks = JSON.parse(localStorage.getItem(LOOKS)) || {}; } catch {}
function learn(id, facts) {
  if (!id) return;
  const known = { ...looks[id], ...facts };
  delete looks[id];
  looks[id] = known;
  for (const old of Object.keys(looks).slice(0, -400)) delete looks[old];
  try { localStorage.setItem(LOOKS, JSON.stringify(looks)); } catch {}
}

const atEnd = () => root.scrollHeight - innerHeight - scrollY < 160;
const toEnd = (behavior = 'instant') => scrollTo({ top: root.scrollHeight, behavior });
function steady(change) {
  const follow = isFeed && atEnd(), top = document.querySelector('header').offsetHeight;
  const anchor = all('#list>article').find((a) => a.getBoundingClientRect().bottom > top);
  const was = anchor?.getBoundingClientRect().top;
  change();
  if (follow) toEnd(); else if (anchor?.isConnected) scrollBy({ top: anchor.getBoundingClientRect().top - was, behavior: 'instant' });
}
function proportion(frame, w, h) {
  frame.closest('.card').style.setProperty('--r', Math.min(2, Math.max(0.5, w / h)).toFixed(4));
  frame.classList.toggle('small', w < 300);
}
function shape(frame, w, h) {
  const id = frame.closest('article').dataset.id, known = looks[id];
  if (known?.w !== w || known?.h !== h) learn(id, { w, h });
  steady(() => proportion(frame, w, h));
}
function unshowable(media) {
  const frame = media.closest('.frame'), article = frame.closest('article');
  if (!article.dataset.id || frame.classList.contains('waits')) return;
  frame.classList.add('waits');
  frame.dataset.do = 'get';
  frame.ariaLabel = 'Download ' + article.dataset.called;
  frame.replaceChildren(make('span', { className: 'round' }, icon('down')), make('span', { className: 'pill length', textContent: size(+article.dataset.size) }));
}
function fit(frame) {
  const known = looks[frame.closest('article').dataset.id], img = frame.querySelector('img'), film = frame.querySelector('video');
  if (known?.w) proportion(frame, known.w, known.h);
  const done = () => frame.classList.add('ready');
  if (img) {
    const show = () => { shape(frame, img.naturalWidth, img.naturalHeight); done(); };
    if (img.complete && img.naturalWidth) show(); else if (img.complete && img.src && img.loading !== 'lazy') unshowable(img);
    else { img.onload = show; img.onerror = () => unshowable(img); }
  }
  if (film) {
    if (known?.d) frame.querySelector('.length').textContent = clock(known.d);
    film.onloadedmetadata = () => {
      if (film.videoWidth) shape(frame, film.videoWidth, film.videoHeight);
      if (isFinite(film.duration)) { frame.querySelector('.length').textContent = clock(film.duration); learn(frame.closest('article').dataset.id, { d: film.duration }); }
    };
    film.onloadeddata = done;
    film.onerror = () => unshowable(film);
    if (film.readyState) film.onloadedmetadata();
    if (film.readyState > 1) done();
    near.observe(frame);
    if (!calm && !('counted' in frame.closest('article').dataset)) watching.observe(frame);
  }
}
const near = new IntersectionObserver((seen) => {
  for (const { target, isIntersecting } of seen) {
    if (!isIntersecting) continue;
    near.unobserve(target);
    const film = target.querySelector('video');
    if (film) film.preload = 'metadata'; else listen(target.closest('article')).catch(() => {});
  }
}, { rootMargin: '400px' });

function tidy() {
  for (const t of all('time:not([title])')) {
    const d = new Date(t.dateTime);
    t.title = d.toLocaleString();
    t.textContent = 'day' in t.dataset ? (day(d) === 'Today' ? hour(d) : d.toLocaleDateString([], { month: 'short', day: 'numeric' })) : hour(d);
  }
  for (const h of all('.day')) h.remove();
  let last = '';
  if (!isOne) for (const a of all('#list>article')) {
    const name = day(new Date(a.querySelector('time').dateTime));
    if (name !== last) a.before(make('h2', { className: 'day', textContent: name }));
    last = name;
  }
  for (const a of all('article:not([data-seen])')) {
    a.dataset.seen = '';
    const text = a.querySelector('.text');
    if (text && !isOne && text.scrollHeight > 560) {
      const more = make('button', { type: 'button', className: 'more', textContent: 'More' });
      more.dataset.do = 'more';
      text.classList.add('long');
      text.querySelector('p').after(more);
    }
    const frame = a.querySelector('.frame:not(.waits)'), sound = a.querySelector('.sound');
    if (frame) fit(frame);
    if (sound && !sound.querySelector('[data-do=load]')) { facts(a); near.observe(sound); }
  }
}

function place(article) {
  const list = $('list'), id = article.dataset.id;
  if ([...list.children].some((a) => a.dataset.id === id)) return false;
  const before = all('article', list).reverse().find((a) => a.dataset.id < id);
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
    link.classList.add('failed');
    link.textContent = 'Try again';
    if (isEnd(e)) end(e);
  }
}
const above = new IntersectionObserver((seen) => { if (seen.some((s) => s.isIntersecting)) older(); }, { rootMargin: '1000px 0px 0px' });

let turn = 0;
async function show(change) {
  const mine = ++turn, was = { ...filter };
  Object.assign(filter, change);
  try {
    const got = await part({});
    if (mine !== turn) return;
    hush();
    $('list').replaceWith(got);
  } catch (e) {
    if (mine === turn) Object.assign(filter, was);
    return isEnd(e) ? end(e) : toast(e.message);
  }
  const set = new URLSearchParams(Object.entries(filter).filter(([, v]) => v)).toString();
  history.replaceState(null, '', set ? '?' + set : location.pathname);
  for (const c of all('.chips a')) {
    if (c.dataset.kind === filter.kind) c.setAttribute('aria-current', 'true'); else c.removeAttribute('aria-current');
    c.href = '?' + new URLSearchParams(Object.entries({ q: filter.q, kind: c.dataset.kind }).filter(([, v]) => v));
  }
  if ($('find') && document.activeElement !== $('find').q) $('find').q.value = filter.q;
  if ($('fresh')) $('fresh').hidden = true;
  tidy();
  if (isFeed) toEnd();
  if ($('older')) above.observe($('older'));
  const n = all('#list>article').length;
  say(n ? n + ($('older') ? ' or more' : '') + (n === 1 ? ' item' : ' items') : 'Nothing found');
}
function end(e) {
  if (ended) return;
  ended = true;
  body.classList.add('ended');
  document.querySelector('header').classList.remove('skip');
  $('limits').textContent = e.status === 410 ? 'Link used up' : 'This link stopped working';
  $('limits').setAttribute('role', 'alert');
}
const tell = (e) => (e.status === 410 ? end(e) : toast(e.message));
async function poll() {
  if (ended || document.hidden || !isFeed) return;
  const list = $('list');
  try {
    const got = await part({ since: list.dataset.since });
    if (!list.isConnected) return;
    const follow = atEnd();
    const added = all('article', got).filter(place).length;
    if (got.dataset.since) list.dataset.since = got.dataset.since;
    if (!added) return;
    tidy();
    if (follow) toEnd('smooth'); else $('fresh').hidden = false;
    say(added === 1 ? 'One new item' : added + ' new items');
  } catch (e) {
    if (isEnd(e)) end(e);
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
    if (isEnd(e)) end(e);
  }
}

function linkify(text) {
  return text.split(/(https?:\/\/[^\s<>"']+[^\s<>"'.,;:!?)\]])/).map((t, i) => i % 2 ? make('a', { href: t, rel: 'noreferrer', target: '_blank', textContent: t }) : t);
}

const actions = {
  more: (b) => {
    const open = b.parentElement.classList.toggle('whole');
    b.textContent = open ? 'Less' : 'More';
    if (!open) b.closest('article').scrollIntoView({ block: 'nearest' });
  },
  kind: (a) => show({ kind: a.dataset.kind }),
  all: () => show({ q: '', kind: '' }),
};
function start() {
  addEventListener('click', (e) => {
    if (e.defaultPrevented || e.ctrlKey || e.metaKey || e.shiftKey) return;
    const hit = e.target.closest('[data-do],#older');
    if (!hit && !e.target.closest('a,button,input')) e.target.closest('.file,.sound:not(:has(.ready))')?.querySelector('.round').click();
    if (!hit) return;
    e.preventDefault();
    if (hit.id === 'older') older(); else actions[hit.dataset.do]?.(hit, e);
  });
  if ($('find')) {
    let wait;
    const q = $('find').q, search = () => { clearTimeout(wait); show({ q: q.value.trim() }); };
    $('find').onsubmit = (e) => { e.preventDefault(); search(); };
    q.oninput = () => { clearTimeout(wait); wait = setTimeout(search, 250); };
    document.querySelector('.find').ontoggle = (e) => { if (e.target.open) q.focus(); else if (filter.q || filter.kind) show({ q: '', kind: '' }); };
  }
  if ($('fresh')) {
    $('fresh').onclick = () => { $('fresh').hidden = true; toEnd('smooth'); };
    addEventListener('scroll', () => { if (atEnd()) $('fresh').hidden = true; }, { passive: true });
  }
  tidy();
  setTimeout(() => {
    if (document.querySelector('.frame[data-do=view]')) lib('photo').catch(() => {});
    if (document.querySelector('.frame[data-do=view] video')) lib('film').catch(() => {});
  }, 1500);
  if (!isFeed) return;
  history.scrollRestoration = 'manual';
  toEnd();
  if ($('older')) above.observe($('older'));
  setInterval(poll, 30000);
  document.addEventListener('visibilitychange', poll);
}
`);
