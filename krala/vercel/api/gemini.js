// krala's second gemini proxy, for when supabase is slow or blocked. runs in frankfurt.
// forwards the openai compatible gemini endpoint with the caller's own key (x-krala-key);
// only google style keys are accepted, nothing is stored.
export const config = { runtime: "edge", regions: ["fra1"] };

const UPSTREAM = "https://generativelanguage.googleapis.com/v1beta/openai/";
const PASS = ["content-type", "retry-after", "x-ratelimit-remaining-requests", "x-ratelimit-reset-requests"];

export default async function handler(req) {
  const url = new URL(req.url);
  const path = (url.searchParams.get("path") || "").replace(/^\/+/, "");
  if (!/^(chat\/completions|models|embeddings)$/.test(path)) {
    return Response.json({ error: { message: "unknown path" } }, { status: 404 });
  }
  const key = req.headers.get("x-krala-key") || "";
  if (!/^AIza[0-9A-Za-z_\-]{20,}$/.test(key)) {
    return Response.json({ error: { message: "missing or invalid gemini key" } }, { status: 401 });
  }
  const body = req.method === "GET" || req.method === "HEAD" ? undefined : await req.arrayBuffer();
  const upstream = await fetch(UPSTREAM + path, {
    method: req.method,
    headers: {
      Authorization: "Bearer " + key,
      "Content-Type": req.headers.get("content-type") || "application/json",
      Accept: req.headers.get("accept") || "*/*",
    },
    body,
  });
  const headers = new Headers();
  for (const h of PASS) { const v = upstream.headers.get(h); if (v) headers.set(h, v); }
  headers.set("Cache-Control", "no-cache");
  return new Response(upstream.body, { status: upstream.status, headers });
}
