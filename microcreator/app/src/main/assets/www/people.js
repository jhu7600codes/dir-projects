// citizens of your nation, and the online world: explore nations, your citizenships, your account.
import * as C from "./core.js";
import { paperSvg, PAPERS, personNo, mapSvg } from "./cards.js";
import { armsSvg } from "./arms.js";
import { me, setMe, rpc } from "./net.js";
const $ = (s) => document.querySelector(s), { esc } = C;
let U; export const init = (ui) => { U = ui; };
const say = (e) => U.toast(e.message || "that didn't work");
const field = (id, label, val = "", extra = "") => `<label class="fld"><span>${label}</span><input class="txt" id="${id}" value="${esc(val)}" autocomplete="off" ${extra} ${U.on(() => {})}></label>`;
const val = (id) => $("#" + id).value.trim();
// a button that can't be pressed twice while the server thinks
const busy = (label, icon, fn, cls) => U.btn(label, icon, async (el) => { el.disabled = true; try { await fn(); } catch (e) { say(e); } el.disabled = false; }, cls);
const thumb = (t) => { try { return C.clean({ ...t, flag: t.flag }); } catch { return C.nation(String(t?.name ?? "")); } };

// ---------- papers ----------
let paper = "id";
export const papers = (n, p, extra = () => "") => {
  const c = paperSvg(n, p, paper), out = async (how) => { try { U.deliver(how, `${U.slug({ name: p.name })}-${paper}.png`, "image/png", await U.toPng(c.svg, c.w * 1.5, c.h * 1.5)); } catch { U.toast("couldn't make the picture"); } };
  U.sheet(() => U.head(esc(p.name)) + U.chips(PAPERS, paper, (v) => { paper = v; papers(n, p, extra); }) + `<div class="paper">${c.svg}</div><div class="btns" style="margin-top:14px">${U.btn("save", "download", () => out("save"))}${U.btn("share", "share-2", () => out("share"), "main")}</div>${extra()}`);
};

// ---------- citizens on this phone ----------
const nextNo = (n) => n.people.reduce((a, p) => Math.max(a, p.no), 0) + 1;
const face = (p) => (p.photo ? `<img class="face" src="${p.photo}" alt="">` : `<span class="face">${esc([...p.name][0] ?? "?")}</span>`);
const edit = (n, p, fresh) => {
  let shot = p.photo;
  const show = (keep) => U.sheet(() => U.head(fresh ? "new citizen" : "change citizen") + `<div class="line"><span class="facebig">${face({ ...p, photo: shot })}</span><div class="btns">${U.btn(shot ? "other photo" : "add a photo", "image", () => U.pickFile("image/*", async (f) => { const url = URL.createObjectURL(f), was = grab(); try { const im = await U.loadImg(url), k = Math.max(360 / im.naturalWidth, 480 / im.naturalHeight), c = Object.assign(document.createElement("canvas"), { width: 360, height: 480 }); c.getContext("2d").drawImage(im, (360 - im.naturalWidth * k) / 2, (480 - im.naturalHeight * k) / 2, im.naturalWidth * k, im.naturalHeight * k); shot = c.toDataURL("image/jpeg", 0.85); show(was); } catch { U.toast("can't open that picture"); } finally { URL.revokeObjectURL(url); } }))}${shot ? U.btn("remove", "x", () => { const was = grab(); shot = null; show(was); }) : ""}</div></div>` +
    field("pn", "name", keep?.name ?? p.name, 'maxlength="40"') + field("pr", "role", keep?.role ?? p.role, 'maxlength="40" placeholder="citizen"') + `<div class="two">${field("pno", "number", keep?.no ?? p.no, 'type="number" inputmode="numeric" min="1"')}${field("ps", "since", keep?.since ?? p.since, 'type="date"')}</div>` +
    `<div class="btns" style="margin-top:14px">${U.btn("save", "check", () => { const g = grab(); if (!g.name) return U.toast("they need a name"); const q = C.cleanPerson({ ...g, no: +g.no || p.no, photo: shot }); if (fresh) n.people.push(q); else n.people[n.people.indexOf(p)] = q; U.save(); U.close(); citizens(n); }, "main")}</div>`);
  const grab = () => ({ name: val("pn"), role: val("pr"), no: val("pno"), since: val("ps") });
  show();
};
const copyBox = (title, note, code) => U.sheet(() => U.head(title) + `<p class="note" style="margin-bottom:12px">${note}</p><textarea class="txt" readonly aria-label="${title}" ${U.on(() => {})}>${esc(code)}</textarea><div class="btns" style="margin-top:12px">${U.btn("copy", "copy", async () => { await U.copy(code); U.close(); U.toast("copied"); }, "main")}</div>`);
const sendPass = async (n, p) => copyBox("citizenship code", `send this to ${esc(p.name)}. they paste it in MicroCreator, or on your website, and get their papers.`, await C.passCode(n, p));
const askSheet = (n) => U.sheet(() => U.head("paste an application") + `<p class="note" style="margin-bottom:12px">people get this code from the citizenship page of your website, when the nation isn't online.</p><textarea class="txt" id="askc" placeholder="mca1.…" aria-label="application code" autocapitalize="off" spellcheck="false" ${U.on(() => {})}></textarea><div class="btns" style="margin-top:12px">${U.btn("open it", "check", () => {
  let a; try { a = C.readAsk($("#askc").value); } catch { return U.toast("that code doesn't work. copy the whole thing and try again"); }
  U.sheet(() => U.head("application") + asked(a, a.to && a.to !== n.name ? `they wrote to ${esc(a.to)}` : "") + field("role", "role", "citizen", 'maxlength="40"') + `<div class="btns" style="margin-top:14px">${U.btn("no", "x", U.close, "bad")}${U.btn("make them a citizen", "check", () => { if (n.people.length >= 500) return U.toast("500 citizens is the limit on a phone"); const p = C.cleanPerson({ name: a.name, role: val("role"), no: nextNo(n) }); n.people.push(p); U.save(); citizens(n); sendPass(n, p); }, "main")}</div>`);
}, "main")}</div>`);
const asked = (a, small = "") => `<h2 style="font-size:20px">${esc(a.name)}</h2>${small ? `<p class="note">${small}</p>` : ""}<p style="margin-top:8px;user-select:text">${a.why ? esc(a.why) : `<span class="note">they didn't say why.</span>`}</p>`;

let net = { id: null, people: null }; // online citizens of the open nation
const load = async (n) => { if (!me.token || !n.online) return; try { const people = await rpc("people", { p_code: n.online.code }); if (U.S.n !== n) return; net = { id: n.id, people }; if ($("#npb") && U.S.np === "citizens") draw(n); } catch (e) { if (U.S.n !== n) return; if (e.message === "only citizens can see this") { delete n.online; U.save(); draw(n); } else say(e); } };
export const publish = async (n, opts = {}) => {
  const o = { listed: 1, open: 1, ...n.online, ...opts };
  const { code } = await rpc("publish", { p_code: n.online?.code ?? null, p_data: C.forShare(n), p_listed: !!o.listed, p_open: !!o.open });
  n.online = { code, listed: o.listed ? 1 : 0, open: o.open ? 1 : 0, at: Date.now() }; U.save();
};
const goOnline = async (n) => {
  if (!me.token) return account(() => goOnline(n));
  let mine; try { mine = (await rpc("me")).nations; } catch (e) { say(e); return me.token ? 0 : account(() => goOnline(n)); }
  let listed = 1;
  const show = () => U.sheet(() => U.head("put it online") + `<p class="note">people can see the flag, arms, map, history, laws and news, and apply for citizenship. photos and citizens on this phone stay here${n.place?.areas.length ? (n.place.share ? ". <b>the real place is included</b>, you turned that on in the map" : ", and so does the real place") : ""}.</p><div class="line"><span>show it in explore</span><button class="toggle ${listed ? "on" : ""}" role="switch" aria-checked="${!!listed}" aria-label="show it in explore" ${U.on(() => { listed = 1 - listed; show(); })}></button></div><p class="note" style="margin-bottom:12px">${listed ? "anyone can find it." : "only people with the code can open it."}</p><div class="btns">${busy("put it online", "globe", async () => { await publish(n, { listed }); U.close(); citizens(n); U.toast("it's online"); }, "main")}</div>${mine.length ? `<h2>or link one that's already online</h2>` + mine.map((x) => U.item("link", esc(x.name), () => { n.online = { code: x.code, listed: x.listed ? 1 : 0, open: x.open ? 1 : 0 }; U.save(); U.close(); citizens(n); }, x.code)).join("") : ""}`);
  show();
};
const onlinePart = (n) => {
  if (!n.online) return `<h2>online</h2><p class="note">put ${esc(n.name || "your nation")} online and people can find it and apply from their own phone or your website.</p><div class="btns" style="margin-top:10px">${U.btn("put it online", "globe", () => goOnline(n), "main")}</div>`;
  if (!me.token) return `<h2>online</h2><p class="note">log in to see who applied.</p><div class="btns" style="margin-top:10px">${U.btn("log in", "user", () => account(() => citizens(n)), "main")}</div>`;
  const o = n.online, P = net.id === n.id ? net.people : null, wait = P?.filter((p) => p.status === "pending") ?? [], in_ = P?.filter((p) => p.status === "citizen") ?? [];
  const sw = (label, k) => `<div class="line"><span>${label}</span><button class="toggle ${o[k] ? "on" : ""}" role="switch" aria-checked="${!!o[k]}" aria-label="${label}" ${U.on(async (el) => { el.disabled = true; try { await publish(n, { [k]: o[k] ? 0 : 1 }); } catch (e) { say(e); } draw(n); })}></button></div>`;
  return `<div class="hd"><b>online</b><div>${U.ib("refresh-cw", "check for new applications", () => { load(n); U.toast("checking"); })}</div></div>` +
    (wait.length ? `<h2>waiting for you</h2>` + wait.map((p) => row(p, p.why || "no message", () => decide(n, p))).join("") : `<p class="note">${P ? "no new applications." : "loading…"}</p>`) +
    in_.map((p) => row(p, `${p.role}, ${personNo({ ...p, net: 1 })}`, () => netMenu(n, p))).join("") +
    `<div class="line" style="margin-top:8px"><span>nation code <b style="user-select:text">${o.code}</b></span>${U.ib("copy", "copy the code", async () => { await U.copy(o.code); U.toast("copied"); })}</div>${sw("show it in explore", "listed")}${sw("taking new citizens", "open")}<div class="btns" style="margin-top:8px">${busy("take it offline", "trash", async () => U.ask("take it offline? online citizens and applications get deleted too", "take it offline", async () => { try { await rpc("unpublish", { p_code: o.code }); delete n.online; net = { id: null }; U.save(); citizens(n); } catch (e) { say(e); } }), "bad")}${busy("update it", "upload", async () => { await publish(n); U.toast("updated"); draw(n); }, "main")}</div>`;
};
const row = (p, small, fn) => `<button class="item" ${U.on(fn)}>${face(p)}<span>${esc(p.name)}<small class="cut">${esc(small)}</small></span></button>`;
const decide = (n, p) => U.sheet(() => U.head("application") + asked(p) + field("role", "role", "citizen", 'maxlength="40"') + `<div class="btns" style="margin-top:14px">${busy("turn down", "x", async () => { await rpc("decide", { p_id: p.id, p_ok: false, p_role: "" }); U.close(); load(n); }, "bad")}${busy("make them a citizen", "check", async () => { await rpc("decide", { p_id: p.id, p_ok: true, p_role: val("role") }); U.close(); U.toast(`${p.name} is a citizen now`); load(n); }, "main")}</div>`);
const asPerson = (p) => ({ name: p.name, role: p.role, no: p.no ?? 0, since: String(p.since ?? "").slice(0, 10) || new Date().toISOString().slice(0, 10), net: 1 });
const netMenu = (n, p) => papers(n, asPerson(p), () => `<div style="height:8px"></div>` + U.item("star", "change role", () => U.sheet(() => U.head(esc(p.name)) + field("role", "role", p.role, 'maxlength="40"') + `<div class="btns" style="margin-top:14px">${busy("save", "check", async () => { await rpc("role", { p_id: p.id, p_role: val("role") }); U.close(); load(n); }, "main")}</div>`)) + U.item("trash", "remove citizen", () => U.ask(`remove ${esc(p.name)}?`, "remove", async () => { try { await rpc("remove", { p_id: p.id }); load(n); } catch (e) { say(e); } }), "", "bad"));
const localMenu = (n, p) => papers(n, p, () => `<div style="height:8px"></div>` + U.item("pencil", "change", () => edit(n, p)) + U.item("link", "citizenship code", () => sendPass(n, p), "send it to them so they get their papers") + U.item("trash", "remove citizen", () => U.ask(`remove ${esc(p.name)}?`, "remove", () => { n.people.splice(n.people.indexOf(p), 1); U.save(); citizens(n); }), "", "bad"));
const draw = (n) => { const el = $("#npb"); if (!el) return; U.render(el, () => `<div class="form"><h2>on this phone</h2>${n.people.length ? [...n.people].sort((a, b) => a.no - b.no).map((p) => row(p, `${p.role}, ${personNo(p)}`, () => localMenu(n, p))).join("") : `<p class="note">nobody yet. add yourself first, every nation needs one.</p>`}
  <div class="btns" style="margin:12px 0 26px">${U.btn("add a citizen", "plus", () => { if (n.people.length >= 500) return U.toast("500 citizens is the limit on a phone"); edit(n, { name: "", role: n.people.length ? "citizen" : "founder", no: nextNo(n), since: new Date().toISOString().slice(0, 10) }, true); })}${U.btn("paste an application", "scroll-text", () => askSheet(n))}</div>${onlinePart(n)}</div>`); };
export const citizens = (n) => { if (U.S.n !== n || !$("#npb")) return; draw(n); load(n); };

// ---------- account ----------
export const account = (then) => {
  let fresh = true, name = "", pass = "";
  const show = () => U.sheet(() => U.head(fresh ? "make an account" : "log in") + U.chips([[true, "new account"], [false, "log in"]], fresh, (v) => { name = $("#un").value; pass = $("#up").value; fresh = v; show(); }) + field("un", fresh ? "name, but not your real one" : "name", name, 'maxlength="20" autocapitalize="off" spellcheck="false"') + field("up", "password", pass, 'type="password" maxlength="72"') + (fresh ? `<p class="note" style="margin-top:8px">there's no email, so nobody can reset a forgotten password. write it down.</p>` : "") +
    `<div class="btns" style="margin-top:14px">${busy(fresh ? "make account" : "log in", "check", async () => { setMe(await rpc(fresh ? "signup" : "login", { p_name: val("un"), p_pass: $("#up").value }, false)); U.close(); then?.(); }, "main")}</div>`);
  show();
};
const accountPage = () => me.token ? `<div class="line"><span>logged in as <b>${esc(me.name)}</b></span></div>` + U.item("key-round", "change password", () => U.sheet(() => U.head("change password") + field("po", "old password", "", 'type="password" maxlength="72"') + field("pw", "new password", "", 'type="password" maxlength="72"') + `<div class="btns" style="margin-top:14px">${busy("change it", "check", async () => { setMe(await rpc("password", { p_old: $("#po").value, p_new: $("#pw").value })); U.close(); U.toast("changed. other phones got logged out"); }, "main")}</div>`)) +
  U.item("log-out", "log out", async () => { try { await rpc("logout"); } catch { /* gone either way */ } setMe(null); world(); }) +
  U.item("trash", "delete account", () => U.sheet(() => U.head("delete account") + `<p class="note">this deletes your account, your online nations and your citizenships for good. nations on this phone stay.</p>` + field("pw", "password", "", 'type="password" maxlength="72"') + `<div class="btns" style="margin-top:14px">${busy("delete it all", "trash", async () => { await rpc("delete", { p_pass: $("#pw").value }); setMe(null); U.close(); world(); U.toast("account deleted"); }, "bad")}</div>`), "", "bad")
  : `<p class="note">with an account you can put nations online and join other people's. it's just a name and a password.</p><div class="btns" style="margin-top:12px">${U.btn("make an account or log in", "user", () => account(world), "main")}</div>`;

// ---------- the world ----------
const kept = () => { try { return JSON.parse(localStorage.getItem("mc.passes") ?? "[]"); } catch { return []; } };
let page = "explore", found = [], text = "", more = false, seq = 0;
const nat = (x, small, fn) => { const t = thumb(x.thumb); return `<div class="nat"><button class="open" ${U.on(fn)}><span class="pic">${C.flagSvg(t, 300)}</span><span class="nm">${esc(x.name ?? x.nation)}</span><span class="sub">${esc(small)}</span></button></div>`; };
const people = (k) => (k === 1 ? "1 citizen" : `${k} citizens`);
export const world = async (p = page) => {
  page = typeof p === "string" ? p : page; const mine = ++seq; U.S.world = true;
  U.render($("#view"), () => `<div class="home scroll"><header><div class="hdl">${U.ib("arrow-left", "back", U.home)}<h1>world</h1></div></header><div class="wpage">${U.chips([["explore", "explore"], ["passes", "my citizenships"], ["account", "account"]], page, world)}<div id="wbody"></div></div></div>`);
  const put = (html) => { if (mine === seq && $("#wbody")) U.render($("#wbody"), html); };
  if (page === "account") return put(accountPage);
  put(() => `<p class="note">loading…</p>`);
  if (page === "explore") { found = []; return browse(put, mine); }
  let P = [], err = ""; if (me.token) try { P = (await rpc("me")).passes; } catch (e) { err = e.message; }
  const L = kept();
  put(() => `${err ? `<p class="note">${esc(err)}</p>` : ""}${P.length + L.length ? "" : `<p class="note">you're not a citizen anywhere yet. find a nation in explore, or paste a code someone sent you.</p>`}<div class="grid flat">${P.map((x) => nat(x, x.status === "citizen" ? x.role : x.status === "pending" ? "waiting for an answer" : "turned down", () => {
    const go = (label, q) => U.item("log-out", label, () => U.ask(q, label, async () => { try { await rpc("remove", { p_id: x.id }); world(); } catch (e) { say(e); } }), "", "bad");
    if (x.status === "citizen") papers(thumb(x.thumb), asPerson(x), () => `<div style="height:8px"></div>` + U.item("flag", "see the nation", () => visit(x.code)) + go("leave this nation", `leave ${esc(x.nation)}?`));
    else U.sheet(() => U.head(esc(x.nation)) + `<p class="note">${x.status === "pending" ? "they haven't answered yet." : "they turned you down. you can try again."}</p>` + U.item("flag", "see the nation", () => visit(x.code)) + go(x.status === "pending" ? "take it back" : "forget it", "remove this application?"));
  })).join("")}${L.map((x, i) => { const n = C.clean(x.nation), q = C.cleanPerson(x.person); return nat({ name: n.name, thumb: x.nation }, q.role, () => papers(n, q, () => `<div style="height:8px"></div>` + U.item("trash", "remove from this phone", () => U.ask("remove this citizenship?", "remove", () => { L.splice(i, 1); localStorage.setItem("mc.passes", JSON.stringify(L)); world(); }), "", "bad"))); }).join("")}</div><div class="btns" style="margin-top:20px">${U.btn("paste a citizenship code", "scroll-text", passSheet)}</div>`);
};
const passSheet = () => U.sheet(() => U.head("paste a citizenship code") + `<textarea class="txt" id="passc" placeholder="mcp1.…" aria-label="citizenship code" autocapitalize="off" spellcheck="false" ${U.on(() => {})}></textarea><div class="btns" style="margin-top:12px">${U.btn("add it", "check", async () => { let r; try { r = await C.readPass($("#passc").value); } catch { return U.toast("that code doesn't work. copy the whole thing and try again"); } try { localStorage.setItem("mc.passes", JSON.stringify([...kept(), { nation: C.mini(r.nation), person: r.person }])); } catch { return U.toast("no space left for it"); } U.close(); world("passes"); }, "main")}</div>`);
const browse = async (put, mine) => {
  let j; try { j = await rpc("browse", { p_text: text, p_before: found.at(-1)?.id ?? null }, false); } catch (e) { return put(() => `<p class="note">${esc(e.message)}</p><div class="btns" style="margin-top:12px">${U.btn("try again", "refresh-cw", () => world())}</div>`); }
  if (mine !== seq) return; found.push(...j); more = j.length === 20;
  put(() => `<form class="find flat" id="wfind"><input class="txt" id="wq" type="search" enterkeyhint="search" placeholder="name or nation code" aria-label="search nations" value="${esc(text)}" ${U.on(() => {})}><button class="ib" type="submit" aria-label="search">${U.ic("search")}</button></form>${found.length ? `<div class="grid flat">${found.map((x) => nat(x, people(x.people), () => visit(x.code))).join("")}</div>` : `<p class="note">${text ? "nothing with that name." : "no nations online yet. yours could be the first."}</p>`}${more ? `<div class="btns" style="margin-top:20px">${U.btn("show more", "plus", () => browse(put, mine))}</div>` : ""}`);
  $("#wfind")?.addEventListener("submit", (e) => { e.preventDefault(); text = $("#wq").value.trim(); if (/^[A-Z2-9]{8}$/.test(text)) { const c = text; text = ""; return visit(c); } world("explore"); });
};
const visit = async (code) => {
  let v, n; try { v = await rpc("nation", { p_code: code }); n = C.clean(v.data); } catch (e) { return say(e.message === "log in again" ? { message: "you got logged out. log in again" } : e); }
  const facts = C.FACTS.filter(([k]) => n.info[k] && k !== "motto");
  U.sheet(() => U.head(esc(n.name)) + `<div class="paper">${C.flagSvg(n)}</div><p style="margin:12px 0 2px">${n.info.motto ? `<i>${esc(n.info.motto)}</i>` : ""}</p><p class="note">by ${esc(v.by)}, ${people(v.people)}</p>
    <div class="btns" style="margin:14px 0">${v.mine ? "" : v.status === "citizen" ? U.btn("see the citizens", "users", () => fellows(n, code), "main") : v.status === "pending" ? `<p class="note">you applied. they haven't answered yet.</p>` : v.open ? U.btn("apply for citizenship", "user", () => applyTo(n, code), "main") : `<p class="note">not taking new citizens right now.</p>`}</div>
    ${n.arms ? `<div style="max-width:170px;margin:0 auto 14px">${armsSvg(n)}</div>` : ""}<div class="map">${mapSvg(n)}</div>${facts.map(([k, l]) => `<div class="line"><span>${l}</span><b style="font-weight:500;text-align:right">${esc(n.info[k])}</b></div>`).join("")}
    ${n.lore ? `<h2>history</h2><p class="pre">${esc(n.lore)}</p>` : ""}${n.laws.length ? `<h2>laws</h2>${n.laws.map((l, i) => `<p class="pre"><b>${i + 1}. ${esc(l.t)}</b>\n${esc(l.b)}</p>`).join("")}` : ""}${n.news.length ? `<h2>news</h2>${n.news.map((l) => `<p class="pre"><b>${esc(l.t)}</b>\n${esc(l.b)}</p>`).join("")}` : ""}
    ${v.mine ? "" : `<div style="height:10px"></div>` + U.item("flag", "report this nation", () => (me.token ? U.sheet(() => U.head("report") + field("rw", "what's wrong with it?", "", 'maxlength="500"') + `<div class="btns" style="margin-top:14px">${busy("send", "check", async () => { await rpc("report", { p_code: code, p_why: val("rw") }); U.close(); U.toast("thanks, sent"); }, "main")}</div>`) : account(() => visit(code))), "", "bad")}`);
};
const applyTo = (n, code) => {
  if (!me.token) return account(() => applyTo(n, code));
  U.sheet(() => U.head("join " + esc(n.name)) + field("an", "name on your papers, not your real one", me.name, 'maxlength="40"') + `<label class="fld"><span>why do you want to join?</span><textarea class="txt" id="aw" maxlength="400" ${U.on(() => {})}></textarea></label><p class="note" style="margin-top:8px">only the owner sees your message. don't put your address or phone number in it.</p><div class="btns" style="margin-top:14px">${busy("apply", "check", async () => { await rpc("apply", { p_code: code, p_name: val("an"), p_why: val("aw") }); U.close(); U.toast("sent. the answer shows up in my citizenships"); world("passes"); }, "main")}</div>`);
};
const fellows = async (n, code) => { try { const P = await rpc("people", { p_code: code }); U.sheet(() => U.head("citizens of " + esc(n.name)) + P.map((p) => `<div class="line"><span>${esc(p.name)}, ${esc(p.role)}</span>${personNo({ ...p, net: 1 })}</div>`).join("")); } catch (e) { say(e); } };
