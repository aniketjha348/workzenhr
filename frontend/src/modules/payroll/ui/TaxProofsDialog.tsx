"use client";

// Payroll - investment proofs dialog. Split from EmployeeTaxProfiles.tsx
// (behavior-preserving).
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import { EmptyState } from "@/components/shared/EmptyState";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { Skeleton } from "@/components/ui/skeleton";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import {
  Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
import { inr } from "./TaxProfileShared";
import type { ProofRow, TaxRow } from "./TaxProfileShared";

export function ProofsDialog({
  row, financialYear, onClose, onReviewed,
}: {
  row: TaxRow;
  financialYear: string;
  onClose: () => void;
  onReviewed: () => void;
}) {
  const qc = useQueryClient();
  const permissions = usePermissions();
  const canProcess = hasPerm(permissions, "payroll:process");
  const proofsQ = useQuery({
    queryKey: ["tax-proofs", row.employeeId, financialYear],
    queryFn: ({ signal }) =>
      api.get<{ rows: ProofRow[] }>(
        `/api/v1/tenant/payroll/tax-profiles/proofs?employeeId=${encodeURIComponent(row.employeeId)}&financialYear=${encodeURIComponent(financialYear)}`,
        signal
      ),
  });

  const reviewMutation = useMutation({
    mutationFn: (args: { proofId: string; decision: "VERIFY" | "REJECT" }) =>
      api.patch("/api/v1/tenant/payroll/tax-profiles/proofs", { proofId: args.proofId, decision: args.decision }),
    onSuccess: (_data, vars) => {
      toast.success(vars.decision === "VERIFY" ? "Proof verified" : "Proof rejected");
      void qc.invalidateQueries({ queryKey: ["tax-proofs", row.employeeId, financialYear] });
      onReviewed();
    },
    onError: (e: Error) => toast.error(e.message),
  });

  const proofs = proofsQ.data?.rows ?? [];

  return (
    <Dialog open onOpenChange={(o) => !o && onClose()}>
      <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-xl">
        <DialogHeader>
          <DialogTitle>Investment proofs · {row.employeeName}</DialogTitle>
          <DialogDescription>{financialYear} · verified proofs override the declared amounts in payroll</DialogDescription>
        </DialogHeader>

        {proofsQ.isLoading ? (
          <Skeleton className="h-16 w-full" />
        ) : proofsQ.isError ? (
          <InlineErrorMessage message={(proofsQ.error as Error).message} error={proofsQ.error} onRetry={() => void proofsQ.refetch()} />
        ) : proofs.length === 0 ? (
          <EmptyState title="No proofs submitted for this financial year." className="py-6" />
        ) : (
          <ul className="divide-y">
            {proofs.map((p) => (
              <li key={p.id} className="flex flex-wrap items-center gap-2 py-2.5">
                <div className="min-w-0 flex-1">
                  <p className="truncate text-sm font-medium">
                    {p.section} · {p.label}
                  </p>
                  <p className="text-xs text-muted-foreground">
                    {inr(p.amount)}
                    {p.reviewNote ? ` · ${p.reviewNote}` : ""}
                  </p>
                </div>
                <Badge
                  variant={p.status === "VERIFIED" ? "default" : p.status === "REJECTED" ? "destructive" : "secondary"}
                >
                  {p.status}
                </Badge>
                {canProcess && p.status === "SUBMITTED" && (
                  <>
                    <Button
                      size="sm"
                      disabled={reviewMutation.isPending}
                      onClick={() => reviewMutation.mutate({ proofId: p.id, decision: "VERIFY" })}
                    >
                      Verify
                    </Button>
                    <Button
                      variant="outline"
                      size="sm"
                      disabled={reviewMutation.isPending}
                      onClick={() => reviewMutation.mutate({ proofId: p.id, decision: "REJECT" })}
                    >
                      Reject
                    </Button>
                  </>
                )}
              </li>
            ))}
          </ul>
        )}

        <DialogFooter>
          <Button variant="outline" onClick={onClose}>Close</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
