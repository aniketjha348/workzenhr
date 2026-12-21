"use client";

// Employee 360° — cross-module history tabs on the employee detail page
// (Attendance, Leave, Payslips, Expenses, Assets). Each tab fetches only when
// Radix mounts its TabsContent, and the parent gates the trigger by the
// permission + plan/feature its endpoint requires.
import { useMemo, useState, type ReactNode } from "react";
import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { FileText } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import type { ListResponse } from "@/shared/types/common.types";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { TabsContent } from "@/components/ui/tabs";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { AttendanceStatusBadge } from "@/components/shared/AttendanceStatusBadge";
import { attStatusBadge } from "@/modules/attendance/ui/attendance-colors";
import { fmtDate, fmtMinutes, fmtTime, inr, todayStr } from "@/shared/utils/format";
import { periodLabel } from "@/shared/utils/date-utils";
import { PayslipModal } from "@/modules/payroll/ui/PayslipModal";
import type { AttendanceRecordDTO } from "@/modules/attendance/types";
import type { LeaveRequestDTO } from "@/modules/leave/types";
import type { ExpenseClaimDTO } from "@/modules/expenses/types";
import type { AssetDTO } from "@/modules/assets/types";
import type { PayslipDTO } from "@/modules/payroll/types";

const PAGE_SIZE = 15;

function isoDaysAgo(days: number): string {
  const d = new Date();
  d.setDate(d.getDate() - days);
  const y = d.getFullYear();
  const m = String(d.getMonth() + 1).padStart(2, "0");
  const day = String(d.getDate()).padStart(2, "0");
  return `${y}-${m}-${day}`;
}

function TabShell({ value, title, children }: { value: string; title: string; children: ReactNode }) {
  return (
    <TabsContent value={value}>
      <Card>
        <CardHeader className="pb-3">
          <CardTitle as="h2" className="text-sm font-semibold">{title}</CardTitle>
        </CardHeader>
        <CardContent>{children}</CardContent>
      </Card>
    </TabsContent>
  );
}

// ---------- Attendance (last 90 days) ----------

const ATTENDANCE_COLUMNS: Column<AttendanceRecordDTO>[] = [
  { key: "date", header: "Date", render: (r) => fmtDate(r.date) },
  { key: "status", header: "Status", render: (r) => <AttendanceStatusBadge status={attStatusBadge(r.status)} size="sm" animated={false} /> },
  { key: "checkIn", header: "Check-in", render: (r) => <span className="tabular-nums">{fmtTime(r.checkIn)}</span> },
  { key: "checkOut", header: "Check-out", render: (r) => <span className="tabular-nums">{fmtTime(r.checkOut)}</span> },
  { key: "worked", header: "Worked", render: (r) => fmtMinutes(r.workedMinutes) },
];

export function Attendance360Tab({ employeeId }: { employeeId: string }) {
  const [page, setPage] = useState(1);
  const from = useMemo(() => isoDaysAgo(90), []);
  const to = todayStr();
  const query = useQuery({
    queryKey: ["employee-360", "attendance", employeeId, from, to, page],
    queryFn: () =>
      api.get<ListResponse<AttendanceRecordDTO>>(
        `/api/v1/tenant/attendance?employeeId=${encodeURIComponent(employeeId)}&from=${from}&to=${to}&page=${page}&pageSize=${PAGE_SIZE}`
      ),
    placeholderData: keepPreviousData,
  });
  return (
    <TabShell value="attendance" title="Attendance — last 90 days">
      <DataTable
        columns={ATTENDANCE_COLUMNS}
        rows={query.data?.rows ?? []}
        loading={query.isLoading}
        error={query.isError}
        onRetry={() => void query.refetch()}
        rowKey={(r) => r.id}
        page={page}
        total={query.data?.total}
        pageSize={PAGE_SIZE}
        onPageChange={setPage}
        compact
        emptyTitle="No attendance records"
        emptyDescription="Records appear once attendance is tracked for this employee."
      />
    </TabShell>
  );
}

// ---------- Leave requests ----------

const LEAVE_COLUMNS: Column<LeaveRequestDTO>[] = [
  { key: "type", header: "Type", render: (r) => <span className="font-medium">{r.leaveTypeName}</span> },
  { key: "from", header: "From", render: (r) => fmtDate(r.startDate) },
  { key: "to", header: "To", render: (r) => fmtDate(r.endDate) },
  { key: "days", header: "Days", className: "tabular-nums", render: (r) => String(r.days) },
  { key: "status", header: "Status", render: (r) => <StatusBadge value={r.status} /> },
];

export function Leave360Tab({ employeeId }: { employeeId: string }) {
  const [page, setPage] = useState(1);
  const query = useQuery({
    queryKey: ["employee-360", "leave", employeeId, page],
    queryFn: () =>
      api.get<ListResponse<LeaveRequestDTO>>(
        `/api/v1/tenant/leave/requests?scope=all&employeeId=${encodeURIComponent(employeeId)}&page=${page}&pageSize=${PAGE_SIZE}`
      ),
    placeholderData: keepPreviousData,
  });
  return (
    <TabShell value="leave" title="Leave requests">
      <DataTable
        columns={LEAVE_COLUMNS}
        rows={query.data?.rows ?? []}
        loading={query.isLoading}
        error={query.isError}
        onRetry={() => void query.refetch()}
        rowKey={(r) => r.id}
        page={page}
        total={query.data?.total}
        pageSize={PAGE_SIZE}
        onPageChange={setPage}
        compact
        emptyTitle="No leave requests"
        emptyDescription="Requests this employee files will show up here."
      />
    </TabShell>
  );
}

// ---------- Payslips ----------

function buildPayslipColumns(onOpen: (p: PayslipDTO) => void): Column<PayslipDTO>[] {
  return [
    {
      key: "period",
      header: "Period",
      render: (p) => (
        <span className="font-medium">
          {p.periodMonth != null && p.periodYear != null ? periodLabel(p.periodMonth, p.periodYear) : "—"}
        </span>
      ),
    },
    { key: "paidDays", header: "Paid days", className: "tabular-nums", render: (p) => `${p.paidDays}/${p.workingDays}` },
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
      render: (p) => (
        <button
          type="button"
          onClick={(e) => {
            e.stopPropagation();
            onOpen(p);
          }}
          className="inline-flex items-center gap-1 rounded-md text-xs font-medium text-primary-strong hover:underline focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring focus-visible:ring-offset-1"
        >
          <FileText className="h-3.5 w-3.5" /> View
        </button>
      ),
    },
  ];
}

export function Payslips360Tab({ employeeId }: { employeeId: string }) {
  const [page, setPage] = useState(1);
  const [selected, setSelected] = useState<PayslipDTO | null>(null);
  const query = useQuery({
    queryKey: ["employee-360", "payslips", employeeId, page],
    queryFn: () =>
      api.get<ListResponse<PayslipDTO>>(
        `/api/v1/tenant/payroll/payslips?employeeId=${encodeURIComponent(employeeId)}&page=${page}&pageSize=${PAGE_SIZE}`
      ),
    placeholderData: keepPreviousData,
  });
  const columns = useMemo(() => buildPayslipColumns(setSelected), []);
  return (
    <TabShell value="payslips" title="Payslips">
      <DataTable
        columns={columns}
        rows={query.data?.rows ?? []}
        loading={query.isLoading}
        error={query.isError}
        onRetry={() => void query.refetch()}
        rowKey={(p) => p.id}
        onRowClick={setSelected}
        page={page}
        total={query.data?.total}
        pageSize={PAGE_SIZE}
        onPageChange={setPage}
        compact
        emptyTitle="No payslips"
        emptyDescription="Payslips appear once payroll is processed for this employee."
      />
      <PayslipModal payslip={selected} open={!!selected} onOpenChange={(open) => !open && setSelected(null)} />
    </TabShell>
  );
}

// ---------- Expense claims ----------

const EXPENSE_COLUMNS: Column<ExpenseClaimDTO>[] = [
  { key: "title", header: "Claim", render: (c) => <span className="font-medium">{c.title}</span> },
  { key: "date", header: "Date", render: (c) => fmtDate(c.expenseDate) },
  { key: "amount", header: "Amount", render: (c) => <span className="tabular-nums">{inr(c.amount)}</span> },
  { key: "status", header: "Status", render: (c) => <StatusBadge value={c.status} /> },
];

export function Expenses360Tab({ employeeId }: { employeeId: string }) {
  const [page, setPage] = useState(1);
  const query = useQuery({
    queryKey: ["employee-360", "expenses", employeeId, page],
    queryFn: () =>
      api.get<ListResponse<ExpenseClaimDTO>>(
        `/api/v1/tenant/expenses?scope=all&employeeId=${encodeURIComponent(employeeId)}&page=${page}&pageSize=${PAGE_SIZE}`
      ),
    placeholderData: keepPreviousData,
  });
  return (
    <TabShell value="expenses" title="Expense claims">
      <DataTable
        columns={EXPENSE_COLUMNS}
        rows={query.data?.rows ?? []}
        loading={query.isLoading}
        error={query.isError}
        onRetry={() => void query.refetch()}
        rowKey={(c) => c.id}
        page={page}
        total={query.data?.total}
        pageSize={PAGE_SIZE}
        onPageChange={setPage}
        compact
        emptyTitle="No expense claims"
        emptyDescription="Claims this employee files will show up here."
      />
    </TabShell>
  );
}

// ---------- Assets held ----------

const ASSET_COLUMNS: Column<AssetDTO>[] = [
  { key: "name", header: "Asset", render: (a) => <span className="font-medium">{a.name}</span> },
  { key: "category", header: "Category", render: (a) => <span className="text-muted-foreground">{a.category}</span> },
  { key: "serial", header: "Serial", render: (a) => a.serialNumber ?? "—" },
  { key: "status", header: "Status", render: (a) => <StatusBadge value={a.status} /> },
  { key: "assigned", header: "Assigned", render: (a) => (a.assignedAt ? fmtDate(a.assignedAt) : "—") },
];

export function Assets360Tab({ employeeId }: { employeeId: string }) {
  const [page, setPage] = useState(1);
  const query = useQuery({
    queryKey: ["employee-360", "assets", employeeId, page],
    queryFn: () =>
      api.get<ListResponse<AssetDTO>>(
        `/api/v1/tenant/assets?employeeId=${encodeURIComponent(employeeId)}&page=${page}&pageSize=${PAGE_SIZE}`
      ),
    placeholderData: keepPreviousData,
  });
  return (
    <TabShell value="assets" title="Assets assigned">
      <DataTable
        columns={ASSET_COLUMNS}
        rows={query.data?.rows ?? []}
        loading={query.isLoading}
        error={query.isError}
        onRetry={() => void query.refetch()}
        rowKey={(a) => a.id}
        page={page}
        total={query.data?.total}
        pageSize={PAGE_SIZE}
        onPageChange={setPage}
        compact
        emptyTitle="No assets assigned"
        emptyDescription="Assets currently held by this employee show up here."
      />
    </TabShell>
  );
}
