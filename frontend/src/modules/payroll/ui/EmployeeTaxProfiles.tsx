"use client";

// Payroll → Tax profiles: per-employee regime, exemptions, prior-employer
// data and investment declarations, plus the Annexure II export (annual
// payslip aggregates with data-quality flags).

import { useCallback, useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Download, FileText, Pencil, Users } from "lucide-react";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import { currentFinancialYear } from "@/modules/payroll/calculators/financial-year";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { KpiSkeleton } from "@/components/shared/KpiSkeleton";
import { StatCard } from "@/components/shared/StatCard";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Form16PartBDialog } from "./Form16PartB";
import { TaxProfileDialog } from "./TaxProfileDialog";
import { ProofsDialog } from "./TaxProofsDialog";
import { EMPTY_TAX_ROWS, inr, taxRowKey } from "./TaxProfileShared";
import type { TaxProfilesResponse, TaxRow } from "./TaxProfileShared";

export function TaxProfilesTab() {
  // Edit upserts another employee's profile (backend: payroll:process only);
  // read_all-only viewers would otherwise self-target their own profile.
  const permissions = usePermissions();
  const canProcess = hasPerm(permissions, "payroll:process");
  const qc = useQueryClient();
  const [financialYear, setFinancialYear] = useState(currentFinancialYear);
  const [editing, setEditing] = useState<TaxRow | null>(null);
  const [form16, setForm16] = useState<TaxRow | null>(null);
  const [proofsFor, setProofsFor] = useState<TaxRow | null>(null);

  const reviewMutation = useMutation({
    mutationFn: (args: { employeeId: string; decision: "VERIFY" | "REJECT" }) =>
      api.post("/api/v1/tenant/payroll/tax-profiles/review", {
        employeeId: args.employeeId,
        financialYear,
        decision: args.decision,
      }),
    onSuccess: (_data, vars) => {
      toast.success(vars.decision === "VERIFY" ? "Declaration verified" : "Declaration rejected");
      void qc.invalidateQueries({ queryKey: ["tax-profiles"] });
    },
    onError: (e: Error) => toast.error(e.message),
  });
  const reviewDeclaration = reviewMutation.mutate;

  const q = useQuery({
    queryKey: ["tax-profiles", financialYear],
    queryFn: ({ signal }) =>
      api.get<TaxProfilesResponse>(`/api/v1/tenant/payroll/tax-profiles?financialYear=${encodeURIComponent(financialYear)}`, signal),
  });
  const refetchQ = q.refetch;
  const handleRetry = useCallback(() => {
    void refetchQ();
  }, [refetchQ]);

  // Tier B: the actions column captures only the stable `setForm16` /
  // `setEditing` setters; every other render references only module `inr`.
  const columns = useMemo<Column<TaxRow>[]>(
    () => [
      {
        key: "employee",
        header: "Employee",
        render: (r) => (
          <div>
            <p className="font-medium">{r.employeeName}</p>
            <p className="text-xs text-muted-foreground">{r.employeeCode}</p>
          </div>
        ),
      },
      { key: "pan", header: "PAN", render: (r) => (r.pan ? <span className="font-mono text-xs">{r.pan.slice(0, 2)}***{r.pan.slice(-3)}</span> : <Badge variant="outline">Missing</Badge>) },
      { key: "regime", header: "Regime", render: (r) => <Badge variant={r.regime === "OLD" ? "secondary" : "default"}>{r.regime}</Badge> },
      {
        key: "declaration",
        header: "Declaration",
        render: (r) =>
          !r.hasProfile ? (
            <span className="text-xs text-muted-foreground">No profile</span>
          ) : (
            <div className="space-y-1">
              <Badge
                variant={
                  r.declarationStatus === "VERIFIED"
                    ? "default"
                    : r.declarationStatus === "REJECTED"
                      ? "destructive"
                      : "secondary"
                }
              >
                {r.declarationStatus ?? "DRAFT"}
              </Badge>
              <p className="text-xs text-muted-foreground">{r.proofCount ?? 0} proof{(r.proofCount ?? 0) === 1 ? "" : "s"}</p>
            </div>
          ),
      },
      { key: "gross", header: "Gross (FY)", render: (r) => <span className="tabular-nums">{inr(r.grossSalary)}</span> },
      { key: "tds", header: "TDS (FY)", render: (r) => <span className="tabular-nums">{inr(r.tdsDeducted)}</span> },
      { key: "rent", header: "Rent paid", render: (r) => <span className="tabular-nums">{inr(r.rentPaidAnnual)}</span> },
      {
        key: "flags",
        header: "Flags",
        render: (r) => (r.flags.length ? <span className="text-xs text-warning">{r.flags.join("; ")}</span> : <span className="text-xs text-muted-foreground">OK</span>),
      },
      {
        key: "actions",
        header: "",
        render: (r) => (
          <div className="flex flex-wrap justify-end gap-1.5">
            {canProcess && r.hasProfile && r.declarationStatus === "SUBMITTED" && (
              <>
                <Button
                  size="sm"
                  disabled={reviewMutation.isPending}
                  onClick={() => reviewDeclaration({ employeeId: r.employeeId, decision: "VERIFY" })}
                >
                  Verify
                </Button>
                <Button
                  variant="outline"
                  size="sm"
                  disabled={reviewMutation.isPending}
                  onClick={() => reviewDeclaration({ employeeId: r.employeeId, decision: "REJECT" })}
                >
                  Reject
                </Button>
              </>
            )}
            {canProcess && (
              <Button variant="outline" size="sm" onClick={() => setProofsFor(r)}>
                Proofs
              </Button>
            )}
            <Button variant="outline" size="sm" onClick={() => setForm16(r)}>
              <FileText className="mr-1 h-3.5 w-3.5" /> Form 16
            </Button>
            {canProcess && (
              <Button variant="outline" size="sm" onClick={() => setEditing(r)}>
                <Pencil className="mr-1 h-3.5 w-3.5" /> Edit
              </Button>
            )}
          </div>
        ),
      },
    ],
    [canProcess, setForm16, setEditing, setProofsFor, reviewDeclaration, reviewMutation.isPending],
  );

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div className="space-y-1.5">
          <Label htmlFor="tax-fy">Financial year</Label>
          <Input id="tax-fy" className="w-32" value={financialYear} onChange={(e) => setFinancialYear(e.target.value)} placeholder="2026-27" />
        </div>
        <Button
          variant="outline"
          onClick={() =>
            api.download(
              `/api/v1/tenant/payroll/tax-profiles?financialYear=${encodeURIComponent(financialYear)}&format=csv`,
              `annexure2-${financialYear}.csv`
            )
          }
        >
          <Download className="mr-1.5 h-4 w-4" /> Export Annexure II
        </Button>
      </div>

      {q.isLoading ? (
        <KpiSkeleton count={4} />
      ) : q.isError ? (
        <InlineErrorMessage message={(q.error as Error).message} error={q.error} onRetry={handleRetry} />
      ) : (
        <>
          <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-5">
            <StatCard label="Employees" value={q.data?.totals?.employees ?? 0} icon={Users} />
            <StatCard label="Profiles set" value={q.data?.totals?.withProfile ?? 0} icon={Pencil} />
            <StatCard label="Annual gross" value={inr(q.data?.totals?.gross ?? 0)} />
            <StatCard label="TDS deducted" value={inr(q.data?.totals?.tds ?? 0)} />
            <StatCard label="Flagged rows" value={q.data?.totals?.flagged ?? 0} hint="Missing PAN, profile or payslips" />
          </div>

          <DataTable<TaxRow>
            columns={columns}
            rows={q.data?.rows ?? EMPTY_TAX_ROWS}
            rowKey={taxRowKey}
            emptyTitle="No employees"
            emptyDescription="Add employees before capturing tax profiles."
          />
        </>
      )}

      {editing && (
        <TaxProfileDialog
          key={`${editing.employeeId}-${financialYear}`}
          row={editing}
          financialYear={financialYear}
          onClose={() => setEditing(null)}
          onSaved={() => qc.invalidateQueries({ queryKey: ["tax-profiles"] })}
        />
      )}
      {form16 && (
        <Form16PartBDialog row={form16} financialYear={financialYear} onClose={() => setForm16(null)} />
      )}
      {proofsFor && (
        <ProofsDialog
          row={proofsFor}
          financialYear={financialYear}
          onClose={() => setProofsFor(null)}
          onReviewed={() => qc.invalidateQueries({ queryKey: ["tax-profiles"] })}
        />
      )}
    </div>
  );
}
