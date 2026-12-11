// Neon AI gateway client (Task D3, spec 6.3, ledger P12).
//
// SERVER-ONLY — never import this module from a client component or
// any other client-bundled code. It reads NEON_AI_API_KEY from the
// environment; that key must never ship to the browser. The D4 panel
// therefore receives the gateway by injection (a server action in
// C3 will call requestInsight server-side) and imports only TYPES
// from here, which are erased at compile time.
//
// Guard choice: the canonical `import "server-only"` package was
// evaluated and rejected for this repo — under Bun's default export
// conditions the package's entry always throws "cannot be imported
// from a Client Component" (verified empirically), which breaks the
// `bun test` harness that imports this module with a mocked fetch.
// Per the brief's fallback, a module-level window guard is used
// instead: in a real browser `window === globalThis`, on the server
// `window` is undefined. The DOM-emulated test preload assigns a
// *separate* happy-dom window object to globalThis.window (so
// `window !== globalThis` there) — the guard targets real client
// bundles, and mocked-fetch unit tests stay importable. The
// gateway's fetch below also refuses to run if somehow reached in a
// browser, so the key cannot be used from client code either way.
//
// v1 is non-streaming: one POST with `stream:false`, 20s timeout via
// AbortSignal.timeout. Token streaming (the panel's loading state
// already covers the wait) is deferred — see the D4 report.
//
// Contract: missing key/baseUrl -> {status:"unavailable"} WITHOUT
// calling fetch (the UI must never fake insights). Transport, HTTP
// and parse failures -> {status:"error", reason} with a safe,
// constant reason string (never echoing gateway bodies, which could
// contain request data). requestInsight never throws to its caller
// EXCEPT TypeError on programmer errors (blank/non-string system or
// user prompt, blank model, non-object request) — mirroring D2.

import { parseInsightJson } from "./parse-insight";

export { parseInsightJson };
export type { InsightAction, InsightAnomaly, InsightJson } from "./parse-insight";

if (typeof window !== "undefined" && window === globalThis) {
  throw new Error(
    "neon-gateway is server-only: it reads NEON_AI_API_KEY and must not be imported from client code. " +
      "Inject requestInsight from a server action instead (see AIInsightPanel).",
  );
}

/** One gateway request: the D2-rendered {system, user} pair. */
export interface InsightRequest {
  system: string;
  user: string;
  /** Optional model override; falls back to NEON_AI_MODEL / default. */
  model?: string;
}

/** Token usage reported by the gateway, when it reports any. */
export interface InsightUsage {
  promptTokens?: number;
  completionTokens?: number;
  totalTokens?: number;
}

/** Discriminated result — the panel switches on `status` per state. */
export type InsightResult =
  | { status: "ok"; text: string; model: string; usage?: InsightUsage }
  | { status: "unavailable"; reason: string }
  | { status: "error"; reason: string };

/** Injectable seams for tests and the C3 server action. */
export interface InsightGatewayDeps {
  fetch?: typeof fetch;
  apiKey?: string;
  baseUrl?: string;
}

/** Per-request timeout (brief D3: AbortSignal.timeout(20_000)). */
export const INSIGHT_REQUEST_TIMEOUT_MS = 20_000;

/** Used when neither req.model nor NEON_AI_MODEL names a model. */
export const DEFAULT_INSIGHT_MODEL = "gpt-4o-mini";

const UNAVAILABLE_REASON =
  "AI insights are not configured (missing NEON_AI_API_KEY or NEON_AI_BASE_URL).";
const TIMEOUT_REASON = "AI request timed out. Please try again.";
const FAILED_REASON = "AI request failed. Please try again.";
const INVALID_REASON = "AI gateway returned an invalid response.";

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

function isFiniteNumber(value: unknown): value is number {
  return typeof value === "number" && Number.isFinite(value);
}

/** Trimmed non-empty string, else undefined (blank counts as missing). */
function nonBlank(value: unknown): string | undefined {
  if (typeof value !== "string") return undefined;
  const trimmed = value.trim();
  return trimmed === "" ? undefined : trimmed;
}

function sanitizeUsage(value: unknown): InsightUsage | undefined {
  if (!isRecord(value)) return undefined;
  const usage: InsightUsage = {};
  if (isFiniteNumber(value.prompt_tokens)) usage.promptTokens = value.prompt_tokens;
  if (isFiniteNumber(value.completion_tokens)) usage.completionTokens = value.completion_tokens;
  if (isFiniteNumber(value.total_tokens)) usage.totalTokens = value.total_tokens;
  return Object.keys(usage).length > 0 ? usage : undefined;
}

/**
 * Extract the assistant text from an OpenAI-compatible chat response,
 * or undefined when the shape is not what the contract promises.
 */
function extractContent(data: unknown): string | undefined {
  if (!isRecord(data) || !Array.isArray(data.choices) || data.choices.length === 0) {
    return undefined;
  }
  const first: unknown = data.choices[0];
  if (!isRecord(first) || !isRecord(first.message)) return undefined;
  const content = first.message.content;
  if (typeof content !== "string" || content.trim() === "") return undefined;
  return content;
}

/**
 * Request one insight from the Neon AI gateway (OpenAI-compatible
 * POST {baseUrl}/chat/completions, Bearer auth, stream:false).
 *
 * @throws TypeError only on programmer errors (see module header).
 * All other failures resolve to a typed error/unavailable result.
 */
export async function requestInsight(
  req: InsightRequest,
  deps: InsightGatewayDeps = {},
): Promise<InsightResult> {
  if (!isRecord(req)) {
    throw new TypeError("requestInsight: request must be an object with {system, user}");
  }
  const system = nonBlank(req.system);
  if (system === undefined) {
    throw new TypeError('requestInsight: "system" must be a non-empty string');
  }
  const user = nonBlank(req.user);
  if (user === undefined) {
    throw new TypeError('requestInsight: "user" must be a non-empty string');
  }
  if (req.model !== undefined && nonBlank(req.model) === undefined) {
    throw new TypeError('requestInsight: "model" must be a non-empty string when provided');
  }

  const apiKey = nonBlank(deps.apiKey ?? process.env.NEON_AI_API_KEY);
  const baseUrl = nonBlank(deps.baseUrl ?? process.env.NEON_AI_BASE_URL);
  if (apiKey === undefined || baseUrl === undefined) {
    return { status: "unavailable", reason: UNAVAILABLE_REASON };
  }

  const fetchFn = deps.fetch ?? globalThis.fetch;
  if (typeof fetchFn !== "function") {
    return { status: "error", reason: FAILED_REASON };
  }

  const model =
    nonBlank(req.model) ?? nonBlank(process.env.NEON_AI_MODEL) ?? DEFAULT_INSIGHT_MODEL;
  const url = `${baseUrl.replace(/\/+$/, "")}/chat/completions`;

  let response: Response;
  try {
    response = await fetchFn(url, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        Authorization: `Bearer ${apiKey}`,
      },
      body: JSON.stringify({
        model,
        stream: false,
        messages: [
          { role: "system", content: system },
          { role: "user", content: user },
        ],
      }),
      signal: AbortSignal.timeout(INSIGHT_REQUEST_TIMEOUT_MS),
    });
  } catch (err) {
    const name = err instanceof Error ? err.name : undefined;
    if (name === "TimeoutError" || name === "AbortError") {
      return { status: "error", reason: TIMEOUT_REASON };
    }
    return { status: "error", reason: FAILED_REASON };
  }

  if (!response.ok) {
    return { status: "error", reason: `AI gateway responded with HTTP ${response.status}.` };
  }

  let data: unknown;
  try {
    data = await response.json();
  } catch {
    return { status: "error", reason: INVALID_REASON };
  }

  const text = extractContent(data);
  if (text === undefined) {
    return { status: "error", reason: INVALID_REASON };
  }

  const reportedModel = isRecord(data) ? nonBlank(data.model) : undefined;
  const usage = isRecord(data) ? sanitizeUsage(data.usage) : undefined;
  return {
    status: "ok",
    text,
    model: reportedModel ?? model,
    ...(usage !== undefined ? { usage } : {}),
  };
}
