"use client";

// Payroll — payslip lists. "My payslips" serves every role (self-scope);
// "All payslips" is the payroll:read_all org-wide view. Clicking a row opens
// the printable payslip modal.

import { memo, useCallback, useMemo, useState } from "react";
import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { FileText } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import type { ListResponse } from "@/shared/types/common.types";
import type { PayslipDTO } from "@/modules/payroll/types";
import { inr } from "@/shared/utils/format";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { UserAvatar } from "@/components/shared/UserAvatar";
import { periodLabel } from "@/shared/utils/date-utils";
import { PayslipModal } from "./PayslipModal";
import { ArrearsBadge } from "./PayslipArrears";

// Stable-props contract (Phase 1 memo Batch 1): module-stable rowKey/empty
// array so the memoized DataTable + rows can actually skip re-renders.
const EMPTY_ROWS: PayslipDTO[] = [];
const payslipRowKey = (p: PayslipDTO) => p.id;

function buildMineColumns(onOpen: (p: PayslipDTO) => void): Column<PayslipDTO>[] {
  return [
    {
      key: "period",
      header: "Period",
      render: (p) => (
        <span className="inline-flex items-center gap-2 font-medium">
          {periodLabel(p.periodMonth, p.periodYear)}
          {p.hasArrears && <ArrearsBadge />}
        </span>
      ),
    },
    { key: "gross", header: "Gross", render: (p) => inr(p.gross) },
    { key: "deductions", header: "Deductions", render: (p) => inr(p.totalDeductions) },
    { key: "net", header: "Net pay", render: (p) => <span className="font-semibold tabular-nums">{inr(p.net)}</span> },
    {
      key: "status",
      header: "Run status",
      render: (p) => (p.runStatus ? <StatusBadge value={p.runStatus} /> : <span className="text-muted-foreground">—</span>),
    },
    {
      key: "view",
      header: "",
      className: "w-20 text-right",
      render: (p) => <PayslipRowAction payslip={p} onOpen={onOpen} />,
    },
  ];
}

function buildAllColumns(onOpen: (p: PayslipDTO) => void): Column<PayslipDTO>[] {
  return [
    {
      key: "employee",
      header: "Employee",
      render: (p) => (
        <div className="flex items-center gap-2.5">
          <UserAvatar name={p.employeeName} className="h-7 w-7" />
          <div>
            <p className="font-medium">{p.employeeName}</p>
            <p className="text-xs text-muted-foreground">{p.employeeCode}</p>
          </div>
        </div>
      ),
    },
    {
      key: "period",
      header: "Period",
      render: (p) => (
        <span className="inline-flex items-center gap-2 font-medium">
          {periodLabel(p.periodMonth, p.periodYear)}
          {p.hasArrears && <ArrearsBadge />}
        </span>
      ),
    },
    { key: "paidDays", header: "Paid days", render: (p) => <span className="tabular-nums">{p.paidDays}/{p.workingDays}</span> },
    { key: "gross", header: "Gross", render: (p) => inr(p.gross) },
    { key: "deductions", header: "Deductions", render: (p) => inr(p.totalDeductions) },
    { key: "net", header: "Net pay", render: (p) => <span className="font-semibold tabular-nums">{inr(p.net)}</span> },
    {
      key: "status",
      header: "Run status",
      render: (p) => (p.runStatus ? <StatusBadge value={p.runStatus} /> : <span className="text-muted-foreground">—</span>),
    },
    {
      key: "view",
      header: "",
      className: "w-20 text-right",
      render: (p) => <PayslipRowAction payslip={p} onOpen={onOpen} />,
    },
  ];
}

export function PayslipsTab({ scope }: { scope: "mine" | "all" }) {
  const [selected, setSelected] = useState<PayslipDTO | null>(null);
  const [page, setPage] = useState(1);

  const { data, isLoading, isError, refetch } = useQuery({
    queryKey: ["payroll", "payslips", scope, page],
    queryFn: () => api.get<ListResponse<PayslipDTO>>(`/api/v1/tenant/payroll/payslips?scope=${scope}&page=${page}&pageSize=100`),
    placeholderData: keepPreviousData,
  });

  // Sorted inside useMemo (was .slice().sort() on EVERY render — new array
  // identity defeated all downstream memoization, modal opens included).
  const rows = useMemo(() => {
    if (!data) return EMPTY_ROWS;
    return (data.rows ?? []).slice().sort((a, b) => {
      const ka = (a.periodYear ?? 0) * 12 + (a.periodMonth ?? 0);
      const kb = (b.periodYear ?? 0) * 12 + (b.periodMonth ?? 0);
      return kb - ka;
    });
  }, [data]);

  const columns = useMemo(
    () => (scope === "all" ? buildAllColumns(setSelected) : buildMineColumns(setSelected)),
    [scope, setSelected]
  );
  const handleRetry = useCallback(() => {
    void refetch();
  }, [refetch]);

  return (
    <div className="space-y-4">
      <DataTable
        columns={columns}
        rows={rows}
        loading={isLoading}
        error={isError}
        onRetry={handleRetry}
        rowKey={payslipRowKey}
        onRowClick={setSelected}
        page={page}
        total={data?.total}
        pageSize={100}
        onPageChange={setPage}
        compact
        emptyTitle={scope === "all" ? "No payslips yet" : "No payslips yet"}
        emptyDescription={
          scope === "all"
            ? "Payslips appear once a payroll run is created."
            : "Your payslips appear once payroll is processed for a period you were employed in."
        }
      />
      <PayslipModal payslip={selected} open={!!selected} onOpenChange={(open) => !open && setSelected(null)} />
    </div>
  );
}

const PayslipRowAction = memo(function PayslipRowAction({
  payslip,
  onOpen,
}: {
  payslip: PayslipDTO;
  onOpen: (p: PayslipDTO) => void;
}) {
  return (
    <button
      type="button"
      onClick={(e) => {
        e.stopPropagation();
        onOpen(payslip);
      }}
      aria-label={`View payslip ${payslip.periodMonth ?? ""}/${payslip.periodYear ?? ""} for ${payslip.employeeName ?? payslip.employeeCode ?? "employee"}`}
      className="inline-flex items-center gap-1 rounded-md text-xs font-medium text-primary-strong hover:underline focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring focus-visible:ring-offset-1"
    >
      <FileText className="h-3.5 w-3.5" aria-hidden="true" /> View
    </button>
  );
});
