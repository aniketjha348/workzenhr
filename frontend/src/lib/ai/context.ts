// AI insight context builder (Task D1, spec 6.3, ledger P12).
//
// Pure + deterministic: same input always yields the same
// {promptContext, metadata}; inputs are never mutated and no I/O, DOM or
// clock is consulted. The D3 gateway (server-only) sends `promptContext`
// to the model and D4 renders the reply labelled AI-generated.
//
// Privacy by design: the input type deliberately has NO name/email/
// employee fields, and extra runtime fields are ignored (the input is
// read field-by-field, never spread into the prompt or metadata) — there
// is no path for PII to reach a prompt through this builder.
//
// Numbers are rendered RAW (en-IN grouping is a display concern and must
// not leak into the prompt), rounded to at most 2 decimal places.
//
// Non-finite handling (A3-M4 carry-over): NaN / ±Infinity / non-numeric
// values are never thrown on and never rendered ("NaN" must not reach a
// prompt or a chart scale). They are filtered out and counted in
// `metadata.droppedPoints` — every numeric input omitted for being
// non-finite counts: series points plus current/previous/benchmark
// scalars when present. Points excluded by the 24-point cap are NOT
// counted there; they are reported via `seriesCapped` together with
// `inputSeriesCount` / `seriesIncludedCount`.

/** One labelled series value (e.g. a month-end headcount). */
export interface InsightSeriesPoint {
  label: string;
  value: number;
}

/**
 * Everything the context builder accepts. Deliberately aggregate-only:
 * there are no person-identifying fields to leak into a prompt.
 */
export interface InsightContextInput {
  widgetId: string;
  metricLabel: string;
  series?: readonly InsightSeriesPoint[];
  currentValue?: number;
  previousValue?: number;
  benchmark?: number;
  role: string;
  periodLabel: string;
}

/** Bookkeeping about what the builder kept, dropped and truncated. */
export interface InsightContextMetadata {
  /** Sanitised (trimmed/truncated) widget id, as rendered. */
  widgetId: string;
  /** Sanitised metric label, as rendered. */
  metricLabel: string;
  /** Sanitised role, as rendered. */
  role: string;
  /** Sanitised period label, as rendered. */
  periodLabel: string;
  /** Series points supplied (0 when `series` is absent). */
  inputSeriesCount: number;
  /** Series points actually rendered (after filtering and capping). */
  seriesIncludedCount: number;
  /**
   * Numeric inputs omitted for being non-finite/non-numeric: invalid
   * series points plus present-but-non-finite current/previous/
   * benchmark scalars. Cap-excluded points are not counted here.
   */
  droppedPoints: number;
  /** True when finite series points exceeded the cap and were sampled down. */
  seriesCapped: boolean;
  /**
   * Field names whose strings were truncated to the length cap, in
   * processing order (series labels use their original input index,
   * e.g. "series[3].label").
   */
  truncatedFields: string[];
}

/** The builder's output: prompt-ready text plus its provenance metadata. */
export interface InsightContextResult {
  promptContext: string;
  metadata: InsightContextMetadata;
}

/** Maximum length (characters) of any string rendered into the prompt. */
export const INSIGHT_CONTEXT_MAX_STRING_LENGTH = 200;

/** Maximum number of series points rendered into the prompt. */
export const INSIGHT_CONTEXT_MAX_SERIES_POINTS = 24;

const ELLIPSIS = "...";

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

function isFiniteNumber(value: unknown): value is number {
  return typeof value === "number" && Number.isFinite(value);
}

/**
 * Require a non-empty string field (programmer error otherwise — the
 * D3/D4 callers always have these from the session/widget config).
 * Returns the trimmed value. Distinct from non-finite *numbers*, which
 * are filtered below and never throw.
 */
function requireString(value: unknown, field: string): string {
  if (typeof value !== "string" || value.trim() === "") {
    throw new TypeError(`buildInsightContext: "${field}" must be a non-empty string`);
  }
  return value.trim();
}

/**
 * Truncate to INSIGHT_CONTEXT_MAX_STRING_LENGTH characters total
 * (197 content chars + "..."), recording the field when truncation
 * happened. Operates on code points so a surrogate pair is never split.
 */
function truncateString(
  value: string,
  field: string,
  truncatedFields: string[],
): string {
  const chars = [...value];
  if (chars.length <= INSIGHT_CONTEXT_MAX_STRING_LENGTH) {
    return value;
  }
  truncatedFields.push(field);
  return (
    chars.slice(0, INSIGHT_CONTEXT_MAX_STRING_LENGTH - ELLIPSIS.length).join("") + ELLIPSIS
  );
}

/** Raw ≤2dp rendering: String(Number(x.toFixed(2))) — no grouping, no locale. */
function formatNumber(value: number): string {
  return String(Number(value.toFixed(2)));
}

/**
 * Evenly sample `points` down to `cap`, always keeping the first and
 * last point (index round(i * (n - 1) / (cap - 1)) for i in 0..cap-1;
 * strictly increasing when n > cap, so no duplicates).
 */
function samplePoints<T>(points: readonly T[], cap: number): T[] {
  if (points.length <= cap) {
    return [...points];
  }
  const sampled: T[] = [];
  for (let i = 0; i < cap; i += 1) {
    const index = Math.round((i * (points.length - 1)) / (cap - 1));
    sampled.push(points[index]);
  }
  return sampled;
}

/**
 * Build the deterministic prompt context for one widget insight.
 *
 * Throws TypeError only on programmer errors (non-object input,
 * missing/blank required strings, non-array series). Non-finite numbers
 * never throw — see the module header.
 */
export function buildInsightContext(input: InsightContextInput): InsightContextResult {
  if (!isRecord(input)) {
    throw new TypeError("buildInsightContext: input must be an object");
  }
  const raw = input as unknown as Record<string, unknown>;
  const truncatedFields: string[] = [];

  const widgetId = truncateString(requireString(raw.widgetId, "widgetId"), "widgetId", truncatedFields);
  const metricLabel = truncateString(
    requireString(raw.metricLabel, "metricLabel"),
    "metricLabel",
    truncatedFields,
  );
  const role = truncateString(requireString(raw.role, "role"), "role", truncatedFields);
  const periodLabel = truncateString(
    requireString(raw.periodLabel, "periodLabel"),
    "periodLabel",
    truncatedFields,
  );

  let droppedPoints = 0;

  // Scalars: absent (undefined/null) -> omitted silently; present but
  // non-finite/non-numeric -> omitted and counted (A3-M4).
  const scalarLine = (label: string, value: unknown): string | undefined => {
    if (value === undefined || value === null) {
      return undefined;
    }
    if (!isFiniteNumber(value)) {
      droppedPoints += 1;
      return undefined;
    }
    return `${label}: ${formatNumber(value)}`;
  };
  const currentLine = scalarLine("Current value", raw.currentValue);
  const previousLine = scalarLine("Previous value", raw.previousValue);
  const benchmarkLine = scalarLine("Benchmark", raw.benchmark);

  // Series: filter invalid points first (counted), then cap the finite
  // remainder to 24 by even sampling with first/last preserved.
  const rawSeries = raw.series ?? [];
  if (!Array.isArray(rawSeries)) {
    throw new TypeError('buildInsightContext: "series" must be an array when present');
  }
  interface ValidPoint {
    index: number;
    label: string;
    value: number;
  }
  const validPoints: ValidPoint[] = [];
  rawSeries.forEach((point: unknown, index: number) => {
    if (
      !isRecord(point) ||
      typeof point.label !== "string" ||
      point.label.trim() === "" ||
      !isFiniteNumber(point.value)
    ) {
      droppedPoints += 1;
      return;
    }
    validPoints.push({ index, label: point.label.trim(), value: point.value });
  });

  const seriesCapped = validPoints.length > INSIGHT_CONTEXT_MAX_SERIES_POINTS;
  const includedPoints = samplePoints(validPoints, INSIGHT_CONTEXT_MAX_SERIES_POINTS).map(
    (point) => ({
      label: truncateString(point.label, `series[${point.index}].label`, truncatedFields),
      value: point.value,
    }),
  );

  const lines: string[] = [
    `Widget: ${widgetId}`,
    `Metric: ${metricLabel}`,
    `Role: ${role}`,
    `Period: ${periodLabel}`,
  ];
  if (currentLine !== undefined) lines.push(currentLine);
  if (previousLine !== undefined) lines.push(previousLine);
  if (benchmarkLine !== undefined) lines.push(benchmarkLine);
  if (includedPoints.length > 0) {
    lines.push("Series:");
    for (const point of includedPoints) {
      lines.push(`- ${point.label}: ${formatNumber(point.value)}`);
    }
  }

  return {
    promptContext: lines.join("\n"),
    metadata: {
      widgetId,
      metricLabel,
      role,
      periodLabel,
      inputSeriesCount: rawSeries.length,
      seriesIncludedCount: includedPoints.length,
      droppedPoints,
      seriesCapped,
      truncatedFields,
    },
  };
}
