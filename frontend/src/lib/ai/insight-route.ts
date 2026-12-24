// Server-side handler for the AI insight endpoint (POST /ai/insights).
//
// Path: deliberately NOT under /api/*. In production the ALB routes /api/*
// (and next.config.ts rewrites /api/* to BACKEND_URL when baked) to the Java
// API, so the old /api/v1/ai/insights route was shadowed and always answered
// by the backend's 404 envelope instead of running here. /ai/insights lands
// on the Next web target group and resolves to this handler.
//
// Contract mirrors the gateway result:
// - 200 { status: "ok", text, model }        model replied
// - 200 { status: "unavailable", reason }    gateway not configured (the UI
//   shows the unavailable posture, never a fabricated answer)
// - 502 { status: "error", reason }          transport/HTTP/parse failure
// - 400 { status: "error", reason }          malformed body, blank prompt or
//   prompt over the size cap
// - 401 { status: "error", reason }          no valid signed-in session
// - 429 { status: "error", reason }          per-session rate limit exceeded
// - 503 { status: "error", reason }          session could not be verified
//
// Auth: the route has no tenant data of its own, but it spends the shared
// NEON_AI_API_KEY, so anonymous callers must not be able to call it. Every
// request must carry the host-only workzenhr_session cookie; we validate it
// against the backend's GET /api/v1/auth/me (the same resolve the SPA uses)
// and require a real tenant/platform session block. /auth/me answers HTTP 200
// with userType "none" for a missing/invalid session, so the payload - not
// the status code - is authoritative.
//
// No secrets, prompts or session tokens are logged or stored. The only
// in-memory state is a per-instance fixed-window request counter keyed by a
// SHA-256 hash of the session token (never the raw cookie), bounded in size.
// Multiple replicas each enforce their own window; this is a best-effort cost
// guard, not a global quota. Rate limiting is configurable only through code
// (constants below) until a shared quota store exists.

import { createHash } from "node:crypto";

import { requestInsight, type InsightRequest, type InsightResult } from "./neon-gateway";

export const MAX_SYSTEM_CHARS = 4_000;
export const MAX_USER_CHARS = 12_000;
/** Upper bound for the whole JSON request body (prompts plus envelope overhead). */
export const MAX_BODY_BYTES = 64 * 1024;

const SESSION_COOKIE = "workzenhr_session";
const SESSION_CHECK_TIMEOUT_MS = 5_000;
const DEFAULT_BACKEND_ORIGIN = "https://api.workzenhr.in";
const DEV_BACKEND_ORIGIN = "http://localhost:8080";
const RATE_LIMIT_MAX = 20;
const RATE_LIMIT_WINDOW_MS = 60_000;
const RATE_LIMIT_MAX_BUCKETS = 5_000;

const SIGN_IN_REASON = "Sign in to use AI insights.";
const SESSION_CHECK_REASON = "Could not verify your session. Please try again.";
const RATE_LIMIT_REASON = "Too many AI insight requests. Please wait a minute and try again.";

export interface RateLimitDecision {
  allowed: boolean;
  retryAfterSeconds: number;
}

export interface InsightRateLimiter {
  consume(key: string): RateLimitDecision;
}

/**
 * Bounded fixed-window limiter. Expired buckets are pruned when the map is
 * full; if every bucket is still active the oldest-inserted entry is dropped
 * (best-effort guard, never unbounded memory growth).
 */
export function createFixedWindowLimiter(options: {
  limit: number;
  windowMs: number;
  now?: () => number;
}): InsightRateLimiter {
  const limit = Math.max(1, Math.floor(options.limit));
  const windowMs = Math.max(1, options.windowMs);
  const now = options.now ?? Date.now;
  const buckets = new Map<string, { start: number; count: number }>();

  return {
    consume(key: string): RateLimitDecision {
      const t = now();
      let bucket = buckets.get(key);
      if (bucket === undefined || t - bucket.start >= windowMs) {
        if (buckets.size >= RATE_LIMIT_MAX_BUCKETS) {
          for (const [existingKey, existing] of buckets) {
            if (t - existing.start >= windowMs) buckets.delete(existingKey);
          }
          if (buckets.size >= RATE_LIMIT_MAX_BUCKETS) {
            const oldest = buckets.keys().next().value;
            if (oldest !== undefined) buckets.delete(oldest);
          }
        }
        bucket = { start: t, count: 0 };
        buckets.set(key, bucket);
      }
      if (bucket.count >= limit) {
        const remainingMs = bucket.start + windowMs - t;
        return { allowed: false, retryAfterSeconds: Math.max(1, Math.ceil(remainingMs / 1000)) };
      }
      bucket.count += 1;
      return { allowed: true, retryAfterSeconds: 0 };
    },
  };
}

const defaultLimiter = createFixedWindowLimiter({
  limit: RATE_LIMIT_MAX,
  windowMs: RATE_LIMIT_WINDOW_MS,
});

/**
 * Backend origin for the server-side session check. Runtime BACKEND_URL wins;
 * production falls back to the public API host (the same default the marketing
 * server pages use) and non-production to the local backend. Never derived
 * from the request Host header (untrusted input must not control an SSRF).
 */
export function resolveBackendOrigin(
  env: Record<string, string | undefined> = process.env,
): string | null {
  const configured = env.BACKEND_URL?.trim();
  const candidate =
    configured !== undefined && configured !== ""
      ? configured
      : env.NODE_ENV === "production"
        ? DEFAULT_BACKEND_ORIGIN
        : DEV_BACKEND_ORIGIN;
  try {
    const parsed = new URL(candidate);
    if (parsed.protocol !== "http:" && parsed.protocol !== "https:") return null;
    return candidate.replace(/\/+$/, "");
  } catch {
    return null;
  }
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

function sessionTokenFromCookie(header: string | null): string | null {
  if (!header) return null;
  for (const part of header.split(";")) {
    const separator = part.indexOf("=");
    if (separator === -1) continue;
    if (part.slice(0, separator).trim() !== SESSION_COOKIE) continue;
    const raw = part.slice(separator + 1).trim();
    if (raw === "") continue;
    try {
      const decoded = decodeURIComponent(raw);
      return decoded === "" ? null : decoded;
    } catch {
      return raw;
    }
  }
  return null;
}

type SessionVerdict = "authenticated" | "unauthenticated" | "verification_failed";

async function verifySession(
  cookieHeader: string,
  origin: string,
  fetchFn: typeof fetch,
): Promise<SessionVerdict> {
  let response: Response;
  try {
    response = await fetchFn(`${origin}/api/v1/auth/me`, {
      method: "GET",
      headers: { Cookie: cookieHeader, Accept: "application/json" },
      cache: "no-store",
      signal: AbortSignal.timeout(SESSION_CHECK_TIMEOUT_MS),
    });
  } catch {
    return "verification_failed";
  }
  if (response.status === 401 || response.status === 403) return "unauthenticated";
  if (!response.ok) return "verification_failed";

  let body: unknown;
  try {
    body = await response.json();
  } catch {
    return "verification_failed";
  }
  const envelope = isRecord(body) ? body : null;
  if (envelope === null || envelope.success !== true || !isRecord(envelope.data)) {
    return "verification_failed";
  }
  const data = envelope.data;
  if (data.userType === "none") return "unauthenticated";
  if (data.userType === "tenant" && isRecord(data.tenant)) return "authenticated";
  if (data.userType === "platform" && isRecord(data.platform)) return "authenticated";
  return "unauthenticated";
}

function limiterKey(token: string): string {
  return createHash("sha256").update(token).digest("hex");
}

function jsonResponse(
  body: unknown,
  status = 200,
  headers?: Record<string, string>,
): Response {
  const merged = new Headers(headers);
  // Insights contain tenant data and prompts: never store them in a cache.
  merged.set("Cache-Control", "no-store");
  return Response.json(body, { status, headers: merged });
}

function errorJson(
  status: number,
  reason: string,
  headers?: Record<string, string>,
): Response {
  return jsonResponse({ status: "error", reason }, status, headers);
}

export interface InsightRouteDeps {
  requestInsight?: (req: InsightRequest) => Promise<InsightResult>;
  fetch?: typeof fetch;
  /** undefined = resolve from env; null = explicitly misconfigured. */
  backendOrigin?: string | null;
  limiter?: InsightRateLimiter;
}

/**
 * POST /ai/insights handler. Order: session cookie presence -> backend
 * /auth/me verification -> per-session rate limit -> body validation ->
 * gateway call. Failures always use the typed {status, reason} contract; raw
 * upstream error strings are never forwarded.
 */
export async function handleInsightRequest(
  request: Request,
  deps: InsightRouteDeps = {},
): Promise<Response> {
  const cookieHeader = request.headers.get("cookie");
  const token = sessionTokenFromCookie(cookieHeader);
  if (cookieHeader === null || token === null) {
    return errorJson(401, SIGN_IN_REASON);
  }

  const origin =
    deps.backendOrigin === undefined ? resolveBackendOrigin() : deps.backendOrigin;
  if (origin === null || origin === "") {
    return errorJson(503, SESSION_CHECK_REASON);
  }
  const fetchFn = deps.fetch ?? globalThis.fetch;
  if (typeof fetchFn !== "function") {
    return errorJson(503, SESSION_CHECK_REASON);
  }

  const verdict = await verifySession(cookieHeader, origin, fetchFn);
  if (verdict === "unauthenticated") return errorJson(401, SIGN_IN_REASON);
  if (verdict === "verification_failed") return errorJson(503, SESSION_CHECK_REASON);

  const limiter = deps.limiter ?? defaultLimiter;
  const decision = limiter.consume(limiterKey(token));
  if (!decision.allowed) {
    return errorJson(429, RATE_LIMIT_REASON, {
      "Retry-After": String(decision.retryAfterSeconds),
    });
  }

  const declaredLength = request.headers.get("content-length");
  if (declaredLength !== null) {
    const declared = Number(declaredLength);
    if (Number.isFinite(declared) && declared > MAX_BODY_BYTES) {
      return errorJson(413, "Request body is too large.");
    }
  }
  let rawBody: string;
  try {
    rawBody = await request.text();
  } catch {
    return errorJson(400, "Invalid JSON body.");
  }
  if (new TextEncoder().encode(rawBody).length > MAX_BODY_BYTES) {
    return errorJson(413, "Request body is too large.");
  }
  let body: unknown;
  try {
    body = JSON.parse(rawBody);
  } catch {
    return errorJson(400, "Invalid JSON body.");
  }
  const record = isRecord(body) ? body : null;
  const system = record !== null && typeof record.system === "string" ? record.system.trim() : "";
  const user = record !== null && typeof record.user === "string" ? record.user.trim() : "";
  if (system === "" || user === "") {
    return errorJson(400, "`system` and `user` prompts are required.");
  }
  if (system.length > MAX_SYSTEM_CHARS || user.length > MAX_USER_CHARS) {
    return errorJson(400, "Prompt is too long.");
  }

  const callInsight = deps.requestInsight ?? requestInsight;
  let result: InsightResult;
  try {
    result = await callInsight({ system, user });
  } catch {
    return errorJson(502, "AI request failed. Please try again.");
  }
  if (result === null || typeof result !== "object") {
    return errorJson(502, "AI request failed. Please try again.");
  }
  if (result.status === "ok") {
    return jsonResponse({ status: "ok", text: result.text, model: result.model });
  }
  if (result.status === "unavailable") {
    return jsonResponse({ status: "unavailable", reason: result.reason });
  }
  return errorJson(502, result.reason);
}
