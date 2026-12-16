import { describe, expect, test } from "bun:test";

import {
  INSIGHT_CONTEXT_MAX_SERIES_POINTS,
  INSIGHT_CONTEXT_MAX_STRING_LENGTH,
  buildInsightContext,
  type InsightContextInput,
} from "@/lib/ai/context";

// Task D1 (brief / ledger P12, A3-M4 carry-over): pure + deterministic
// context builder. Non-finite numbers are FILTERED and counted in
// metadata.droppedPoints — this builder must never throw on them and
// never render "NaN"/"Infinity" into the prompt.

function baseInput(overrides: Partial<InsightContextInput> = {}): InsightContextInput {
  return {
    widgetId: "kpi-headcount",
    metricLabel: "Headcount",
    role: "executive",
    periodLabel: "Last 30 days",
    currentValue: 247,
    previousValue: 240,
    benchmark: 250,
    series: [
      { label: "Jan", value: 240 },
      { label: "Feb", value: 242.5 },
    ],
    ...overrides,
  };
}

describe("buildInsightContext — basic assembly", () => {
  test("includes identity, scalars and series in a deterministic prompt", () => {
    const { promptContext, metadata } = buildInsightContext(baseInput());

    expect(promptContext).toContain("Widget: kpi-headcount");
    expect(promptContext).toContain("Metric: Headcount");
    expect(promptContext).toContain("Role: executive");
    expect(promptContext).toContain("Period: Last 30 days");
    expect(promptContext).toContain("Current value: 247");
    expect(promptContext).toContain("Previous value: 240");
    expect(promptContext).toContain("Benchmark: 250");
    expect(promptContext).toContain("- Jan: 240");
    expect(promptContext).toContain("- Feb: 242.5");

    expect(metadata.widgetId).toBe("kpi-headcount");
    expect(metadata.metricLabel).toBe("Headcount");
    expect(metadata.role).toBe("executive");
    expect(metadata.periodLabel).toBe("Last 30 days");
    expect(metadata.inputSeriesCount).toBe(2);
    expect(metadata.seriesIncludedCount).toBe(2);
    expect(metadata.droppedPoints).toBe(0);
    expect(metadata.seriesCapped).toBe(false);
    expect(metadata.truncatedFields).toEqual([]);
  });

  test("metadata carries exactly the documented keys (no pass-through of input extras)", () => {
    const { metadata } = buildInsightContext(baseInput());
    expect(Object.keys(metadata).sort()).toEqual(
      [
        "droppedPoints",
        "inputSeriesCount",
        "metricLabel",
        "periodLabel",
        "role",
        "seriesCapped",
        "seriesIncludedCount",
        "truncatedFields",
        "widgetId",
      ].sort(),
    );
  });

  test("absent optionals are omitted, not rendered as placeholders", () => {
    const { promptContext, metadata } = buildInsightContext({
      widgetId: "kpi-x",
      metricLabel: "Attrition",
      role: "manager",
      periodLabel: "Q3",
    });
    expect(promptContext).not.toContain("Current value");
    expect(promptContext).not.toContain("Previous value");
    expect(promptContext).not.toContain("Benchmark");
    expect(promptContext).not.toContain("Series");
    expect(metadata.inputSeriesCount).toBe(0);
    expect(metadata.seriesIncludedCount).toBe(0);
    expect(metadata.droppedPoints).toBe(0);
  });

  test("empty series behaves like an absent series", () => {
    const { promptContext, metadata } = buildInsightContext(baseInput({ series: [] }));
    expect(promptContext).not.toContain("Series");
    expect(metadata.inputSeriesCount).toBe(0);
    expect(metadata.seriesIncludedCount).toBe(0);
  });
});

describe("buildInsightContext — raw numbers, rounding, no locale grouping", () => {
  test("numbers are rounded to at most 2dp and rendered raw (no en-IN grouping)", () => {
    const { promptContext } = buildInsightContext(
      baseInput({
        currentValue: 1234567.891,
        previousValue: 12.3456,
        series: [{ label: "big", value: 1000.0049 }],
      }),
    );
    expect(promptContext).toContain("Current value: 1234567.89");
    expect(promptContext).toContain("Previous value: 12.35");
    expect(promptContext).toContain("- big: 1000");
    // en-IN grouping would produce 12,34,567.89 / 1,000 — the prompt
    // must carry raw numbers only.
    expect(promptContext).not.toContain("12,34,567");
    expect(promptContext).not.toContain("1,234,567");
    expect(promptContext).not.toContain("1,000");
  });

  test("integers and 1dp values keep their short form", () => {
    const { promptContext } = buildInsightContext(
      baseInput({ currentValue: 42, previousValue: 3.1, benchmark: 3.14 }),
    );
    expect(promptContext).toContain("Current value: 42");
    expect(promptContext).toContain("Previous value: 3.1");
    expect(promptContext).toContain("Benchmark: 3.14");
  });
});

describe("buildInsightContext — string truncation (>200 chars)", () => {
  test("a 200-char string is kept verbatim with no ellipsis", () => {
    const label = "b".repeat(INSIGHT_CONTEXT_MAX_STRING_LENGTH);
    const { promptContext, metadata } = buildInsightContext(baseInput({ metricLabel: label }));
    expect(promptContext).toContain(`Metric: ${label}`);
    expect(promptContext).not.toContain("...");
    expect(metadata.metricLabel).toBe(label);
    expect(metadata.truncatedFields).toEqual([]);
  });

  test("strings over 200 chars are truncated to 200 total ending in ellipsis", () => {
    const label = "a".repeat(250);
    const { promptContext, metadata } = buildInsightContext(baseInput({ metricLabel: label }));
    const expected = `${"a".repeat(197)}...`;
    expect(expected).toHaveLength(INSIGHT_CONTEXT_MAX_STRING_LENGTH);
    expect(promptContext).toContain(`Metric: ${expected}`);
    expect(promptContext).not.toContain("a".repeat(201));
    expect(metadata.metricLabel).toBe(expected);
    expect(metadata.truncatedFields).toEqual(["metricLabel"]);
  });

  test("widgetId, role and periodLabel are truncated too, in processing order", () => {
    const { metadata } = buildInsightContext(
      baseInput({
        widgetId: "w".repeat(300),
        role: "r".repeat(300),
        periodLabel: "p".repeat(300),
      }),
    );
    expect(metadata.widgetId).toHaveLength(INSIGHT_CONTEXT_MAX_STRING_LENGTH);
    expect(metadata.role.endsWith("...")).toBe(true);
    expect(metadata.periodLabel.endsWith("...")).toBe(true);
    expect(metadata.truncatedFields).toEqual(["widgetId", "role", "periodLabel"]);
  });

  test("series labels are truncated and recorded by original input index", () => {
    const { promptContext, metadata } = buildInsightContext(
      baseInput({
        series: [
          { label: "ok", value: 1 },
          { label: "x".repeat(220), value: 2 },
        ],
      }),
    );
    expect(promptContext).toContain(`- ${"x".repeat(197)}...: 2`);
    expect(metadata.truncatedFields).toEqual(["series[1].label"]);
  });
});

describe("buildInsightContext — series cap (24 points, first/last preserved)", () => {
  test("exactly 24 points are kept whole without the capped flag", () => {
    const series = Array.from({ length: INSIGHT_CONTEXT_MAX_SERIES_POINTS }, (_, i) => ({
      label: `P${i}`,
      value: i,
    }));
    const { promptContext, metadata } = buildInsightContext(baseInput({ series }));
    expect(metadata.seriesCapped).toBe(false);
    expect(metadata.seriesIncludedCount).toBe(24);
    expect(promptContext).toContain("- P0: 0");
    expect(promptContext).toContain("- P23: 23");
  });

  test("100 points are capped to 24 by even sampling, first and last preserved", () => {
    const series = Array.from({ length: 100 }, (_, i) => ({
      label: `P${i}`,
      value: i,
    }));
    const { promptContext, metadata } = buildInsightContext(baseInput({ series }));
    expect(metadata.seriesCapped).toBe(true);
    expect(metadata.seriesIncludedCount).toBe(24);
    expect(metadata.inputSeriesCount).toBe(100);
    // Evenly spaced indices round(i * 99 / 23): 0, 4, 9, ... 99.
    expect(promptContext).toContain("- P0: 0");
    expect(promptContext).toContain("- P4: 4");
    expect(promptContext).toContain("- P9: 9");
    expect(promptContext).toContain("- P99: 99");
    expect(promptContext).not.toContain("- P1:");
    expect(promptContext).not.toContain("- P98:");
    const seriesLines = promptContext.split("\n").filter((l) => l.startsWith("- P"));
    expect(seriesLines).toHaveLength(24);
  });

  test("25 points cap to 24 (one interior point sampled out, endpoints kept)", () => {
    const series = Array.from({ length: 25 }, (_, i) => ({ label: `P${i}`, value: i }));
    const { promptContext, metadata } = buildInsightContext(baseInput({ series }));
    expect(metadata.seriesCapped).toBe(true);
    expect(metadata.seriesIncludedCount).toBe(24);
    expect(promptContext).toContain("- P0: 0");
    expect(promptContext).toContain("- P24: 24");
    // Sampling skips P12 — a naive first-23+last scheme would keep it and drop P23.
    expect(promptContext).not.toContain("- P12:");
    expect(promptContext).toContain("- P23: 23");
  });

  test("capping happens after non-finite filtering (cap counts finite points only)", () => {
    const series = Array.from({ length: 30 }, (_, i) => ({
      label: `P${i}`,
      value: i % 3 === 0 ? Number.NaN : i,
    }));
    const { promptContext, metadata } = buildInsightContext(baseInput({ series }));
    // 10 of 30 are NaN -> 20 finite points, no capping needed.
    expect(metadata.droppedPoints).toBe(10);
    expect(metadata.seriesCapped).toBe(false);
    expect(metadata.seriesIncludedCount).toBe(20);
    expect(promptContext).toContain("- P29: 29");
    expect(promptContext).not.toContain("NaN");
  });
});

describe("buildInsightContext — non-finite handling (A3-M4: filter + count, never throw)", () => {
  test("non-finite series values are dropped and counted, finite ones kept", () => {
    const series = [
      { label: "nan", value: Number.NaN },
      { label: "ok-1", value: 1 },
      { label: "inf", value: Number.POSITIVE_INFINITY },
      { label: "neg-inf", value: Number.NEGATIVE_INFINITY },
      { label: "ok-2", value: 2 },
    ];
    const { promptContext, metadata } = buildInsightContext(baseInput({ series }));
    expect(() => buildInsightContext(baseInput({ series }))).not.toThrow();
    expect(metadata.droppedPoints).toBe(3);
    expect(metadata.seriesIncludedCount).toBe(2);
    expect(promptContext).toContain("- ok-1: 1");
    expect(promptContext).toContain("- ok-2: 2");
    expect(promptContext).not.toContain("NaN");
    expect(promptContext).not.toContain("Infinity");
    expect(promptContext).not.toContain("nan");
    expect(promptContext).not.toContain("neg-inf");
  });

  test("non-finite / non-numeric series values at runtime are dropped and counted", () => {
    const series = [
      { label: "str", value: "5" },
      { label: "nil", value: null },
      { label: "undef", value: undefined },
      { label: "ok", value: 7 },
    ] as unknown as InsightContextInput["series"];
    const { promptContext, metadata } = buildInsightContext(baseInput({ series }));
    expect(metadata.droppedPoints).toBe(3);
    expect(metadata.seriesIncludedCount).toBe(1);
    expect(promptContext).toContain("- ok: 7");
  });

  test("non-finite scalars are omitted (never rendered) and counted in droppedPoints", () => {
    const { promptContext, metadata } = buildInsightContext(
      baseInput({
        currentValue: Number.NaN,
        benchmark: Number.POSITIVE_INFINITY,
        previousValue: 12,
      }),
    );
    expect(promptContext).not.toContain("Current value");
    expect(promptContext).not.toContain("Benchmark");
    expect(promptContext).toContain("Previous value: 12");
    expect(promptContext).not.toContain("NaN");
    expect(promptContext).not.toContain("Infinity");
    expect(metadata.droppedPoints).toBe(2);
  });

  test("all-non-finite series yields no Series section but still counts drops", () => {
    const { promptContext, metadata } = buildInsightContext(
      baseInput({
        series: [
          { label: "a", value: Number.NaN },
          { label: "b", value: Number.POSITIVE_INFINITY },
        ],
      }),
    );
    expect(promptContext).not.toContain("Series");
    expect(metadata.droppedPoints).toBe(2);
    expect(metadata.seriesIncludedCount).toBe(0);
  });
});

describe("buildInsightContext — no PII by design", () => {
  test("extra runtime fields (name/email) are ignored entirely", () => {
    const input = {
      ...baseInput(),
      name: "Asha Verma",
      email: "asha.verma@example.com",
      employeeId: "EMP-SECRET-1",
    } as unknown as InsightContextInput;
    const { promptContext, metadata } = buildInsightContext(input);
    const everything = `${promptContext}\n${JSON.stringify(metadata)}`;
    expect(everything).not.toContain("Asha Verma");
    expect(everything).not.toContain("asha.verma@example.com");
    expect(everything).not.toContain("EMP-SECRET-1");
  });

  test("series point extras are ignored (point objects are rebuilt, not spread)", () => {
    const series = [
      { label: "Jan", value: 1, employeeName: "Secret Name", email: "secret@example.com" },
    ] as unknown as InsightContextInput["series"];
    const { promptContext, metadata } = buildInsightContext(baseInput({ series }));
    const everything = `${promptContext}\n${JSON.stringify(metadata)}`;
    expect(everything).not.toContain("Secret Name");
    expect(everything).not.toContain("secret@example.com");
    expect(promptContext).toContain("- Jan: 1");
  });
});

describe("buildInsightContext — determinism, purity, programmer errors", () => {
  test("same input produces deep-equal output and does not mutate the input", () => {
    const input = baseInput({
      series: Array.from({ length: 40 }, (_, i) => ({ label: `P${i}`, value: i * 1.23456 })),
    });
    const snapshot = JSON.stringify(input);
    const first = buildInsightContext(input);
    const second = buildInsightContext(input);
    expect(second).toEqual(first);
    expect(JSON.stringify(input)).toBe(snapshot);
  });

  test("required identity strings must be non-empty strings (TypeError)", () => {
    for (const patch of [
      { widgetId: "" },
      { widgetId: "   " },
      { metricLabel: "" },
      { role: "  " },
      { periodLabel: "" },
      { widgetId: 42 },
      { metricLabel: null },
    ] as Array<Record<string, unknown>>) {
      const input = { ...baseInput(), ...patch } as unknown as InsightContextInput;
      expect(() => buildInsightContext(input)).toThrow(TypeError);
    }
    expect(() => buildInsightContext(null as unknown as InsightContextInput)).toThrow(TypeError);
    expect(() => buildInsightContext(undefined as unknown as InsightContextInput)).toThrow(
      TypeError,
    );
  });

  test("a non-array series at runtime is a TypeError, not silent data loss", () => {
    const input = { ...baseInput(), series: "nope" } as unknown as InsightContextInput;
    expect(() => buildInsightContext(input)).toThrow(TypeError);
  });

  test("required strings are trimmed before rendering", () => {
    const { promptContext, metadata } = buildInsightContext(
      baseInput({ metricLabel: "  Headcount  " }),
    );
    expect(promptContext).toContain("Metric: Headcount");
    expect(metadata.metricLabel).toBe("Headcount");
  });
});
