// the online side: accounts, published nations, citizenship. all rules live in server/schema.sql.
export const API = "https://kicqdpzodcwiuzrdriie.supabase.co", KEY = "sb_publishable_hwEmdxrj1_TsoUAzkeqxMA_K_nh5qBa"; // public on purpose, the tables are locked
export const me = JSON.parse(localStorage.getItem("mc.me") ?? "null") ?? { name: "", token: null };
export const setMe = (m) => { me.name = m?.name ?? ""; me.token = m?.token ?? null; localStorage.setItem("mc.me", JSON.stringify(me)); };
export const rpc = async (fn, args = {}, auth = true) => {
  let r;
  try { r = await fetch(`${API}/rest/v1/rpc/mc_${fn}`, { method: "POST", signal: AbortSignal.timeout(20000), headers: { apikey: KEY, "content-type": "application/json" }, body: JSON.stringify(auth ? { p_token: me.token, ...args } : args) }); }
  catch { throw new Error("can't reach the server. check your internet"); }
  const j = await r.json().catch(() => null);
  if (!r.ok) { if (j?.message === "log in again") setMe(null); throw new Error(r.status === 400 && j?.code === "P0001" ? j.message : "the server had a problem, try again later"); }
  if (j?.error) throw new Error(j.error);
  return j;
};
