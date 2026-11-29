// a read-only page for a chat shared from krala: /s/<id>
export const config = { runtime: "edge", regions: ["fra1"] };

const SUPABASE = "https://xapllhxqppdaeprsyfix.supabase.co";
const KEY = "sb_publishable_x4gytLbwd9aXbagPRrJT7Q_-D3B8YUI";

const esc = (s) => String(s).replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;").replace(/"/g, "&quot;");

function render(md) {
  // tiny markdown: code fences, inline code, bold, italics, line breaks
  const parts = String(md).split(/```/);
  return parts.map((p, i) => {
    if (i % 2 === 1) {
      const nl = p.indexOf("\n");
      const code = nl >= 0 ? p.slice(nl + 1) : p;
      return `<pre><code>${esc(code.replace(/\n$/, ""))}</code></pre>`;
    }
    return esc(p)
      .replace(/`([^`\n]+)`/g, "<code>$1</code>")
      .replace(/\*\*([^*\n]+)\*\*/g, "<strong>$1</strong>")
      .replace(/(^|[^*])\*([^*\n]+)\*/g, "$1<em>$2</em>")
      .split(/\n{2,}/).map((para) => para.trim() ? `<p>${para.replace(/\n/g, "<br>")}</p>` : "").join("");
  }).join("");
}

const STAR = `<svg viewBox="0 0 380 380" width="28" height="28"><defs><linearGradient id="g" gradientUnits="userSpaceOnUse" x1="60" y1="60" x2="320" y2="320"><stop offset="0" stop-color="#b3121f"/><stop offset="0.5" stop-color="#5a0912"/><stop offset="1" stop-color="#000"/></linearGradient></defs><path d="M190 40 Q225 155 340 190 Q225 225 190 340 Q155 225 40 190 Q155 155 190 40 Z" fill="url(#g)"/></svg>`;

function page(title, body) {
  return `<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>${esc(title)} · krala</title><meta name="description" content="a chat with krala">
<style>
:root{--bg:#0f0a0a;--fg:#f1dedc;--muted:#a08c8a;--user:#8f0a15;--userfg:#ffdad6;--code:#1d1515;--line:#322928;--accent:#ffb3ac}
@media (prefers-color-scheme: light){:root{--bg:#fff8f7;--fg:#231918;--muted:#857371;--user:#ffdad6;--userfg:#410003;--code:#fceae7;--line:#f1dedc;--accent:#b3121f}}
*{box-sizing:border-box}body{margin:0;background:var(--bg);color:var(--fg);font:16px/1.55 system-ui,-apple-system,"Segoe UI",sans-serif}
main{max-width:720px;margin:0 auto;padding:20px max(16px,env(safe-area-inset-left)) 48px}
header{display:flex;align-items:center;gap:10px;margin-bottom:24px}h1{font-size:18px;font-weight:600;margin:0;text-wrap:balance}
.sub{color:var(--muted);font-size:13px}.m{margin:14px 0;display:flex}.u{justify-content:flex-end}
.u .b{background:var(--user);color:var(--userfg);border-radius:20px 20px 6px 20px;padding:10px 16px;max-width:85%;white-space:pre-wrap}
.k .b{max-width:100%}.b p{margin:0 0 10px}.b p:last-child{margin:0}
pre{background:var(--code);border:1px solid var(--line);border-radius:12px;padding:12px;overflow-x:auto;font-size:13px}
code{font-family:ui-monospace,monospace;font-size:.92em}a{color:var(--accent)}
footer{margin-top:32px;color:var(--muted);font-size:13px;border-top:1px solid var(--line);padding-top:14px}
</style></head><body><main>${body}</main></body></html>`;
}

export default async function handler(req) {
  const id = new URL(req.url).searchParams.get("id") || "";
  if (!/^[A-Za-z0-9_-]{8,64}$/.test(id)) return new Response(page("not found", "<p>this link doesn't exist.</p>"), { status: 404, headers: { "content-type": "text/html; charset=utf-8" } });
  const r = await fetch(`${SUPABASE}/rest/v1/rpc/get_shared_chat`, {
    method: "POST",
    headers: { apikey: KEY, "content-type": "application/json" },
    body: JSON.stringify({ share_id: id }),
  });
  const rows = r.ok ? await r.json() : [];
  if (!rows.length) return new Response(page("not found", `<header>${STAR}<h1>krala</h1></header><p>this shared chat doesn't exist or was removed.</p>`), { status: 404, headers: { "content-type": "text/html; charset=utf-8" } });
  const { title, data, created_at } = rows[0];
  const msgs = (data && data.messages) || [];
  const date = new Date(Number(created_at)).toISOString().slice(0, 10);
  const html = `<header>${STAR}<div><h1>${esc(title || "a chat with krala")}</h1><div class="sub">shared from krala · ${date}</div></div></header>` +
    msgs.map((m) => m.role === "user"
      ? `<div class="m u"><div class="b">${esc(m.content)}</div></div>`
      : `<div class="m k"><div class="b">${render(m.content)}</div></div>`).join("") +
    `<footer>krala is an ai chat app for android. this page is read only.</footer>`;
  return new Response(page(title || "krala", html), { headers: { "content-type": "text/html; charset=utf-8", "cache-control": "public, max-age=60" } });
}
