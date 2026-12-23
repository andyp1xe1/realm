// The script of links that can change things: editing a note or caption in place, and deleting.
import { compact } from "./compact.ts";

export const EDIT = compact(String.raw`
actions.edit = (button) => {
  const article = button.closest('article');
  const p = article.querySelector('.text p'), had = p ? p.textContent : '', isNote = !article.dataset.name;
  const text = make('textarea', { value: had, ariaLabel: isNote ? 'Edit this note' : 'Caption of ' + article.dataset.name });
  const save = make('button', { type: 'submit', className: 'save', textContent: 'Save' });
  const cancel = make('button', { type: 'button', textContent: 'Cancel' });
  const trouble = make('p', { className: 'oops' });
  trouble.setAttribute('role', 'alert');
  const edit = make('form', { className: 'edit' }, text, make('div', {}, save, cancel), trouble);
  const close = () => { edit.replaceWith(article); button.focus(); };
  cancel.onclick = close;
  text.onkeydown = (e) => {
    if (e.key === 'Escape') close();
    if (e.key === 'Enter' && (e.ctrlKey || e.metaKey)) { e.preventDefault(); edit.requestSubmit(); }
  };
  edit.onsubmit = async (e) => {
    e.preventDefault();
    if (isNote && !text.value.trim()) { trouble.textContent = "A note can't be empty. Delete it instead."; return; }
    save.disabled = true;
    try {
      const url = base + '/items/' + article.dataset.id;
      await ask(url, { method: 'PATCH', headers: { 'content-type': 'application/json' }, body: JSON.stringify({ text: text.value }) });
      const fresh = await part({ item: article.dataset.id });
      edit.replaceWith(fresh);
      tidy();
      fresh.querySelector('[data-do=edit]').focus();
      say('Saved');
    } catch (e) {
      trouble.textContent = 'Not saved. ' + e.message;
      save.disabled = false;
    }
  };
  article.replaceWith(edit);
  text.focus();
};
actions.delete = (button) => {
  const article = button.closest('article'), dialog = $('confirm');
  const text = article.querySelector('.text p')?.textContent || '';
  $('cwhat').textContent = article.dataset.name || (text.length > 120 ? text.slice(0, 120).trimEnd() + ' (and more)' : text);
  dialog.returnValue = '';
  dialog.onclose = async () => {
    if (dialog.returnValue !== 'yes') return button.focus();
    try {
      await ask(base + '/items/' + article.dataset.id, { method: 'DELETE' });
    } catch (e) {
      if (e.status !== 404) return oops(article, 'Not deleted. ' + e.message);
    }
    const next = article.nextElementSibling || article.previousElementSibling;
    article.remove();
    tidy();
    say('Deleted');
    if (document.querySelector('#list>article')) next?.querySelector?.('button,a')?.focus({ preventScroll: true });
    else show({});
  };
  dialog.showModal();
};
`);
