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
import { fmtDateTime } from "@/shared/utils/format";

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
  APPROVED: { label: "Approved", icon: Check, className: "text-success" },
  REJECTED: { label: "Rejected", icon: X, className: "text-destructive" },
  PENDING: { label: "Waiting", icon: Clock, className: "text-warning" },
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
    <div className={cn("rounded-lg border bg-muted/30 p-3", className)}>
      <p className="mb-2.5 text-xs font-medium uppercase tracking-wide text-muted-foreground">
        Approval route
      </p>
      <ol aria-label="Approval route steps">
        {steps.map((step, index) => {
          const meta = STATUS_META[step.status] ?? STATUS_META.PENDING;
          const Icon = meta.icon;
          const current = step.id === data?.currentStepId;
          const last = index === steps.length - 1;
          const walked = step.status === "APPROVED" || step.status === "SKIPPED";
          return (
            <li
              key={step.id}
              aria-current={current ? "step" : undefined}
              className="relative flex gap-2.5 pb-3 last:pb-0"
            >
              {!last && (
                <span
                  aria-hidden="true"
                  className={cn(
                    "absolute left-[7px] top-4 h-[calc(100%-10px)] w-px",
                    walked ? "bg-success/40" : "bg-border",
                  )}
                />
              )}
              <span
                aria-hidden="true"
                className={cn(
                  "relative z-10 mt-0.5 flex h-4 w-4 shrink-0 items-center justify-center rounded-full",
                  step.status === "APPROVED" && "bg-success text-success-foreground",
                  step.status === "REJECTED" && "bg-danger text-danger-foreground",
                  step.status === "SKIPPED" && "border border-border text-muted-foreground",
                  step.status === "PENDING" &&
                    (current
                      ? "border-[1.5px] border-warning text-warning"
                      : "border border-border text-muted-foreground"),
                )}
              >
                {step.status === "PENDING" ? (
                  current ? (
                    <span className="h-1.5 w-1.5 rounded-full bg-current" />
                  ) : (
                    <span className="h-1.5 w-1.5 rounded-full bg-current opacity-70" />
                  )
                ) : (
                  <Icon className="h-2.5 w-2.5" />
                )}
              </span>
              <div className="min-w-0 flex-1">
                <div className="flex flex-wrap items-center justify-between gap-x-2 gap-y-0.5 text-xs">
                  <span className="flex min-w-0 items-center gap-1.5">
                    <span className="shrink-0 tabular-nums text-muted-foreground">L{step.level}</span>
                    <span className="truncate font-medium text-foreground">{approverLabel(step)}</span>
                    {current && (
                      <Badge variant="outline" className="h-5 px-1.5 text-2xs">
                        Current
                      </Badge>
                    )}
                  </span>
                  <span className={cn("shrink-0", meta.className)}>
                    {meta.label}
                    {step.actedByEmail && step.status !== "PENDING" && step.status !== "SKIPPED"
                      ? ` · ${step.actedByEmail}`
                      : ""}
                  </span>
                </div>
                {(step.note || step.actedAt) && (
                  <p className="mt-0.5 text-2xs text-muted-foreground">
                    {step.note}
                    {step.note && step.actedAt ? " · " : null}
                    {step.actedAt ? fmtDateTime(step.actedAt) : null}
                  </p>
                )}
              </div>
            </li>
          );
        })}
      </ol>
    </div>
  );
}
