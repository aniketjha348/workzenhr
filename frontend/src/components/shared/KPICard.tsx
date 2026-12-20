"use client";

import type { ReactNode } from "react";
import type { LucideIcon } from "lucide-react";
import { StatCard } from "./StatCard";
import { Sparkline } from "./Sparkline";

// ---------- KPICard ----------
// A3/C3 contract: {label, value, hint?, trend?: number[], onClick?, footer?}.
// StatCard already owns the KPI shell (label/value/hint/onClick-as-button);
// KPICard adapts the numeric-trend contract onto it instead of duplicating
// the shell. `trend` here is a number series rendered as a Sparkline next
// to the value — distinct from StatCard's own `trend` ReactNode chip,
// which stays available to existing StatCard callers.

export interface KPICardProps {
  label: string;
  value: ReactNode;
  hint?: ReactNode;
  /** Optional icon chip (forwarded to StatCard; C3 KPIWidget header icon). */
  icon?: LucideIcon;
  /** Numeric series for the sparkline; needs >= 2 points to render. */
  trend?: number[];
  /** Entrance animation on mount (forwarded to StatCard; reduced-motion safe). */
  animate?: boolean;
  /** Accessible summary for the sparkline; derived from the series when omitted. */
  trendLabel?: string;
  onClick?: () => void;
  footer?: ReactNode;
  className?: string;
}

export function KPICard({ label, value, hint, icon, trend, trendLabel, onClick, footer, animate, className }: KPICardProps) {
  const hasTrend = trend !== undefined && trend.length >= 2;
  const summary =
    trendLabel ??
    (hasTrend ? `Trend: ${trend[0]} to ${trend[trend.length - 1]} over ${trend.length} points` : undefined);
  return (
    <StatCard
      label={label}
      value={value}
      hint={hint}
      icon={icon}
      onClick={onClick}
      footer={footer}
      animate={animate}
      className={className}
      trend={
        hasTrend ? (
          <span role="img" aria-label={summary} className="inline-flex shrink-0 items-end">
            <Sparkline values={trend} />
          </span>
        ) : undefined
      }
    />
  );
}
