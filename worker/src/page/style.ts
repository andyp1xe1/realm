// The one style sheet of every page.
import { compact } from "./compact.ts";

export const STYLE = compact(`
:root{color-scheme:dark;--bg:#0e0e11;--card:#18181d;--card2:#24242c;--line:#2a2a33;--text:#e7e7ea;--mute:#9696a3;--a:#a99aff;--fill:#9d8cff;--on-a:#0e0e11;--tile:#2a2547;--on-tile:#e4deff;--err:#ff8b94}
@media (prefers-color-scheme:light){:root{color-scheme:light;--bg:#fafafb;--card:#f0f0f4;--card2:#e4e4ea;--line:#dadae0;--text:#1b1b1f;--mute:#5f5f6a;--a:#4f3cd8;--fill:#5b48e8;--on-a:#fff;--tile:#e2ddff;--on-tile:#1e1650;--err:#b92438}}
*{box-sizing:border-box}
[hidden]{display:none!important}
html{background:var(--bg);-webkit-text-size-adjust:100%}
html:has(dialog[open]){overflow:hidden}
body{display:flex;flex-direction:column;min-height:100vh;min-height:100dvh;max-width:720px;margin:0 auto;padding:0 max(12px,env(safe-area-inset-right)) 0 max(12px,env(safe-area-inset-left));color:var(--text);font:15px/22px system-ui,-apple-system,"Segoe UI",Roboto,sans-serif}
svg{width:22px;height:22px;fill:currentColor;flex:none}
a{color:var(--a)}
button{font:inherit;color:inherit;border:0;background:none;cursor:pointer}
a,button,summary,label{-webkit-tap-highlight-color:transparent;touch-action:manipulation}
:focus-visible{outline:2px solid var(--a);outline-offset:2px}
h1,h2,p{margin:0}
h1{font-size:20px;line-height:26px;font-weight:600;overflow-wrap:anywhere}
h2{font-size:16px;font-weight:600}
.skip,#say{position:absolute;width:1px;height:1px;overflow:hidden;clip-path:inset(50%);white-space:nowrap}
.skip:focus{position:fixed;z-index:9;top:8px;left:8px;width:auto;height:auto;padding:10px 16px;clip-path:none;border-radius:20px;background:var(--fill);color:var(--on-a)}

header{position:sticky;z-index:3;top:0;display:flex;flex-wrap:wrap;align-items:flex-start;gap:0 12px;padding:calc(12px + env(safe-area-inset-top)) 4px 10px;background:var(--bg);box-shadow:0 1px var(--line)}
header>div{flex:1;min-width:0}
header:has(.find)>div{padding-right:116px}
header p{color:var(--mute);font-size:13px;line-height:18px;margin-top:2px}
header h1{display:-webkit-box;-webkit-line-clamp:2;-webkit-box-orient:vertical;overflow:hidden}
.find>summary{position:absolute;top:calc(12px + env(safe-area-inset-top));right:4px;display:flex;align-items:center;gap:8px;height:44px;padding:0 14px;border-radius:22px;background:var(--card);list-style:none;cursor:pointer;font-size:14px}
.find>summary::-webkit-details-marker{display:none}
.find>summary:hover,.chips a:hover{background:var(--card2)}
.find[open]{flex:none;width:100%;margin-top:2px}
.find[open]>summary{background:var(--tile);color:var(--on-tile)}
#find input{width:100%;height:44px;margin:8px 0;padding:0 16px;border:0;border-radius:22px;background:var(--card);color:inherit;font:inherit;font-size:16px}
.chips{display:flex;gap:6px;overflow-x:auto;scrollbar-width:none;padding:2px}
.chips a{flex:none;padding:0 14px;border-radius:20px;background:var(--card);color:var(--text);text-decoration:none;font-size:14px;line-height:40px}
.chips a[aria-current]{background:var(--tile);color:var(--on-tile)}
.pill{display:inline-block;padding:0 18px;border-radius:22px;background:var(--fill);color:var(--on-a);font-weight:500;line-height:44px;text-decoration:none}
.pill:hover,.go:hover{filter:brightness(1.1)}

main{flex:1;display:flex;flex-direction:column;padding:8px 0 16px}
[data-write].feed main{justify-content:flex-end}
#list,#sending{display:flex;flex-direction:column;align-items:flex-start;gap:4px}
#list{overflow-anchor:none}
#list:has(>.empty){flex:1}
#sending{margin-top:4px}
#older{align-self:center;margin:8px 0;background:var(--card);color:var(--text)}
#older[aria-busy]{pointer-events:none}
#older[aria-busy]::after{content:"";display:inline-block;width:12px;height:12px;margin-left:10px;border:2px solid;border-right-color:transparent;border-radius:50%;opacity:0;animation:spin .8s linear infinite,appear 0s .3s forwards}
@keyframes spin{to{transform:rotate(1turn)}}
@keyframes appear{to{opacity:1}}
@keyframes arrive{from{opacity:0}}
.day{align-self:center;margin:14px 0 6px;padding:3px 12px;border-radius:12px;background:var(--card);color:var(--mute);font-size:12px;line-height:18px;font-weight:500}
article{max-width:100%;animation:arrive .2s}
.card{position:relative;width:fit-content;max-width:min(560px,100%);border-radius:16px;background:var(--card);overflow:hidden}
.card:has(.pic,video,audio){width:420px}
.text{padding:10px 14px;white-space:pre-wrap;overflow-wrap:anywhere}
.js:not(.one) .text p{max-height:528px;overflow:hidden}
.one .text p,.js .whole p{max-height:none}
.more{display:block;min-height:44px;padding:0;color:var(--a);font-weight:500}
.file{display:flex;align-items:center;gap:12px;min-width:220px;padding:10px 14px 10px 10px}
.card:has(video,audio) .file{cursor:pointer}
.file span{min-width:0}
.file b{display:-webkit-box;-webkit-line-clamp:2;-webkit-box-orient:vertical;overflow:hidden;font-weight:400;overflow-wrap:anywhere}
.file small{color:var(--mute);font-size:12px}
.tile{display:grid;place-items:center;flex:none;width:44px;height:44px;border-radius:10px;background:var(--tile);color:var(--on-tile)}
.file+.text{padding-top:0}
.pic{display:block;position:relative;width:100%;aspect-ratio:4/3;padding:0;background:var(--card2);color:var(--mute);cursor:zoom-in}
.pic img{position:absolute;inset:0;width:100%;height:100%;object-fit:cover}
.pic.unshown{display:grid;place-content:center;padding:24px;text-align:center;overflow-wrap:anywhere;cursor:default}
video{display:block;width:100%;aspect-ratio:16/9;background:#000}
audio{display:block;width:calc(100% - 16px);height:48px;margin:0 8px 10px}
.acts{display:flex;flex-wrap:wrap;gap:8px;padding:0 10px 10px}
.acts:first-child{padding-top:10px}
.acts a{position:relative;z-index:1;padding:0 16px;border-radius:20px;background:var(--line);color:var(--text);font-size:14px;line-height:40px;font-weight:500;text-decoration:none}
.acts .main{position:static;background:var(--tile);color:var(--on-tile)}
.acts .main::after{content:"";position:absolute;inset:0;z-index:0}
.card:has(.main){cursor:pointer}
.acts a:hover,.card:has(.main):hover .main{filter:brightness(1.15)}
.acts a[aria-busy]{pointer-events:none;font-variant-numeric:tabular-nums}
.oops{padding:0 14px 10px;color:var(--err);font-size:13px;line-height:18px}
.meta{display:flex;flex-wrap:wrap;align-items:center;padding-left:8px;color:var(--mute);font-size:12px}
.meta>span{margin-right:2px}
.meta a,.meta button{min-width:44px;padding:0 9px;text-align:center;color:var(--mute);font-size:13px;line-height:32px;border-radius:16px;text-decoration:none}
.meta a:hover,.meta button:hover{background:var(--card);color:var(--text)}
@media (pointer:coarse){.meta a,.meta button{line-height:44px;padding:0 8px}.acts a,.chips a{line-height:44px}}
.empty{margin:auto;padding:48px 16px;text-align:center;color:var(--mute);align-self:center}
.empty h2{color:var(--text)}
.empty p{margin-top:12px}
@media (pointer:coarse){.mouse{display:none}}
.edit{display:block;width:min(560px,calc(100vw - 24px))}
.edit textarea{display:block;width:100%;min-height:96px;padding:10px 14px;resize:vertical;border:0;border-radius:16px;background:var(--card);color:inherit;font:inherit;font-size:16px}
.edit div{display:flex;gap:8px;padding:8px}
.edit button,dialog form button{min-height:44px;padding:0 18px;border-radius:22px;background:var(--card2)}
.edit .save{background:var(--fill);color:var(--on-a)}

#fresh{position:sticky;z-index:2;bottom:calc(84px + env(safe-area-inset-bottom));align-self:center;box-shadow:0 2px 12px #0005}
#composer{position:sticky;z-index:3;bottom:0;padding:6px 0 calc(10px + env(safe-area-inset-bottom));background:var(--bg)}
.bar{display:flex;align-items:flex-end;padding:4px;border-radius:26px;background:var(--card)}
.over .bar{outline:2px dashed var(--a)}
.icon{display:grid;place-items:center;flex:none;width:44px;height:44px;padding:0;border-radius:50%;color:var(--mute);cursor:pointer}
.icon:hover{background:var(--card2);color:var(--text)}
.icon:has(:focus-visible){outline:2px solid var(--a)}
.icon input{position:absolute;width:1px;height:1px;opacity:0}
.bar textarea{flex:1;min-width:0;height:44px;max-height:40vh;padding:11px 6px;resize:none;border:0;outline:0;background:none;color:inherit;font:inherit;font-size:16px}
.bar:has(textarea:focus-visible){box-shadow:0 0 0 1px var(--a)}
textarea::placeholder,input::placeholder{color:var(--mute);opacity:1}
.go{display:grid;place-items:center;flex:none;width:44px;height:44px;padding:0;border-radius:50%;background:var(--fill);color:var(--on-a)}
.go svg{width:18px;height:18px}
.go:disabled{background:none;color:var(--mute);cursor:default;filter:none}
#tray{display:flex;flex-wrap:wrap;gap:6px;max-height:30vh;margin:0;padding:0 0 6px;overflow:auto;list-style:none}
#tray:empty,#refused:empty{display:none}
#tray li{display:flex;align-items:center;gap:10px;max-width:100%;padding-left:14px;border-radius:22px;background:var(--card)}
#tray span{overflow:hidden;text-overflow:ellipsis;white-space:nowrap}
#tray small{color:var(--mute);white-space:nowrap}
#refused{padding:4px 14px 8px;color:var(--err);font-size:13px}
#composer noscript p{padding:8px 14px;color:var(--err)}
progress{display:block;width:100%;height:4px;margin-top:6px;border:0;border-radius:2px;background:var(--card2);appearance:none;overflow:hidden}
progress::-webkit-progress-bar{background:var(--card2)}
progress::-webkit-progress-value{background:var(--fill)}
progress::-moz-progress-bar{background:var(--fill)}
.failed .meta>span{color:var(--err)}
.meta .retry{color:var(--a);font-weight:500}

dialog{border:0;color:var(--text);background:var(--card)}
#confirm{width:min(400px,calc(100vw - 32px));padding:20px;border-radius:22px}
#confirm p{margin:8px 0 20px;color:var(--mute);overflow-wrap:anywhere}
#confirm form{display:flex;justify-content:flex-end;gap:8px}
dialog form .danger{background:var(--err);color:var(--bg)}
dialog::backdrop{background:#000a}
#viewer{width:100vw;height:100vh;height:100dvh;max-width:none;max-height:none;padding:0;background:#000;color:#fff;overflow:hidden}
#viewer[open]{display:flex;flex-direction:column}
.vbar{display:flex;align-items:center;gap:4px;padding:calc(6px + env(safe-area-inset-top)) max(6px,env(safe-area-inset-right)) 6px max(16px,env(safe-area-inset-left))}
.vbar b{flex:1;min-width:0;font-weight:500;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}
.vbar a,#vzoom{padding:0 12px;border-radius:22px;color:#fff;line-height:44px;text-decoration:none;white-space:nowrap}
#viewer .icon{color:#fff}
.vbar a:hover,#vzoom:hover,#viewer .icon:hover{background:#fff3}
.stage{flex:1;min-height:0;display:flex;overflow:auto}
.stage img{margin:auto;max-width:100%;max-height:100%;object-fit:contain;cursor:zoom-in}
.full .stage img{max-width:none;max-height:none;cursor:zoom-out}
#vprev,#vnext{position:absolute;top:50%;margin-top:-22px;background:#0009}
#vprev{left:max(8px,env(safe-area-inset-left))}
#vnext{right:max(8px,env(safe-area-inset-right))}

.one #list{align-items:stretch;gap:8px}
.one .card,.one .card:has(.pic,video,audio){width:100%;max-width:none}
.one .pic{display:grid;place-items:center;aspect-ratio:auto;min-height:240px}
.one .pic img{position:static;height:auto;max-height:70vh;object-fit:contain}
.one .text{font-size:17px;line-height:26px;padding:16px 18px}
.one .file+.text{padding:4px 14px 14px}
.one .meta{gap:8px;margin-top:4px}
.one .meta a,.one .meta button,.one .acts a{padding:0 18px;border-radius:22px;background:var(--fill);color:var(--on-a);font-size:15px;line-height:44px;font-weight:500}
.one .acts a:not(.main){background:var(--card2);color:var(--text)}
.one .meta>span{flex:1}
.one main{padding-top:16px}

header #trouble{color:var(--text)}
.ended :is(#composer,#fresh,#older,.find,.acts,[data-do=edit],[data-do=delete],a[data-do=download]:not([download])){display:none}
@media (scripting:none){.bar,.meta button{display:none}}

.notice{justify-content:center;gap:12px;max-width:480px;margin:0 auto;padding:32px 8px}
.notice h1{font-size:24px;line-height:30px}
.notice p{color:var(--mute);font-size:16px;line-height:24px}
.notice b{color:var(--text);font-weight:600}
.notice a{align-self:flex-start}
code{overflow-wrap:anywhere}
@media (max-width:420px){.find>summary span{position:absolute;clip-path:inset(50%)}.find>summary{padding:0 11px}header:has(.find)>div{padding-right:56px}.file{min-width:0}}
@media (max-height:480px){header{position:static}}
@media (prefers-reduced-motion:reduce){*{animation:none!important}}
`);
