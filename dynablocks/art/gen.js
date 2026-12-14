const fs = require('fs');
const block = (t, l, r, s) => `
  <g stroke-linejoin="round" stroke-width="3">
    <path d="M34 44 L54 55 L54 78 L34 67 Z" fill="${l}" stroke="${l}"/>
    <path d="M54 55 L74 44 L74 67 L54 78 Z" fill="${r}" stroke="${r}"/>
    <path d="M54 33 L74 44 L54 55 L34 44 Z" fill="${t}" stroke="${t}"/>
    <path d="M45 39 L45 44 A9 5 0 0 0 63 44 L63 39 Z" fill="${l}"/>
    <ellipse cx="54" cy="39" rx="9" ry="5" fill="${s}"/>
  </g>`;
const BLUE = ['#cde7f3', '#a8d2e7', '#86bfdc', '#dbeff9'];
const tree = (x, by, h) => `
  <rect x="${x-1.3}" y="${by-1}" width="2.6" height="5" rx="1" fill="#7a5c4e"/>
  <path d="M${x} ${by-h} L${x+7} ${by} Q${x} ${by+2.5} ${x-7} ${by} Z" fill="url(#tg)"/>`;
const defs = `<defs>
  <linearGradient id="tg" x1="0" x2="1"><stop offset="0" stop-color="#4fae5c"/><stop offset=".45" stop-color="#9ee0a3"/><stop offset="1" stop-color="#3d9a4c"/></linearGradient>
</defs>`;
const seasons = {
  plain: block(...BLUE),
  december: tree(33, 74, 24) + block(...BLUE) + tree(76, 69, 24),
  winter: block(...BLUE) + `
    <path d="M32 43.5 L54 31 L76 43.5 L76 47 Q74 49.5 72 47.5 L68 49.8 L68 54 Q66.5 56 65 54 L65 51.5 L58 55.5 Q56 57.5 54 57 Q50 58 48.5 55 L43 52 L43 55.5 Q41.5 57.5 40 55.5 L40 50.3 L34 47 Q32 47 32 45 Z" fill="#fff"/>
    <path d="M44.5 38 L44.5 36.5 A9.5 5.2 0 0 1 63.5 36.5 L63.5 38 A9.5 5.2 0 0 1 44.5 38 Z" fill="#fff"/>
    <ellipse cx="54" cy="37" rx="9.5" ry="5.2" fill="#f4fbff"/>
    <path d="M38 46 L52 54" stroke="#e3f1f8" stroke-width="1.5" stroke-linecap="round"/>`,
  spring: block(...BLUE) + `
    <path d="M54 38 Q53 30 55 24" stroke="#4fae5c" stroke-width="2.2" fill="none" stroke-linecap="round"/>
    <path d="M55 27 Q63 20 68 25 Q61 31 55 27 Z" fill="#6cc775"/>
    <path d="M54 31 Q46 24 41 29 Q48 35 54 31 Z" fill="#8bd98f"/>`,
  summer: `<circle cx="72" cy="31" r="5" fill="#ffd34d"/>
    <g stroke="#ffd34d" stroke-width="1.8" stroke-linecap="round">${[0,45,90,135,180,225,270,315].map(a=>{const r=a*Math.PI/180;return `<line x1="${72+7.5*Math.cos(r)}" y1="${31+7.5*Math.sin(r)}" x2="${72+9.5*Math.cos(r)}" y2="${31+9.5*Math.sin(r)}"/>`}).join('')}</g>`
    + block('#bfe6f0', '#93d0e0', '#6dbad3', '#d4f0f7') + `<path d="M40 49 L44 51 L44 60" stroke="#fff" stroke-opacity=".55" stroke-width="2" fill="none" stroke-linecap="round"/>`,
  october: block('#ffb259', '#f28c28', '#d9711a', '#ffc47a').replace('<ellipse', '<rect x="52" y="30" width="4" height="7" rx="1.5" fill="#4c8a3a"/><ellipse') + `
    <path d="M38 53 L42 52 L41 57 Z M47 56 L51 55 L50 60 Z" fill="#3a1c05"/>
    <path d="M38 62 Q44 69 51 66 L49 64 L47 66 L45 63 L43 65 L41 62 Z" fill="#3a1c05"/>`,
};
fs.mkdirSync('svg', { recursive: true });
let html = '<body style="margin:0;background:#2b2d31;display:flex;gap:28px;padding:28px;font:14px sans-serif;color:#ddd">';
for (const [k, v] of Object.entries(seasons)) {
  const svg = `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108">${defs}<rect width="108" height="108" fill="#121317"/><g transform="translate(54 56) scale(${process.env.SCALE||1.1}) translate(-54 -54)">${v}</g></svg>`;
  fs.writeFileSync(`svg/${k}.svg`, svg); fs.writeFileSync(`svg/${k}_fg.svg`, svg.replace('<rect width="108" height="108" fill="#121317"/>',''));
  html += `<div style="text-align:center"><div style="width:150px;height:150px;border-radius:50%;overflow:hidden"><div style="margin:-37.5px">${svg.replace('<svg ', '<svg width="225" height="225" ')}</div></div><div style="margin-top:8px">${k}</div><div style="width:48px;height:48px;border-radius:50%;overflow:hidden;margin:8px auto"><div style="margin:-12px">${svg.replace('<svg ', '<svg width="72" height="72" ')}</div></div></div>`;
}
fs.writeFileSync('sheet.html', html + '</body>');
