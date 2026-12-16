"use client";

// Approvals — read-only chain timeline for one request
// (`GET /api/v1/tenant/approvals/chain`). Renders nothing when the request has
// no materialised steps, so surfaces that are not routed through a workflow
// (or tenants without one) look exactly as before.
import { useQuery } from "@tanstack/react-query";
import { Check, Clock, Minus, X } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { Badge } from "@/components/ui/badge";
import { cn } from "@/shared/utils/cn";

export interface ChainStep {
  id: string;
  level: number;
  approverType: "MANAGER" | "ROLE" | "USER";
  approverRole?: string | null;
  approverEmail?: string | null;
  status: "PENDING" | "APPROVED" | "REJECTED" | "SKIPPED";
  note?: string | null;
  actedByEmail?: string | null;
  actedAt?: string | null;
}

export interface ChainResponse {
  steps: ChainStep[];
  currentStepId?: string | null;
}

const STATUS_META: Record<ChainStep["status"], { label: string; icon: typeof Check; className: string }> = {
  APPROVED: { label: "Approved", icon: Check, className: "text-emerald-600" },
  REJECTED: { label: "Rejected", icon: X, className: "text-destructive" },
  PENDING: { label: "Waiting", icon: Clock, className: "text-amber-600" },
  SKIPPED: { label: "Skipped", icon: Minus, className: "text-muted-foreground" },
};

function approverLabel(step: ChainStep): string {
  if (step.approverEmail) return step.approverEmail;
  if (step.approverType === "ROLE" && step.approverRole) {
    return step.approverRole
      .toLowerCase()
      .split("_")
      .map((w) => w.charAt(0).toUpperCase() + w.slice(1))
      .join(" ");
  }
  if (step.approverType === "MANAGER") return "Reporting manager";
  return "Approver";
}

export function useApprovalChain(entityType: string, entityId: string | undefined, enabled = true) {
  return useQuery({
    queryKey: ["approval-chain", entityType, entityId],
    queryFn: () =>
      api.get<ChainResponse>(
        `/api/v1/tenant/approvals/chain?entityType=${encodeURIComponent(entityType)}&entityId=${encodeURIComponent(entityId ?? "")}`
      ),
    enabled: Boolean(entityId) && enabled,
    staleTime: 15_000,
  });
}

export function ApprovalProgress({
  entityType = "LEAVE_REQUEST",
  entityId,
  className,
}: {
  entityType?: string;
  entityId: string | undefined;
  className?: string;
}) {
  const { data } = useApprovalChain(entityType, entityId);
  const steps = data?.steps ?? [];
  if (!steps.length) return null;

  return (
    <div className={cn("rounded-md border bg-muted/40 p-3", className)}>
      <p className="mb-2 text-xs font-medium uppercase tracking-wide text-muted-foreground">
        Approval route
      </p>
      <ol className="space-y-1.5">
        {steps.map((step) => {
          const meta = STATUS_META[step.status] ?? STATUS_META.PENDING;
          const Icon = meta.icon;
          const current = step.id === data?.currentStepId;
          return (
            <li key={step.id} className="flex items-center justify-between gap-2 text-xs">
              <span className="flex min-w-0 items-center gap-2">
                <Icon className={cn("h-3.5 w-3.5 shrink-0", meta.className)} aria-hidden="true" />
                <span className="shrink-0 tabular-nums text-muted-foreground">L{step.level}</span>
                <span className="truncate">{approverLabel(step)}</span>
                {current && <Badge variant="outline" className="h-5 px-1.5 text-2xs">Current</Badge>}
              </span>
              <span className={cn("shrink-0", meta.className)}>
                {meta.label}
                {step.actedByEmail && step.status !== "PENDING" && step.status !== "SKIPPED"
                  ? ` · ${step.actedByEmail}`
                  : ""}
              </span>
            </li>
          );
        })}
      </ol>
    </div>
  );
}
