// turns a nation into a whole static website, zipped. no servers or build tools needed to host it.
import * as C from "./core.js";
import { mapSvg, personNo } from "./cards.js";
import { armsSvg } from "./arms.js";
import { API, KEY } from "./net.js";
const { esc } = C;
export const PAGE_NAMES = { index: "Home", history: "History", government: "Government", laws: "Laws", news: "News", map: "Map", people: "Citizens", citizenship: "Citizenship" };
const para = (s) => esc(s).split(/\n{2,}/).filter((x) => x.trim()).map((x) => `<p>${x.replace(/\n/g, "<br>")}</p>`).join("\n");
const day = (d) => new Date(d + "T12:00:00").toLocaleDateString("en", { day: "numeric", month: "long", year: "numeric" });
/** pages that are on and have something to show */
export const pagesOf = (n) => { const off = n.site.off, has = { history: n.lore.trim(), government: 1, laws: n.laws.length, news: n.news.length, map: 1, people: n.people.length, citizenship: 1 }; return ["index", ...C.SITE_PAGES.filter((k) => has[k] && !off.includes(k))]; };

const css = (n) => {
  const used = C.usedColors(n.flag), white = (c) => C.contrast(c, "#ffffff"), main = [...used].filter((c) => white(c) >= 4.5).sort((a, b) => white(a) - white(b))[0] ?? "#1f2f4a";
  const pop = used.find((c) => c !== main && C.contrast(c, main) > 2) ?? "#ffffff", glow = [...used].filter((c) => C.contrast(c, "#101114") > 6).sort((a, b) => C.contrast(a, "#101114") - C.contrast(b, "#101114"))[0] ?? "#f1efea";
  const base = `*{box-sizing:border-box;margin:0}
:root{--main:${main};--pop:${pop};--glow:${glow}}
body{line-height:1.6;font-size:17px;overflow-wrap:break-word}
img{max-width:100%;height:auto;display:block}
h1,h2,h3{line-height:1.15;text-wrap:balance}
p+p,h2+*,h3+*{margin-top:.7em}
nav{display:flex;flex-wrap:wrap}
main section+section,main article+article,.hero+section{margin-top:2.4em}
.brand span{display:block}
dl{display:grid;grid-template-columns:minmax(7em,auto) 1fr;gap:.5em 1.4em}
dd{margin:0}
form{display:grid;gap:14px;max-width:32em;margin-top:1.2em}
label{display:grid;gap:5px}
input,textarea,button{font:inherit;padding:11px 13px;border:1px solid #8888;border-radius:6px;background:transparent;color:inherit;width:100%}
textarea{min-height:7em;resize:vertical}
button{width:auto;justify-self:start;cursor:pointer;border:0;background:var(--main);color:#fff;font-weight:600;padding:12px 22px}
output{display:block;margin-top:1.2em}
output textarea{font-family:monospace;font-size:14px}
table{border-collapse:collapse;width:100%}
td,th{text-align:left;padding:.55em .8em .55em 0;border-bottom:1px solid #8885}
.map{margin-top:1em}
time{font-size:.88em;opacity:.75}
:focus-visible{outline:3px solid var(--pop);outline-offset:2px}
`;
  return base + {
    ministry: `body{font-family:system-ui,sans-serif;background:#fff;color:#1d2126}
header{background:var(--main);color:#fff;border-bottom:7px solid var(--pop)}
.brand,nav,main,footer{max-width:1000px;margin:auto;padding-left:22px;padding-right:22px}
.brand{display:flex;align-items:center;gap:18px;padding-top:22px;padding-bottom:18px;color:inherit;text-decoration:none}
.brand img{height:74px;width:auto}
.brand b{font-size:clamp(21px,5vw,32px);line-height:1.15}
.brand span{display:block;font-size:15px;opacity:.85;font-weight:400;margin-top:4px}
nav{gap:2px 22px;padding-bottom:12px}
nav a{color:#fff;text-decoration:none;padding:6px 0;border-bottom:3px solid transparent}
nav a[aria-current],nav a:hover{border-color:var(--pop)}
main{padding-top:40px;padding-bottom:64px}
h1{font-size:clamp(30px,6vw,44px);margin-bottom:.6em}
h2{font-size:25px}
a{color:var(--main)}
.hero{display:grid;grid-template-columns:repeat(auto-fit,minmax(270px,1fr));gap:34px;align-items:center}
.hero img{box-shadow:0 0 0 1px #0002}
dt{color:#596069}
article,.lead{max-width:44em}
footer{border-top:1px solid #d9dce0;padding-top:20px;padding-bottom:40px;color:#596069;font-size:15px}`,
    gazette: `body{font-family:Georgia,"Times New Roman",serif;background:#f3ecdc;color:#221e18}
header,main,footer{max-width:940px;margin:auto;padding:0 22px}
header{text-align:center;padding-top:26px}
.brand{display:grid;justify-items:center;gap:10px;color:inherit;text-decoration:none}
.brand img{height:92px;width:auto}
.brand b{font-size:clamp(38px,10vw,86px);line-height:1;letter-spacing:-.02em}
.brand span{font-style:italic;font-weight:400;font-size:20px;line-height:1.4;letter-spacing:0;margin-top:8px}
nav{justify-content:center;gap:4px 24px;border-top:3px double;border-bottom:1px solid;padding:9px 0;margin-top:20px}
nav a{color:inherit;text-decoration:none}
nav a[aria-current],nav a:hover{text-decoration:underline;text-underline-offset:5px}
main{padding-top:30px;padding-bottom:50px}
h1{font-size:clamp(32px,7vw,58px);margin-bottom:.5em;font-weight:700}
h2{font-size:28px}
a{color:inherit}
.hero{display:grid;grid-template-columns:repeat(auto-fit,minmax(270px,1fr));gap:30px;align-items:start}
.long{columns:2 300px;column-gap:34px;text-align:justify;hyphens:auto}
section.lead p:first-child::first-letter,.long p:first-child::first-letter{font-size:3.3em;float:left;line-height:.85;padding:.05em .1em 0 0}
dt{font-style:italic}
main article+article{border-top:1px solid;padding-top:2em}
button{background:#221e18;border-radius:0}
input,textarea{border-radius:0;border-color:#221e18}
footer{border-top:3px double;padding-top:16px;padding-bottom:36px;text-align:center;font-style:italic;font-size:15px}`,
    night: `body{font-family:system-ui,sans-serif;background:#101114;color:#eceae5}
header{display:flex;flex-wrap:wrap;gap:8px 30px;align-items:center;justify-content:space-between;padding:18px clamp(20px,5vw,60px)}
.brand{display:flex;align-items:center;gap:13px;color:inherit;text-decoration:none}
.brand img{height:42px;width:auto}
.brand b{font-size:19px}
.brand span{display:none}
nav{gap:2px 20px}
nav a{color:#a9abb0;text-decoration:none;padding:5px 0}
nav a[aria-current],nav a:hover{color:var(--glow)}
main{padding:36px clamp(20px,5vw,60px) 80px;max-width:1300px}
h1{font-size:clamp(46px,12vw,150px);letter-spacing:-.045em;line-height:.92;margin-bottom:.35em}
body:not(.on-index) h1{font-size:clamp(42px,8vw,90px)}
h2{font-size:30px;letter-spacing:-.02em}
a{color:var(--glow)}
.hero img{width:100%;max-height:74vh;object-fit:contain;object-position:left}
.hero{display:grid;gap:34px}
.hero img{order:2}
.lead{font-size:clamp(20px,3vw,28px);line-height:1.4;max-width:32em}
article,.long{max-width:44em}
dt{color:#a9abb0}
button{background:var(--glow);color:#101114}
footer{padding:26px clamp(20px,5vw,60px);color:#a9abb0;font-size:15px}`,
    1999: `body{font-family:"Comic Sans MS","Comic Neue",Verdana,sans-serif;background:#000080 url("data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' width='140' height='140'%3E%3Cg fill='%23fff'%3E%3Ccircle cx='20' cy='30' r='1.6'/%3E%3Ccircle cx='90' cy='14' r='1'/%3E%3Ccircle cx='60' cy='80' r='1.4'/%3E%3Ccircle cx='125' cy='66' r='1.8'/%3E%3Ccircle cx='34' cy='118' r='1'/%3E%3Ccircle cx='104' cy='122' r='1.3'/%3E%3C/g%3E%3C/svg%3E");color:#000;padding:14px}
header,main,footer{max-width:820px;margin:auto;background:#c0c0c0;border:3px outset #eee;padding:14px}
header{text-align:center}
.brand{color:#c00000;text-decoration:none;display:grid;justify-items:center;gap:8px}
.brand img{height:100px;width:auto}
.brand b{font-size:clamp(28px,8vw,48px);text-shadow:2px 2px #ff0}
.brand span{color:#000;font-weight:400;font-size:18px;text-shadow:none}
nav{justify-content:center;gap:6px;margin-top:14px}
nav a{border:3px outset #eee;background:#d8d8d8;padding:4px 12px;color:#0000c8}
nav a[aria-current]{border-style:inset;background:#ffff9c}
main{background:#fff;margin-top:12px;margin-bottom:12px;padding:20px}
h1{color:#008000;font-size:clamp(26px,6vw,38px);text-align:center;margin-bottom:.6em}
h2{color:#c00000;font-size:23px}
h2::before{content:"\\2605 ";color:#e0a800}
a{color:#0000c8}
.hero{display:grid;gap:18px;justify-items:center;text-align:center}
.hero img{border:4px ridge #ddd;max-width:min(100%,440px)}
dl{border:3px ridge #ddd;padding:12px;background:#ffffd8}
button{background:#d8d8d8;color:#000;border:3px outset #eee;border-radius:0}
input,textarea{border:3px inset #eee;border-radius:0;background:#fff}
footer{text-align:center}
footer::before{content:"best viewed with your eyes open";display:block;font-weight:700}`,
  }[n.site.style] + "\n@media(prefers-reduced-motion:no-preference){html{scroll-behavior:smooth}}\n";
};

const join = (n) => `(() => {
  const box = document.getElementById("join"), out = document.getElementById("out"), { api, key, code, nation } = box.dataset, slot = "receipt-" + (code || nation);
  const b64 = (o) => btoa(String.fromCharCode(...new TextEncoder().encode(JSON.stringify(o)))).replace(/\\+/g, "-").replace(/\\//g, "_").replace(/=+$/, "");
  const call = async (fn, body) => { const r = await fetch(api + "/rest/v1/rpc/mc_" + fn, { method: "POST", headers: { apikey: key, "content-type": "application/json" }, body: JSON.stringify(body) }), j = await r.json().catch(() => null); if (!r.ok) throw new Error(j && j.code === "P0001" ? j.message : "The server had a problem, try again later."); return j; };
  const say = (t, extra) => { out.textContent = t; if (extra) out.append(extra); };
  const status = (s) => s.status === "citizen" ? "You're in! " + s.name + ", " + s.role + ", citizen number " + s.no + "." : s.status === "rejected" ? "Sorry, your application was turned down." : "Your application is waiting for an answer. Come back to this page later to see it.";
  const saved = code && localStorage.getItem(slot);
  if (saved) call("check", { p_receipt: saved }).then((s) => say(status(s))).catch(() => {});
  box.addEventListener("submit", async (e) => {
    e.preventDefault(); const name = box.elements.name.value.trim(), why = box.elements.why.value.trim(); if (!name) return;
    if (code) { const b = box.querySelector("button"); b.disabled = true; try { const r = await call("apply", { p_token: null, p_code: code, p_name: name, p_why: why }); localStorage.setItem(slot, r.receipt); say(status({ status: "pending" })); box.reset(); } catch (x) { say(x.message); } b.disabled = false; return; }
    const t = document.createElement("textarea"); t.readOnly = true; t.value = "mca1." + b64({ n: name, w: why, c: nation }); t.setAttribute("aria-label", "Your application code");
    say("Copy this code and send it to us:", t); t.select();
  });
  const pass = document.getElementById("pass");
  if (pass) pass.addEventListener("submit", (e) => { e.preventDefault(); try { const m = pass.elements.code.value.replace(/\\s+/g, "").match(/mcp1\\.([\\w-]+)/), p = JSON.parse(new TextDecoder().decode(Uint8Array.from(atob(m[1].replace(/-/g, "+").replace(/_/g, "/")), (c) => c.charCodeAt(0)))); say(status({ status: "citizen", name: String(p.n), role: String(p.r), no: String(p.no) })); } catch { say("That answer code doesn't work. Copy the whole thing."); } });
})();
`;

/** [[path, text]]. online: { code, open } when the nation is published */
export const buildSite = (n, online) => {
  const pages = pagesOf(n), name = n.name || "Unnamed nation", full = n.info.official || name, i = n.info, mark = n.arms ? "arms.svg" : "flag.svg";
  const facts = (keys) => { const f = C.FACTS.filter(([k]) => keys.includes(k) && i[k]); return f.length ? `<dl>${f.map(([k, l]) => `<dt>${l[0].toUpperCase() + l.slice(1)}</dt><dd>${esc(i[k])}</dd>`).join("")}</dl>` : ""; };
  const post = (x) => `<article><h2>${esc(x.t || "Untitled")}</h2><time datetime="${x.d}">${day(x.d)}</time>${para(x.b)}</article>`, news = [...n.news].sort((a, b) => (a.d < b.d ? 1 : -1));
  const officials = n.people.filter((p) => p.role.toLowerCase() !== "citizen"), showPeople = pages.includes("people"), first = n.place?.share && n.place.pins[0], spot = first ? [first.lat, first.lon] : n.place?.share && n.place.areas[0] ? [...n.place.areas[0].polys[0][0][0]].reverse() : null;
  const real = n.map.terrain === "real" && n.place?.areas.length ? C.areaOf(n.place.areas.flatMap((a) => a.polys)) : 0;
  const body = {
    index: () => `<div class="hero"><img src="flag.svg" alt="Flag of ${esc(name)}"><div><h1>${esc(full)}</h1>${i.motto ? `<p class="lead"><i>${esc(i.motto)}</i></p>` : ""}</div></div>
${n.site.intro.trim() ? `<section class="lead">${para(n.site.intro)}</section>` : ""}
${pages.includes("news") ? `<section><h2>Latest news</h2>${news.slice(0, 2).map((x) => `<p><a href="news.html">${esc(x.t || "Untitled")}</a><br><time datetime="${x.d}">${day(x.d)}</time></p>`).join("")}</section>` : ""}
<section><h2>At a glance</h2>${facts(["capital", "language", "currency", "population", "founded", "demonym", "anthem", "animal", "dish"]) || `<p>${esc(name)} is a young nation.</p>`}</section>
${pages.includes("citizenship") ? `<section><h2>Join us</h2><p><a href="citizenship.html">Apply for citizenship</a></p></section>` : ""}`,
    history: () => `<h1>History</h1><div class="long">${para(n.lore)}</div>`,
    government: () => `<h1>Government</h1><section>${facts(["official", "government", "leader", "capital", "founded"]) || `<p>The government of ${esc(name)} is still being formed.</p>`}</section>${showPeople && officials.length ? `<section><h2>In office</h2><table>${officials.map((p) => `<tr><th scope="row">${esc(p.name)}</th><td>${esc(p.role)}</td></tr>`).join("")}</table></section>` : ""}${n.arms ? `<section><h2>Coat of arms</h2><img src="arms.svg" alt="Coat of arms of ${esc(name)}" width="220"></section>` : ""}`,
    laws: () => `<h1>Laws</h1>${n.laws.map((l, k) => `<article><h2>${k + 1}. ${esc(l.t || "Untitled law")}</h2>${para(l.b)}</article>`).join("\n")}`,
    news: () => `<h1>News</h1>${news.map(post).join("\n")}`,
    map: () => `<h1>Map</h1><img class="map" src="map.svg" alt="Map of ${esc(name)}">${real ? `<p>Our land covers ${C.areaText(real)}, ${C.areaLike(real)}.</p>` : ""}${spot ? `<p><a href="https://www.openstreetmap.org/?mlat=${spot[0].toFixed(5)}&amp;mlon=${spot[1].toFixed(5)}#map=14/${spot[0].toFixed(5)}/${spot[1].toFixed(5)}">See it on OpenStreetMap</a></p>` : ""}${real ? `<p><small>Borders may use data © OpenStreetMap contributors.</small></p>` : ""}`,
    people: () => `<h1>Citizens</h1><table><tr><th>Name</th><th>Role</th><th>Number</th></tr>${[...n.people].sort((a, b) => a.no - b.no).map((p) => `<tr><td>${esc(p.name)}</td><td>${esc(p.role)}</td><td>${personNo(p)}</td></tr>`).join("")}</table>`,
    citizenship: () => `<h1>Citizenship</h1>${online && !online.open ? `<p>We aren't taking new citizens right now.</p>` : `<p>Want to be a citizen of ${esc(name)}? Fill this in${online ? " and we'll look at it" : ", then send us the code you get"}. You don't have to use your real name.</p>
<form id="join" data-nation="${esc(name)}" data-api="${online ? API : ""}" data-key="${online ? KEY : ""}" data-code="${esc(online?.code ?? "")}"><label>Name<input name="name" maxlength="40" required autocomplete="off"></label><label>Why do you want to join?<textarea name="why" maxlength="400"></textarea></label><button>Apply</button></form>
<output id="out" aria-live="polite"></output>${online ? "" : `<section><h2>Got an answer?</h2><form id="pass"><label>Paste the answer code<input name="code" required autocomplete="off"></label><button>Check it</button></form></section>`}
<script src="join.js"></script>`}`,
  };
  const html = (k) => `<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>${k === "index" ? esc(full) : `${PAGE_NAMES[k]}, ${esc(name)}`}</title>
<meta name="description" content="${esc((n.site.intro || i.motto || `The official website of ${full}`).slice(0, 180).replace(/\s+/g, " "))}">
<meta property="og:title" content="${esc(full)}">
<meta property="og:image" content="preview.png">
<link rel="icon" href="${mark}">
<link rel="stylesheet" href="style.css">
</head>
<body class="on-${k}">
<header><a class="brand" href="index.html"><img src="${mark}" alt=""><b>${esc(name)}<span>${esc(full !== name ? full : i.motto ?? "")}</span></b></a>
<nav aria-label="Main">${pages.map((p) => `<a href="${p}.html"${p === k ? ' aria-current="page"' : ""}>${PAGE_NAMES[p]}</a>`).join("")}</nav></header>
<main>
${body[k]()}
</main>
<footer>${esc(full)}. A micronation, made with MicroCreator.</footer>
</body>
</html>
`;
  const tidy = (s) => s.replace(/ data-(id|item)="[^"]*"/g, "");
  return [...pages.map((k) => [k + ".html", html(k)]), ["style.css", css(n)], ["flag.svg", tidy(C.flagSvg(n, 1200))], ...(n.arms ? [["arms.svg", armsSvg(n)]] : []), ...(pages.includes("map") ? [["map.svg", mapSvg(n)]] : []), ...(pages.includes("citizenship") ? [["join.js", join(n)]] : []), [".nojekyll", ""]];
};
/** one page with everything inlined, for the preview inside the app */
export const previewPage = (files, page) => { const F = Object.fromEntries(files); return (F[page] ?? F["index.html"]).replace('<link rel="stylesheet" href="style.css">', () => `<style>${F["style.css"]}</style>`).replace(/<script.*?<\/script>/g, "").replace(/(src|href)="((?:flag|arms|map)\.svg)"/g, (_, a, f) => `${a}="data:image/svg+xml,${encodeURIComponent(F[f]).replace(/'/g, "%27")}"`); };

// ---------- zip, stored without compression ----------
const TABLE = Uint32Array.from({ length: 256 }, (_, i) => { for (let k = 0; k < 8; k++) i = i & 1 ? 0xedb88320 ^ (i >>> 1) : i >>> 1; return i; });
const crc = (u) => { let c = -1; for (const b of u) c = TABLE[(c ^ b) & 255] ^ (c >>> 8); return (c ^ -1) >>> 0; };
export const zip = (files, when = new Date()) => {
  const enc = new TextEncoder(), out = [], dir = []; let at = 0, dirSize = 0;
  const time = (when.getHours() << 11) | (when.getMinutes() << 5) | (when.getSeconds() >> 1), date = ((when.getFullYear() - 1980) << 9) | ((when.getMonth() + 1) << 5) | when.getDate();
  const pack = (fields) => { const b = new DataView(new ArrayBuffer(fields.reduce((a, [s]) => a + s, 0))); let o = 0; for (const [s, v] of fields) { if (s === 2) b.setUint16(o, v, true); else b.setUint32(o, v, true); o += s; } return new Uint8Array(b.buffer); };
  for (const [path, data] of files) {
    const name = enc.encode(path), u = typeof data === "string" ? enc.encode(data) : data, mid = [[2, 20], [2, 0x800], [2, 0], [2, time], [2, date], [4, crc(u)], [4, u.length], [4, u.length], [2, name.length], [2, 0]];
    const h = pack([[4, 0x04034b50], ...mid]); out.push(h, name, u);
    const d = pack([[4, 0x02014b50], [2, 20], ...mid, [2, 0], [2, 0], [2, 0], [4, 0], [4, at]]); dir.push(d, name); dirSize += d.length + name.length; at += h.length + name.length + u.length;
  }
  return new Blob([...out, ...dir, pack([[4, 0x06054b50], [2, 0], [2, 0], [2, files.length], [2, files.length], [4, dirSize], [4, at], [2, 0]])], { type: "application/zip" });
};
