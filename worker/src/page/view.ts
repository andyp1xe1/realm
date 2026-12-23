// The viewer for photos and videos: PhotoSwipe, with media-chrome's controls on the videos.
import { compact } from "./compact.ts";

export const VIEW = compact(String.raw`
let pswp = null, dressed = false;
const closeViewer = () => pswp?.close();
const glyph = (name) => '<svg aria-hidden="true" class="pswp__icn"><use href="#i-' + name + '"/></svg>';

function slide(frame) {
  const article = frame.closest('article'), film = article.dataset.kind === 'video';
  const media = frame.querySelector('img,video'), known = looks[article.dataset.id];
  const w = media.naturalWidth || media.videoWidth || known?.w || 1600, h = media.naturalHeight || media.videoHeight || known?.h || 1200;
  if (film) return { type: 'film', width: innerWidth, height: innerHeight, frame, article };
  return { src: sourceOf(article), msrc: media.currentSrc || undefined, width: w, height: h, alt: article.dataset.called, element: frame, frame, article };
}
function cinema(article) {
  const film = make('video', { src: sourceOf(article), playsInline: true, preload: 'metadata' });
  film.slot = 'media';
  const c = (tag, set = {}, ...kids) => {
    const e = document.createElement(tag);
    for (const [k, v] of Object.entries(set)) e.setAttribute(k, v);
    e.append(...kids);
    return e;
  };
  const quiet = { notooltip: '' };
  const bar = c('media-control-bar', {}, c('media-time-display', { 'aria-hidden': 'true' }), c('media-time-range'), c('media-duration-display'),
    c('media-mute-button', quiet), c('media-fullscreen-button', quiet));
  const box = c('media-controller', { class: 'film', autohide: '3', hotkeys: 'noarrowleft noarrowright', gesturesdisabled: '' }, film,
    c('media-loading-indicator', { slot: 'centered-chrome', noautohide: '' }), c('media-play-button', { slot: 'centered-chrome', ...quiet }), bar);
  for (const e of [bar, box.querySelector('media-play-button')])
    for (const type of ['pointerdown', 'touchstart', 'mousedown', 'click']) e.addEventListener(type, (ev) => ev.stopPropagation());
  return box;
}

async function view(frame) {
  if (pswp) return;
  const frames = all('#list .frame[data-do=view]');
  const films = frames.some((f) => f.querySelector('video'));
  let photo;
  try { [photo] = await Promise.all([lib('photo'), films && lib('film')]); } catch { return toast(PROBLEMS[0]); }
  if (pswp || !frame.isConnected) return;
  if (!dressed) {
    const sheet = new CSSStyleSheet();
    sheet.replaceSync(photo.css);
    document.adoptedStyleSheets = [sheet, ...document.adoptedStyleSheets];
    dressed = true;
  }
  const film = !!frame.querySelector('video'), p = pswp = new photo.PhotoSwipe({
    dataSource: frames.map(slide), index: frames.indexOf(frame), bgOpacity: 1, loop: false, counter: false, zoom: false, close: false,
    showHideAnimationType: calm ? 'none' : film ? 'fade' : 'zoom', returnFocus: false, wheelToZoom: true, bgClickAction: 'close',
    imageClickAction: 'zoom', tapAction: 'toggle-controls', doubleTapAction: 'zoom', arrowPrevTitle: 'Previous', arrowNextTitle: 'Next', errorMsg: "Can't show this",
  });
  const article = () => p.currSlide?.data.article ?? frame.closest('article');
  p.on('uiRegister', () => {
    const add = (name, order, label, onClick) => p.ui.registerElement({ name, order, isButton: true, title: label, ariaLabel: label, html: glyph({ back: 'back', share: 'share', save: 'down', more: 'dots' }[name]), onClick });
    add('back', 1, 'Back', () => p.close());
    p.ui.registerElement({
      name: 'title', order: 2,
      onInit: (e) => {
        const name = make('b', {}), date = make('small', {});
        e.append(name, date);
        p.on('change', () => {
          const a = article(), when = new Date(a.querySelector('time').dateTime);
          const given = a.dataset.name === a.dataset.called;
          name.textContent = given ? a.dataset.name : day(when);
          date.textContent = (given ? day(when) + ' ' : '') + hour(when);
        });
      },
    });
    add('share', 10, 'Share', (e, b) => share(article(), b));
    add('save', 11, 'Download', () => download(article()));
    add('more', 12, 'More', (e, b) => open(article(), spot(b), b));
    p.ui.registerElement({
      name: 'caption', appendTo: 'root',
      onInit: (e) => p.on('change', () => { const t = textOf(article()); e.textContent = t; e.hidden = !t; }),
    });
  });
  p.addFilter('isContentZoomable', (can, content) => content.type !== 'film' && can);
  p.addFilter('useContentPlaceholder', (use, content) => content.type !== 'film' && use);
  p.on('contentLoad', (e) => {
    const { content } = e;
    if (content.type !== 'film') return;
    e.preventDefault();
    content.element = cinema(content.data.article);
    content.element.inert = true;
    content.onLoaded();
  });
  p.on('contentActivate', ({ content }) => { if (content.type === 'film') { hush(); content.element.inert = false; content.element.querySelector('video').play().catch(() => {}); } });
  p.on('contentDeactivate', ({ content }) => { if (content.type !== 'film') return; content.element.inert = true; content.element.querySelector('video').pause(); });
  p.on('contentRemove', ({ content }) => { if (content.type === 'film') content.element.querySelector('video').pause(); });
  p.on('loadComplete', ({ content, slide: s }) => {
    const { naturalWidth: w, naturalHeight: h } = content.element ?? {};
    if (!w || !s || (content.width === w && content.height === h)) return;
    learn(content.data.article.dataset.id, { w, h });
    Object.assign(content.data, { width: w, height: h });
    Object.assign(content, { width: w, height: h });
    Object.assign(s, { width: w, height: h });
    s.resize();
  });
  p.on('beforeResize', () => { for (const d of p.options.dataSource) if (d.type === 'film') Object.assign(d, { width: innerWidth, height: innerHeight }); });
  p.on('keydown', (e) => {
    if (menu.open || $('confirm')?.open) return e.preventDefault();
    const film = p.currSlide?.content.element?.querySelector?.('video');
    if (film && e.originalEvent.key === ' ' && !e.originalEvent.target.closest('button,media-controller')) { e.originalEvent.preventDefault(); if (film.paused) film.play(); else film.pause(); }
  });
  p.on('change', () => { shown = p.currSlide.data.frame; });
  const back = window.CloseWatcher && touch ? new CloseWatcher() : null;
  if (back) back.onclose = () => p.close();
  p.on('close', () => { if (document.fullscreenElement) document.exitFullscreen(); });
  p.on('destroy', () => {
    const last = shown;
    pswp = shown = null;
    back?.destroy();
    last?.scrollIntoView({ block: 'nearest' });
    last?.focus({ preventScroll: true });
    roll();
  });
  shown = frame;
  roll();
  p.init();
}
actions.view = (frame) => view(frame);
`);
