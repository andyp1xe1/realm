// The script of links that can add: choosing files, sending with progress, retrying, and putting what was sent in place.
import { compact } from "./compact.ts";

export const SEND = compact(String.raw`
const form = $('composer'), field = $('text'), go = form.querySelector('.go');
const ONE_REQUEST = 95e6, PART = 32 * 1024 * 1024, LONGEST_CAPTION = 1000;
let staged = [], line = Promise.resolve();
const active = new Set();
const icon = (name) => document.importNode($('icon-' + name).content, true);

function ready() {
  go.disabled = !field.value.trim() && !staged.length;
  field.placeholder = staged.length ? 'Add a caption' : 'Write a note';
  field.style.height = 'auto';
  field.style.height = field.scrollHeight + 'px';
}
function stage(files) {
  const room = body.dataset.room === '' || body.dataset.room === undefined ? Infinity : +body.dataset.room;
  const refused = [];
  let used = staged.reduce((n, f) => n + f.size, 0);
  for (const f of files) {
    if (!f.size) refused.push(f.name + ' is empty or a folder, so it can\'t be sent.');
    else if (used + f.size > room) refused.push(f.name + ' is ' + size(f.size) + '. This link has room for ' + size(Math.max(0, room - used)) + '.');
    else { staged.push(f); used += f.size; }
  }
  $('refused').textContent = refused.join(' ');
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
  const at = (n) => { job.bar.value = n / file.size; job.state.textContent = size(Math.min(n, file.size)) + ' of ' + size(file.size); };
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

function draw(job) {
  const { file, text } = job;
  job.state = make('small', { textContent: file ? size(file.size) : '' });
  job.bar = make('progress', { max: 1, value: 0, ariaLabel: 'Sending ' + (file ? file.name : 'note') });
  const card = make('div', { className: 'card' });
  if (file) {
    const tile = make('span', { className: 'tile' }, icon(/^(image|audio|video)/.exec(file.type)?.[0] ?? 'file'));
    card.append(make('div', { className: 'file' }, tile, make('span', {}, make('b', { textContent: file.name }), job.state, job.bar)));
  }
  if (text) card.append(make('div', { className: 'text' }, make('p', {}, ...linkify(text))));
  job.meta = make('div', { className: 'meta' });
  job.article = make('article', {}, card, job.meta);
  $('sending').append(job.article);
}
function button(label, act, className = '') {
  const b = make('button', { type: 'button', textContent: label, className });
  b.onclick = act;
  return b;
}
const meta = (job, t, ...more) => job.meta.replaceChildren(make('span', { textContent: t }), ...more);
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
    job.article.classList.add('failed');
    job.bar.remove();
    const again = e.status !== 403 && e.status !== 404 && e.status !== 410 && e.status !== 413;
    const copy = button('Copy');
    copy.dataset.do = 'copy';
    const follow = atEnd();
    meta(job, 'Not sent. ' + (e.status === 404 ? 'This link has stopped working.' : e.message),
      ...(again ? [button('Try again', () => queue(job), 'retry')] : []), ...(job.text ? [copy] : []), button('Remove', () => remove(job)));
    if (follow) toEnd();
    say('Not sent. ' + e.message);
    return e.status === 404 || e.status === 410 ? end(e) : budget(false);
  }
  active.delete(job);
  job.upload = null;
  job.bar.remove();
  if (job.file) job.state.textContent = size(job.file.size);
  meta(job, 'Sent ' + new Date().toLocaleTimeString([], { hour: 'numeric', minute: '2-digit' }));
  say('Sent');
  if (canRead) {
    try {
      const article = await part({ item: item.id });
      const follow = atEnd();
      place(article);
      job.article.remove();
      tidy();
      if (follow) toEnd();
    } catch {}
  }
  budget(true);
}
function queue(job) {
  if (job.article) {
    job.article.classList.remove('failed');
    if (job.file) job.state.after(job.bar);
  } else draw(job);
  active.add(job);
  meta(job, 'Sending', button('Cancel', () => remove(job)));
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
  if (e.ctrlKey || e.metaKey || !matchMedia('(pointer:coarse)').matches) { e.preventDefault(); submit(); }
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
if (!matchMedia('(pointer:coarse)').matches) field.focus({ preventScroll: true });
ready();
`);
