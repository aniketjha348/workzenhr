"use client";

// Standalone SVG progress ring (erp-ui-kit ProgressRing pattern, rebuilt on
// WorkZen tokens so it inherits dark mode and tenant brand colour). Pure
// SVG + CSS transition: no animation runtime, reduced-motion safe by
// construction (the transition is a 300ms colour/offset ease that carries no
// information).
//
// Semantics: role="progressbar" with aria-valuemin/max/now and an optional
// text label; non-finite/absent values render the "—" placeholder with NO
// aria-valuenow (same contract as ProgressRingWidget).

import { cn } from "@/shared/utils/cn";

export interface ProgressRingProps {
  /** Current value (any unit; `max` converts it to a percent). */
  value?: number | null;
  /** Denominator for the percent; omitted means `value` is already a percent. */
  max?: number | null;
  /** Ring diameter in px. Default 96. */
  size?: number;
  /** Stroke width in px; defaults to size/16 (min 4). */
  strokeWidth?: number;
  /** Show the percent/value in the centre. Default true. */
  showValue?: boolean;
  /** Small label under the ring. */
  label?: string;
  /** Progress colour as a Tailwind class; default brand primary. */
  colorClassName?: string;
  /** Track colour class; default muted. */
  trackClassName?: string;
  /** Accessible name when no visible label is shown. */
  ariaLabel?: string;
  className?: string;
}

export function ProgressRing({
  value,
  max,
  size = 96,
  strokeWidth,
  showValue = true,
  label,
  colorClassName = "stroke-primary",
  trackClassName = "stroke-muted",
  ariaLabel,
  className,
}: ProgressRingProps) {
  const stroke = strokeWidth ?? Math.max(4, Math.round(size / 16));
  const radius = (size - stroke) / 2;
  const circumference = 2 * Math.PI * radius;
  const finite = typeof value === "number" && Number.isFinite(value);
  const percent = finite
    ? max && max > 0
      ? Math.min(100, Math.max(0, (value as number) / max * 100))
      : Math.min(100, Math.max(0, value as number))
    : undefined;
  const offset = percent === undefined ? circumference : circumference - (percent / 100) * circumference;
  const centre =
    percent === undefined
      ? "—"
      : Number.isInteger(percent)
        ? `${percent}%`
        : `${percent.toFixed(1)}%`;

  return (
    <div className={cn("inline-flex flex-col items-center gap-1.5", className)}>
      <div className="relative inline-flex" style={{ width: size, height: size }}>
        <svg
          width={size}
          height={size}
          viewBox={`0 0 ${size} ${size}`}
          role="progressbar"
          aria-valuemin={0}
          aria-valuemax={100}
          aria-valuenow={percent === undefined ? undefined : Math.round(percent)}
          aria-label={ariaLabel ?? label}
          className="-rotate-90"
        >
          <circle
            className={trackClassName}
            cx={size / 2}
            cy={size / 2}
            r={radius}
            strokeWidth={stroke}
            fill="none"
          />
          <circle
            className={cn(colorClassName, "transition-[stroke-dashoffset] duration-300 ease-out")}
            cx={size / 2}
            cy={size / 2}
            r={radius}
            strokeWidth={stroke}
            strokeLinecap="round"
            fill="none"
            strokeDasharray={circumference}
            strokeDashoffset={offset}
          />
        </svg>
        {showValue && (
          <span className="absolute inset-0 flex items-center justify-center font-display text-sm font-semibold tabular-nums">
            {centre}
          </span>
        )}
      </div>
      {label && <span className="max-w-full truncate text-xs text-muted-foreground">{label}</span>}
    </div>
  );
}