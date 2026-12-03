// reads a krala key's sealed bundle for the web app (supabase is slow in some places; the
// site reaches it from frankfurt). the bundle is encrypted; only the key holder can open it.
export const config = { runtime: "edge", regions: ["fra1"] };

const SUPABASE = "https://xapllhxqppdaeprsyfix.supabase.co";
const KEY = "sb_publishable_x4gytLbwd9aXbagPRrJT7Q_-D3B8YUI";

export default async function handler(req) {
  const id = new URL(req.url).searchParams.get("id") || "";
  if (!/^[a-z0-9]{6,32}$/.test(id)) return Response.json({ error: "bad key" }, { status: 400 });
  const r = await fetch(`${SUPABASE}/rest/v1/rpc/get_transfer`, {
    method: "POST",
    headers: { apikey: KEY, "content-type": "application/json" },
    body: JSON.stringify({ transfer_id: id }),
  });
  const data = r.ok ? await r.json() : null;
  if (!data) return Response.json({ error: "this krala key expired or doesn't exist" }, { status: 404 });
  return Response.json({ data }, { headers: { "cache-control": "no-store" } });
}
