"use client"
import { StatusBadge } from "@/components/hrms/primitives"

/** Legacy alias. StatusBadge is the single semantic status primitive. */
export function StatusPill({ status }: { status: string }) {
  return <StatusBadge status={status} label={status.replace(/_/g, " ").toLowerCase()} />
}
