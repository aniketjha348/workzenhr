// Pure numeric guards for dashboard widgets (Task C3, A3 carry-over M4).
//
// Backend metrics can arrive as NaN, ±Infinity, null or non-numeric junk.
// These helpers are the single funnel every widget uses so non-finite
// values render as a placeholder / gap — never the literal "NaN" or
// "Infinity", and never fed into chart scales (Sparkline/Recharts).

/** True only for finite JS numbers. */
export function isFiniteNumber(value: unknown): value is number {
  return typeof value === "number" && Number.isFinite(value);
}

export interface SanitizedSeries {
  values: number[];
  /** Count of inputs dropped for not being finite numbers. */
  dropped: number;
}

/**
 * Filter a series down to finite numbers, counting the drops. The count
 * is surfaced by widgets in an aria-label/footer note (KPI trend,
 * ChartWidget points) so silent data loss is visible to AT users.
 */
export function sanitizeNumericSeries(
  values: readonly unknown[] | null | undefined,
): SanitizedSeries {
  if (!values) return { values: [], dropped: 0 };
  const kept: number[] = [];
  let dropped = 0;
  for (const value of values) {
    if (isFiniteNumber(value)) kept.push(value);
    else dropped += 1;
  }
  return { values: kept, dropped };
}

export interface FormatMetricOptions {
  /** Fraction digits (0.. , fixed). Defaults: grouping, ≤2dp. */
  decimals?: number;
  /** Unit suffix: "%"/"°" join directly, words join with a space. */
  unit?: string;
}

const NON_NUMERIC_LITERALS = new Set(["nan", "infinity", "+infinity", "-infinity"]);

/**
 * Format a metric value for display: finite numbers grouped (en-IN),
 * optional fixed decimals + unit; numeric strings formatted the same
 * way; other non-empty strings passed through verbatim (e.g. "N/A" from
 * a caller); NaN/±Infinity/null/undefined/"" become the placeholder "—".
 */
export function formatMetricValue(value: unknown, options?: FormatMetricOptions): string {
  const unit = options?.unit?.trim();
  const suffix = unit ? (/^[%°]/.test(unit) ? unit : ` ${unit}`) : "";
  const formatNumber = (n: number): string => {
    const decimals = options?.decimals;
    const formatted = new Intl.NumberFormat("en-IN", {
      minimumFractionDigits: decimals ?? 0,
      maximumFractionDigits: decimals ?? 2,
    }).format(n);
    return `${formatted}${suffix}`;
  };
  if (isFiniteNumber(value)) return formatNumber(value);
  if (typeof value === "string") {
    const trimmed = value.trim();
    if (trimmed === "" || NON_NUMERIC_LITERALS.has(trimmed.toLowerCase())) return "—";
    const parsed = Number(trimmed);
    if (Number.isFinite(parsed) && /^[+-]?[\d.,]+$/.test(trimmed.replace(/,/g, ""))) {
      return formatNumber(parsed);
    }
    return trimmed;
  }
  return "—";
}

/** Returns sanitized href if relative ("/") or safe protocol (http/https/mailto/tel), else undefined. */
export function safeWidgetHref(href: string | undefined): string | undefined {
  if (!href) return undefined;
  const trimmed = href.trim();
  if (!trimmed) return undefined;
  if (trimmed.startsWith("/")) return trimmed.startsWith("//") ? undefined : trimmed;
  try {
    const parsed = new URL(trimmed);
    return parsed.protocol === "http:" || parsed.protocol === "https:" || parsed.protocol === "mailto:" || parsed.protocol === "tel:"
      ? trimmed
      : undefined;
  } catch {
    return undefined;
  }
}

/**
 * Percent for a progress value: `value / target * 100` when a positive
 * finite target is given, otherwise the value itself as a percent.
 * Clamped to 0..100; non-finite value or non-positive/non-finite target
 * yields undefined (rendered as missing, M4).
 */
export function finitePercent(value: unknown, target?: unknown): number | undefined {
  if (!isFiniteNumber(value)) return undefined;
  let percent: number;
  if (target === undefined || target === null) {
    percent = value;
  } else if (isFiniteNumber(target) && target > 0) {
    percent = (value / target) * 100;
  } else {
    return undefined;
  }
  return Number(Math.min(100, Math.max(0, percent)).toFixed(2));
}
