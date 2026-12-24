// Fetching a file with its progress in the round button, sounds through wavesurfer.js, and videos that play muted in the feed.
import { compact } from "./compact.ts";

export const PLAY = compact(String.raw`
const kept = new Map(), WAVE_LIMIT = 4 * 1024 * 1024, KEEP_LIMIT = 60 * 1024 * 1024, POINTS = 160;
const rawOf = (article) => base + '/items/' + encodeURIComponent(article.dataset.id) + '/raw';
const sourceOf = (article) => article.job?.url ?? kept.get(article.dataset.id)?.url ?? rawOf(article);
const LIBS = JSON.parse(body.dataset.libs);
const lib = (name) => import(LIBS[name]);

function ring(round) {
  const s = document.createElementNS(SVG, 'svg'), c = document.createElementNS(SVG, 'circle');
  s.setAttribute('viewBox', '0 0 48 48');
  s.setAttribute('class', 'ring');
  for (const [k, v] of [['cx', 24], ['cy', 24], ['r', 21.5], ['pathLength', 100]]) c.setAttribute(k, v);
  s.append(c);
  const was = [...round.childNodes];
  round.replaceChildren(icon('close'), s);
  round.classList.add('busy');
  return {
    at: (f) => { c.style.strokeDasharray = Math.max(4, 100 * f) + ' 100'; },
    done: () => { round.classList.remove('busy'); round.replaceChildren(...was); },
  };
}
async function grab(article, button) {
  const { id, size: total, name } = article.dataset, counted = 'counted' in article.dataset;
  if (kept.has(id)) return kept.get(id);
  const round = button && (button.closest('.round') || button.querySelector('.round'));
  const stop = article.stop = new AbortController(), shown = round && ring(round), label = button?.ariaLabel;
  if (round) { shown.at(0); button.ariaLabel = 'Cancel'; }
  try {
    const r = await ask(rawOf(article), { signal: stop.signal });
    const reader = r.body.getReader(), chunks = [];
    for (let n = 0; ;) {
      const { done, value } = await reader.read().catch((e) => { throw stop.signal.aborted ? e : problem(0); });
      if (done) break;
      chunks.push(value);
      n += value.length;
      if (+total) shown?.at(n / total);
    }
    const file = new File(chunks, name || 'note.txt', { type: r.headers.get('content-type') });
    const it = { file, url: URL.createObjectURL(file) };
    if (counted || file.size <= KEEP_LIMIT) kept.set(id, it);
    if (counted) budget(true);
    return it;
  } catch (e) {
    if (stop.signal.aborted) return null;
    if (counted) budget(false);
    throw e;
  } finally {
    shown?.done();
    if (button) button.ariaLabel = label;
    article.stop = null;
  }
}
function save({ file, url }) {
  const a = make('a', { href: url, download: file.name, hidden: true });
  body.append(a);
  a.click();
  a.remove();
}
async function download(article, button) {
  if (article.stop) return article.stop.abort();
  const { id, size: total } = article.dataset;
  if (!kept.has(id) && !('counted' in article.dataset) && (!button || +total > KEEP_LIMIT)) return location.assign(rawOf(article) + '?dl');
  try {
    const it = await grab(article, button);
    if (!it) return;
    save(it);
    button?.querySelector('i')?.replaceChildren(icon('check'));
  } catch (e) { tell(e); }
}

const tint = (name) => getComputedStyle(body).getPropertyValue(name).trim();
const colours = () => ({ waveColor: tint('--wave'), progressColor: tint('--a') });
let playing = null;
const hush = () => playing?.pause();
function facts(article) {
  const { wave } = article, look = looks[article.dataset.id];
  const total = wave?.getDuration() || look?.d || 0, now = wave?.getCurrentTime() || 0, on = !!wave?.isPlaying();
  const range = article.querySelector('.seek input'), round = article.querySelector('.round');
  range.disabled = !wave || !total;
  range.max = total || 1;
  range.value = now;
  range.setAttribute('aria-valuetext', clock(now) + ' of ' + clock(total));
  article.querySelector('.length').textContent = clock(now > 0.05 ? now : total || NaN);
  if (round.classList.contains('busy') || round.dataset.on === String(on)) return;
  round.dataset.on = on;
  round.replaceChildren(icon(on ? 'pause' : 'play'));
  round.ariaLabel = (on ? 'Pause ' : 'Play ') + article.dataset.called;
}
async function tune(article) {
  const { WaveSurfer } = await lib('sound'), { id, size: total } = article.dataset;
  const wave = WaveSurfer.create({
    container: article.querySelector('.wave'), height: 28, barWidth: 3, barGap: 2, barRadius: 3, barMinHeight: 3, cursorWidth: 0,
    normalize: true, dragToSeek: true, hideScrollbar: true, cspNonce: nonce, ...colours(),
  });
  article.wave = wave;
  const paint = () => facts(article);
  for (const e of ['pause', 'timeupdate', 'seeking', 'ready']) wave.on(e, paint);
  wave.on('play', () => { if (playing !== wave) hush(); playing = wave; paint(); });
  wave.on('finish', () => { wave.setTime(0); paint(); });
  wave.on('error', () => {});
  const broken = new Promise((_, no) => wave.getMediaElement().addEventListener('error', () => no(new Error('unplayable'))));
  broken.catch(() => {});
  const sound = (loading) => Promise.race([loading, broken]);
  const plain = (peaks, d) => sound(wave.load(sourceOf(article), [peaks ?? [0, 0]], d));
  const look = looks[id];
  if (look?.p) await plain(look.p.map((n) => n / 99), look.d);
  else if (article.job || +total <= WAVE_LIMIT) {
    try {
      await sound(wave.loadBlob(article.job?.file ?? (await grab(article)).file));
      const top = wave.exportPeaks({ channels: 1, maxLength: POINTS, precision: 1000 })[0].map(Math.abs), most = Math.max(...top, 1e-6);
      learn(id, { d: wave.getDuration(), p: top.map((n) => Math.round(99 * n / most)) });
    } catch (e) {
      if (e.status) throw e;
      await plain();
    }
  } else {
    await plain(null, look?.d);
    learn(id, { d: wave.getDuration() });
  }
  article.querySelector('.seek input').oninput = (e) => wave.setTime(+e.target.value);
  article.querySelector('.seek').classList.add('ready');
  paint();
  return wave;
}
const listen = (article) => article.tuning ??= tune(article).catch((e) => { article.wave?.destroy(); article.tuning = article.wave = null; throw e; });
async function toggle(article) {
  try { await (await listen(article)).playPause(); } catch (e) {
    if (e.name !== 'AbortError') e.status === undefined ? toast("Can't play this") : tell(e);
  }
}
matchMedia('(prefers-color-scheme:dark)').addEventListener('change', () => { for (const a of all('article')) a.wave?.setOptions(colours()); });

/** Muted, one at a time, and only where moving pictures and the traffic they cost are welcome. */
const calm = matchMedia('(prefers-reduced-motion:reduce)').matches || !!navigator.connection?.saveData;
const onScreen = new Set();
const watching = new IntersectionObserver((seen) => {
  for (const { target, isIntersecting } of seen) if (isIntersecting) onScreen.add(target); else onScreen.delete(target);
  roll();
}, { threshold: 0.65 });
function roll() {
  const middle = innerHeight / 2, off = (f) => { const r = f.getBoundingClientRect(); return Math.abs(r.top + r.height / 2 - middle); };
  const one = shown || document.hidden ? null : [...onScreen].filter((f) => f.isConnected).sort((a, b) => off(a) - off(b))[0];
  for (const f of all('.frame.rolling')) if (f !== one) { f.classList.remove('rolling'); f.querySelector('video')?.pause(); }
  const film = one?.querySelector('video');
  if (!film || one.classList.contains('rolling')) return;
  one.classList.add('rolling');
  film.play().catch(() => one.classList.remove('rolling'));
}
document.addEventListener('visibilitychange', roll);

actions.play = (b) => toggle(b.closest('article'));
actions.get = (b) => download(b.closest('article'), b);
actions.load = async (b) => {
  const article = b.closest('article'), { kind, called } = article.dataset;
  if (article.stop) return article.stop.abort();
  try {
    const it = await grab(article, b);
    if (!it) return;
    if ('sealed' in article.dataset) {
      delete article.dataset.sealed;
      article.querySelector('.text').replaceChildren(make('p', {}, ...linkify(await it.file.text())), article.querySelector('time'));
      return article.querySelector('.dots').focus();
    }
    const share = make('button', { type: 'button', ariaLabel: 'Share ' + called }, icon('share'));
    share.dataset.do = 'share';
    article.querySelector('.tools').prepend(share);
    if (kind === 'audio') {
      b.dataset.do = 'play';
      return toggle(article);
    }
    b.classList.remove('waits');
    b.dataset.do = 'view';
    b.replaceChildren(...picture(kind, it.url, called));
    fit(b);
    if (kind === 'video') view(b);
  } catch (e) { tell(e); }
};
function picture(kind, src, alt) {
  if (kind === 'image') return [make('img', { src, alt })];
  const film = make('video', { src: src + '#t=0.1', muted: true, loop: true, playsInline: true, preload: 'metadata', tabIndex: -1 });
  return [film, make('span', { className: 'round' }, icon('play')), make('span', { className: 'pill length' })];
}
`);
