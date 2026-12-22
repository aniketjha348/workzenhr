// WorkZen HR — client-safe formatting helpers and status design tokens.
import { clsx } from "clsx";

export function inr(value: number | null | undefined, opts?: { compact?: boolean; decimals?: number }): string {
  if (value === null || value === undefined || Number.isNaN(value)) return "—";
  if (opts?.compact) {
    const abs = Math.abs(value);
    if (abs >= 1_00_00_000) return `₹${(value / 1_00_00_000).toFixed(2)} Cr`;
    if (abs >= 1_00_000) return `₹${(value / 1_00_000).toFixed(2)} L`;
    if (abs >= 1_000) return `₹${(value / 1_000).toFixed(1)}k`;
  }
  return `₹${value.toLocaleString("en-IN", {
    minimumFractionDigits: opts?.decimals ?? 0,
    maximumFractionDigits: opts?.decimals ?? 0,
  })}`;
}

export function formatNumber(value: number | null | undefined): string {
  if (value === null || value === undefined || !Number.isFinite(value)) return "—";
  return value.toLocaleString("en-IN");
}

export function fmtDate(value: string | Date | null | undefined): string {
  if (!value) return "—";
  const d = typeof value === "string" ? new Date(value.length === 10 ? `${value}T00:00:00` : value) : value;
  if (Number.isNaN(d.getTime())) return "—";
  return d.toLocaleDateString("en-IN", { day: "2-digit", month: "short", year: "numeric" });
}

export function fmtDateTime(value: string | Date | null | undefined): string {
  if (!value) return "—";
  const d = typeof value === "string" ? new Date(value) : value;
  if (Number.isNaN(d.getTime())) return "—";
  return d.toLocaleString("en-IN", { day: "2-digit", month: "short", hour: "2-digit", minute: "2-digit" });
}

export function fmtTime(value: string | Date | null | undefined): string {
  if (!value) return "—";
  const d = typeof value === "string" ? new Date(value) : value;
  if (Number.isNaN(d.getTime())) return "—";
  return d.toLocaleTimeString("en-IN", { hour: "2-digit", minute: "2-digit", hour12: true });
}

export function timeAgo(value: string | Date | null | undefined): string {
  if (!value) return "—";
  const d = typeof value === "string" ? new Date(value) : value;
  const seconds = Math.floor((Date.now() - d.getTime()) / 1000);
  if (seconds < 60) return "just now";
  const minutes = Math.floor(seconds / 60);
  if (minutes < 60) return `${minutes}m ago`;
  const hours = Math.floor(minutes / 60);
  if (hours < 24) return `${hours}h ago`;
  const days = Math.floor(hours / 24);
  if (days < 30) return `${days}d ago`;
  return fmtDate(d);
}

export function todayStr(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
}

export function initials(name: string | null | undefined): string {
  if (!name) return "?";
  return name
    .split(/\s+/)
    .filter(Boolean)
    .slice(0, 2)
    .map((w) => w[0]?.toUpperCase())
    .join("");
}

export function statusLabel(value: string | null | undefined): string {
  if (!value) return "—";
  return value
    .replace(/_/g, " ")
    .toLowerCase()
    .replace(/\b\w/g, (c) => c.toUpperCase());
}

/**
 * Status tones — the only place status colours are defined. They resolve to
 * the semantic tokens in globals.css (--success/--warning/--info/--danger/
 * --neutral), so a status badge follows dark mode and tenant branding without
 * per-status `dark:` twins.
 */
export const STATUS_TONES = {
  success: "bg-success-subtle text-success border-success/25",
  warning: "bg-warning-subtle text-warning-foreground dark:text-warning border-warning/30",
  info: "bg-info-subtle text-info border-info/25",
  danger: "bg-danger-subtle text-danger border-danger/25",
  neutral: "bg-neutral-subtle text-muted-foreground border-border",
} as const;

export type StatusTone = keyof typeof STATUS_TONES;

/** Lifecycle/approval/attendance state → semantic tone. */
export const STATUS_TONE: Record<string, StatusTone> = {
  // Custom domain verified flag
  VERIFIED: "success",
  UNVERIFIED: "warning",
  // Tenant lifecycle
  ACTIVE: "success",
  SUSPENDED: "warning",
  DELETED: "neutral",
  // Approval-ish
  PENDING: "warning",
  PENDING_APPROVAL: "warning",
  APPROVED: "success",
  REJECTED: "danger",
  CANCELLED: "neutral",
  FAILED: "danger",
  PAID: "success",
  HELD: "warning",
  REFUNDED: "info",
  PAST_DUE: "danger",
  TRIAL: "info",
  // Employment
  PROBATION: "info",
  NOTICE_PERIOD: "warning",
  EXITED: "neutral",
  INVITED: "info",
  DISABLED: "neutral",
  // Attendance
  PRESENT: "success",
  LATE: "warning",
  ABSENT: "danger",
  ON_LEAVE: "info",
  HALF_DAY: "warning",
  HOLIDAY: "info",
  // Payroll runs
  DRAFT: "neutral",
  PROCESSING: "warning",
  // Recruitment
  APPLIED: "neutral",
  SCREENING: "info",
  INTERVIEW: "info",
  OFFER: "info",
  HIRED: "success",
  // Performance
  IN_PROGRESS: "warning",
  SUBMITTED: "success",
  ACKNOWLEDGED: "info",
  ON_TRACK: "success",
  AT_RISK: "warning",
  BEHIND: "danger",
  COMPLETED: "success",
  // Announcements
  NORMAL: "neutral",
  HIGH: "warning",
  URGENT: "danger",
  // Openings
  OPEN: "success",
  ON_HOLD: "warning",
  CLOSED: "neutral",
  // HR tasks (onboarding / exit)
  DONE: "success",
  BLOCKED: "danger",
  // Exits
  INITIATED: "warning",
  SETTLED: "success",
  // Assets
  AVAILABLE: "success",
  ASSIGNED: "info",
  RETIRED: "neutral",
  GOOD: "success",
  DAMAGED: "warning",
  LOST: "danger",
  // Expenses
  REIMBURSED: "success",
  // Letters
  ISSUED: "success",
};

export function statusTone(value: string | null | undefined): StatusTone {
  return (value && STATUS_TONE[value]) || "neutral";
}

export function statusStyle(value: string | null | undefined): string {
  return STATUS_TONES[statusTone(value)];
}

/**
 * Chart palette. These are CSS custom-property references, so every chart
 * follows light/dark and the tenant brand automatically — recharts passes
 * them straight through as SVG fill/stroke.
 */
export const CHART = {
  primary: "var(--chart-1)",
  secondary: "var(--chart-2)",
  tertiary: "var(--chart-3)",
  quaternary: "var(--chart-4)",
  neutral: "var(--muted-foreground)",
  muted: "var(--border)",
  axis: "var(--muted-foreground)",
  grid: "var(--border)",
  series: ["var(--chart-1)", "var(--chart-2)", "var(--chart-3)", "var(--chart-4)", "var(--chart-5)", "var(--muted-foreground)"],
};

export function cx(...args: Parameters<typeof clsx>): string {
  return clsx(...args);
}

export function daysUntil(dateStr: string | null | undefined): number | null {
  if (!dateStr) return null;
  const target = new Date(`${dateStr}T00:00:00`).getTime();
  if (Number.isNaN(target)) return null;
  return Math.ceil((target - Date.now()) / 86400000);
}

export function fmtMinutes(minutes: number | null | undefined): string {
  if (minutes === null || minutes === undefined) return "—";
  const h = Math.floor(minutes / 60);
  const m = minutes % 60;
  if (h === 0) return `${m}m`;
  return `${h}h ${String(m).padStart(2, "0")}m`;
}
