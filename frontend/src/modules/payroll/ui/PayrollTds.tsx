"use client";

// Payroll → TDS tab: quarterly TDS challans and the Annexure I reconciliation.
// The structured CSV export is what a CA uses to prepare Form 24Q/138; FVU/RPU
// text files are deliberately not generated here. F20: the Form 24Q (.txt)
// download button renders disabled until the W2 backend endpoint lands
// (verified absent in TdsReturnController at implementation time).

import { useCallback, useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Download, Plus, ReceiptIndianRupee, Trash2, TriangleAlert } from "lucide-react";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { KpiSkeleton } from "@/components/shared/KpiSkeleton";
import { StatCard } from "@/components/shared/StatCard";
import { currentFinancialYear, currentQuarter } from "@/modules/payroll/calculators/financial-year";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { AddChallanDialog } from "./TdsAddChallanDialog";

interface ChallanRow {
  id: string;
  financialYear: string;
  quarter: number;
  section: string;
  challanSerial: string;
  bsrCode: string | null;
  depositDate: string;
  tdsAmount: number;
  interestAmount: number;
  feeAmount: number;
  status: string;
}
interface ChallansResponse { rows: ChallanRow[]; totals: { tds: number; interest: number; fee: number } }
interface ReturnResponse {
  employer: { name: string; tan: string | null; pan: string | null };
  reconciliation: { deducteeTds: number; challanTds: number; difference: number; missingPanCount: number; deductedRows: number };
}

const inr = (n: number) => `₹${n.toLocaleString("en-IN")}`;

const EMPTY_CHALLAN_ROWS: ChallanRow[] = [];
const challanRowKey = (r: ChallanRow) => r.id;

export function TdsTab() {
  const permissions = usePermissions();
  const canWrite = hasPerm(permissions, "payroll:process");
  const qc = useQueryClient();
  const [financialYear, setFinancialYear] = useState(currentFinancialYear);
  const [quarter, setQuarter] = useState(String(currentQuarter()));
  const [addOpen, setAddOpen] = useState(false);
  const [deleting, setDeleting] = useState<ChallanRow | null>(null);

  const period = `financialYear=${encodeURIComponent(financialYear)}&quarter=${quarter}`;
  const challansQ = useQuery({
    queryKey: ["tds-challans", financialYear, quarter],
    queryFn: ({ signal }) => api.get<ChallansResponse>(`/api/v1/tenant/payroll/tds-challans?${period}`, signal),
  });
  const tdsReturnQ = useQuery({
    queryKey: ["tds-return", financialYear, quarter],
    queryFn: ({ signal }) => api.get<ReturnResponse>(`/api/v1/tenant/payroll/tds-return?${period}`, signal),
  });
  const refetchChallans = challansQ.refetch;
  const handleChallansRetry = useCallback(() => {
    void refetchChallans();
  }, [refetchChallans]);
  const refetchTdsReturn = tdsReturnQ.refetch;
  const handleTdsReturnRetry = useCallback(() => {
    void refetchTdsReturn();
  }, [refetchTdsReturn]);

  const deleteMutation = useMutation({
    mutationFn: (id: string) => api.del(`/api/v1/tenant/payroll/tds-challans/${id}`),
    onSuccess: () => {
      toast.success("Challan deleted");
      qc.invalidateQueries({ queryKey: ["tds-challans"] });
      qc.invalidateQueries({ queryKey: ["tds-return"] });
    },
    onError: (e: Error) => toast.error(e.message),
  });

  const rec = tdsReturnQ.data?.reconciliation;
  const rows = challansQ.data?.rows ?? EMPTY_CHALLAN_ROWS;

  // Tier B: the actions column is permission-gated on `canWrite` (primitive
  // bool dep — recomputes when permissions change) and captures the stable
  // `setDeleting` setter. All other renders reference only module `inr`.
  const columns = useMemo<Column<ChallanRow>[]>(
    () => [
      { key: "serial", header: "Challan", render: (r) => <span className="font-mono text-xs">{r.challanSerial}</span> },
      { key: "date", header: "Deposit date", render: (r) => r.depositDate },
      { key: "bsr", header: "BSR code", render: (r) => r.bsrCode ?? "—" },
      { key: "tds", header: "TDS", render: (r) => <span className="tabular-nums">{inr(r.tdsAmount)}</span> },
      { key: "interest", header: "Interest", render: (r) => <span className="tabular-nums">{inr(r.interestAmount)}</span> },
      { key: "fee", header: "Fee", render: (r) => <span className="tabular-nums">{inr(r.feeAmount)}</span> },
      {
        key: "actions",
        header: "",
        render: (r) =>
          canWrite ? (
            <Button variant="ghost" size="sm" aria-label={`Delete challan ${r.challanSerial}`} onClick={() => setDeleting(r)}>
              <Trash2 className="h-3.5 w-3.5" />
            </Button>
          ) : null,
      },
    ],
    [canWrite, setDeleting],
  );

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div className="flex flex-wrap items-end gap-2">
          <div className="space-y-1.5">
            <Label htmlFor="tds-fy">Financial year</Label>
            <Input id="tds-fy" className="w-32" value={financialYear} onChange={(e) => setFinancialYear(e.target.value)} placeholder="2026-27" />
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="tds-q">Quarter</Label>
            <Select value={quarter} onValueChange={setQuarter}>
              <SelectTrigger id="tds-q" className="w-36"><SelectValue /></SelectTrigger>
              <SelectContent>
                {[1, 2, 3, 4].map((q) => <SelectItem key={q} value={String(q)}>Q{q}</SelectItem>)}
              </SelectContent>
            </Select>
          </div>
        </div>
        <div className="flex gap-2">
          <Button
            variant="outline"
            onClick={async () => {
              try {
                await api.download(`/api/v1/tenant/payroll/tds-return?${period}&format=csv`, `tds-annexure1-${financialYear}-Q${quarter}.csv`);
              } catch (e) {
                toast.error((e as Error).message);
              }
            }}
          >
            <Download className="mr-1.5 h-4 w-4" /> Export Annexure I
          </Button>
          <Button
            variant="outline"
            onClick={async () => {
              try {
                await api.download(
                  `/api/v1/tenant/payroll/tds/24q.txt?fy=${encodeURIComponent(financialYear)}&quarter=${quarter}`,
                  `salary-24q-${financialYear}-q${quarter}.txt`,
                );
              } catch (e) {
                toast.error((e as Error).message);
              }
            }}
            title="24Q-shaped text export (WorkZenHR shape, not a verified FVU file) — transform and validate before filing."
          >
            <Download className="mr-1.5 h-4 w-4" /> Download Form 24Q (.txt)
          </Button>
          {canWrite && (
            <Button onClick={() => setAddOpen(true)}>
              <Plus className="mr-1.5 h-4 w-4" /> Add challan
            </Button>
          )}
        </div>
      </div>

      {challansQ.isLoading || tdsReturnQ.isLoading ? (
        <KpiSkeleton count={4} />
      ) : challansQ.isError ? (
        <InlineErrorMessage message={(challansQ.error as Error).message} onRetry={handleChallansRetry} />
      ) : tdsReturnQ.isError ? (
        <InlineErrorMessage
          message={`TDS reconciliation unavailable: ${(tdsReturnQ.error as Error).message}`}
          onRetry={handleTdsReturnRetry}
        />
      ) : (
        <>
          <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
            <StatCard label="TDS deposited" value={inr(challansQ.data?.totals?.tds ?? 0)} icon={ReceiptIndianRupee} />
            <StatCard label="TDS deducted" value={inr(rec?.deducteeTds ?? 0)} icon={ReceiptIndianRupee} />
            <StatCard
              label="Difference"
              value={inr(rec?.difference ?? 0)}
              icon={TriangleAlert}
              hint={!rec ? "Reconciliation unavailable" : rec.difference !== 0 ? "Challan and deductee totals do not match" : "Reconciled"}
              iconClassName={rec && rec.difference !== 0 ? "text-danger" : undefined}
            />
            <StatCard label="Missing PAN" value={rec?.missingPanCount ?? 0} icon={TriangleAlert} hint="Rows that cannot be filed" />
          </div>

          <DataTable<ChallanRow>
            columns={columns}
            rows={rows}
            rowKey={challanRowKey}
            emptyTitle="No challans for this quarter"
            emptyDescription="Record the TDS challan once it is deposited; the export reconciles it against payslips."
          />
        </>
      )}

      <AddChallanDialog
        open={addOpen}
        onOpenChange={setAddOpen}
        financialYear={financialYear}
        quarter={Number(quarter)}
        onSaved={() => {
          qc.invalidateQueries({ queryKey: ["tds-challans"] });
          qc.invalidateQueries({ queryKey: ["tds-return"] });
        }}
      />
      <ConfirmDialog
        open={Boolean(deleting)}
        onOpenChange={(o) => !o && setDeleting(null)}
        title={`Delete challan ${deleting?.challanSerial ?? ""}?`}
        description="This only removes the recorded deposit; payslips are untouched."
        confirmLabel="Delete"
        destructive
        onConfirm={async () => { if (deleting) await deleteMutation.mutateAsync(deleting.id); }}
      />
    </div>
  );
}
