// An item's menu, opened by its button, a long press or a right click, and what it does: sharing, copying, downloading and opening.
import { compact } from "./compact.ts";

export const MENU = compact(String.raw`
const menu = $('menu'), SHARE_LIMIT = 25 * 1024 * 1024;
let opener = null, shown = null;

function popup({ title, about, entries, at, from }) {
  opener = from ?? document.activeElement;
  $('mname').textContent = title;
  $('mabout').textContent = about ?? '';
  $('mlist').replaceChildren(...entries.map(({ icon: name, label, act, href, danger }) => {
    const e = make(href ? 'a' : 'button', href ? { href, target: '_blank', rel: 'noreferrer' } : { type: 'button' }, icon(name), label);
    e.setAttribute('role', 'menuitem');
    e.tabIndex = -1;
    if (danger) e.className = 'danger';
    e.onclick = () => { menu.close(); act?.(); };
    return e;
  }));
  const sheet = touch || innerWidth < 560;
  menu.classList.toggle('sheet', sheet);
  menu.style.left = menu.style.top = '';
  if (menu.open) menu.close();
  menu.showModal();
  if (!sheet) {
    const w = menu.offsetWidth, h = menu.offsetHeight;
    menu.style.left = Math.max(8, Math.min(at.x, innerWidth - w - 8)) + 'px';
    menu.style.top = Math.max(8, at.y + h > innerHeight - 8 ? at.y - h : at.y) + 'px';
  }
  $('mlist').firstElementChild?.focus();
}
menu.onclick = (e) => { if (e.target === menu) menu.close(); };
menu.onclose = () => { if (document.activeElement === body || menu.contains(document.activeElement)) opener?.focus?.({ preventScroll: true }); };
menu.onkeydown = (e) => {
  const list = [...$('mlist').children], at = list.indexOf(document.activeElement);
  const to = { ArrowDown: at + 1, ArrowUp: at - 1, Home: 0, End: list.length - 1 }[e.key];
  if (to !== undefined) { e.preventDefault(); list.at(to % list.length).focus(); }
  if (e.key === 'Tab') { e.preventDefault(); menu.close(); }
};

const textOf = (article) => article.querySelector('.text p')?.textContent ?? '';
async function copy(text) {
  try { await navigator.clipboard.writeText(text); } catch {
    const t = make('textarea', { value: text });
    body.append(t);
    t.select();
    const ok = document.execCommand('copy');
    t.remove();
    if (!ok) return toast("Can't copy");
  }
  toast('Copied');
}
async function copyPhoto(article) {
  const png = async () => {
    const img = new Image();
    img.src = sourceOf(article);
    await img.decode();
    const c = make('canvas', { width: img.naturalWidth, height: img.naturalHeight });
    c.getContext('2d').drawImage(img, 0, 0);
    return new Promise((ok) => c.toBlob(ok, 'image/png'));
  };
  try { await navigator.clipboard.write([new ClipboardItem({ 'image/png': png() })]); toast('Copied'); } catch { toast("Can't copy"); }
}
function canSend(article) {
  const { name, mime, size: n } = article.dataset;
  try { return +n <= SHARE_LIMIT && !!navigator.canShare?.({ files: [new File(['x'], name, { type: mime })] }); } catch { return false; }
}
async function send(file) {
  try { await navigator.share({ files: [file] }); } catch (e) {
    if (e.name === 'NotAllowedError') return false;
    if (e.name !== 'AbortError') toast("Can't share this");
  }
  return true;
}
async function share(article, button, at) {
  const { name, called, kind } = article.dataset;
  if (!name) return void navigator.share({ text: textOf(article) }).catch(() => {});
  if (article.stop) return article.stop.abort();
  const place = at ?? spot(button);
  if (canSend(article)) {
    button?.classList.add('working');
    try {
      const it = await grab(article);
      if (it && !(await send(it.file))) popup({ title: called, entries: [{ icon: 'share', label: 'Share', act: () => send(it.file) }], at: place, from: button });
    } catch (e) { tell(e); }
    button?.classList.remove('working');
    return;
  }
  const entries = [];
  if (kind === 'image' && window.ClipboardItem) entries.push({ icon: 'copy', label: 'Copy photo', act: () => copyPhoto(article) });
  entries.push({ icon: 'down', label: 'Download', act: () => download(article) });
  const open = !('counted' in article.dataset) && !('write' in body.dataset) && !ended;
  if (open) entries.push({ icon: 'link', label: isOne ? 'Copy link' : 'Copy link to this whole page', act: () => copy(base) });
  popup({ title: called, entries, at: place, from: button });
}

function choices(article, at, button) {
  const d = article.dataset, has = kept.has(d.id), reach = !ended || has, text = textOf(article), list = [];
  const picked = getSelection();
  if (article.job) return jobChoices(article.job);
  if (d.name ? reach && (!('counted' in d) || has) : text && navigator.share) list.push({ icon: 'share', label: 'Share', act: () => share(article, button, at) });
  if (!picked.isCollapsed && article.contains(picked.anchorNode)) { const t = String(picked); list.push({ icon: 'copy', label: 'Copy selection', act: () => copy(t) }); }
  if (text) list.push({ icon: 'copy', label: d.name ? 'Copy caption' : 'Copy', act: () => copy(text) });
  if (d.name && reach) list.push({ icon: 'down', label: 'Download', act: () => download(article) });
  const url = d.kind === 'link' && article.querySelector('.text p a')?.href;
  if (url || ('opens' in d && d.kind === 'file' && !ended)) list.push({ icon: 'open', label: 'Open in new tab', href: url || rawOf(article) });
  if ('edits' in d && !ended) {
    list.push({ icon: 'edit', label: !d.name ? 'Edit' : text ? 'Edit caption' : 'Add caption', act: () => { closeViewer(); edit(article); } });
    list.push({ icon: 'trash', label: 'Delete', danger: true, act: () => erase(article) });
  }
  return list;
}
const spot = (e) => { const r = (e ?? body).getBoundingClientRect(); return { x: r.right - 220, y: r.bottom + 4 }; };
function open(article, at, button) {
  const d = article.dataset, when = article.querySelector('time'), entries = choices(article, at, button);
  if (!entries.length) return;
  const facts = [d.name && size(+d.size), when && day(new Date(when.dateTime)) + ' ' + hour(new Date(when.dateTime)), d.from];
  popup({ title: d.name || d.called.replace(/^./, (c) => c.toUpperCase()), about: facts.filter(Boolean).join(' · '), entries, at, from: button ?? article.querySelector('.dots') });
}
actions.menu = (b) => open(b.closest('article'), spot(b), b);
actions.share = (b) => share(b.closest('article'), b);

const pressed = (e) => e.target.closest('.card')?.closest('article') ?? (e.target.closest('.pswp') && !e.target.closest('button,media-control-bar') ? shown?.closest('article') : null);
addEventListener('contextmenu', (e) => {
  const article = pressed(e);
  if (!article || e.target.closest('input,textarea') || (e.shiftKey && e.button === 2)) return;
  e.preventDefault();
  if (touch || menu.open) return;
  const at = e.clientX || e.clientY ? { x: e.clientX, y: e.clientY } : spot(article.querySelector('.dots'));
  open(article, at);
});
let hold, held = false, from;
addEventListener('pointerdown', (e) => {
  held = false;
  clearTimeout(hold);
  if (e.pointerType === 'mouse' || !e.isPrimary || menu.open) return;
  const article = pressed(e);
  if (!article || e.target.closest('input,textarea')) return;
  from = e;
  hold = setTimeout(() => { held = true; open(article, { x: from.clientX, y: from.clientY }); }, 450);
}, true);
addEventListener('pointermove', (e) => { if (from && Math.hypot(e.clientX - from.clientX, e.clientY - from.clientY) > 10) clearTimeout(hold); }, true);
for (const over of ['pointerup', 'pointercancel', 'scroll']) addEventListener(over, () => clearTimeout(hold), true);
addEventListener('click', (e) => { if (held) { held = false; e.preventDefault(); e.stopPropagation(); } }, true);
`);
