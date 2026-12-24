// The script of links that can change things: editing a note or caption in place, and deleting.
import { compact } from "./compact.ts";

export const EDIT = compact(String.raw`
function edit(article) {
  const p = article.querySelector('.text p'), had = p ? p.textContent : '', isNote = !article.dataset.name;
  const text = make('textarea', { value: had, ariaLabel: isNote ? 'Note' : 'Caption', placeholder: isNote ? 'Note' : 'Caption' });
  const save = make('button', { type: 'submit', className: 'save', textContent: 'Save' });
  const cancel = make('button', { type: 'button', textContent: 'Cancel' });
  const form = make('form', { className: 'edit' }, text, make('div', {}, save, cancel));
  const close = () => { if (isNote) form.replaceWith(article); else form.remove(); article.querySelector('.dots').focus(); };
  cancel.onclick = close;
  text.onkeydown = (e) => {
    if (e.key === 'Escape') close();
    if (e.key === 'Enter' && (e.ctrlKey || e.metaKey)) { e.preventDefault(); form.requestSubmit(); }
  };
  form.onsubmit = async (e) => {
    e.preventDefault();
    if (isNote && !text.value.trim()) return text.focus();
    save.disabled = true;
    try {
      const url = base + '/items/' + article.dataset.id;
      await ask(url, { method: 'PATCH', headers: { 'content-type': 'application/json' }, body: JSON.stringify({ text: text.value }) });
      const fresh = await part({ item: article.dataset.id });
      form.replaceWith(fresh);
      article.wave?.destroy();
      article.remove();
      tidy();
      fresh.querySelector('.dots').focus();
      say('Saved');
    } catch (e) {
      tell(e);
      save.disabled = false;
    }
  };
  if (isNote) article.replaceWith(form); else article.after(form);
  form.scrollIntoView({ block: 'center' });
  text.focus({ preventScroll: true });
}
function erase(article) {
  const dialog = $('confirm'), { name, called } = article.dataset;
  $('ctitle').textContent = 'Delete ' + (name === called ? '“' + name + '”' : 'this ' + called) + '?';
  dialog.returnValue = '';
  dialog.onclose = async () => {
    if (dialog.returnValue !== 'yes') return article.querySelector('.dots').focus();
    try {
      await ask(base + '/items/' + article.dataset.id, { method: 'DELETE' });
    } catch (e) {
      if (e.status !== 404) return tell(e);
    }
    closeViewer();
    const next = article.nextElementSibling || article.previousElementSibling;
    article.wave?.destroy();
    article.remove();
    tidy();
    say('Deleted');
    if (document.querySelector('#list>article')) next?.querySelector?.('.dots')?.focus({ preventScroll: true });
    else show({});
  };
  dialog.showModal();
}
`);
