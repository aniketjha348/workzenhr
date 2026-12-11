// AI insight prompt templates (Task D2, spec 6.3, ledger P12).
//
// Four insight types — anomaly / forecast / benchmark / action (spec
// 6.3) — each a {system, user} pair. `renderPrompt` performs typed
// variable injection into the `{{placeholder}}` slots of the user
// template and returns the pair ready for the D3 gateway. The system
// prompt is shared and strict: JSON only (no markdown, no code fences,
// no prose outside the JSON object) and a mandatory numeric
// `confidence` field (0–1) in the reply; every user template repeats the
// JSON-only instruction, the confidence requirement and its exact
// return shape, so D4's parser can rely on one contract for all four.
//
// All AI output is labelled AI-generated downstream (D4). These
// templates additionally forbid inventing metrics: the model may only
// use values present in the supplied context (normally the D1
// `promptContext`) and must say so — with low confidence — when the
// context is insufficient.
//
// Programmer errors (unknown template key, missing/blank required var,
// non-finite numeric var, non-object vars) throw TypeError, mirroring
// the D3 gateway's contract. Data problems belong to D1, which already
// filters non-finite numbers before a context ever reaches a template.

/** The four insight types (spec 6.3), in catalogue order. */
export const INSIGHT_TEMPLATE_KEYS = ["anomaly", "forecast", "benchmark", "action"] as const;

/** A prompt-template key, as used by widget `aiInsight.promptKey` (C1). */
export type InsightTemplateKey = (typeof INSIGHT_TEMPLATE_KEYS)[number];

/** A raw template: the shared system prompt and a user template with {{slots}}. */
export interface PromptTemplate {
  system: string;
  user: string;
}

/** A rendered prompt, ready to hand to the D3 gateway's requestInsight. */
export interface RenderedPrompt {
  system: string;
  user: string;
}

/** Variables for the anomaly template. `context` is the D1 promptContext. */
export interface AnomalyPromptVars {
  metric: string;
  context: string;
  scope?: string;
  benchmark?: string | number;
}

/** Variables for the forecast template. `context` is the D1 promptContext. */
export interface ForecastPromptVars {
  metric: string;
  context: string;
  /** Forecast horizon, e.g. "next quarter". */
  period?: string;
}

/** Variables for the benchmark template. `context` is the D1 promptContext. */
export interface BenchmarkPromptVars {
  metric: string;
  context: string;
  tenant?: string;
  industry?: string;
}

/** Variables for the action template. `context` is the D1 promptContext. */
export interface ActionPromptVars {
  context: string;
  role: string;
  metric?: string;
}

/** Per-template variable shapes, keyed by template key. */
export interface PromptVarsByKey {
  anomaly: AnomalyPromptVars;
  forecast: ForecastPromptVars;
  benchmark: BenchmarkPromptVars;
  action: ActionPromptVars;
}

/** Any template's variables. */
export type PromptTemplateVars = PromptVarsByKey[InsightTemplateKey];

const JSON_ONLY_SYSTEM = [
  "You are an HR analytics assistant.",
  "Respond with JSON only: no markdown, no code fences, and no explanatory prose outside the JSON object.",
  'The JSON object MUST include a "confidence" field whose value is a number between 0 and 1 (inclusive), reflecting how well the supplied context supports the answer.',
  "Do not invent metrics, values or entity names that are not present in the supplied context. Use only the values given; if the context is insufficient, say so in the summary or recommendation and use a low confidence.",
  "Output will be presented to users labelled as AI-generated, so precision matters more than fluency.",
].join(" ");

/**
 * The template catalogue. User templates carry `{{placeholder}}` slots
 * filled by renderPrompt; optional slots render as "not provided". JSON
 * return shapes mirror the plan (D2) with the confidence field added to
 * every shape, and are what D3's parseInsightJson / D4's panel consume.
 */
export const INSIGHT_PROMPTS: Record<InsightTemplateKey, PromptTemplate> = {
  anomaly: {
    system: JSON_ONLY_SYSTEM,
    user: [
      "Analyze {{metric}} for anomalies using the context below.",
      "Scope: {{scope}}",
      "Benchmark: {{benchmark}}",
      "Context:",
      "{{context}}",
      'Return JSON only with this shape: {"anomalies":[{"metric":string,"value":number,"expected":number,"severity":"low"|"medium"|"high","description":string}],"summary":string,"confidence":number}.',
      "Flag only values that deviate materially from the trend or benchmark in the context (for example beyond 2 standard deviations when computable from it).",
      'Include "confidence" as a number between 0 and 1. No markdown, no code fences, no prose outside the JSON.',
    ].join("\n"),
  },
  forecast: {
    system: JSON_ONLY_SYSTEM,
    user: [
      "Forecast {{metric}} based on the context below.",
      "Horizon: {{period}}",
      "Context:",
      "{{context}}",
      'Return JSON only with this shape: {"predicted":number,"confidence":number,"factors":string[],"recommendation":string}.',
      "Base the prediction only on the series and values in the context; do not invent data points.",
      'Include "confidence" as a number between 0 and 1. No markdown, no code fences, no prose outside the JSON.',
    ].join("\n"),
  },
  benchmark: {
    system: JSON_ONLY_SYSTEM,
    user: [
      "Compare {{metric}} against the industry benchmark using the context below.",
      "Tenant: {{tenant}}",
      "Industry: {{industry}}",
      "Context:",
      "{{context}}",
      'Return JSON only with this shape: {"tenantValue":number,"benchmarkValue":number,"percentile":number,"gap":number,"recommendation":string,"confidence":number}.',
      "Use the tenant value from the context and the benchmark value supplied there or in the context; if no benchmark is available, say so in the recommendation and use a low confidence.",
      'Include "confidence" as a number between 0 and 1. No markdown, no code fences, no prose outside the JSON.',
    ].join("\n"),
  },
  action: {
    system: JSON_ONLY_SYSTEM,
    user: [
      "Suggest prioritized actions based on the context below.",
      "Role: {{role}}",
      "Metric: {{metric}}",
      "Context:",
      "{{context}}",
      'Return JSON only with this shape: {"actions":[{"title":string,"description":string,"impact":string,"effort":string,"url":string}],"confidence":number}.',
      'Suggest at most 3 actions, highest impact first. Use "" for "url" when no known URL applies; do not invent URLs.',
      'Include "confidence" as a number between 0 and 1. No markdown, no code fences, no prose outside the JSON.',
    ].join("\n"),
  },
};

/** Required (non-empty string) variables per template. */
const REQUIRED_VARS: Record<InsightTemplateKey, readonly string[]> = {
  anomaly: ["metric", "context"],
  forecast: ["metric", "context"],
  benchmark: ["metric", "context"],
  action: ["context", "role"],
};

const NOT_PROVIDED = "not provided";
const PLACEHOLDER = /\{\{(\w+)\}\}/g;

/**
 * Format one injected variable. Absent optionals render as "not
 * provided"; strings are trimmed; finite numbers render raw (no locale
 * grouping — same rule as D1). Anything else is a programmer error.
 */
function formatVar(value: unknown, key: InsightTemplateKey, name: string): string {
  if (value === undefined || value === null) {
    return NOT_PROVIDED;
  }
  if (typeof value === "string") {
    const trimmed = value.trim();
    return trimmed === "" ? NOT_PROVIDED : trimmed;
  }
  if (typeof value === "number") {
    if (!Number.isFinite(value)) {
      throw new TypeError(
        `renderPrompt("${key}"): variable "${name}" must be a finite number`,
      );
    }
    return String(value);
  }
  throw new TypeError(
    `renderPrompt("${key}"): variable "${name}" must be a string or a finite number`,
  );
}

/**
 * Render a template by key with typed variables.
 *
 * @throws TypeError on an unknown key (including prototype-polluting
 * names like "toString"), on non-object vars, on a missing/blank
 * required var, or on a non-finite/wrongly-typed variable value.
 */
export function renderPrompt<K extends InsightTemplateKey>(
  templateKey: K,
  vars: PromptVarsByKey[K],
): RenderedPrompt {
  if (
    typeof templateKey !== "string" ||
    !Object.prototype.hasOwnProperty.call(INSIGHT_PROMPTS, templateKey)
  ) {
    throw new TypeError(
      `renderPrompt: unknown insight template key ${JSON.stringify(templateKey)}; ` +
        `valid keys are: ${INSIGHT_TEMPLATE_KEYS.join(", ")}`,
    );
  }
  const key = templateKey as InsightTemplateKey;
  if (typeof vars !== "object" || vars === null || Array.isArray(vars)) {
    throw new TypeError(`renderPrompt("${key}"): vars must be an object`);
  }
  const record = vars as unknown as Record<string, unknown>;
  for (const name of REQUIRED_VARS[key]) {
    const value = record[name];
    if (typeof value !== "string" || value.trim() === "") {
      throw new TypeError(
        `renderPrompt("${key}"): variable "${name}" is required and must be a non-empty string`,
      );
    }
  }

  const template = INSIGHT_PROMPTS[key];
  const fill = (text: string): string =>
    text.replace(PLACEHOLDER, (_match, name: string) => formatVar(record[name], key, name));

  return { system: fill(template.system), user: fill(template.user) };
}
