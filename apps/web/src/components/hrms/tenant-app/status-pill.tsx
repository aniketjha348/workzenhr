"use client"
import { StatusBadge } from "@/components/hrms/primitives"

/** Legacy alias. StatusBadge is the single semantic status primitive. */
export function StatusPill({ status, label, className }: { status: string; label?: string; className?: string }) {
  return <StatusBadge status={status} label={label} className={className} />
}
