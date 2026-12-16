import { describe, expect, test } from "bun:test";
import { act, fireEvent, render, screen } from "@testing-library/react";

import { AIInsightPanel, type AIInsightPanelProps } from "@/components/ai/ai-insight-panel";
import type { InsightResult } from "@/lib/ai/neon-gateway";
import type { InsightContextInput } from "@/lib/ai/context";

// Task D4 (brief, ledger P12): AIInsightPanel with injected gateway.
// States: idle (Generate) / loading (skeleton, aria-busy) / unavailable
// (message + icon) / error (retry) / ok (parsed summary + bullets +
// confidence badge + AI-generated label + feedback + dismiss).
// Raw model text is rendered as text nodes only — never HTML.

const CONTEXT: InsightContextInput = {
  widgetId: "kpi-headcount",
  metricLabel: "Headcount",
  role: "executive",
  periodLabel: "Last 30 days",
  currentValue: 247,
  previousValue: 240,
  series: [
    { label: "Jan", value: 240 },
    { label: "Feb", value: 247 },
  ],
};

const ANOMALY_OK: InsightResult = {
  status: "ok",
  model: "test-model",
  text: JSON.stringify({
    anomalies: [
      {
        metric: "Headcount",
        value: 247,
        expected: 240,
        severity: "high",
        description: "Headcount jumped above trend",
      },
    ],
    summary: "Headcount spiked this month",
    confidence: 0.9,
  }),
};

function deferred<T>() {
  let resolve!: (value: T) => void;
  let reject!: (reason?: unknown) => void;
  const promise = new Promise<T>((res, rej) => {
    resolve = res;
    reject = rej;
  });
  return { promise, resolve, reject };
}

type GatewayFn = AIInsightPanelProps["gateway"];

function renderPanel(overrides: Partial<AIInsightPanelProps> = {}) {
  const requests: Array<{ system: string; user: string; model?: string }> = [];
  const inner: GatewayFn = overrides.gateway ?? (async () => ANOMALY_OK);
  const gateway: GatewayFn = async (req) => {
    requests.push(req);
    return inner(req);
  };
  const { gateway: _ignored, ...rest } = overrides;
  const utils = render(
    <AIInsightPanel context={CONTEXT} templateKey="anomaly" gateway={gateway} {...rest} />,
  );
  return { ...utils, requests };
}

describe("AIInsightPanel — idle state", () => {
  test("shows the title and a Generate button; gateway is not called yet", () => {
    const { requests } = renderPanel({ title: "Headcount insight" });

    expect(screen.getByRole("heading", { name: "Headcount insight" })).not.toBeNull();
    expect(screen.getByRole("button", { name: /generate insight/i })).not.toBeNull();
    expect(requests.length).toBe(0);
  });

  test("defaults the heading to 'AI insight' when no title is given", () => {
    renderPanel();
    expect(screen.getByRole("heading", { name: "AI insight" })).not.toBeNull();
  });
});

describe("AIInsightPanel — ok state", () => {
  test("renders parsed summary, bullets, High-confidence badge and AI-generated label", async () => {
    const { requests } = renderPanel();

    fireEvent.click(screen.getByRole("button", { name: /generate insight/i }));

    expect(await screen.findByText("Headcount spiked this month")).not.toBeNull();
    expect(screen.getByText(/Headcount jumped above trend/)).not.toBeNull();
    expect(screen.getByText("High confidence")).not.toBeNull();
    expect(screen.getByText(/AI-generated/)).not.toBeNull();
    // The injected gateway received the D2-rendered prompt (D1 context inside).
    expect(requests.length).toBe(1);
    expect(requests[0].system).toMatch(/JSON only/i);
    expect(requests[0].user).toContain("Headcount");
    expect(requests[0].user).toContain("Current value: 247");
  });

  test("missing confidence -> Unverified badge, never High confidence", async () => {
    const gateway: GatewayFn = async () => ({
      status: "ok",
      model: "m",
      text: JSON.stringify({ summary: "No confidence here", anomalies: [] }),
    });
    renderPanel({ gateway });

    fireEvent.click(screen.getByRole("button", { name: /generate insight/i }));

    expect(await screen.findByText("No confidence here")).not.toBeNull();
    expect(screen.getByText("Unverified")).not.toBeNull();
    expect(screen.queryByText("High confidence")).toBeNull();
  });

  test("out-of-range confidence -> Unverified badge", async () => {
    const gateway: GatewayFn = async () => ({
      status: "ok",
      model: "m",
      text: JSON.stringify({ summary: "Overconfident", confidence: 42 }),
    });
    renderPanel({ gateway });

    fireEvent.click(screen.getByRole("button", { name: /generate insight/i }));

    expect(await screen.findByText("Overconfident")).not.toBeNull();
    expect(screen.getByText("Unverified")).not.toBeNull();
  });

  test("confidence tiers: 0.6 -> Medium, 0.2 -> Low", async () => {
    for (const [confidence, label] of [
      [0.6, "Medium confidence"],
      [0.2, "Low confidence"],
    ] as const) {
      const gateway: GatewayFn = async () => ({
        status: "ok",
        model: "m",
        text: JSON.stringify({ summary: `tier ${confidence}`, confidence }),
      });
      const { unmount } = renderPanel({ gateway });
      fireEvent.click(screen.getByRole("button", { name: /generate insight/i }));
      expect(await screen.findByText(`tier ${confidence}`)).not.toBeNull();
      expect(screen.getByText(label)).not.toBeNull();
      unmount();
    }
  });

  test("action template renders action titles as bullets and never renders model urls as links", async () => {
    const { container, requests } = renderPanel({
      templateKey: "action",
      gateway: async () => ({
        status: "ok",
        model: "m",
        text: JSON.stringify({
          actions: [
            {
              title: "Review hiring plan",
              description: "Freeze non-critical roles",
              impact: "high",
              effort: "low",
              url: "https://evil.example/phish",
            },
          ],
          confidence: 0.85,
        }),
      }),
    });

    fireEvent.click(screen.getByRole("button", { name: /generate insight/i }));

    expect(await screen.findByText(/Review hiring plan/)).not.toBeNull();
    expect(requests[0].user).toContain("executive");
    expect(container.querySelector('a[href*="evil.example"]')).toBeNull();
    expect(screen.queryByRole("link")).toBeNull();
  });

  test("forecast template passes metric + period into the prompt", async () => {
    const { requests } = renderPanel({
      templateKey: "forecast",
      gateway: async () => ({
        status: "ok",
        model: "m",
        text: JSON.stringify({
          predicted: 255,
          confidence: 0.7,
          factors: ["approved requisitions"],
          recommendation: "Plan onboarding capacity",
        }),
      }),
    });

    fireEvent.click(screen.getByRole("button", { name: /generate insight/i }));

    expect(await screen.findByText(/approved requisitions/)).not.toBeNull();
    expect(await screen.findByText(/Plan onboarding capacity/)).not.toBeNull();
    expect(requests[0].user).toContain("Headcount");
    expect(requests[0].user).toContain("Last 30 days");
  });

  test("unparseable model text falls back to plain text with an Unverified badge", async () => {
    const gateway: GatewayFn = async () => ({
      status: "ok",
      model: "m",
      text: "Plain prose insight without json",
    });
    renderPanel({ gateway });

    fireEvent.click(screen.getByRole("button", { name: /generate insight/i }));

    expect(await screen.findByText("Plain prose insight without json")).not.toBeNull();
    expect(screen.getByText("Unverified")).not.toBeNull();
    expect(screen.getByText(/AI-generated/)).not.toBeNull();
  });
});

describe("AIInsightPanel — loading state", () => {
  test("shows an aria-busy skeleton region while the gateway is pending", async () => {
    const pending = deferred<InsightResult>();
    const gateway: GatewayFn = () => pending.promise;
    const { container } = renderPanel({ gateway });

    fireEvent.click(screen.getByRole("button", { name: /generate insight/i }));

    const region = screen.getByRole("status", { name: /generating insight/i });
    expect(region.getAttribute("aria-busy")).toBe("true");
    expect(container.querySelectorAll('[data-slot="skeleton"]').length).toBeGreaterThan(0);

    await act(async () => {
      pending.resolve(ANOMALY_OK);
    });
    expect(await screen.findByText("Headcount spiked this month")).not.toBeNull();
  });
});

describe("AIInsightPanel — unavailable and error states", () => {
  test("unavailable result shows message + decorative icon, no Generate button", async () => {
    const { container } = renderPanel({
      gateway: async () => ({ status: "unavailable", reason: "AI insights are not configured" }),
    });

    fireEvent.click(screen.getByRole("button", { name: /generate insight/i }));

    expect(await screen.findByText(/unavailable/i)).not.toBeNull();
    expect(screen.getByText(/not configured/i)).not.toBeNull();
    expect(screen.queryByRole("button", { name: /generate insight/i })).toBeNull();
    const icon = container.querySelector("svg[aria-hidden='true']");
    expect(icon).not.toBeNull();
  });

  test("error result shows the reason with a working retry", async () => {
    let calls = 0;
    const gateway: GatewayFn = async () => {
      calls += 1;
      return calls === 1
        ? { status: "error", reason: "gateway exploded" }
        : ANOMALY_OK;
    };
    renderPanel({ gateway });

    fireEvent.click(screen.getByRole("button", { name: /generate insight/i }));

    expect(await screen.findByText(/gateway exploded/)).not.toBeNull();
    fireEvent.click(screen.getByRole("button", { name: /try again|retry/i }));
    expect(await screen.findByText("Headcount spiked this month")).not.toBeNull();
    expect(calls).toBe(2);
  });

  test("a throwing gateway surfaces as the error state, not a crash", async () => {
    const gateway: GatewayFn = async () => {
      throw new Error("stub blew up");
    };
    renderPanel({ gateway });

    fireEvent.click(screen.getByRole("button", { name: /generate insight/i }));

    expect(await screen.findByText(/stub blew up/)).not.toBeNull();
    expect(screen.getByRole("button", { name: /try again|retry/i })).not.toBeNull();
  });

  test("invalid context (blank metric) -> error state and the gateway is never called", async () => {
    const { requests } = renderPanel({
      context: { ...CONTEXT, metricLabel: "   " },
    });

    fireEvent.click(screen.getByRole("button", { name: /generate insight/i }));

    expect(await screen.findByRole("alert")).not.toBeNull();
    expect(requests.length).toBe(0);
  });
});

describe("AIInsightPanel — D12 carry-over sanitisation", () => {
  test("non-finite numbers never reach renderPrompt (no NaN/Infinity in the prompt, no throw)", async () => {
    const { requests } = renderPanel({
      context: {
        ...CONTEXT,
        currentValue: Number.NaN,
        benchmark: Number.POSITIVE_INFINITY,
        series: [
          { label: "Jan", value: Number.NaN },
          { label: "Feb", value: 247 },
        ],
      },
    });

    fireEvent.click(screen.getByRole("button", { name: /generate insight/i }));

    expect(await screen.findByText("Headcount spiked this month")).not.toBeNull();
    expect(requests.length).toBe(1);
    expect(requests[0].user).not.toContain("NaN");
    expect(requests[0].user).not.toContain("Infinity");
    // Non-finite benchmark is omitted, so the optional slot falls back.
    expect(requests[0].user).toContain("Benchmark: not provided");
  });

  test("finite template numerics are rounded to ≤2dp before renderPrompt", async () => {
    const { requests } = renderPanel({
      context: { ...CONTEXT, benchmark: 2.56789 },
    });

    fireEvent.click(screen.getByRole("button", { name: /generate insight/i }));

    expect(await screen.findByText("Headcount spiked this month")).not.toBeNull();
    expect(requests[0].user).toContain("Benchmark: 2.57");
    expect(requests[0].user).not.toContain("2.56789");
  });
});

describe("AIInsightPanel — feedback and dismiss", () => {
  test("thumbs buttons call onFeedback with sentiment + templateKey and show pressed state", async () => {
    const seen: Array<{ sentiment: string; templateKey: string }> = [];
    renderPanel({
      onFeedback: (feedback) => {
        seen.push(feedback);
      },
    });

    fireEvent.click(screen.getByRole("button", { name: /generate insight/i }));
    expect(await screen.findByText("Headcount spiked this month")).not.toBeNull();

    const helpful = screen.getByRole("button", { name: "Mark insight as helpful" });
    const notHelpful = screen.getByRole("button", { name: /not helpful/i });
    fireEvent.click(helpful);
    expect(seen).toEqual([{ sentiment: "positive", templateKey: "anomaly" }]);
    expect(helpful.getAttribute("aria-pressed")).toBe("true");
    expect(notHelpful.getAttribute("aria-pressed")).toBe("false");

    fireEvent.click(notHelpful);
    expect(seen).toEqual([
      { sentiment: "positive", templateKey: "anomaly" },
      { sentiment: "negative", templateKey: "anomaly" },
    ]);
    expect(notHelpful.getAttribute("aria-pressed")).toBe("true");
    expect(helpful.getAttribute("aria-pressed")).toBe("false");
  });

  test("feedback clicks without an onFeedback handler do not crash", async () => {
    renderPanel();

    fireEvent.click(screen.getByRole("button", { name: /generate insight/i }));
    expect(await screen.findByText("Headcount spiked this month")).not.toBeNull();

    fireEvent.click(screen.getByRole("button", { name: "Mark insight as helpful" }));
    expect(screen.getByText("Headcount spiked this month")).not.toBeNull();
  });

  test("dismiss in ok state hides the panel for this mount only", async () => {
    const first = renderPanel();

    fireEvent.click(screen.getByRole("button", { name: /generate insight/i }));
    expect(await screen.findByText("Headcount spiked this month")).not.toBeNull();

    fireEvent.click(screen.getByRole("button", { name: /dismiss insight/i }));
    expect(screen.queryByRole("heading", { name: "AI insight" })).toBeNull();
    expect(first.container.textContent).toBe("");

    first.unmount();
    renderPanel();
    expect(screen.getByRole("button", { name: /generate insight/i })).not.toBeNull();
  });
});

describe("AIInsightPanel — model output is never trusted HTML", () => {
  test("markup inside parsed JSON renders as inert text (no img/script elements)", async () => {
    const payload = '<img src=x onerror="alert(1)">hello';
    const gateway: GatewayFn = async () => ({
      status: "ok",
      model: "m",
      text: JSON.stringify({ summary: payload, confidence: 0.9 }),
    });
    const { container } = renderPanel({ gateway });

    fireEvent.click(screen.getByRole("button", { name: /generate insight/i }));

    expect(await screen.findByText(payload)).not.toBeNull();
    expect(container.querySelector("img")).toBeNull();
    expect(container.querySelector("script")).toBeNull();
    expect(container.innerHTML).not.toContain("<img");
  });

  test("markup in unparseable prose renders as inert text", async () => {
    const payload = "<script>alert(1)</script>prose";
    const gateway: GatewayFn = async () => ({ status: "ok", model: "m", text: payload });
    const { container } = renderPanel({ gateway });

    fireEvent.click(screen.getByRole("button", { name: /generate insight/i }));

    expect(await screen.findByText(payload)).not.toBeNull();
    expect(container.querySelector("script")).toBeNull();
  });
});
