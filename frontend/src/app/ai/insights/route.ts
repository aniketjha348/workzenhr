import { handleInsightRequest } from "@/lib/ai/insight-route";

// Server-side AI insight endpoint: POST /ai/insights.
//
// Deliberately outside /api/* so the ALB api_path rule and the baked
// /api/* -> BACKEND_URL rewrite do not shadow this Next route. The gateway
// API key lives only in server env (NEON_AI_API_KEY); the browser never
// imports the gateway and never sees the key.
//
// Contract (see src/lib/ai/insight-route.ts for the full auth/rate-limit
// notes):
// - 200 { status: "ok", text, model }        model replied
// - 200 { status: "unavailable", reason }    gateway not configured
// - 4xx/5xx { status: "error", reason }      typed, never a raw backend body
//
// POST-only, requires a signed-in session cookie validated against
// /api/v1/auth/me, prompt sizes are capped, and nothing is logged or stored.
//
// NOTE: no `export const runtime`/`dynamic` segment config here: this Next
// version runs with cacheComponents enabled, which rejects per-route runtime
// and dynamic overrides (build error "Route segment config ... is not
// compatible with nextConfig.cacheComponents"). A POST route handler that
// reads the request body is never statically prerendered, so the default
// behaviour is already what we want.

export async function POST(request: Request) {
  return handleInsightRequest(request);
}
