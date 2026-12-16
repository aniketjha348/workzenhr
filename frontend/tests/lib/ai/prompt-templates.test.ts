import { describe, expect, test } from "bun:test";

import { buildInsightContext } from "@/lib/ai/context";
import {
  INSIGHT_PROMPTS,
  INSIGHT_TEMPLATE_KEYS,
  renderPrompt,
  type InsightTemplateKey,
} from "@/lib/ai/prompt-templates";

// Task D2 (brief / plan D2 / spec 6.3, ledger P12): prompt templates for
// anomaly / forecast / benchmark / action, each returning {system, user}
// with a strict JSON-only instruction and a required numeric confidence
// field. All AI output is labeled AI-generated downstream (D4); these
// templates never claim authority over the numbers in the context.

const CTX = "Metric: Headcount\nCurrent value: 247\nSeries:\n- Jan: 240";

describe("INSIGHT_PROMPTS — template catalogue", () => {
  test("covers exactly the four insight types in order", () => {
    expect([...INSIGHT_TEMPLATE_KEYS]).toEqual(["anomaly", "forecast", "benchmark", "action"]);
    expect(Object.keys(INSIGHT_PROMPTS).sort()).toEqual(
      [...INSIGHT_TEMPLATE_KEYS].sort(),
    );
  });

  test("every template is a {system, user} pair of non-empty strings", () => {
    for (const key of INSIGHT_TEMPLATE_KEYS) {
      const template = INSIGHT_PROMPTS[key];
      expect(typeof template.system).toBe("string");
      expect(typeof template.user).toBe("string");
      expect(template.system.trim().length).toBeGreaterThan(0);
      expect(template.user.trim().length).toBeGreaterThan(0);
    }
  });

  test("every system prompt carries the strict JSON-only instruction + confidence requirement", () => {
    for (const key of INSIGHT_TEMPLATE_KEYS) {
      const { system } = INSIGHT_PROMPTS[key];
      expect(system).toMatch(/JSON only/i);
      expect(system).toMatch(/no markdown|no code fences/i);
      expect(system).toMatch(/confidence/i);
      expect(system).toMatch(/0 and 1|0-1|between 0/i);
    }
  });

  test("every user prompt repeats JSON-only + confidence and names its JSON shape", () => {
    const shapes: Record<InsightTemplateKey, string[]> = {
      anomaly: ["anomalies", "summary", "confidence", "severity"],
      forecast: ["predicted", "confidence", "factors", "recommendation"],
      benchmark: ["tenantValue", "benchmarkValue", "percentile", "gap", "recommendation", "confidence"],
      action: ["actions", "title", "impact", "effort", "url", "confidence"],
    };
    for (const key of INSIGHT_TEMPLATE_KEYS) {
      const { user } = INSIGHT_PROMPTS[key];
      expect(user).toMatch(/JSON only/i);
      expect(user).toMatch(/confidence/i);
      for (const field of shapes[key]) {
        expect(user).toContain(field);
      }
    }
  });

  test("templates forbid inventing metrics that are not in the context", () => {
    for (const key of INSIGHT_TEMPLATE_KEYS) {
      expect(INSIGHT_PROMPTS[key].system).toMatch(/do not invent|only.*context|supplied context/i);
    }
  });
});

describe("renderPrompt — variable injection (no placeholders survive)", () => {
  test("anomaly injects metric, scope, benchmark and context", () => {
    const { system, user } = renderPrompt("anomaly", {
      metric: "Absenteeism",
      context: CTX,
      scope: "Engineering",
      benchmark: 10,
    });
    expect(user).toContain("Absenteeism");
    expect(user).toContain("Engineering");
    expect(user).toContain("10");
    expect(user).toContain(CTX);
    expect(user).not.toContain("{{");
    expect(system).toMatch(/JSON only/i);
  });

  test("forecast injects metric, period and context", () => {
    const { user } = renderPrompt("forecast", {
      metric: "Leave liability",
      context: CTX,
      period: "next quarter",
    });
    expect(user).toContain("Leave liability");
    expect(user).toContain("next quarter");
    expect(user).toContain(CTX);
    expect(user).not.toContain("{{");
  });

  test("benchmark injects metric, tenant, industry and context", () => {
    const { user } = renderPrompt("benchmark", {
      metric: "Time-to-hire",
      context: CTX,
      tenant: "own organisation",
      industry: "technology",
    });
    expect(user).toContain("Time-to-hire");
    expect(user).toContain("own organisation");
    expect(user).toContain("technology");
    expect(user).toContain(CTX);
    expect(user).not.toContain("{{");
  });

  test("action injects role and context", () => {
    const { user } = renderPrompt("action", { context: CTX, role: "people manager" });
    expect(user).toContain("people manager");
    expect(user).toContain(CTX);
    expect(user).not.toContain("{{");
  });

  test("every template renders with only its required vars (optionals fall back deterministically)", () => {
    const rendered: Array<[InsightTemplateKey, Parameters<typeof renderPrompt>[1]]> = [
      ["anomaly", { metric: "Headcount", context: CTX }],
      ["forecast", { metric: "Headcount", context: CTX }],
      ["benchmark", { metric: "Headcount", context: CTX }],
      ["action", { context: CTX, role: "executive" }],
    ];
    for (const [key, vars] of rendered) {
      const { user } = renderPrompt(key, vars);
      expect(user).not.toContain("{{");
      expect(user).toContain(CTX);
    }
    // Untouched optionals render as the explicit fallback, never "undefined".
    const { user } = renderPrompt("anomaly", { metric: "Headcount", context: CTX });
    expect(user).toContain("not provided");
    expect(user).not.toContain("undefined");
    // Blank-string optionals fall back the same way.
    const blank = renderPrompt("anomaly", { metric: "Headcount", context: CTX, scope: "  " });
    expect(blank.user).toContain("Scope: not provided");
  });

  test("numeric vars render raw, without locale grouping", () => {
    const { user } = renderPrompt("anomaly", {
      metric: "Cost",
      context: CTX,
      benchmark: 1234.5,
    });
    expect(user).toContain("1234.5");
    expect(user).not.toContain("1,234.5");
  });

  test("D1 context composes into a rendered prompt verbatim", () => {
    const { promptContext } = buildInsightContext({
      widgetId: "kpi-headcount",
      metricLabel: "Headcount",
      role: "executive",
      periodLabel: "Last 30 days",
      currentValue: 247,
      series: [{ label: "Jan", value: 240 }],
    });
    const { user } = renderPrompt("anomaly", {
      metric: "Headcount",
      context: promptContext,
    });
    expect(user).toContain(promptContext);
    expect(user).not.toContain("{{");
  });
});

describe("renderPrompt — unknown keys and bad vars throw (programmer errors)", () => {
  test("unknown template key throws TypeError naming the valid keys", () => {
    for (const bad of ["nope", "", "ANOMALY", "anomalies"]) {
      expect(() =>
        renderPrompt(bad as InsightTemplateKey, { metric: "M", context: CTX }),
      ).toThrow(TypeError);
      expect(() =>
        renderPrompt(bad as InsightTemplateKey, { metric: "M", context: CTX }),
      ).toThrow(/anomaly/);
    }
  });

  test("prototype-polluting keys are unknown keys, not inherited templates", () => {
    for (const bad of ["toString", "constructor", "__proto__", "hasOwnProperty"]) {
      expect(() =>
        renderPrompt(bad as InsightTemplateKey, { metric: "M", context: CTX }),
      ).toThrow(TypeError);
    }
  });

  test("missing or blank required vars throw TypeError naming the var", () => {
    expect(() =>
      renderPrompt("anomaly", { context: CTX } as unknown as { metric: string; context: string }),
    ).toThrow(/metric/);
    expect(() =>
      renderPrompt("anomaly", { metric: "  ", context: CTX }),
    ).toThrow(/metric/);
    expect(() =>
      renderPrompt("forecast", { metric: "Headcount", context: "" }),
    ).toThrow(/context/);
    expect(() =>
      renderPrompt("benchmark", { metric: "Headcount" } as unknown as {
        metric: string;
        context: string;
      }),
    ).toThrow(/context/);
    expect(() =>
      renderPrompt("action", { context: CTX } as unknown as { context: string; role: string }),
    ).toThrow(/role/);
  });

  test("non-object vars throw TypeError", () => {
    expect(() => renderPrompt("anomaly", null as unknown as { metric: string; context: string })).toThrow(
      TypeError,
    );
    expect(() => renderPrompt("anomaly", "x" as unknown as { metric: string; context: string })).toThrow(
      TypeError,
    );
  });

  test("non-finite numeric vars throw TypeError instead of rendering Infinity/NaN", () => {
    expect(() =>
      renderPrompt("anomaly", { metric: "M", context: CTX, benchmark: Number.POSITIVE_INFINITY }),
    ).toThrow(TypeError);
    expect(() =>
      renderPrompt("anomaly", { metric: "M", context: CTX, benchmark: Number.NaN }),
    ).toThrow(/benchmark/);
  });
});

describe("renderPrompt — purity", () => {
  test("rendering is deterministic and does not mutate the catalogue or vars", () => {
    const vars = { metric: "Headcount", context: CTX, benchmark: 250 };
    const catalogueBefore = JSON.stringify(INSIGHT_PROMPTS);
    const first = renderPrompt("anomaly", vars);
    const second = renderPrompt("anomaly", vars);
    expect(second).toEqual(first);
    expect(JSON.stringify(INSIGHT_PROMPTS)).toBe(catalogueBefore);
    expect(vars).toEqual({ metric: "Headcount", context: CTX, benchmark: 250 });
    expect(INSIGHT_PROMPTS.anomaly.user).toContain("{{metric}}");
  });
});
