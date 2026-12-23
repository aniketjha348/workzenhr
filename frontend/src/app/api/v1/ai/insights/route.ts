import { requestInsight } from "@/lib/ai/neon-gateway";

// Server-side AI insight endpoint: the C3 "server action" seam the
// AIInsightPanel / AIInsightWidget contract asks for. The gateway API key
// lives only in server env (NEON_AI_API_KEY); the browser never imports
// the gateway and never sees the key.
//
// Contract mirrors the gateway result:
// - 200 { status: "ok", text, model }        model replied
// - 200 { status: "unavailable", reason }    gateway not configured (the UI
//   shows the unavailable posture, never a fabricated answer)
// - 502 { status: "error", reason }          transport/HTTP/parse failure
// - 400 { error }                            malformed body, blank prompt or
//   prompt over the size cap (prompt-bloat guard)
//
// Requests are same-origin from the signed-in SPA (session cookies), the
// route is POST-only, prompt sizes are capped, and nothing is logged or
// stored here.

// NOTE: no `export const runtime`/`dynamic` segment config here: this Next
// version runs with cacheComponents enabled, which rejects per-route runtime
// and dynamic overrides (build error "Route segment config ... is not
// compatible with nextConfig.cacheComponents"). A POST route handler that
// reads the request body is never statically prerendered, so the default
// behaviour is already what we want.

const MAX_SYSTEM_CHARS = 4_000;
const MAX_USER_CHARS = 12_000;

export async function POST(request: Request) {
  let body: unknown;
  try {
    body = await request.json();
  } catch {
    return Response.json({ error: "Invalid JSON body." }, { status: 400 });
  }
  const record = typeof body === "object" && body !== null ? (body as Record<string, unknown>) : {};
  const system = typeof record.system === "string" ? record.system.trim() : "";
  const user = typeof record.user === "string" ? record.user.trim() : "";
  if (system === "" || user === "") {
    return Response.json({ error: "`system` and `user` prompts are required." }, { status: 400 });
  }
  if (system.length > MAX_SYSTEM_CHARS || user.length > MAX_USER_CHARS) {
    return Response.json({ error: "Prompt is too long." }, { status: 400 });
  }

  const result = await requestInsight({ system, user });
  if (result.status === "ok") {
    return Response.json({ status: "ok", text: result.text, model: result.model });
  }
  if (result.status === "unavailable") {
    return Response.json({ status: "unavailable", reason: result.reason });
  }
  return Response.json({ status: "error", reason: result.reason }, { status: 502 });
}
