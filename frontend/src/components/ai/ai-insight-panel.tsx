"use client";

// AIInsightPanel (Task D4, spec 6.3, ledger P12).
//
// Inline AI insight surface mounted under a widget. The gateway is
// INJECTED as a prop — this client component never imports the
// server-only gateway module (neon-gateway.ts reads the API key);
// C3 wires a server action that calls requestInsight server-side and
// passes it here. Only TYPES are imported from that module (erased
// at compile time; eslint forbids VALUE imports of the gateway from
// client areas). Model output is parsed by the pure, client-safe
// `parseInsightJson` imported directly from lib/ai/parse-insight.ts
// (the gateway module does not re-export it).
//
// States: idle (Generate) -> loading (aria-busy skeleton) ->
// unavailable (message + icon) | error (message + retry) | ok
// (parsed summary + bullets + confidence badge + AI-generated label
// + feedback + dismiss). Dismiss is per-mount useState only — no
// storage in D4; persistence belongs to a later task.
//
// Safety: model text is rendered as React text nodes ONLY (never
// dangerouslySetInnerHTML), and model-supplied action urls are never
// rendered as links. Confidence gate (hallucinated-metric guard):
// only a finite confidence in [0,1] earns a tiered badge (High
// ≥0.8 / Medium ≥0.5 / Low below); missing or out-of-range
// confidence shows "Unverified" instead of lending false authority.
//
// D12 carry-over: renderPrompt throws on non-finite template vars,
// so the panel sanitises its inputs first (finite-only, rounded to
// ≤2dp like D1) and catches builder/template/gateway failures into
// the error state instead of crashing the widget tree.

import { useEffect, useRef, useState } from "react";
import { CircleAlert, Info, Sparkles, ThumbsDown, ThumbsUp, X } from "lucide-react";

import { useEmbeddedSurface } from "@/components/shared/card-context";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";
import { cn } from "@/shared/utils/cn";
import { buildInsightContext, type InsightContextInput } from "@/lib/ai/context";
import {
  parseInsightJson,
  type InsightAction,
  type InsightAnomaly,
  type InsightJson,
} from "@/lib/ai/parse-insight";
import { renderPrompt, type InsightTemplateKey } from "@/lib/ai/prompt-templates";
import type { InsightRequest, InsightResult } from "@/lib/ai/neon-gateway";

/** Feedback payload for the (later) feedback-logging wiring. */
export interface AIInsightFeedback {
  sentiment: "positive" | "negative";
  templateKey: InsightTemplateKey;
}

export interface AIInsightPanelProps {
  /** Panel heading; defaults to "AI insight". */
  title?: string;
  /** D1 context input (aggregate-only, no PII fields by design). */
  context: InsightContextInput;
  /** Which D2 template to render. */
  templateKey: InsightTemplateKey;
  /**
   * Injected gateway: (req) => Promise<InsightResult>. In production
   * C3 supplies a server action wrapping requestInsight; tests stub it.
   */
  gateway: (req: InsightRequest) => Promise<InsightResult>;
  /** Optional feedback sink (👍/👎). Logging persistence is later work. */
  onFeedback?: (feedback: AIInsightFeedback) => void;
  /** Suppresses outer card border/shadow when embedded inside WidgetShell. */
  embedded?: boolean;
  /** Hides the panel heading when an outer shell already renders it. */
  hideHeader?: boolean;
  /** Optional callback fired when the user dismisses the insight panel. */
  onDismiss?: () => void;
}

type PanelState =
  | { kind: "idle" }
  | { kind: "loading" }
  | { kind: "unavailable"; reason: string }
  | { kind: "error"; message: string }
  | { kind: "ok"; text: string };

type FeedbackSentiment = AIInsightFeedback["sentiment"];

const DEFAULT_TITLE = "AI insight";
const GENERIC_ERROR = "Could not generate insight. Please try again.";

/** Finite number rounded to ≤2dp (D1 rule), else undefined. */
function finiteRounded(value: unknown): number | undefined {
  if (typeof value !== "number" || !Number.isFinite(value)) return undefined;
  return Number(value.toFixed(2));
}

/**
 * Sanitise the context input before D1/D2 see it (D12 carry-over):
 * explicit field-by-field copy (runtime extras never leak through),
 * finite-only numerics, series values finite + ≤2dp. Non-finite
 * scalars become undefined so buildInsightContext omits them and
 * renderPrompt's optional numeric slots fall back instead of
 * throwing. Programmer errors (blank strings, non-array series) are
 * deliberately left for buildInsightContext's TypeError, which the
 * caller catches into the error state.
 */
function sanitizeContextInput(input: InsightContextInput): InsightContextInput {
  const raw = input as unknown as Record<string, unknown> | null;
  const series = raw?.series;
  return {
    widgetId: raw?.widgetId as string,
    metricLabel: raw?.metricLabel as string,
    role: raw?.role as string,
    periodLabel: raw?.periodLabel as string,
    currentValue: finiteRounded(raw?.currentValue),
    previousValue: finiteRounded(raw?.previousValue),
    benchmark: finiteRounded(raw?.benchmark),
    series: Array.isArray(series)
      ? series
          .filter(
            (point): point is { label: string; value: number } =>
              typeof point === "object" &&
              point !== null &&
              typeof (point as { label: unknown }).label === "string" &&
              typeof (point as { value: unknown }).value === "number" &&
              Number.isFinite((point as { value: number }).value),
          )
          .map((point) => ({ label: point.label, value: Number(point.value.toFixed(2)) }))
      : (series as InsightContextInput["series"]),
  };
}

/** Build the D2 prompt from sanitised D1 context, per template key. */
function buildRenderedPrompt(templateKey: InsightTemplateKey, context: InsightContextInput) {
  const sanitized = sanitizeContextInput(context);
  const { promptContext, metadata } = buildInsightContext(sanitized);
  switch (templateKey) {
    case "anomaly":
      return renderPrompt("anomaly", {
        metric: metadata.metricLabel,
        context: promptContext,
        ...(sanitized.benchmark !== undefined ? { benchmark: sanitized.benchmark } : {}),
      });
    case "forecast":
      return renderPrompt("forecast", {
        metric: metadata.metricLabel,
        context: promptContext,
        period: metadata.periodLabel,
      });
    case "benchmark":
      return renderPrompt("benchmark", {
        metric: metadata.metricLabel,
        context: promptContext,
      });
    case "action":
      return renderPrompt("action", {
        context: promptContext,
        role: metadata.role,
      });
    default:
      // Unreachable for typed callers; runtime junk keys land here and
      // surface as the error state via the caller's catch.
      throw new TypeError(`AIInsightPanel: unknown templateKey ${JSON.stringify(templateKey)}`);
  }
}

/**
 * Confidence badge (hallucinated-metric guard): a tier label only
 * when confidence is a finite number in [0,1]; anything else is
 * "Unverified" — present, but flagged as not to be trusted.
 */
function confidenceBadge(parsed: InsightJson | null): {
  label: string;
  variant: "success" | "info" | "warning" | "neutral";
} {
  const confidence = parsed?.confidence;
  if (
    confidence === undefined ||
    !Number.isFinite(confidence) ||
    confidence < 0 ||
    confidence > 1
  ) {
    return { label: "Unverified", variant: "warning" };
  }
  if (confidence >= 0.8) return { label: "High confidence", variant: "success" };
  if (confidence >= 0.5) return { label: "Medium confidence", variant: "info" };
  return { label: "Low confidence", variant: "neutral" };
}

function anomalyBullet(anomaly: InsightAnomaly): string {
  const base = anomaly.metric
    ? anomaly.description
      ? `${anomaly.metric}: ${anomaly.description}`
      : anomaly.metric
    : (anomaly.description ?? "");
  return anomaly.severity ? `${base} (${anomaly.severity} severity)` : base;
}

function actionBullet(action: InsightAction): string {
  if (action.title && action.description) return `${action.title} — ${action.description}`;
  return action.title ?? action.description ?? "";
}

/** Bullet lines from parsed insight, in a stable reading order. */
function deriveBullets(parsed: InsightJson | null): string[] {
  if (parsed === null) return [];
  const bullets: string[] = [];
  for (const anomaly of parsed.anomalies ?? []) bullets.push(anomalyBullet(anomaly));
  for (const action of parsed.actions ?? []) bullets.push(actionBullet(action));
  for (const factor of parsed.factors ?? []) bullets.push(factor);
  // With a summary paragraph present, the recommendation becomes a
  // closing bullet; without one it renders as the paragraph instead.
  if (parsed.summary && parsed.recommendation) bullets.push(parsed.recommendation);
  return bullets.filter((bullet) => bullet !== "");
}

export function AIInsightPanel({
  title,
  context,
  templateKey,
  gateway,
  onFeedback,
  embedded,
  hideHeader = false,
  onDismiss,
}: AIInsightPanelProps) {
  const inPlacement = useEmbeddedSurface();
  const isEmbedded = embedded ?? inPlacement;
  const [state, setState] = useState<PanelState>({ kind: "idle" });
  const [dismissed, setDismissed] = useState(false);
  const [feedback, setFeedback] = useState<FeedbackSentiment | null>(null);
  const aliveRef = useRef(true);

  useEffect(() => {
    aliveRef.current = true;
    return () => {
      aliveRef.current = false;
    };
  }, []);

  const resolvedTitle = title && title.trim() !== "" ? title : DEFAULT_TITLE;

  const generate = async () => {
    setState({ kind: "loading" });
    setFeedback(null);
    try {
      if (typeof gateway !== "function") {
        throw new TypeError("AIInsightPanel: gateway must be a function");
      }
      const rendered = buildRenderedPrompt(templateKey, context);
      const result = await gateway({ system: rendered.system, user: rendered.user });
      if (!aliveRef.current) return;
      if (typeof result !== "object" || result === null) {
        setState({ kind: "error", message: GENERIC_ERROR });
        return;
      }
      switch (result.status) {
        case "ok": {
          if (typeof result.text !== "string" || result.text.trim() === "") {
            setState({ kind: "error", message: GENERIC_ERROR });
          } else {
            setState({ kind: "ok", text: result.text });
          }
          break;
        }
        case "unavailable":
          setState({
            kind: "unavailable",
            reason: typeof result.reason === "string" ? result.reason : "",
          });
          break;
        case "error":
          setState({
            kind: "error",
            message:
              typeof result.reason === "string" && result.reason.trim() !== ""
                ? result.reason
                : GENERIC_ERROR,
          });
          break;
        default:
          setState({ kind: "error", message: GENERIC_ERROR });
      }
    } catch (err) {
      if (!aliveRef.current) return;
      setState({
        kind: "error",
        message:
          err instanceof Error && err.message.trim() !== "" ? err.message : GENERIC_ERROR,
      });
    }
  };

  const sendFeedback = (sentiment: FeedbackSentiment) => {
    setFeedback(sentiment);
    onFeedback?.({ sentiment, templateKey });
  };

  if (dismissed) return null;

  // Parsed lazily per render; pure and cheap. Null -> raw text fallback.
  const parsed = state.kind === "ok" ? parseInsightJson(state.text) : null;
  const badge = confidenceBadge(parsed);
  // Raw model text is shown only when nothing parsed — never dump
  // raw JSON as the lead paragraph when structured content exists.
  const leadParagraph =
    state.kind === "ok"
      ? (parsed?.summary ?? parsed?.recommendation ?? (parsed === null ? state.text : undefined))
      : undefined;
  const bullets = state.kind === "ok" ? deriveBullets(parsed) : [];

  return (
    <section
      aria-label={resolvedTitle}
      data-slot="ai-insight-panel"
      className={cn(
        "flex flex-col gap-3 text-card-foreground",
        !isEmbedded && "rounded-lg border bg-card px-4 py-4 shadow-card",
      )}
    >
      {!hideHeader && (
        <div className="flex items-start justify-between gap-2">
          <h3 className="text-sm font-semibold">{resolvedTitle}</h3>
          {state.kind === "ok" ? (
            <Button
              type="button"
              variant="ghost"
              size="icon"
              aria-label="Dismiss insight"
              onClick={() => {
                setDismissed(true);
                onDismiss?.();
              }}
              className="-mt-1 -mr-2"
            >
              <X aria-hidden="true" />
            </Button>
          ) : null}
        </div>
      )}

      {state.kind === "idle" ? (
        <>
          <p className="text-muted-foreground text-sm">
            Summarize trends and notable changes for this metric.
          </p>
          <div>
            <Button
              type="button"
              onClick={() => {
                void generate();
              }}
            >
              <Sparkles aria-hidden="true" />
              Generate insight
            </Button>
          </div>
        </>
      ) : null}

      {state.kind === "loading" ? (
        <div
          role="status"
          aria-busy="true"
          aria-label="Generating insight"
          className="flex flex-col gap-2"
        >
          <Skeleton className="h-4 w-3/4" />
          <Skeleton className="h-4 w-1/2" />
          <Skeleton className="h-4 w-2/3" />
          <span className="sr-only">Generating insight…</span>
        </div>
      ) : null}

      {state.kind === "unavailable" ? (
        <div role="status" className="text-muted-foreground flex items-start gap-2 text-sm">
          <Info aria-hidden="true" className="mt-0.5 size-4 shrink-0" />
          <div>
            <p>AI insights are unavailable.</p>
            {state.reason.trim() !== "" ? <p>{state.reason}</p> : null}
          </div>
        </div>
      ) : null}

      {state.kind === "error" ? (
        <div role="alert" className="flex flex-col items-start gap-3">
          <p className="text-destructive flex items-start gap-2 text-sm">
            <CircleAlert aria-hidden="true" className="mt-0.5 size-4 shrink-0" />
            <span>{state.message}</span>
          </p>
          <Button
            type="button"
            variant="outline"
            size="sm"
            onClick={() => {
              void generate();
            }}
          >
            Try again
          </Button>
        </div>
      ) : null}

      {state.kind === "ok" ? (
        <div className="flex flex-col gap-3">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="flex flex-wrap items-center gap-2">
              <Badge variant={badge.variant}>{badge.label}</Badge>
              <Badge variant="neutral">AI-generated</Badge>
            </div>
            {hideHeader && (
              <Button
                type="button"
                variant="ghost"
                size="icon"
                data-compact=""
                aria-label="Dismiss insight"
                onClick={() => {
                  setDismissed(true);
                  onDismiss?.();
                }}
                className="-mr-1 size-7"
              >
                <X aria-hidden="true" />
              </Button>
            )}
          </div>
          {leadParagraph ? <p className="text-sm">{leadParagraph}</p> : null}
          {bullets.length > 0 ? (
            <ul className="list-disc space-y-1 pl-5 text-sm">
              {bullets.map((bullet, index) => (
                <li key={`${index}-${bullet}`}>{bullet}</li>
              ))}
            </ul>
          ) : null}
          <div className="flex items-center gap-2">
            <span className="text-muted-foreground text-sm">Was this helpful?</span>
            <Button
              type="button"
              variant="outline"
              size="icon"
              aria-label="Mark insight as helpful"
              aria-pressed={feedback === "positive"}
              onClick={() => sendFeedback("positive")}
            >
              <ThumbsUp aria-hidden="true" />
            </Button>
            <Button
              type="button"
              variant="outline"
              size="icon"
              aria-label="Mark insight as not helpful"
              aria-pressed={feedback === "negative"}
              onClick={() => sendFeedback("negative")}
            >
              <ThumbsDown aria-hidden="true" />
            </Button>
          </div>
        </div>
      ) : null}
    </section>
  );
}
