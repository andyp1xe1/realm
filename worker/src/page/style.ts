// The style of the page around the items: colours, header, composer, menu and notices.
import { compact } from "./compact.ts";
import { LOOK } from "./look.ts";

export const STYLE =
  compact(`
:root{color-scheme:dark;--bg:#0e0e11;--card:#1b1b21;--card2:#26262e;--line:#2a2a33;--text:#ececef;--mute:#9a9aa7;--a:#a99aff;--fill:#9d8cff;--on-a:#0e0e11;--tile:#2a2547;--on-tile:#e4deff;--wave:#5a5a69;--err:#ff8b94;--sheet:#1f1f26}
@media (prefers-color-scheme:light){:root{color-scheme:light;--bg:#fafafb;--card:#efeff3;--card2:#e2e2e9;--line:#dcdce2;--text:#1b1b1f;--mute:#5f5f6a;--a:#4f3cd8;--fill:#5b48e8;--on-a:#fff;--tile:#e2ddff;--on-tile:#1e1650;--wave:#aeaebb;--err:#b92438;--sheet:#fff}}
*{box-sizing:border-box}
[hidden]{display:none!important}
html{background:var(--bg);-webkit-text-size-adjust:100%}
html:has(dialog[open],.pswp){overflow:hidden}
body{display:flex;flex-direction:column;min-height:100vh;min-height:100dvh;max-width:720px;margin:0 auto;padding:0 max(10px,env(safe-area-inset-right)) 0 max(10px,env(safe-area-inset-left));color:var(--text);font:16px/22px system-ui,-apple-system,"Segoe UI",Roboto,sans-serif}
svg{display:block;width:24px;height:24px;fill:currentColor;flex:none}
a{color:var(--a);text-decoration-thickness:1px;text-underline-offset:3px}
button{font:inherit;color:inherit;border:0;background:none;padding:0;cursor:pointer}
a,button,summary,label{-webkit-tap-highlight-color:transparent;touch-action:manipulation}
:focus-visible{outline:2px solid var(--a);outline-offset:2px}
h1,h2,p{margin:0}
.skip,#say{position:absolute;width:1px;height:1px;overflow:hidden;clip-path:inset(50%);white-space:nowrap}
.skip:focus{position:fixed;z-index:9;top:8px;left:8px;width:auto;height:auto;padding:10px 16px;clip-path:none;border-radius:20px;background:var(--fill);color:var(--on-a)}
.icon{display:grid;place-items:center;flex:none;width:44px;height:44px;border-radius:50%;color:var(--mute);cursor:pointer}
.icon:hover{background:var(--card2);color:var(--text)}
.pill{display:inline-block;padding:0 22px;border-radius:22px;background:var(--fill);color:var(--on-a);font-weight:500;line-height:44px;text-decoration:none}

header{position:sticky;z-index:3;top:0;padding:calc(9px + env(safe-area-inset-top)) 56px 9px 6px;min-height:calc(56px + env(safe-area-inset-top));background:var(--bg);box-shadow:0 1px var(--line)}
h1{overflow:hidden;font-size:18px;line-height:22px;font-weight:600;text-overflow:ellipsis;white-space:nowrap}
h1:has(+#limits:empty){line-height:38px}
#limits{color:var(--mute);font-size:13px;line-height:16px}
h1.skip+#limits{font-size:15px;line-height:38px}
.find>summary{position:absolute;top:calc(6px + env(safe-area-inset-top));right:0;list-style:none}
.find>summary::-webkit-details-marker{display:none}
.find[open]{margin-right:-50px}
.find[open]>summary{background:var(--tile);color:var(--on-tile)}
#find input{width:100%;height:44px;margin:10px 0 8px;padding:0 18px;border:0;border-radius:22px;background:var(--card);color:inherit;font:inherit}
.chips{display:flex;gap:6px;overflow-x:auto;scrollbar-width:none;padding:2px}
.chips a{flex:none;padding:0 14px;border-radius:20px;background:var(--card);color:var(--text);text-decoration:none;font-size:14px;line-height:36px}
.chips a:hover{background:var(--card2)}
.chips a[aria-current]{background:var(--tile);color:var(--on-tile)}

main{flex:1;display:flex;flex-direction:column;padding:6px 0 14px}
[data-write].feed main,.drop main:not(:has(#invite)){justify-content:flex-end}
#list,#sending{display:flex;flex-direction:column;align-items:flex-start;gap:6px}
#list{overflow-anchor:none}
#list:has(>.empty){flex:1}
#sending:not(:empty){margin-top:6px}
#older{align-self:center;height:44px;padding:0 18px;line-height:44px;color:var(--mute);font-size:14px;text-decoration:none}
.js #older:not(.failed)>span{display:none}
#older[aria-busy]::after{content:"";display:block;width:20px;height:20px;margin:12px;border:2px solid;border-right-color:transparent;border-radius:50%;opacity:0;animation:spin .8s linear infinite,appear 0s .3s forwards}
@keyframes spin{to{transform:rotate(1turn)}}
@keyframes appear{to{opacity:1}}
@keyframes arrive{from{opacity:0}}
.day{align-self:center;margin:10px 0 4px;padding:3px 12px;border-radius:12px;background:var(--card);color:var(--mute);font-size:13px;line-height:18px;font-weight:500}
.empty{display:grid;justify-items:center;gap:16px;margin:auto;color:var(--mute)}
.choose{display:grid;place-items:center;align-content:center;gap:10px;width:176px;height:176px;border-radius:50%;background:var(--fill);color:var(--on-a);font-weight:600}
.choose svg{width:44px;height:44px}
.drop:has(#invite) label.icon{display:none}
.drop:has(#invite) .bar textarea{padding-left:16px}

#fresh{position:sticky;z-index:2;bottom:calc(76px + env(safe-area-inset-bottom));align-self:flex-end;margin-top:-44px;background:var(--card2);color:var(--text);box-shadow:0 2px 10px #0006}
#fresh svg{transform:rotate(-90deg)}
#composer{position:sticky;z-index:3;bottom:0;padding:6px 0 calc(8px + env(safe-area-inset-bottom));background:var(--bg)}
.bar{display:flex;align-items:flex-end;padding:4px;border-radius:26px;background:var(--card)}
.over .bar{outline:2px dashed var(--a)}
.icon:has(:focus-visible){outline:2px solid var(--a)}
.icon input{position:absolute;width:1px;height:1px;opacity:0}
.bar textarea{flex:1;min-width:0;height:44px;max-height:40vh;padding:11px 6px;resize:none;border:0;outline:0;background:none;color:inherit;font:inherit}
.bar:has(textarea:focus-visible){box-shadow:0 0 0 1px var(--a)}
textarea::placeholder,input::placeholder{color:var(--mute);opacity:1}
.go{display:grid;place-items:center;flex:none;width:44px;height:44px;border-radius:50%;background:var(--fill);color:var(--on-a)}
.go svg{width:20px;height:20px}
.go:disabled{background:none;color:var(--mute);cursor:default}
#tray{display:flex;flex-wrap:wrap;gap:6px;max-height:30vh;margin:0;padding:0 0 6px;overflow:auto;list-style:none}
#tray:empty,#refused:empty{display:none}
#tray li{display:flex;align-items:center;gap:10px;max-width:100%;padding-left:14px;border-radius:22px;background:var(--card)}
#tray span{overflow:hidden;text-overflow:ellipsis;white-space:nowrap}
#tray small{color:var(--mute);white-space:nowrap}
#refused{padding:2px 14px 8px;color:var(--err);font-size:14px;white-space:pre-line}
noscript{display:block;padding:8px 14px;color:var(--mute)}

dialog{border:0;color:var(--text);background:var(--sheet);box-shadow:0 8px 32px #0007}
dialog::backdrop{background:#0008}
#menu{position:fixed;margin:0;width:220px;padding:6px;border-radius:16px}
#menu:not(.sheet)::backdrop{background:none}
#menu.sheet{top:auto;bottom:0;left:50%;width:100%;max-width:520px;translate:-50% 0;padding:8px 8px calc(12px + env(safe-area-inset-bottom));border-radius:22px 22px 0 0;animation:rise .18s ease-out}
@keyframes rise{from{transform:translateY(40%);opacity:0}}
.mhead{padding:8px 12px;border-bottom:1px solid var(--line);margin-bottom:6px}
.mhead b{display:block;overflow:hidden;font-size:14px;line-height:20px;font-weight:600;text-overflow:ellipsis;white-space:nowrap}
.mhead small{display:block;color:var(--mute);font-size:12px;line-height:16px}
.sheet .mhead{padding:10px 14px}
#mlist>*{display:flex;align-items:center;gap:16px;width:100%;min-height:40px;padding:0 12px;border-radius:10px;color:var(--text);font-size:15px;text-align:left;text-decoration:none}
#mlist svg{width:22px;height:22px;color:var(--mute)}
#mlist>:hover,#mlist>:focus-visible{outline:0;background:var(--card2)}
.sheet #mlist>*{min-height:50px;font-size:16px}
#mlist>.danger,#mlist>.danger svg{color:var(--err)}
#mlist>.danger:not(:first-child){margin-top:13px}
#mlist>.danger:not(:first-child)::before{content:"";position:absolute;left:18px;right:18px;margin-top:-54px;border-top:1px solid var(--line)}
.sheet #mlist>.danger:not(:first-child)::before{margin-top:-64px}
#confirm{width:min(340px,calc(100vw - 32px));padding:22px;border-radius:22px}
#confirm h2{font-size:17px;line-height:23px;font-weight:600;overflow-wrap:anywhere}
#confirm form{display:flex;justify-content:flex-end;gap:8px;margin-top:20px}
#confirm button,.edit button{min-height:44px;padding:0 20px;border-radius:22px;background:var(--card2)}
#confirm .danger{background:var(--err);color:var(--bg)}
#toast{position:fixed;inset:calc(68px + env(safe-area-inset-top)) auto auto 50%;translate:-50% 0;margin:0;padding:10px 18px;border:0;border-radius:20px;background:#3a3a45;color:#fff;font-size:15px;line-height:20px;pointer-events:none;animation:arrive .15s}
#toast:not(:popover-open){display:none}

.notice{align-items:center;justify-content:center;gap:10px;padding:24px;text-align:center}
.notice h1{font-size:22px;line-height:28px;white-space:normal}
.notice p{color:var(--mute)}
.notice .pill{margin-top:12px}
.ended :is(#composer,#fresh,#older,.find){display:none}
@media (pointer:coarse){.chips a{line-height:44px;border-radius:22px;padding:0 16px}}
@media (scripting:none){.bar,.tools,.seek{display:none!important}}
@media (max-height:480px){header{position:static}}
@media (prefers-reduced-motion:reduce){*{animation:none!important}}
`) +
  "\n" +
  LOOK;
