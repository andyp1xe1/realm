// The script of links that can add: choosing files, sending with progress, retrying, and putting what was sent in place.
import { compact } from "./compact.ts";

export const SEND = compact(String.raw`
const form = $('composer'), field = $('text'), go = form.querySelector('.go');
const ONE_REQUEST = 95e6, PART = 32 * 1024 * 1024, LONGEST_CAPTION = 1000;
let staged = [], line = Promise.resolve();
const active = new Set();

function ready() {
  go.disabled = !field.value.trim() && !staged.length;
  field.placeholder = staged.length ? 'Caption' : 'Note';
  field.style.height = 'auto';
  field.style.height = field.scrollHeight + 'px';
}
function stage(files) {
  const room = body.dataset.room === '' || body.dataset.room === undefined ? Infinity : +body.dataset.room;
  const refused = [];
  let used = staged.reduce((n, f) => n + f.size, 0);
  for (const f of files) {
    if (!f.size) refused.push(f.name + ': empty');
    else if (used + f.size > room) refused.push(f.name + ': ' + size(f.size) + ', only ' + size(Math.max(0, room - used)) + ' left');
    else { staged.push(f); used += f.size; }
  }
  $('refused').textContent = refused.join('\n');
  tray();
}
function tray() {
  $('tray').replaceChildren(...staged.map((f) => {
    const drop = make('button', { type: 'button', className: 'icon', title: 'Remove', ariaLabel: 'Remove ' + f.name });
    drop.append(icon('close'));
    drop.onclick = () => { staged = staged.filter((x) => x !== f); $('refused').textContent = ''; tray(); field.focus(); };
    return make('li', {}, make('span', { textContent: f.name }), make('small', { textContent: size(f.size) }), drop);
  }));
  ready();
}

function request(job, method, path, data, type, progress) {
  return new Promise((ok, no) => {
    const x = job.request = new XMLHttpRequest();
    x.open(method, base + path);
    if (type) x.setRequestHeader('content-type', type);
    x.upload.onprogress = (e) => progress?.(e.loaded);
    x.onload = () => {
      if (x.status >= 300) return no(problem(x.status));
      try { ok(JSON.parse(x.responseText)); } catch { no(problem(500)); }
    };
    x.onerror = () => no(problem(0));
    x.onabort = () => no(problem(-1));
    x.send(data);
  });
}
async function deliver(job) {
  const { file, text } = job, JSON_TYPE = 'application/json';
  if (!file) return request(job, 'POST', '/items', text, 'text/plain;charset=utf-8');
  const at = (n) => { job.ring?.at(n / file.size); job.state.textContent = size(Math.min(n, file.size)) + ' / ' + size(file.size); };
  if (file.size <= ONE_REQUEST) {
    const caption = text ? '?text=' + encodeURIComponent(text) : '';
    return request(job, 'PUT', '/files/' + encodeURIComponent(file.name) + caption, file, file.type || 'application/octet-stream', at);
  }
  job.upload ??= (await request(job, 'POST', '/uploads', JSON.stringify({ name: file.name, type: file.type, text }), JSON_TYPE)).upload;
  for (let i = job.parts.length; i * PART < file.size; i++) {
    const from = i * PART;
    job.parts.push(await request(job, 'PUT', '/uploads/' + job.upload + '/' + (i + 1), file.slice(from, from + PART), '', (n) => at(from + n)));
  }
  return request(job, 'POST', '/uploads/' + job.upload + '/complete', JSON.stringify({ parts: job.parts }), JSON_TYPE);
}

const KINDS = { image: 'photo', video: 'video', audio: 'recording' };
function draw(job) {
  const { file, text } = job, kind = /^(image|video|audio)\//.exec(file?.type)?.[1] ?? (file ? 'file' : 'note');
  const card = make('div', { className: 'card' }), a = job.article = make('article', { job }, card);
  Object.assign(a.dataset, { kind, name: file?.name ?? '', size: file?.size ?? 0, called: KINDS[kind] ?? file?.name ?? 'note', seen: '' });
  job.state = make('span', { className: 'length' });
  job.slot = make('span', { className: 'at' });
  if (file) {
    job.url = URL.createObjectURL(file);
    job.round = make('button', { type: 'button', className: 'round' }, icon('attach'));
    if (kind === 'image' || kind === 'video') {
      const frame = make('div', { className: 'frame' }, ...picture(kind, job.url, a.dataset.called).slice(0, 1), job.round, job.state);
      job.state.classList.add('pill');
      card.classList.add('media');
      card.append(frame);
      fit(frame);
    } else {
      const row = make('div', { className: 'row ' + (kind === 'audio' ? 'sound' : 'file') }, job.round);
      if (kind === 'audio') row.append(make('div', { className: 'seek' }, make('div', { className: 'wave' }), make('input', { type: 'range', disabled: true, ariaLabel: 'Position' })));
      else row.append(make('b', { textContent: file.name }));
      row.append(make('div', { className: 'details' }, job.state, text ? '' : job.slot));
      card.append(row);
    }
  }
  if (text) card.append(make('div', { className: 'text' }, make('p', {}, ...linkify(text)), job.slot));
  else if (card.classList.contains('media')) { job.slot.classList.add('pill'); card.append(job.slot); }
  const dots = make('button', { type: 'button', className: 'dots', ariaLabel: 'More for ' + a.dataset.called }, icon('dots'));
  dots.dataset.do = 'menu';
  (card.querySelector('.row') ?? card).append(make('div', { className: 'tools' }, dots));
  $('sending').append(a);
}
const retry = (job) => (job.again ? queue(job) : actions.menu(job.article.querySelector('.dots')));
/** The round button says how a file is doing; a note has only its corner to say it in. */
function face(job, state) {
  const { round, slot, article } = job;
  article.classList.toggle('failed', state === 'failed');
  if (round) {
    job.ring?.done();
    job.ring = state === 'busy' ? ring(round) : null;
    job.ring?.at(0);
    if (state === 'failed') round.replaceChildren(icon('again'));
    round.ariaLabel = state === 'busy' ? 'Cancel' : 'Try again';
    round.onclick = () => (state === 'busy' ? remove(job) : retry(job));
    round.hidden = state === 'sent' && article.querySelector('.frame');
    if (state === 'sent') {
      const plays = article.dataset.kind === 'audio';
      round.replaceChildren(icon(plays ? 'play' : 'check'));
      round.disabled = !plays;
      if (plays) { round.onclick = null; round.dataset.do = 'play'; listen(article).catch(() => {}); }
    }
  }
  if (state === 'sent') return slot.replaceWith(make('time', { dateTime: new Date().toISOString(), className: slot.className }));
  const mark = make('button', { type: 'button', className: 'mark', ariaLabel: 'Try again' }, icon('again'));
  mark.onclick = () => retry(job);
  slot.replaceChildren(...(round ? [] : [state === 'failed' ? mark : icon('clock')]));
}
function jobChoices(job) {
  const failed = job.article.classList.contains('failed'), list = [];
  if (failed && job.again) list.push({ icon: 'again', label: 'Try again', act: () => queue(job) });
  if (job.text) list.push({ icon: 'copy', label: job.file ? 'Copy caption' : 'Copy', act: () => copy(job.text) });
  if (failed || active.has(job)) list.push({ icon: 'trash', label: 'Delete', danger: true, act: () => remove(job) });
  else if (job.file) list.push({ icon: 'down', label: 'Download', act: () => save(job) });
  return list;
}
const remove = (job) => {
  job.gone = true;
  active.delete(job);
  job.request?.abort();
  if (job.upload) fetch(base + '/uploads/' + job.upload, { method: 'DELETE' }).catch(() => {});
  job.article.remove();
  field.focus();
};

async function run(job) {
  if (job.gone) return;
  let item;
  try { item = await deliver(job); } catch (e) {
    if (job.gone) return;
    active.delete(job);
    job.again = ![403, 404, 410, 413].includes(e.status);
    face(job, 'failed');
    job.state.textContent = e.message;
    if (isEnd(e)) return end(e);
    toast(e.message);
    return budget(false);
  }
  active.delete(job);
  job.upload = null;
  face(job, 'sent');
  if (job.article.dataset.kind !== 'audio') job.state.textContent = job.file && !job.article.querySelector('.frame') ? size(job.file.size) : '';
  tidy();
  say('Sent');
  if (canRead) {
    if (job.file) kept.set(item.id, job);
    try {
      const article = await part({ item: item.id }), follow = atEnd();
      place(article);
      job.article.remove();
      tidy();
      if (follow) toEnd();
    } catch {}
  }
  budget(true);
}
function queue(job) {
  if (!job.article) draw(job);
  active.add(job);
  face(job, 'busy');
  job.state.textContent = job.file ? size(job.file.size) : '';
  line = line.then(() => run(job));
}
async function submit() {
  const text = field.value.trim(), files = staged;
  if (!text && !files.length) return;
  field.value = '';
  staged = [];
  $('refused').textContent = '';
  tray();
  $('invite')?.remove();
  if (filter.q || filter.kind) await show({ q: '', kind: '' });
  document.querySelector('#list>.empty')?.remove();
  const apart = text && (!files.length || encodeURIComponent(text).length > LONGEST_CAPTION);
  if (apart) queue({ text });
  files.forEach((file, i) => queue({ file, text: apart || i ? '' : text, parts: [] }));
  toEnd('smooth');
}

form.onsubmit = (e) => { e.preventDefault(); submit(); };
field.oninput = ready;
field.onkeydown = (e) => {
  if (e.key !== 'Enter' || e.isComposing || e.shiftKey) return;
  if (e.ctrlKey || e.metaKey || !touch) { e.preventDefault(); submit(); }
};
field.onpaste = (e) => { if (e.clipboardData.files.length) { e.preventDefault(); stage(e.clipboardData.files); } };
$('files').onchange = (e) => { stage([...e.target.files]); e.target.value = ''; field.focus(); };
actions.choose = () => $('files').click();
let over = 0;
const carries = (e) => e.dataTransfer?.types.includes('Files');
addEventListener('dragenter', (e) => { if (carries(e)) { e.preventDefault(); over++; body.classList.add('over'); } });
addEventListener('dragover', (e) => { if (carries(e)) e.preventDefault(); });
addEventListener('dragleave', (e) => { if (carries(e) && --over <= 0) { over = 0; body.classList.remove('over'); } });
addEventListener('drop', (e) => {
  if (!carries(e)) return;
  e.preventDefault();
  over = 0;
  body.classList.remove('over');
  stage(e.dataTransfer.files);
  field.focus();
});
addEventListener('beforeunload', (e) => { if (active.size) e.preventDefault(); });
visualViewport?.addEventListener('resize', () => {
  const hidden = visualViewport.scale === 1 ? Math.max(0, innerHeight - visualViewport.height) : 0;
  form.style.bottom = hidden + 'px';
});
if (!touch) field.focus({ preventScroll: true });
ready();
`);
