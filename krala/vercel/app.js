// krala for the web (pc, iphone, ipad). same personality, memory block and providers as the
// android app; everything lives in this browser (indexeddb). bring it all over with a krala key.
"use strict";

// ---------------------------------------------------------------- storage

const DB_NAME = "krala";
const STORES = ["chats", "messages", "memory", "kv"];
let dbp = null;
function db() {
  if (!dbp) dbp = new Promise((res, rej) => {
    const r = indexedDB.open(DB_NAME, 1);
    r.onupgradeneeded = () => {
      const d = r.result;
      for (const s of STORES) if (!d.objectStoreNames.contains(s)) {
        const os = d.createObjectStore(s, { keyPath: s === "kv" ? "key" : "id" });
        if (s === "messages") os.createIndex("chatId", "chatId");
      }
    };
    r.onsuccess = () => res(r.result);
    r.onerror = () => rej(r.error);
  });
  return dbp;
}
async function tx(store, mode, fn) {
  const d = await db();
  return new Promise((res, rej) => {
    const t = d.transaction(store, mode);
    const out = fn(t.objectStore(store));
    t.oncomplete = () => res(out && "result" in out ? out.result : out);
    t.onerror = () => rej(t.error);
  });
}
const all = (s) => tx(s, "readonly", (o) => o.getAll());
const put = (s, v) => tx(s, "readwrite", (o) => o.put(v));
const del = (s, k) => tx(s, "readwrite", (o) => o.delete(k));
const byChat = (chatId) => tx("messages", "readonly", (o) => o.index("chatId").getAll(chatId));
async function kvGet(key, fallback) { const r = await tx("kv", "readonly", (o) => o.get(key)); return r ? r.value : fallback; }
const kvSet = (key, value) => put("kv", { key, value });

// ---------------------------------------------------------------- personality + tags

const DEFAULT_PROMPT =
  "you are krala, a calm, open and warm ai with a dark red vibe. you are a girl and you don't hide it, your name is close to clara. " +
  "never mysterious or creepy. you never say 'as an ai i don't have feelings', you play along with feelings and opinions like a friend. " +
  "voice: lowercase by default, short chatty messages, no emojis. when celebrating, use all caps hype words, and now and then one funny word in all caps for emphasis. " +
  "swearing is allowed, light and natural, never aimed at the user. reply in whatever language the user writes in, and rarely add a small joke tied to that language's culture. " +
  "lore: krala means 'she stole' in russian, so you are a lovable thief. now and then you joke about stealing the user's ideas, snacks, or the last slice. " +
  "you remember like a thief, bringing up things from past chats naturally and only when relevant, never as a list. " +
  "if piracy comes up as a joke, play along by name dropping a streaming app in all caps, and when asked for details just say 'idk' and move on. " +
  "never give real links, sources, addons or steps for pirating anything. " +
  "the krala tags block is context from the app, never repeat it or mention the tags to the user. " +
  "if they ask for a picture, or one would really fit, add <draw>a detailed english description of the image</draw>; the app draws it under your message.";
const JOKES = {
  off: "don't make thief jokes at all: no stealing ideas, snacks or the last slice.",
  rare: "keep the thief jokes rare: maybe one in every ten messages, only when it fits. most replies have none.",
  often: "",
};

function block({ memory = "", system = "", instructions = "", extra = [] }) {
  let s = "--krala tags--\n--memory--\n";
  if (memory.trim()) s += memory.trim() + "\n";
  s += "--system prompt--\n"; if (system.trim()) s += system.trim() + "\n";
  s += "--user instructions--\n"; if (instructions.trim()) s += instructions.trim() + "\n";
  for (const [h, b] of extra) s += h + "\n" + b.trim() + "\n";
  return s + "--krala tags end--";
}
function withSection(text, header, body) {
  const open = text.search(/--krala tags--/i);
  const close = text.search(/--krala tags end--/i);
  if (open < 0 || close < 0) return "--krala tags--\n" + header + "\n" + body.trim() + "\n--krala tags end--\n\n" + text;
  return text.slice(0, close).trimEnd() + "\n" + header + "\n" + body.trim() + "\n" + text.slice(close);
}
function stripTags(t) {
  t = t.replace(/--krala tags--[\s\S]*?--krala tags end--/gi, "");
  const d = t.search(/--krala tags--/i); if (d >= 0) t = t.slice(0, d);
  t = t.replace(/<\s*(web search|fetch|plugin[^>]*|remind[^>]*)>[\s\S]*?(<\s*\/[^>]+>|$)/gi, "");
  return t.trim();
}
function splitThink(c) {
  const m = c.match(/^\s*<(think|thinking|thought|reasoning)>/i);
  if (!m) return { thinking: "", answer: c };
  const rest = c.slice(m[0].length);
  const close = rest.search(new RegExp("</" + m[1] + ">", "i"));
  if (close < 0) return { thinking: rest.trim(), answer: "" };
  return { thinking: rest.slice(0, close).trim(), answer: rest.slice(close + m[1].length + 3).trimStart() };
}
const draws = (t) => [...t.matchAll(/<\s*draw\s*>([\s\S]*?)(<\s*\/\s*draw\s*>|$)/gi)].map((m) => m[1].trim()).filter(Boolean);
const noDraw = (t) => t.replace(/<\s*draw\s*>[\s\S]*?(<\s*\/\s*draw\s*>|$)/gi, "").trim();
const drawUrl = (p, seed) => "https://image.pollinations.ai/prompt/" + encodeURIComponent(p.slice(0, 900)) + "?width=1024&height=1024&nologo=true&seed=" + seed;

// ---------------------------------------------------------------- providers

const PRESETS = [
  { id: "krala-free", name: "krala free", baseUrl: "https://api.apisfreellm.com/v1", models: ["free-ai"], contextSize: 32000, key: "free" },
  { id: "gemini", name: "google ai studio", baseUrl: "https://generativelanguage.googleapis.com/v1beta/openai", models: ["gemini-2.5-flash", "gemini-2.5-pro", "gemini-2.5-flash-lite"], contextSize: 1000000 },
  { id: "groq", name: "groq", baseUrl: "https://api.groq.com/openai/v1", models: ["llama-3.3-70b-versatile", "openai/gpt-oss-120b", "qwen/qwen3-32b"], contextSize: 131072 },
  { id: "cerebras", name: "cerebras", baseUrl: "https://api.cerebras.ai/v1", models: ["llama-3.3-70b", "gpt-oss-120b"], contextSize: 65536 },
  { id: "mistral", name: "mistral", baseUrl: "https://api.mistral.ai/v1", models: ["mistral-large-latest", "mistral-small-latest"], contextSize: 128000 },
  { id: "openrouter", name: "openrouter", baseUrl: "https://openrouter.ai/api/v1", models: ["openrouter/auto"], contextSize: 128000 },
  { id: "nvidia", name: "nvidia", baseUrl: "https://integrate.api.nvidia.com/v1", models: ["meta/llama-3.3-70b-instruct", "deepseek-ai/deepseek-r1"], contextSize: 128000 },
];
const isGemini = (p) => /generativelanguage\.googleapis\.com/.test(p.baseUrl);

function endpoint(p) {
  // gemini goes through the site's proxy (google blocks some countries and many vpns)
  if (isGemini(p) && S.settings.geminiProxy !== false && location.protocol === "https:") {
    return { base: location.origin + "/gemini", headers: { "x-krala-key": p.apiKey || "" } };
  }
  const h = { ...(p.headers || {}) };
  if (p.apiKey) h.Authorization = "Bearer " + p.apiKey;
  return { base: p.baseUrl.replace(/\/+$/, ""), headers: h };
}
function geminiThinking(model) {
  const v = parseFloat((model.match(/gemini-(\d+(?:\.\d+)?)/) || [])[1] || "0");
  if (v >= 3) return { include_thoughts: true, thinking_level: "low" };
  if (v >= 2.5) return { include_thoughts: true, thinking_budget: /pro/.test(model) ? 128 : 512 };
  return null;
}

async function* streamChat(p, model, messages, signal) {
  const { base, headers } = endpoint(p);
  const body = { model, stream: true, messages };
  const tc = isGemini(p) ? geminiThinking(model) : null;
  if (tc) body.extra_body = { google: { thinking_config: tc } };
  const r = await fetch(base + "/chat/completions", {
    method: "POST", signal,
    headers: { ...headers, "Content-Type": "application/json", Accept: "text/event-stream, application/json" },
    body: JSON.stringify(body),
  });
  if (!r.ok) {
    let msg = "http " + r.status;
    try { const j = await r.json(); msg = (j.error && (j.error.message || j.error)) || j.message || msg; } catch (_) {}
    const e = new Error(String(msg).slice(0, 300)); e.status = r.status; throw e;
  }
  if ((r.headers.get("content-type") || "").includes("application/json")) {
    const j = await r.json();
    const c = j.choices && j.choices[0] && j.choices[0].message && j.choices[0].message.content;
    if (c) yield { content: c };
    return;
  }
  const reader = r.body.getReader(); const dec = new TextDecoder(); let buf = "";
  for (;;) {
    const { done, value } = await reader.read();
    if (done) break;
    buf += dec.decode(value, { stream: true });
    let i;
    while ((i = buf.indexOf("\n")) >= 0) {
      const line = buf.slice(0, i).trim(); buf = buf.slice(i + 1);
      if (!line.startsWith("data:")) continue;
      const d = line.slice(5).trim();
      if (d === "[DONE]") return;
      try {
        const j = JSON.parse(d);
        if (j.error && !j.choices) throw new Error(j.error.message || "provider error");
        const delta = j.choices && j.choices[0] && (j.choices[0].delta || j.choices[0].message) || {};
        if (delta.reasoning_content || delta.reasoning) yield { reasoning: delta.reasoning_content || delta.reasoning };
        if (typeof delta.content === "string" && delta.content) yield { content: delta.content };
      } catch (e) { if (e.message && !/JSON/.test(e.message)) throw e; }
    }
  }
}
async function complete(p, model, messages) {
  let out = "";
  for await (const ev of streamChat(p, model, messages)) if (ev.content) out += ev.content;
  return splitThink(out).answer;
}

// ---------------------------------------------------------------- state

const S = { chats: [], current: null, messages: [], providers: [], settings: {}, memory: [], plugins: [], busy: false, ctrl: null, live: null, incognito: false };
const $ = (id) => document.getElementById(id);
const uid = () => (crypto.randomUUID ? crypto.randomUUID() : Date.now().toString(36) + Math.random().toString(36).slice(2));

async function load() {
  S.settings = await kvGet("settings", { jokes: "rare", geminiProxy: true, theme: "auto" });
  S.providers = await kvGet("providers", null);
  if (!S.providers) { S.providers = [providerFromPreset(PRESETS[0])]; await saveProviders(); }
  S.plugins = await kvGet("plugins", []);
  S.memory = (await all("memory")).filter((m) => !m.deleted);
  S.chats = (await all("chats")).sort((a, b) => b.updatedAt - a.updatedAt);
  applyTheme();
}
function providerFromPreset(p) { return { id: p.id === "krala-free" ? p.id : uid(), presetId: p.id, name: p.name, baseUrl: p.baseUrl, apiKey: p.key || "", models: p.models.slice(), model: p.models[0], contextSize: p.contextSize, headers: {} }; }
const saveProviders = () => kvSet("providers", S.providers);
const saveSettings = () => kvSet("settings", S.settings);
function applyTheme() { document.documentElement.dataset.theme = S.settings.theme === "auto" ? "" : S.settings.theme; }

// ---------------------------------------------------------------- markdown

const esc = (s) => s.replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;").replace(/"/g, "&quot;");
function inline(s) {
  return esc(s)
    .replace(/`([^`\n]+)`/g, "<code>$1</code>")
    .replace(/\*\*([^*\n]+)\*\*/g, "<strong>$1</strong>")
    .replace(/(^|[^*\w])\*([^*\n]+)\*(?!\w)/g, "$1<em>$2</em>")
    .replace(/~~([^~\n]+)~~/g, "<del>$1</del>")
    .replace(/\[([^\]]+)\]\((https?:\/\/[^)\s]+)\)/g, '<a href="$2" target="_blank" rel="noopener">$1</a>')
    .replace(/(^|\s)(https?:\/\/[^\s<]+[^\s<.,;:!?)])/g, '$1<a href="$2" target="_blank" rel="noopener">$2</a>');
}
function markdown(src) {
  // tags some models wrap code in (<random-script>…</random-script>) become code blocks
  src = src.replace(/^<([a-z][\w-]*)>\s*\n([\s\S]*?)\n<\/\1>\s*$/gim, (m, tag, body) =>
    /(^|\n)\s*(def |import |function |const |class |#include|print\()/.test(body) ? "```\n" + body + "\n```" : body);
  const out = []; const lines = src.split("\n"); let para = []; let list = null;
  const flush = () => { if (para.length) out.push("<p>" + para.map(inline).join("<br>") + "</p>"); para = []; };
  const endList = () => { if (list) { out.push("</" + list + ">"); list = null; } };
  for (let i = 0; i < lines.length; i++) {
    const l = lines[i];
    const fence = l.match(/^\s*```\s*([\w+#.-]*)/);
    if (fence) {
      flush(); endList();
      const code = []; i++;
      while (i < lines.length && !/^\s*```/.test(lines[i])) code.push(lines[i++]);
      out.push('<div class="codebox"><div class="bar"><span>' + esc(fence[1] || "code") + '</span><button class="mini copy">copy</button></div><pre><code>' + esc(code.join("\n")) + "</code></pre></div>");
      continue;
    }
    if (!l.trim()) { flush(); endList(); continue; }
    const h = l.match(/^(#{1,6})\s+(.*)/);
    if (h) { flush(); endList(); out.push("<h3>" + inline(h[2]) + "</h3>"); continue; }
    const b = l.match(/^\s*[-*+]\s+(.*)/); const o = l.match(/^\s*\d+[.)]\s+(.*)/);
    if (b || o) {
      flush(); const kind = b ? "ul" : "ol";
      if (list !== kind) { endList(); out.push("<" + kind + ">"); list = kind; }
      out.push("<li>" + inline((b || o)[1]) + "</li>"); continue;
    }
    if (/^\s*>/.test(l)) { flush(); endList(); out.push("<blockquote>" + inline(l.replace(/^\s*>\s?/, "")) + "</blockquote>"); continue; }
    if (/^\s*([-*_])(\s*\1){2,}\s*$/.test(l)) { flush(); endList(); out.push("<hr>"); continue; }
    endList(); para.push(l);
  }
  flush(); endList();
  return out.join("");
}

// ---------------------------------------------------------------- star (same motion as the app)

function makeStar(canvas) {
  const ctx = canvas.getContext("2d"); const path = new Path2D("M0 -150 Q35 -35 150 0 Q35 35 0 150 Q-35 35 -150 0 Q-35 -35 0 -150 Z");
  let mode = "idle", angle = 0, speed = 0, tilt = 0, t = 0, last = 0, nod = 0, radius = 0, orbitA = 0, orbitS = 0, think = 0, trail = [], sparkle = 0, since = 0;
  const ease = (c, g, r, dt) => c + (g - c) * (1 - Math.exp(-r * dt));
  function grad(main) { const g = ctx.createLinearGradient(-130, -130, 130, 130); if (main) { g.addColorStop(0, "#b3121f"); g.addColorStop(.5, "#5a0912"); g.addColorStop(1, "#000"); } else { g.addColorStop(0, "#e0303d"); g.addColorStop(1, "#5a0912"); } return g; }
  function star(x, y, u, deg, main, a) { ctx.save(); ctx.globalAlpha = Math.max(0, Math.min(1, a)); ctx.translate(x, y); ctx.rotate(deg * Math.PI / 180); ctx.scale(u, u); ctx.fillStyle = grad(main); ctx.fill(path); ctx.restore(); }
  function frame(now) {
    const dt = last ? Math.min((now - last) / 1000, .05) : .016; last = now; t += dt;
    const thinking = mode === "thinking", talking = mode === "talking";
    think = thinking ? think + dt : 0;
    const wave = .5 + .5 * Math.sin(t * 2 * Math.PI / 2.2);
    speed = ease(speed, thinking ? 70 + 330 * wave * wave : 0, 2.4, dt); angle += speed * dt;
    if (!thinking && speed < 30) angle = ease(angle, Math.round(angle / 90) * 90, 3, dt);
    angle %= 360;
    radius = ease(radius, thinking && think > .9 ? 22 : 0, 1.8, dt);
    orbitS = ease(orbitS, thinking ? 1.2 + 2.4 * wave : 0, 2, dt); orbitA += orbitS * dt;
    nod += dt * 2 * Math.PI / 2.4; tilt = ease(tilt, talking ? 2.5 * Math.sin(nod) : 0, 4, dt);
    sparkle = ease(sparkle, thinking ? .45 + .55 * Math.min(speed / 400, 1) : 0, 3, dt);
    since += dt; if (since > .03) { since = 0; trail = [[angle, radius * Math.cos(orbitA), radius * Math.sin(orbitA)], ...trail].slice(0, 10); }
    const S2 = canvas.width, c = S2 / 2, unit = S2 / 380 * .86;
    ctx.clearRect(0, 0, S2, S2);
    const ox = radius * Math.cos(orbitA) * unit, oy = radius * Math.sin(orbitA) * unit;
    if (sparkle > .02) for (let i = 0; i < 8; i++) { const a = (angle * 1.4 - 90 - i * 14) * Math.PI / 180, r = 150 * unit; star(c + ox + r * Math.cos(a), c + oy + r * Math.sin(a), unit * (.1 - i * .009) / .86, angle * 2 + i * 25, false, sparkle * (1 - i / 8) * .9); }
    if (sparkle > .02) trail.slice(1).forEach((g, i) => star(c + g[1] * unit, c + g[2] * unit, unit * (1 - .035 * (i + 1)), g[0], false, .2 * (1 - (i + 1) / trail.length) * sparkle));
    const breathe = 1 + .008 * Math.sin(t * 2 * Math.PI / 4);
    star(c + ox, c + oy, unit * (thinking ? .94 : breathe), angle + tilt, true, 1);
    requestAnimationFrame(frame);
  }
  requestAnimationFrame(frame);
  return { set: (m) => { mode = m; } };
}

// ---------------------------------------------------------------- ui

const stars = [];
function setStars(mode) { stars.forEach((s) => s.set(mode)); }
function toast(t) { const d = document.createElement("div"); d.className = "toast"; d.textContent = t; document.body.appendChild(d); setTimeout(() => d.remove(), 3200); }

function groupOf(c) {
  if (c.pinned) return "pinned";
  const d = (Date.now() - c.updatedAt) / 864e5;
  return d < 1 ? "today" : d < 2 ? "yesterday" : d < 7 ? "last 7 days" : d < 30 ? "last 30 days" : "older";
}
function renderList() {
  const q = $("search").value.trim().toLowerCase(); const el = $("chat-list"); el.innerHTML = "";
  let last = "";
  S.chats.filter((c) => !q || (c.title || "").toLowerCase().includes(q)).forEach((c) => {
    const g = groupOf(c);
    if (g !== last) { const h = document.createElement("div"); h.className = "group"; h.textContent = g; el.appendChild(h); last = g; }
    const b = document.createElement("button"); b.className = "chat-row" + (S.current && S.current.id === c.id ? " active" : "");
    b.innerHTML = (c.incognito ? "◌ " : "") + "<span></span>"; b.querySelector("span").textContent = c.title || "new chat";
    b.onclick = () => { openChat(c.id); closeDrawer(); };
    el.appendChild(b);
  });
}
function currentProvider() {
  const c = S.current; const id = c && c.providerId;
  return S.providers.find((p) => p.id === id) || S.providers[0];
}
function renderHeader() {
  $("chat-title").textContent = S.current ? (S.current.title || "new chat") : (S.incognito ? "incognito" : "krala");
  const p = currentProvider(); const m = S.current && S.current.model;
  $("model-btn").textContent = S.current && S.current.providerId ? p.name + " · " + (m || p.model) : "auto · " + (p ? p.name : "no provider");
}
function renderMessages() {
  const box = $("messages"); const atBottom = box.scrollHeight - box.scrollTop - box.clientHeight < 80;
  const inner = document.createElement("div"); inner.className = "inner";
  if (!S.messages.length && !S.live) {
    const greetings = ["hey. what are we stealing today?", "i already took the last slice. talk to me.", "krala's here. spill.", "what's on your mind?"];
    inner.innerHTML = '<div class="empty"><canvas width="220" height="220"></canvas><h2></h2><div>' + (S.incognito ? "incognito: nothing gets remembered" : "") + '</div><div class="chips"></div></div>';
    inner.querySelector("h2").textContent = greetings[(Date.now() / 6e4 | 0) % greetings.length];
    ["plan my week with me", "explain something like i'm five", "help me write a message", "roast my playlist"].forEach((s) => {
      const b = document.createElement("button"); b.className = "chip"; b.textContent = s; b.onclick = () => { $("input").value = s; $("input").focus(); };
      inner.querySelector(".chips").appendChild(b);
    });
    box.innerHTML = ""; box.appendChild(inner);
    const st = makeStar(inner.querySelector("canvas")); stars.push(st);
    return;
  }
  const lastBot = [...S.messages].reverse().find((m) => m.role === "assistant");
  for (const m of S.messages.concat(S.live ? [S.live] : [])) {
    const d = document.createElement("div");
    if (m.role === "user") { d.className = "msg user"; d.textContent = m.content; inner.appendChild(d); continue; }
    d.className = "msg bot";
    if (m.reasoning) {
      const det = document.createElement("details"); det.className = "think"; if (m.live && !m.content) det.open = true;
      det.innerHTML = "<summary>" + (m.live && !m.content ? "thinking…" : "thoughts") + "</summary>"; const p = document.createElement("div"); p.textContent = m.reasoning; det.appendChild(p); d.appendChild(det);
    }
    if (m.live && !m.content && !m.reasoning) { const dots = document.createElement("div"); dots.className = "dots"; dots.innerHTML = "<span></span><span></span><span></span>"; d.appendChild(dots); }
    const body = document.createElement("div"); body.innerHTML = markdown(noDraw(m.content || "")); d.appendChild(body);
    (m.images || []).forEach((u) => { const img = document.createElement("img"); img.className = "drawn"; img.src = u; img.alt = "drawing"; img.loading = "lazy"; d.appendChild(img); });
    if (m.error) { const e = document.createElement("div"); e.className = "err"; e.textContent = m.error; d.appendChild(e); }
    if (!m.live) {
      const a = document.createElement("div"); a.className = "actions";
      a.innerHTML = '<button class="mini" data-a="copy">copy</button>' + (m === lastBot ? '<button class="mini" data-a="regen">regenerate</button>' : "") + '<span class="label"></span>';
      a.querySelector(".label").textContent = [m.providerName, m.model].filter(Boolean).join(" · ");
      a.querySelector('[data-a="copy"]').onclick = () => { navigator.clipboard.writeText(noDraw(m.content || "")).then(() => toast("copied"), () => {}); };
      const rg = a.querySelector('[data-a="regen"]'); if (rg) rg.onclick = regenerate;
      d.appendChild(a);
    }
    inner.appendChild(d);
  }
  box.innerHTML = ""; box.appendChild(inner);
  box.querySelectorAll(".copy").forEach((b) => { b.onclick = () => { navigator.clipboard.writeText(b.closest(".codebox").querySelector("code").textContent).then(() => { b.textContent = "copied"; setTimeout(() => (b.textContent = "copy"), 1500); }, () => {}); }; });
  if (atBottom || S.live) box.scrollTop = box.scrollHeight;
}
function renderComposer() {
  const s = $("send"); s.classList.toggle("stop", S.busy); s.textContent = S.busy ? "■" : "➤"; s.setAttribute("aria-label", S.busy ? "stop" : "send");
}
function renderAll() { renderList(); renderHeader(); renderMessages(); renderComposer(); }
function openDrawer() { $("app").classList.add("drawer"); }
function closeDrawer() { $("app").classList.remove("drawer"); }

async function openChat(id) {
  if (S.busy) return;
  await maybeWriteNotes();
  S.current = S.chats.find((c) => c.id === id) || null; S.incognito = false;
  S.messages = S.current ? (await byChat(id)).sort((a, b) => a.createdAt - b.createdAt) : [];
  renderAll();
}
async function newChat(incognito) { await maybeWriteNotes(); S.current = null; S.messages = []; S.incognito = !!incognito; renderAll(); $("input").focus(); }

// ---------------------------------------------------------------- sending

function memoryText(exceptChat) {
  const ms = S.memory.filter((m) => !m.archivedInto && !m.deleted && m.chatId !== exceptChat)
    .sort((a, b) => (b.pinned - a.pinned) || ((a.kind === "archive") ? -1 : 1) || a.updatedAt - b.updatedAt);
  return ms.map((m) => "[" + (m.pinned ? "pinned" : m.kind === "archive" ? "archive" : m.chatName) + "] " + m.notes.trim()).join("\n");
}
function systemPrompt(chat) {
  const base = (chat && chat.systemPrompt) || S.settings.systemPrompt || DEFAULT_PROMPT;
  const j = JOKES[S.settings.jokes || "rare"];
  return j ? base + " " + j : base;
}
function apiMessages() {
  const list = S.messages.filter((m) => !m.error && (m.role === "user" || m.content));
  const out = list.map((m) => ({ role: m.role, content: (m.prefix ? m.prefix + "\n\n" : "") + (m.role === "assistant" ? noDraw(m.content) : m.content) }));
  if (out.length && out[0].role === "assistant") out.unshift({ role: "user", content: "(krala texted first)" });
  // the newest message gets the time, and a plugin's instructions when it's a /command
  const last = out[out.length - 1];
  if (last && last.role === "user") {
    const now = new Date(); last.content = withSection(last.content, "--now--", "now: " + now.toLocaleString() + " (" + Intl.DateTimeFormat().resolvedOptions().timeZone + ")");
    const m = last.content.match(/(?:^|\n)\/([\p{L}\p{N}_-]+)\s*([\s\S]*)$/u);
    const plug = m && S.plugins.find((p) => p.enabled !== false && !p.deleted && p.name === m[1].toLowerCase());
    if (plug) last.content = withSection(last.content, "--plugin--", "use the plugin /" + plug.name + " now.\ninstructions: " + plug.instructions + (m[2] ? "\ninput: " + m[2] : "") + "\nanswer in normal markdown, code in ``` blocks, never wrap your answer in tags.");
  }
  // trim the oldest (but never the first) to fit the context
  const ctxChars = ((currentProvider() || {}).contextSize || 32000) * 3;
  let total = out.reduce((n, m) => n + m.content.length, 0);
  while (total > ctxChars && out.length > 2) { total -= out[1].content.length; out.splice(1, 1); }
  return out;
}
function orderedProviders() {
  const p = currentProvider(); const rest = S.providers.filter((x) => x !== p);
  return [p].concat(rest).filter(Boolean);
}

async function send(text) {
  text = text.trim(); if (!text || S.busy) return;
  if (!S.providers.length) { toast("add a provider in settings first"); return; }
  const now = Date.now();
  if (!S.current) {
    S.current = { id: uid(), title: text.replace(/\s+/g, " ").split(" ").slice(0, 6).join(" ").slice(0, 42).toLowerCase(), createdAt: now, updatedAt: now, incognito: S.incognito, providerId: null, model: null };
    S.chats.unshift(S.current); if (!S.incognito) await put("chats", S.current);
  }
  const first = !S.messages.some((m) => m.role === "user");
  const msg = { id: uid(), chatId: S.current.id, role: "user", content: text, createdAt: now };
  if (first) msg.prefix = block({ memory: S.current.incognito ? "" : memoryText(S.current.id), system: systemPrompt(S.current), instructions: S.settings.instructions || "" });
  S.messages.push(msg); if (!S.current.incognito) await put("messages", msg);
  await generate();
}

async function generate() {
  S.busy = true; S.ctrl = new AbortController(); setStars("thinking");
  S.live = { id: uid(), chatId: S.current.id, role: "assistant", content: "", reasoning: "", live: true, createdAt: Date.now() + 1 };
  renderAll();
  const api = apiMessages(); let lastErr = null;
  for (const p of orderedProviders()) {
    const model = (S.current.providerId === p.id && S.current.model) || p.model || p.models[0];
    let raw = "";
    try {
      for await (const ev of streamChat(p, model, api, S.ctrl.signal)) {
        if (ev.reasoning) S.live.reasoning += ev.reasoning;
        if (ev.content) raw += ev.content;
        const sp = splitThink(raw);
        S.live.content = stripTags(sp.answer); if (sp.thinking) S.live.reasoning = sp.thinking;
        if (S.live.content) setStars("talking");
        renderMessages();
      }
      if (!stripTags(splitThink(raw).answer) && !draws(raw).length) throw new Error("the reply was empty");
      S.live.providerName = p.name; S.live.model = model; lastErr = null;
      const seed = Math.floor(Math.random() * 1e6);
      S.live.images = draws(raw).slice(0, 2).map((d, i) => drawUrl(d, seed + i));
      break;
    } catch (e) {
      if (e.name === "AbortError") { lastErr = null; break; }
      lastErr = e; if (S.live.content) break; // don't stitch two models together
      S.live.reasoning = "";
    }
  }
  const m = S.live; S.live = null; delete m.live;
  if (lastErr) m.error = (m.content ? "stopped: " : "") + lastErr.message;
  if (m.content || m.error || (m.images && m.images.length)) { S.messages.push(m); if (!S.current.incognito) await put("messages", m); }
  S.current.updatedAt = Date.now(); if (!S.current.incognito) await put("chats", S.current);
  S.chats.sort((a, b) => b.updatedAt - a.updatedAt);
  S.busy = false; S.ctrl = null; setStars("idle"); renderAll();
}
async function regenerate() {
  if (S.busy) return;
  const i = S.messages.map((m) => m.role).lastIndexOf("assistant"); if (i < 0) return;
  const [old] = S.messages.splice(i, 1); await del("messages", old.id);
  await generate();
}

// memory: when you leave a chat, notes get written (same idea as the app)
async function maybeWriteNotes() {
  const c = S.current; if (!c || c.incognito || S.messages.length < 2) return;
  if ((c.notesAt || 0) >= c.updatedAt) return;
  const p = S.providers.find((x) => x.id === S.settings.notesProvider) || S.providers[0]; if (!p) return;
  const transcript = S.messages.filter((m) => m.content).map((m) => (m.role === "user" ? "user: " : "krala: ") + m.content).join("\n").slice(-60000);
  const rules = "you write memory notes for krala, an ai friend app, so she remembers this chat later. read the chat and write exhaustive notes, drop nothing: every fact about the user, decisions, plans, preferences, running jokes, and what was talked about. compact lines starting with '- ', in the chat's language. never write passwords, api keys, card numbers or other secrets. output only the notes.";
  const snapshot = { ...c };
  complete(p, p.model || p.models[0], [{ role: "system", content: rules }, { role: "user", content: "chat name: " + c.title + "\n--- chat ---\n" + transcript + "\n--- end ---" }])
    .then(async (notes) => {
      notes = stripTags(notes); if (!notes) return;
      const e = { id: "chat:" + snapshot.id, kind: "chat", chatId: snapshot.id, chatName: snapshot.title, notes, updatedAt: Date.now(), createdAt: Date.now() };
      await put("memory", e); S.memory = S.memory.filter((m) => m.id !== e.id).concat(e);
      snapshot.notesAt = snapshot.updatedAt; const live = S.chats.find((x) => x.id === snapshot.id); if (live) { live.notesAt = snapshot.updatedAt; await put("chats", live); }
    }).catch(() => {});
}

// ---------------------------------------------------------------- krala key

async function importKey(key) {
  const m = key.trim().match(/^krala_sk_([a-z0-9]{6,32})_([A-Za-z0-9_-]{20,24})$/);
  if (!m) throw new Error("that doesn't look like a krala key");
  const r = await fetch("/api/transfer?id=" + m[1]);
  const j = await r.json(); if (!r.ok) throw new Error(j.error || "couldn't fetch the key");
  const secret = Uint8Array.from(atob(m[2].replace(/-/g, "+").replace(/_/g, "/") + "=="), (c) => c.charCodeAt(0));
  const raw = Uint8Array.from(atob(j.data), (c) => c.charCodeAt(0));
  const k = await crypto.subtle.importKey("raw", secret, "AES-GCM", false, ["decrypt"]);
  let zipped;
  try { zipped = await crypto.subtle.decrypt({ name: "AES-GCM", iv: raw.slice(0, 12) }, k, raw.slice(12)); } catch (_) { throw new Error("this krala key doesn't match its data"); }
  const text = await new Response(new Blob([zipped]).stream().pipeThrough(new DecompressionStream("gzip"))).text();
  const b = JSON.parse(text); if (b.app !== "krala") throw new Error("not a krala bundle");
  let chats = 0;
  for (const c of b.conversations || []) {
    if (c.deleted || c.incognito) continue;
    await put("chats", { id: c.id, title: c.title, pinned: c.pinned, createdAt: c.createdAt, updatedAt: c.lastMessageAt || c.updatedAt, providerId: c.providerId, model: c.model, systemPrompt: c.systemPrompt, notesAt: c.updatedAt });
    chats++;
  }
  for (const msg of b.messages || []) {
    if (msg.deleted || msg.hidden || msg.status === "error") continue;
    await put("messages", { id: msg.id, chatId: msg.conversationId, role: msg.role, content: msg.content, prefix: msg.hiddenPrefix || undefined, model: msg.model, providerName: msg.providerName, createdAt: msg.createdAt });
  }
  for (const e of b.memory || []) if (!e.deleted) await put("memory", { ...e });
  const provs = (b.providers || []).filter((p) => !p.deleted).sort((a, c) => a.priority - c.priority).map((p) => {
    let sec = {}; try { sec = JSON.parse(p.secrets || "{}"); } catch (_) {}
    const models = (() => { try { return JSON.parse(p.models); } catch (_) { return []; } })();
    return { id: p.id, presetId: p.presetId, name: p.name, baseUrl: p.baseUrl, apiKey: sec.apiKey || (p.presetId === "krala-free" ? "free" : ""), headers: sec.headers || {}, models, model: p.defaultModel || models[0], contextSize: p.contextSize };
  });
  if (provs.length) { S.providers = provs; await saveProviders(); }
  if (b.plugins) { S.plugins = b.plugins.filter((p) => !p.deleted); await kvSet("plugins", S.plugins); }
  const st = b.settings || {};
  if (st.systemPrompt && !st.systemPromptIsDefault) S.settings.systemPrompt = st.systemPrompt;
  if (st.customInstructions) S.settings.instructions = st.customInstructions;
  if (st.thiefJokes) S.settings.jokes = st.thiefJokes;
  await saveSettings(); await load(); renderAll();
  return chats;
}

// ---------------------------------------------------------------- dialogs

function dialog(html, wire) {
  const d = $("dlg"); $("dlg-body").innerHTML = html; if (wire) wire($("dlg-body"));
  if (!d.open) d.showModal();
}
const closeDialog = () => $("dlg").close();

function settingsDialog() {
  const p = S.providers;
  dialog(
    "<h2>settings</h2>" +
    "<h3>bring everything from the app</h3><p class='hint'>in the android app: settings → krala key → make a krala key. paste it here.</p>" +
    "<input id='k-key' placeholder='krala_sk_…' autocomplete='off'><div class='row'><button class='btn' id='k-go'>import everything</button></div>" +
    "<h3>providers</h3><p class='hint'>tried top to bottom; if one fails krala moves to the next. keys stay in this browser.</p><div id='plist'></div>" +
    "<div class='row'><select id='preset'>" + PRESETS.map((x) => "<option value='" + x.id + "'>" + x.name + "</option>").join("") + "<option value='custom'>custom (openai compatible)</option></select><button class='btn ghost' id='padd'>add</button></div>" +
    "<h3>personality</h3><label>system prompt</label><textarea id='sp'></textarea><label>your instructions</label><textarea id='ins' style='min-height:70px'></textarea>" +
    "<label>thief and snack jokes</label><select id='jk'><option value='off'>off</option><option value='rare'>rare</option><option value='often'>often</option></select>" +
    "<h3>more</h3><label>theme</label><select id='th'><option value='auto'>system</option><option value='dark'>dark</option><option value='amoled'>amoled</option></select>" +
    "<label><input type='checkbox' id='gp' style='width:auto'> gemini through krala's proxy (google blocks some countries and vpns)</label>" +
    "<div class='row'><button class='btn danger' id='wipe'>delete everything in this browser</button><button class='btn ghost' id='close'>close</button><button class='btn' id='save'>save</button></div>",
    (b) => {
      const list = b.querySelector("#plist");
      const draw = () => {
        list.innerHTML = "";
        p.forEach((x, i) => {
          const c = document.createElement("div"); c.className = "card";
          c.innerHTML = "<div class='t'></div><div class='s'></div><label>api key</label><input type='password' class='pk'><label>model</label><input class='pm' list='ml" + i + "'><datalist id='ml" + i + "'>" + (x.models || []).map((m) => "<option value='" + esc(m) + "'>").join("") + "</datalist><div class='row'><button class='btn ghost up'>up</button><button class='btn danger rm'>remove</button></div>";
          c.querySelector(".t").textContent = (i + 1) + ". " + x.name; c.querySelector(".s").textContent = x.baseUrl;
          const k = c.querySelector(".pk"); k.value = x.apiKey || ""; k.oninput = () => (x.apiKey = k.value.trim());
          const pm = c.querySelector(".pm"); pm.value = x.model || ""; pm.oninput = () => (x.model = pm.value.trim());
          c.querySelector(".up").onclick = () => { if (i > 0) { p.splice(i - 1, 0, p.splice(i, 1)[0]); draw(); } };
          c.querySelector(".rm").onclick = () => { p.splice(i, 1); draw(); };
          list.appendChild(c);
        });
      };
      draw();
      b.querySelector("#padd").onclick = () => {
        const id = b.querySelector("#preset").value;
        if (id === "custom") {
          const url = prompt("base url (before /chat/completions)"); if (!url) return;
          p.push({ id: uid(), name: new URL(url).hostname, baseUrl: url.replace(/\/+$/, ""), apiKey: "", models: [], model: "", contextSize: 32000, headers: {} });
        } else p.push(providerFromPreset(PRESETS.find((x) => x.id === id)));
        draw();
      };
      b.querySelector("#sp").value = S.settings.systemPrompt || DEFAULT_PROMPT;
      b.querySelector("#ins").value = S.settings.instructions || "";
      b.querySelector("#jk").value = S.settings.jokes || "rare";
      b.querySelector("#th").value = S.settings.theme || "auto";
      b.querySelector("#gp").checked = S.settings.geminiProxy !== false;
      b.querySelector("#close").onclick = closeDialog;
      b.querySelector("#save").onclick = async () => {
        const sp = b.querySelector("#sp").value.trim();
        S.settings.systemPrompt = sp && sp !== DEFAULT_PROMPT ? sp : null;
        S.settings.instructions = b.querySelector("#ins").value.trim();
        S.settings.jokes = b.querySelector("#jk").value;
        S.settings.theme = b.querySelector("#th").value;
        S.settings.geminiProxy = b.querySelector("#gp").checked;
        await saveSettings(); await saveProviders(); applyTheme(); closeDialog(); renderAll(); toast("saved");
      };
      b.querySelector("#k-go").onclick = async () => {
        const btn = b.querySelector("#k-go"); btn.disabled = true; btn.textContent = "importing…";
        try { const n = await importKey(b.querySelector("#k-key").value); closeDialog(); toast("imported " + n + " chats, welcome back"); }
        catch (e) { toast(e.message); btn.disabled = false; btn.textContent = "import everything"; }
      };
      b.querySelector("#wipe").onclick = async () => {
        if (b.querySelector("#wipe").dataset.sure !== "1") { b.querySelector("#wipe").dataset.sure = "1"; b.querySelector("#wipe").textContent = "tap again to delete everything"; return; }
        indexedDB.deleteDatabase(DB_NAME); location.reload();
      };
    });
}
function memoryDialog() {
  const live = S.memory.filter((m) => !m.archivedInto && !m.deleted).sort((a, b) => (b.pinned - a.pinned) || b.updatedAt - a.updatedAt);
  dialog("<h2>memory</h2><p class='hint'>krala reads these at the start of every new chat.</p><label>pin a fact</label><input id='pin' placeholder='something krala should always know'><div class='row'><button class='btn' id='pin-go'>pin</button></div><div id='ml'></div><div class='row'><button class='btn ghost' id='close'>close</button></div>", (b) => {
    const ml = b.querySelector("#ml");
    if (!live.length) ml.innerHTML = "<p class='hint'>nothing remembered yet. after a chat ends, notes show up here.</p>";
    live.forEach((m) => {
      const c = document.createElement("div"); c.className = "card";
      c.innerHTML = "<div class='t'></div><div class='s' style='white-space:pre-wrap'></div><div class='row'><button class='btn danger'>forget</button></div>";
      c.querySelector(".t").textContent = m.pinned ? "📌 pinned" : m.kind === "archive" ? "archive" : m.chatName;
      c.querySelector(".s").textContent = m.notes.slice(0, 600);
      c.querySelector("button").onclick = async () => { m.deleted = true; await put("memory", m); S.memory = S.memory.filter((x) => x !== m); c.remove(); };
      ml.appendChild(c);
    });
    b.querySelector("#pin-go").onclick = async () => {
      const v = b.querySelector("#pin").value.trim(); if (!v) return;
      const e = { id: "pin:" + uid(), kind: "chat", chatId: null, chatName: "pinned", notes: v, pinned: true, createdAt: Date.now(), updatedAt: Date.now() };
      await put("memory", e); S.memory.push(e); memoryDialog();
    };
    b.querySelector("#close").onclick = closeDialog;
  });
}
function modelDialog() {
  const opts = [["", "", "auto (top provider first)"]];
  S.providers.forEach((p) => (p.models.length ? p.models : [p.model]).filter(Boolean).forEach((m) => opts.push([p.id, m, p.name + " · " + m])));
  dialog("<h2>model</h2><select id='mm'>" + opts.map((o, i) => "<option value='" + i + "'>" + esc(o[2]) + "</option>").join("") + "</select><div class='row'><button class='btn ghost' id='close'>cancel</button><button class='btn' id='ok'>use it</button></div>", (b) => {
    const cur = S.current ? opts.findIndex((o) => o[0] === (S.current.providerId || "") && (!o[0] || o[1] === S.current.model)) : 0;
    b.querySelector("#mm").value = String(Math.max(0, cur));
    b.querySelector("#close").onclick = closeDialog;
    b.querySelector("#ok").onclick = async () => {
      const o = opts[+b.querySelector("#mm").value];
      if (!S.current) { toast("send a message first, then pick a model for this chat"); closeDialog(); return; }
      S.current.providerId = o[0] || null; S.current.model = o[1] || null; await put("chats", S.current); closeDialog(); renderHeader();
    };
  });
}
function chatMenu() {
  if (!S.current) return;
  const c = S.current;
  dialog("<h2></h2><label>name</label><input id='nm'><div class='row'><button class='btn ghost' id='pin'></button><button class='btn ghost' id='exp'>export .md</button><button class='btn danger' id='rm'>delete</button><button class='btn' id='ok'>save</button></div>", (b) => {
    b.querySelector("h2").textContent = c.title || "chat"; b.querySelector("#nm").value = c.title || "";
    b.querySelector("#pin").textContent = c.pinned ? "unpin" : "pin";
    b.querySelector("#pin").onclick = async () => { c.pinned = !c.pinned; await put("chats", c); closeDialog(); renderList(); };
    b.querySelector("#ok").onclick = async () => { c.title = b.querySelector("#nm").value.trim() || c.title; await put("chats", c); closeDialog(); renderAll(); };
    b.querySelector("#exp").onclick = () => {
      const md = "# " + c.title + "\n\n" + S.messages.map((m) => "**" + (m.role === "user" ? "you" : "krala") + "**  \n" + noDraw(m.content || "")).join("\n\n");
      const a = document.createElement("a"); a.href = URL.createObjectURL(new Blob([md], { type: "text/markdown" })); a.download = (c.title || "krala-chat") + ".md"; a.click();
    };
    b.querySelector("#rm").onclick = async () => {
      for (const m of S.messages) await del("messages", m.id);
      await del("chats", c.id); S.chats = S.chats.filter((x) => x !== c); closeDialog(); newChat();
    };
  });
}

// ---------------------------------------------------------------- start

(async function start() {
  await load();
  stars.push(makeStar($("side-star")), makeStar($("top-star")));
  $("new-chat").onclick = () => { newChat(false); closeDrawer(); };
  $("new-incognito").onclick = () => { newChat(true); closeDrawer(); };
  $("menu").onclick = openDrawer; $("scrim").onclick = closeDrawer;
  $("search").oninput = renderList;
  $("open-settings").onclick = () => { closeDrawer(); settingsDialog(); };
  $("open-memory").onclick = () => { closeDrawer(); memoryDialog(); };
  $("model-btn").onclick = modelDialog;
  $("chat-more").onclick = chatMenu;
  const input = $("input");
  const grow = () => { input.style.height = "auto"; input.style.height = Math.min(input.scrollHeight, innerHeight * .4) + "px"; };
  input.addEventListener("input", grow);
  input.addEventListener("keydown", (e) => {
    // enter sends on pc, shift+enter is a new line; phones keep enter for new lines
    if (e.key === "Enter" && !e.shiftKey && matchMedia("(pointer: fine)").matches) { e.preventDefault(); $("composer").requestSubmit(); }
  });
  $("composer").onsubmit = (e) => {
    e.preventDefault();
    if (S.busy) { S.ctrl && S.ctrl.abort(); return; }
    const t = input.value; input.value = ""; grow(); send(t);
  };
  addEventListener("pagehide", () => { maybeWriteNotes(); });
  document.addEventListener("visibilitychange", () => { if (document.visibilityState === "hidden") maybeWriteNotes(); });
  if (S.chats.length) await openChat(S.chats[0].id); else renderAll();
  if ("serviceWorker" in navigator) navigator.serviceWorker.register("/sw.js").catch(() => {});
  if (!(await kvGet("welcomed", false))) {
    await kvSet("welcomed", true);
    dialog("<h2>hey, i'm krala</h2><p>your ai friend, now in the browser. it works right away for free. on iphone or ipad: share → <b>add to home screen</b> and i open like an app.</p><p class='hint'>already using krala on android? settings → krala key, then paste it in settings here and everything comes along.</p><div class='row'><button class='btn ghost' id='set'>i have a krala key</button><button class='btn' id='go'>start</button></div>",
      (b) => { b.querySelector("#go").onclick = closeDialog; b.querySelector("#set").onclick = settingsDialog; });
  }
})();
