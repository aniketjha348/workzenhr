"use client";

// ProgressRingWidget (Task C3): dependency-free SVG ring with
// `role="progressbar"` semantics (aria-valuemin 0 / max 100 / now =
// clamped percent). Config mirrors C1 ProgressRingWidgetConfig
// (valueKey/targetKey are caller-side data addressing; here `value`
// and `target` arrive resolved). Percent mode: no target means the
// value itself is the percent. A3-M4: non-finite value/target renders
// the "—" placeholder with NO aria-valuenow — never a NaN arc or a
// literal "NaN". `value` undefined/null derives the empty state.

import type { ReactNode } from "react";
import type { LucideIcon } from "lucide-react";

import type { WidgetGridConfig } from "@/lib/widgets/types";

import {
  WidgetShell,
  WidgetStateView,
  hasWidgetState,
  type WidgetStateProps,
} from "./widget-shell";
import { finitePercent, formatMetricValue, isFiniteNumber } from "./widget-utils";

export interface ProgressRingWidgetProps extends WidgetStateProps {
  title: string;
  icon?: LucideIcon;
  subtitle?: string;
  action?: ReactNode;
  exportSlot?: ReactNode;
  value?: number | null;
  /** Denominator for the percent; omitted = value is already a percent. */
  target?: number | null;
  unit?: string;
  decimals?: number;
  hint?: ReactNode;
  /** Ring diameter in px. Default 120. */
  size?: number;
  gridConfig?: WidgetGridConfig;
  className?: string;
}

export function ProgressRingWidget({
  title,
  icon,
  subtitle,
  action,
  exportSlot,
  value,
  target,
  unit,
  decimals,
  hint,
  size = 120,
  loading,
  empty,
  error,
  onRetry,
  emptyTitle,
  emptyDescription,
  gridConfig,
  className,
}: ProgressRingWidgetProps) {
  const isEmpty = empty === true || value === undefined || value === null;
  const showState = hasWidgetState({ loading, error, empty: isEmpty });

  const percent = finitePercent(value ?? undefined, target ?? undefined);
  const hasTarget = isFiniteNumber(target) && (target as number) > 0;
  const centerLabel =
    percent === undefined
      ? "—"
      : unit !== undefined || decimals !== undefined
        ? formatMetricValue(value, { decimals, unit })
        : `${Math.round(percent)}%`;

  const radius = 52;
  const circumference = 2 * Math.PI * radius;
  const offset = percent === undefined ? circumference : circumference - (percent / 100) * circumference;

  return (
    <WidgetShell
      title={title}
      icon={icon}
      subtitle={subtitle}
      action={action}
      exportSlot={exportSlot}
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
          empty={isEmpty}
          emptyTitle={emptyTitle}
          emptyDescription={emptyDescription}
        />
      ) : (
        <div className="@container flex flex-1 items-center">
          <div className="flex w-full flex-col items-center gap-3 @xs:flex-row @xs:gap-4">
            <div className="relative shrink-0" style={{ width: size, height: size }}>
              <svg
                role="progressbar"
                aria-label={title}
                aria-valuemin={0}
                aria-valuemax={100}
                aria-valuenow={percent}
                aria-valuetext={
                  percent === undefined
                    ? "Unavailable"
                    : hasTarget
                      ? `${Math.round(percent)}% (${centerLabel} of ${formatMetricValue(target, { decimals })}${unit ? ` ${unit}` : ""})`
                      : `${Math.round(percent)}% (${centerLabel})`
                }
                viewBox="0 0 120 120"
                width={size}
                height={size}
                className="block"
              >
                <circle
                  cx="60"
                  cy="60"
                  r={radius}
                  fill="none"
                  strokeWidth="10"
                  style={{ stroke: "var(--border)" }}
                />
                <circle
                  cx="60"
                  cy="60"
                  r={radius}
                  fill="none"
                  strokeWidth="10"
                  strokeLinecap="round"
                  strokeDasharray={circumference}
                  strokeDashoffset={offset}
                  transform="rotate(-90 60 60)"
                  style={{ stroke: "var(--primary)" }}
                />
              </svg>
              <div className="absolute inset-0 flex items-center justify-center">
                <span className="text-lg font-semibold tabular-nums">{centerLabel}</span>
              </div>
            </div>
            <div className="min-w-0 text-center @xs:text-left">
              {hasTarget ? (
                <p className="text-muted-foreground text-sm tabular-nums">
                  {formatMetricValue(value, { decimals })} of{" "}
                  {formatMetricValue(target, { decimals })}
                  {unit ? ` ${unit}` : ""}
                </p>
              ) : null}
              {hint ? <p className="text-muted-foreground mt-1 text-xs">{hint}</p> : null}
              {percent === undefined ? (
                <p className="text-muted-foreground mt-1 text-xs">Value unavailable</p>
              ) : null}
            </div>
          </div>
        </div>
      )}
    </WidgetShell>
  );
}
