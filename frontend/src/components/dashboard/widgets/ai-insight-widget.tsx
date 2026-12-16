"use client";

// AIInsightWidget (Task C3, ruling P12): the D4 AIInsightPanel inside
// the widget shell, with the gateway INJECTED as a prop.
//
// GATEWAY CONTRACT (binding, D34 fix round 1): this client component
// must NEVER value-import `lib/ai/neon-gateway` (server-only; reads
// NEON_AI_API_KEY — eslint forbids the value import in client areas).
// Only TYPES are imported here (erased at compile time). Production
// wiring passes a server action wrapping `requestInsight` server-side
// as `gateway`; tests pass a stub. When no gateway is injected — or
// the template key is unknown — the widget renders the panel's
// unavailable posture cleanly (no Generate button, no fake insight)
// instead of mounting a panel that could only fail.
//
// `promptKey` mirrors C1 AiInsightWidgetConfig.promptKey (a D2
// template name: anomaly|forecast|benchmark|action); validated
// against INSIGHT_TEMPLATE_KEYS at runtime because registry metadata
// is a plain string.

import { useState, type ReactNode } from "react";
import { Info, type LucideIcon } from "lucide-react";

import { AIInsightPanel, type AIInsightFeedback } from "@/components/ai/ai-insight-panel";
import { Button } from "@/components/ui/button";
import type { InsightContextInput } from "@/lib/ai/context";
import { INSIGHT_TEMPLATE_KEYS, type InsightTemplateKey } from "@/lib/ai/prompt-templates";
import type { InsightRequest, InsightResult } from "@/lib/ai/neon-gateway";
import type { WidgetGridConfig } from "@/lib/widgets/types";

import {
  WidgetShell,
  WidgetStateView,
  hasWidgetState,
  type WidgetStateProps,
} from "./widget-shell";

/** Injected gateway fn (server action in production; stub in tests). */
export type InsightGateway = (req: InsightRequest) => Promise<InsightResult>;

export type { AIInsightFeedback };

export interface AIInsightWidgetProps extends WidgetStateProps {
  title?: string;
  icon?: LucideIcon;
  /** D1 aggregate context (no PII fields by design). Panel sanitizes. */
  context: InsightContextInput;
  /** D2 template key (C1 promptKey). Default "anomaly". */
  promptKey?: string;
  /** Injected gateway; omitted = unavailable state (see header). */
  gateway?: InsightGateway;
  onFeedback?: (feedback: AIInsightFeedback) => void;
  gridConfig?: WidgetGridConfig;
  className?: string;
}

function isTemplateKey(value: string): value is InsightTemplateKey {
  return (INSIGHT_TEMPLATE_KEYS as readonly string[]).includes(value);
}

function UnavailableNote({ children }: { children: ReactNode }) {
  return (
    <div role="status" className="text-muted-foreground flex items-start gap-2 text-sm">
      <Info aria-hidden="true" className="mt-0.5 size-4 shrink-0" />
      <p>{children}</p>
    </div>
  );
}

export function AIInsightWidget({
  title = "AI Insight",
  icon,
  context,
  promptKey = "anomaly",
  gateway,
  onFeedback,
  loading,
  empty,
  error,
  onRetry,
  emptyTitle,
  emptyDescription,
  gridConfig,
  className,
}: AIInsightWidgetProps) {
  const [panelDismissed, setPanelDismissed] = useState(false);
  const showState = hasWidgetState({ loading, error, empty: empty === true });
  const templateKnown = isTemplateKey(promptKey);

  return (
    <WidgetShell
      title={title}
      icon={icon}
      gridConfig={gridConfig}
      fallbackMinRows={3}
      className={className}
    >
      {showState ? (
        <WidgetStateView
          title={title}
          loading={loading}
          error={error}
          onRetry={onRetry}
          empty={empty === true}
          emptyTitle={emptyTitle}
          emptyDescription={emptyDescription}
        />
      ) : !templateKnown ? (
        <UnavailableNote>
          AI insights are unavailable: unknown insight template “{promptKey}”.
        </UnavailableNote>
      ) : !gateway ? (
        <UnavailableNote>
          AI insights are unavailable. AI summaries are not enabled for this
          workspace.
        </UnavailableNote>
      ) : panelDismissed ? (
        <div className="flex flex-1 items-center justify-between gap-3 rounded-md border border-dashed bg-muted/20 px-3 py-3 text-xs text-muted-foreground">
          <span>Insight dismissed for this session.</span>
          <Button type="button" variant="outline" size="sm" onClick={() => setPanelDismissed(false)}>
            Show again
          </Button>
        </div>
      ) : (
        <AIInsightPanel
          title={title}
          context={context}
          templateKey={promptKey}
          gateway={gateway}
          onFeedback={onFeedback}
          onDismiss={() => setPanelDismissed(true)}
          embedded
          hideHeader
        />
      )}
    </WidgetShell>
  );
}
