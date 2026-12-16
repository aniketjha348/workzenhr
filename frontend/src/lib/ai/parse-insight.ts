// Tolerant insight-JSON extractor (Task D3/D4, ledger P12).
//
// Pure + deterministic: text in, sanitised object (or null) out — no
// I/O, no DOM, no clock. Kept in its own module, separate from the
// SERVER-ONLY gateway in neon-gateway.ts, because the client panel
// (D4) must parse model output in the browser: importing the parser
// from the gateway module would drag a server-only module (and its
// guard) into the client bundle. Server and client callers alike
// import the parser directly from here; the gateway module
// deliberately does not re-export it (fix round 1), so no client
// import path leads back into the server-only module.
//
// Tolerance rules (models disobey JSON-only instructions constantly):
// - ```json / ``` code fences are stripped; prose around a JSON
//   object is tolerated by extracting the first "{" .. last "}" span.
// - Non-string / blank / unparseable / non-object JSON -> null.
// - Shape-check by whitelisting: only the fields the D2 templates
//   promise are kept, and only when correctly typed (strings are
//   strings, numbers are finite). Unknown fields are dropped, never
//   passed through; an object with no recognised field is null.
// - `confidence` is kept whenever it is a finite number, even outside
//   0-1: judging its range is the panel's job (the hallucinated-metric
//   guard), and silently clamping here would fabricate support.
// - anomaly/action array items that are not usable objects (no
//   description/metric for anomalies, no title/description for
//   actions) are dropped; non-string `factors` entries are dropped.

/** One anomaly entry (D2 anomaly shape), sanitised. */
export interface InsightAnomaly {
  metric?: string;
  value?: number;
  expected?: number;
  severity?: string;
  description?: string;
}

/** One suggested action (D2 action shape), sanitised. */
export interface InsightAction {
  title?: string;
  description?: string;
  impact?: string;
  effort?: string;
  url?: string;
}

/**
 * Sanitised model output across the four D2 templates. Every field is
 * optional because templates promise different subsets; the panel
 * derives its summary/bullets/badge from whatever is present.
 */
export interface InsightJson {
  summary?: string;
  anomalies?: InsightAnomaly[];
  actions?: InsightAction[];
  factors?: string[];
  recommendation?: string;
  predicted?: number;
  tenantValue?: number;
  benchmarkValue?: number;
  percentile?: number;
  gap?: number;
  confidence?: number;
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

function isFiniteNumber(value: unknown): value is number {
  return typeof value === "number" && Number.isFinite(value);
}

/** Non-empty string (trimmed), else undefined. */
function asString(value: unknown): string | undefined {
  if (typeof value !== "string") return undefined;
  const trimmed = value.trim();
  return trimmed === "" ? undefined : trimmed;
}

function asFiniteNumber(value: unknown): number | undefined {
  return isFiniteNumber(value) ? value : undefined;
}

function sanitizeAnomaly(value: unknown): InsightAnomaly | undefined {
  if (!isRecord(value)) return undefined;
  const anomaly: InsightAnomaly = {};
  const metric = asString(value.metric);
  if (metric !== undefined) anomaly.metric = metric;
  const num = asFiniteNumber(value.value);
  if (num !== undefined) anomaly.value = num;
  const expected = asFiniteNumber(value.expected);
  if (expected !== undefined) anomaly.expected = expected;
  const severity = asString(value.severity);
  if (severity !== undefined) anomaly.severity = severity;
  const description = asString(value.description);
  if (description !== undefined) anomaly.description = description;
  // An item with neither a metric nor a description says nothing.
  if (anomaly.metric === undefined && anomaly.description === undefined) return undefined;
  return anomaly;
}

function sanitizeAction(value: unknown): InsightAction | undefined {
  if (!isRecord(value)) return undefined;
  const action: InsightAction = {};
  const title = asString(value.title);
  if (title !== undefined) action.title = title;
  const description = asString(value.description);
  if (description !== undefined) action.description = description;
  const impact = asString(value.impact);
  if (impact !== undefined) action.impact = impact;
  const effort = asString(value.effort);
  if (effort !== undefined) action.effort = effort;
  const url = asString(value.url);
  if (url !== undefined) action.url = url;
  if (action.title === undefined && action.description === undefined) return undefined;
  return action;
}

/**
 * Extract and shape-check an insight JSON object from raw model text.
 * Returns null when nothing recognisable can be extracted. Never
 * throws — model output is untrusted input by definition.
 */
export function parseInsightJson(text: unknown): InsightJson | null {
  if (typeof text !== "string" || text.trim() === "") return null;

  const fenced = text.match(/```(?:json)?\s*([\s\S]*?)\s*```/i);
  let candidate = (fenced ? fenced[1] : text).trim();

  let parsed: unknown;
  try {
    parsed = JSON.parse(candidate);
  } catch {
    const start = candidate.indexOf("{");
    const end = candidate.lastIndexOf("}");
    if (start === -1 || end <= start) return null;
    try {
      parsed = JSON.parse(candidate.slice(start, end + 1));
    } catch {
      return null;
    }
  }

  if (!isRecord(parsed)) return null;

  const insight: InsightJson = {};
  const summary = asString(parsed.summary);
  if (summary !== undefined) insight.summary = summary;
  const recommendation = asString(parsed.recommendation);
  if (recommendation !== undefined) insight.recommendation = recommendation;

  for (const field of ["predicted", "tenantValue", "benchmarkValue", "percentile", "gap", "confidence"] as const) {
    const num = asFiniteNumber(parsed[field]);
    if (num !== undefined) insight[field] = num;
  }

  if (Array.isArray(parsed.anomalies)) {
    const anomalies = parsed.anomalies
      .map(sanitizeAnomaly)
      .filter((item): item is InsightAnomaly => item !== undefined);
    if (anomalies.length > 0) insight.anomalies = anomalies;
  }
  if (Array.isArray(parsed.actions)) {
    const actions = parsed.actions
      .map(sanitizeAction)
      .filter((item): item is InsightAction => item !== undefined);
    if (actions.length > 0) insight.actions = actions;
  }
  if (Array.isArray(parsed.factors)) {
    const factors = parsed.factors
      .map(asString)
      .filter((item): item is string => item !== undefined);
    if (factors.length > 0) insight.factors = factors;
  }

  return Object.keys(insight).length > 0 ? insight : null;
}
