"use client";

// Biometric verification methods — one place that maps raw vendor method
// codes (FINGERPRINT, FACE, CARD, FACE_OR_CARD, PIN, …) to friendly labels
// and icons, shared by the device catalogue, device list and event queues.

import {
  CircleHelp,
  CreditCard,
  Fingerprint,
  KeyRound,
  ScanFace,
  type LucideIcon,
} from "lucide-react";
import { cn } from "@/shared/utils/cn";

export function normalizeMethod(raw: string | null | undefined): string {
  const value = (raw ?? "").trim().toUpperCase();
  if (!value) return "UNKNOWN";
  if (value === "FP" || value === "FINGER") return "FINGERPRINT";
  if (value === "RFID") return "CARD";
  if (value === "FACE_RECOGNITION") return "FACE";
  if (value === "FACE_AND_CARD" || value === "MULTI") return "FACE_OR_CARD";
  return value;
}

export interface MethodMeta {
  key: string;
  label: string;
  icon: LucideIcon;
  tone: string;
}

export function methodMeta(raw: string | null | undefined): MethodMeta {
  switch (normalizeMethod(raw)) {
    case "FINGERPRINT":
      return {
        key: "FINGERPRINT",
        label: "Fingerprint",
        icon: Fingerprint,
        tone: "border-info/25 bg-info/10 text-info",
      };
    case "FACE":
      return {
        key: "FACE",
        label: "Face",
        icon: ScanFace,
        tone: "border-success/25 bg-success/10 text-success",
      };
    case "CARD":
      return {
        key: "CARD",
        label: "Card",
        icon: CreditCard,
        tone: "border-warning/25 bg-warning-subtle text-warning-foreground dark:text-warning",
      };
    case "FACE_OR_CARD":
      return {
        key: "FACE_OR_CARD",
        label: "Face or card",
        icon: ScanFace,
        tone: "border-primary/25 bg-primary/10 text-primary-strong",
      };
    case "PIN":
      return {
        key: "PIN",
        label: "PIN",
        icon: KeyRound,
        tone: "border-border bg-muted text-muted-foreground",
      };
    default:
      return {
        key: "UNKNOWN",
        label: "Unknown",
        icon: CircleHelp,
        tone: "border-border bg-muted text-muted-foreground",
      };
  }
}

export function methodLabel(raw: string | null | undefined): string {
  return methodMeta(raw).label;
}

/** Filter event rows by verification method; "__all__" returns everything. */
export function filterEventsByMethod<T extends { verificationMethod?: string | null }>(
  rows: readonly T[],
  method: string,
  allValue = "__all__",
): T[] {
  if (method === allValue) return [...rows];
  const wanted = method.trim().toUpperCase();
  return rows.filter(
    (row) => (row.verificationMethod ?? "UNKNOWN").trim().toUpperCase() === wanted,
  );
}

/** "FINGERPRINT,FACE,CARD" → ["FINGERPRINT", "FACE", "CARD"] (unique, uppercase). */
export function splitSupportedMethods(raw: string | null | undefined): string[] {
  if (!raw) return [];
  return [
    ...new Set(
      raw
        .split(",")
        .map((part) => part.trim().toUpperCase())
        .filter(Boolean),
    ),
  ];
}

export function MethodBadge({
  method,
  className,
}: {
  method: string | null | undefined;
  className?: string;
}) {
  const meta = methodMeta(method);
  const Icon = meta.icon;
  return (
    <span
      className={cn(
        "inline-flex items-center gap-1 rounded-full border px-2 py-0.5 text-2xs font-medium",
        meta.tone,
        className,
      )}
    >
      <Icon className="h-3 w-3" aria-hidden="true" />
      {meta.label}
    </span>
  );
}

export function MethodChips({
  methods,
  emptyText = "—",
  className,
}: {
  methods: string | readonly string[] | null | undefined;
  emptyText?: string;
  className?: string;
}) {
  const list = typeof methods === "string" ? splitSupportedMethods(methods) : (methods ?? []);
  if (list.length === 0) return <span className="text-muted-foreground">{emptyText}</span>;
  return (
    <span className={cn("flex flex-wrap gap-1", className)}>
      {list.map((method) => (
        <MethodBadge key={method} method={method} />
      ))}
    </span>
  );
}
