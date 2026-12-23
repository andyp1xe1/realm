// The style of the items themselves, and of the viewer photos and videos open in.
import { compact } from "./compact.ts";

export const LOOK = compact(`
article{width:100%;scroll-margin:72px;animation:arrive .2s}
.card{position:relative;width:fit-content;min-width:88px;max-width:min(560px,100%);border-radius:18px;background:var(--card)}
.card:has(.row,.frame){width:min(100%,380px)}
.card.media{--r:1.3333;width:min(100%,380px,420px*var(--r));overflow:hidden}
@media (pointer:coarse){article{-webkit-touch-callout:none;-webkit-user-select:none;user-select:none}}

.tools{display:flex;align-self:start}
.card:not(:has(.row))>.tools{position:absolute;z-index:1;top:0;right:0}
.card.media>.tools{padding:4px}
.tools button{position:relative;display:grid;place-items:center;width:40px;height:40px;border-radius:50%;color:var(--mute)}
.tools button::after{content:"";position:absolute;inset:-2px}
.tools button:hover{color:var(--text)}
.tools svg{width:20px;height:20px}
.media .tools button{color:#fff}
.media .tools button::before{content:"";position:absolute;z-index:-1;inset:3px;border-radius:50%;background:#0009}
.media .tools button:hover::before{background:#000c}
@media (hover:hover) and (pointer:fine){
.dots:only-child{opacity:0}
.card:hover .dots,.dots:focus-visible{opacity:1}
.card:not(:has(.row),.media) .tools{border-radius:18px;background:var(--card)}
.card:not(:has(.row),.media) .tools:not(:hover,:focus-within){background:none}
}
@media (hover:none),(pointer:coarse){.text:not(.row~.text,.frame~*)::before{content:"";float:right;width:26px;height:22px}}

.text{padding:9px 14px 8px;white-space:pre-wrap;overflow-wrap:anywhere}
.text p{display:inline}
.text::after{content:"";display:block;clear:both}
.row~.text{padding-top:0}
.long p{display:block;max-height:528px;overflow:hidden}
.whole p{max-height:none}
.more{display:block;min-height:40px;padding-right:24px;color:var(--a);font-weight:500}
.site{display:block;margin-right:24px;color:var(--text);font-weight:600;text-decoration:none}
time,.at{color:var(--mute);font-size:12px;line-height:16px;white-space:nowrap}
.text>time,.text>.at{float:right;margin:4px 0 2px 12px}
.at svg{width:14px;height:14px}

.round{position:relative;display:grid;place-items:center;flex:none;width:48px;height:48px;border-radius:50%;background:var(--fill);color:var(--on-a);text-decoration:none}
.round:hover{filter:brightness(1.1)}
.round:disabled{cursor:default;filter:none}
.ring{position:absolute;inset:0;width:100%;height:100%;fill:none;stroke:currentColor;stroke-width:3;stroke-linecap:round;rotate:-90deg}
.ring circle{stroke-dasharray:4 100;transition:stroke-dasharray .2s}
.busy .ring{animation:turn 2s linear infinite}
@keyframes turn{from{rotate:-90deg}to{rotate:270deg}}
.failed .round{background:var(--tile);color:var(--on-tile)}
.mark{display:grid;place-items:center;width:44px;height:44px;margin:-14px -4px -14px -14px;color:var(--a)}
.mark svg{width:20px;height:20px}
.row{display:grid;grid-template:minmax(6px,auto) auto auto/48px minmax(0,1fr) auto;column-gap:12px;align-items:center;padding:4px 4px 10px 10px}
.row:has(>.tile:not(.busy)){cursor:pointer}
.row>.round{grid-area:2/1}
.row>.tools{grid-area:1/3/-1}
.row>b{grid-area:1/2;overflow:hidden;padding-top:6px;font-weight:500;line-height:22px;text-overflow:ellipsis;white-space:nowrap}
.row>.seek{grid-area:2/2}
.row>.details{grid-area:3/2/auto/-1;padding-right:10px}
.file>.round{grid-row:2/4}
.file>b{grid-row:2;align-self:end;padding:0}
.file>.details{align-self:start}
.details{display:flex;justify-content:space-between;gap:12px;min-height:16px;color:var(--mute);font-size:13px;line-height:16px;font-variant-numeric:tabular-nums}
.seek{position:relative;height:28px}
.seek::before{content:"";position:absolute;inset:13px 0 auto;height:3px;border-radius:2px;background:var(--wave)}
.seek.ready::before{display:none}
.wave{height:28px;cursor:pointer}
.seek input{position:absolute;inset:0;width:100%;height:100%;margin:0;opacity:0;pointer-events:none}
.seek:has(input:focus-visible){outline:2px solid var(--a);outline-offset:3px;border-radius:6px}

.tile{background:#5d5d6b;color:#fff;font-size:13px;font-weight:700;letter-spacing:.02em}
.tile.pdf{background:#c5303c}
.tile.archive{background:#9a5b00}
.tile.sheet{background:#1e7a45}
.tile.code{background:#2f62c9}
.tile.slides{background:#b5472a}
.tile.doc{background:#4a5f7d}
.tile i{position:absolute;right:-3px;bottom:-3px;display:grid;place-items:center;width:20px;height:20px;border-radius:50%;background:var(--card);color:var(--text)}
.tile i svg{width:14px;height:14px}

.frame{position:relative;display:grid;place-items:center;width:100%;aspect-ratio:var(--r);background:var(--card2);color:#fff;text-decoration:none;overflow:hidden}
.frame :is(img,video){position:absolute;inset:0;width:100%;height:100%;object-fit:cover;transition:opacity .2s}
.js .frame:not(.ready) :is(img,video){opacity:0}
.frame .round{width:54px;height:54px;background:#0009;color:#fff}
.frame .round svg:not(.ring){width:30px;height:30px}
.failed .frame .round{background:#0009;color:#fff}
.frame:hover .round{background:#000b}
.frame.small img{object-fit:scale-down}
.rolling .round{display:none}
.frame .pill,.media>.pill{position:absolute;padding:0 8px;border-radius:11px;background:#0009;color:#fff;font-size:12px;font-weight:500;line-height:20px;pointer-events:none;font-variant-numeric:tabular-nums}
.frame .length{top:9px;left:9px}
.frame .length:empty{display:none}
.media>.pill{right:9px;bottom:9px}

.edit{display:block;width:min(560px,calc(100vw - 20px))}
.edit textarea{display:block;width:100%;min-height:88px;padding:11px 14px;resize:vertical;border:0;border-radius:18px;background:var(--card);color:inherit;font:inherit}
.edit div{display:flex;gap:8px;padding:8px 0}
.edit .save{background:var(--fill);color:var(--on-a)}

.one #list{align-items:center;justify-content:safe center;flex:1}
.one .card.media{width:min(100%,700px,72vh*var(--r))}
.one article{display:grid;justify-items:center}
.one .text{font-size:18px;line-height:27px}
.ended :is([data-do=share],.tile i,.waits .round){display:none}
.ended :is([data-do=get],[data-do=load]){pointer-events:none}

.pswp{--pswp-icon-color:#fff;--pswp-icon-color-secondary:#0000;-webkit-touch-callout:none}
.pswp .pswp__icn{inset:0;width:24px;height:24px;margin:auto;position:absolute;fill:#fff}
.pswp__top-bar{align-items:center;height:calc(56px + env(safe-area-inset-top));padding:env(safe-area-inset-top) 4px 0;background:linear-gradient(#000a,#0000)}
.pswp__button--back,.pswp__button--share,.pswp__button--save,.pswp__button--more{width:48px;height:48px;margin:0;opacity:1}
.pswp__title{flex:1;min-width:0;margin-left:4px;color:#fff;text-shadow:0 1px 2px #000}
.pswp__title b,.pswp__title small{display:block;overflow:hidden;font-size:15px;line-height:20px;font-weight:600;text-overflow:ellipsis;white-space:nowrap}
.pswp__title small{font-size:13px;line-height:17px;font-weight:400}
.pswp__caption{position:absolute;right:0;bottom:0;left:0;max-height:30%;padding:20px 20px calc(18px + env(safe-area-inset-bottom));overflow:auto;background:linear-gradient(#0000,#000b);color:#fff;text-align:center;white-space:pre-wrap;transition:opacity .3s;opacity:0}
.pswp--ui-visible .pswp__caption{opacity:1}
.pswp:has(.pswp__item[aria-hidden=false] .film) .pswp__caption{bottom:56px;background:none;text-shadow:0 1px 3px #000}
.film{width:100%;height:100%;background:#000;--media-primary-color:#fff;--media-secondary-color:#0000;--media-text-color:#fff;--media-control-hover-background:#fff2;--media-range-track-height:4px;--media-range-track-border-radius:2px;--media-range-bar-color:var(--fill);--media-range-thumb-background:#fff;--media-font-size:14px;--media-control-height:28px;--media-focus-box-shadow:inset 0 0 0 2px #fff}
.film video{width:100%;height:100%;object-fit:contain}
.film media-control-bar{width:100%;padding:0 6px env(safe-area-inset-bottom);background:linear-gradient(#0000,#000b)}
.film media-time-range{flex:1}
.film::part(centered){display:grid;place-content:center;place-items:center}
.film>[slot=centered-chrome]{grid-area:1/1}
.film media-play-button{--media-button-icon-width:44px;--media-button-icon-height:44px;padding:16px;border-radius:50%;background:#0008}
`);
