"use client";

// Attendance — "Records" tab. Date-range + status (+ employee for read_all)
// filters over the paginated records list. The endpoint self-scopes for
// callers without attendance:read_all, so the same tab serves plain employees.

import { useCallback, useMemo, useState } from "react";
import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { MoreHorizontal } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions, useTenantSession } from "@/modules/auth/services/session-store.client";
import type { EmployeeOptionDTO } from "@/modules/employees/types";
import type { ListResponse } from "@/shared/types/common.types";
import type { AttendanceRecordDTO } from "@/modules/attendance/types";
import { fmtDate, fmtMinutes, fmtTime, todayStr } from "@/shared/utils/format";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import { FilterSelect } from "@/components/shared/FilterSelect";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { UserAvatar } from "@/components/shared/UserAvatar";
import { useUrlString } from "@/shared/utils/use-url-state.client";
import { CorrectionChip } from "@/modules/attendance/ui/CorrectionChip";
import { OtBadge } from "@/modules/attendance/ui/OtBadge";
import { addDays } from "@/shared/utils/date-utils";
import { CorrectionDialog } from "./CorrectionDialog";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu";

const EMPTY_ATT_ROWS: AttendanceRecordDTO[] = [];
const attRowKey = (r: AttendanceRecordDTO) => r.id;

const STATUS_OPTIONS = [
  { value: "PRESENT", label: "Present" },
  { value: "LATE", label: "Late" },
  { value: "ABSENT", label: "Absent" },
  { value: "ON_LEAVE", label: "On leave" },
  { value: "HALF_DAY", label: "Half day" },
  { value: "HOLIDAY", label: "Holiday" },
];

// URL Batch 3: strict YYYY-MM-DD calendar-date check for seeded from/to
// params — garbage falls back to the defaults WITHOUT write-back.
function isDateParam(value: string): boolean {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(value)) return false;
  const [y, m, d] = value.split("-").map(Number);
  const date = new Date(y, m - 1, d);
  return date.getFullYear() === y && date.getMonth() === m - 1 && date.getDate() === d;
}

export function RecordsTab() {
  const permissions = usePermissions();
  const qc = useQueryClient();
  const myEmployeeId = useTenantSession()?.user.employeeId ?? null;
  const readAll = hasPerm(permissions, "attendance:read_all");
  const canManageShifts = hasPerm(permissions, "attendance:manage_shifts");
  const canSeeEmployees = hasPerm(permissions, "employees:read");

  // URL Batch 3: ?from=/?to= (defaults today-6d / today stripped, same
  // initializers as before). Clearing a date input resets to the default.
  // status/employeeId/page stay local (out of Batch 3 scope).
  const defaultFrom = addDays(todayStr(), -6);
  const defaultTo = todayStr();
  const [fromParam, setFromParam] = useUrlString("from", defaultFrom);
  const [toParam, setToParam] = useUrlString("to", defaultTo);
  const from = isDateParam(fromParam) ? fromParam : defaultFrom;
  const to = isDateParam(toParam) ? toParam : defaultTo;
  const [status, setStatus] = useState("ALL");
  const [employeeId, setEmployeeId] = useState("ALL");
  const [page, setPage] = useState(1);
  const [correctionRecord, setCorrectionRecord] = useState<AttendanceRecordDTO | null>(null);
  const [dialogOpen, setDialogOpen] = useState(false);

  const { data: employees, isError: employeesIsError } = useQuery({
    queryKey: ["tm", "employees", "options"],
    queryFn: () =>
      api.get<{ rows: EmployeeOptionDTO[] }>("/api/v1/tenant/employees/options?limit=200"),
    enabled: readAll && canSeeEmployees,
    staleTime: 5 * 60_000,
  });

  const params = new URLSearchParams({ from, to, page: String(page), pageSize: "15" });
  if (status !== "ALL") params.set("status", status);
  if (readAll && employeeId !== "ALL") params.set("employeeId", employeeId);

  const { data, isLoading, isFetching, isError, refetch } = useQuery({
    queryKey: ["att", "records", from, to, status, readAll ? employeeId : "self", page],
    queryFn: () => api.get<ListResponse<AttendanceRecordDTO>>(`/api/v1/tenant/attendance?${params.toString()}`),
    placeholderData: keepPreviousData,
  });

  const showEmployeeCol = readAll;

  // V13 admin recompute: close one open record per its shift's auto
  // check-out mode. Server refusals (day not closed, no mode configured…)
  // surface verbatim via the API error message.
  const {
    mutate: applyAutoCheckout,
    isPending: autoPending,
    variables: autoVars,
  } = useMutation({
    mutationFn: (v: { id: string; date: string }) =>
      api.post(`/api/v1/tenant/attendance/records/${v.id}/auto-checkout`, {}),
    onSuccess: (_data, vars) => {
      toast.success(`Auto check-out applied for ${fmtDate(vars.date)}.`);
      qc.invalidateQueries({ queryKey: ["att", "records"] });
    },
    onError: (err: Error) => toast.error(err.message),
  });

  // Tier C: conditional employee columns gated on the `readAll` permission
  // primitive, and the actions column compares against the reactive
  // `myEmployeeId` primitive — both deps recompute on change. The two
  // setters captured in the actions render are stable.
  const columns = useMemo<Column<AttendanceRecordDTO>[]>(
    () => [
      { key: "date", header: "Date", render: (r) => fmtDate(r.date) },
      ...(showEmployeeCol
        ? [
            {
              key: "employee",
              header: "Employee",
              render: (r: AttendanceRecordDTO) => (
                <div className="flex items-center gap-2.5">
                  <UserAvatar name={r.employeeName} className="h-7 w-7" />
                  <span className="font-medium">{r.employeeName}</span>
                </div>
              ),
            },
            { key: "employeeCode", header: "Code", className: "text-muted-foreground" },
          ]
        : []),
      { key: "checkIn", header: "Check-in", render: (r) => <span className="tabular-nums">{fmtTime(r.checkIn)}</span> },
      { key: "checkOut", header: "Check-out", render: (r) => <span className="tabular-nums">{fmtTime(r.checkOut)}</span> },
      { key: "worked", header: "Worked", render: (r) => fmtMinutes(r.workedMinutes) },
      { key: "ot", header: "Overtime", render: (r) => <OtBadge minutes={r.overtimeMinutes} /> },
      { key: "status", header: "Status", render: (r) => <StatusBadge value={r.status} /> },
      {
        key: "correction",
        header: "Correction",
        render: (r) => (r.correctionStatus === "PENDING" ? <CorrectionChip /> : <span className="text-muted-foreground">—</span>),
      },
      {
        key: "actions",
        header: "",
        className: "w-10",
        render: (r) => {
          const canCorrection = r.employeeId === myEmployeeId;
          const isOpen = !!r.checkIn && !r.checkOut;
          const canAutoCheckout = canManageShifts && isOpen;
          if (!canCorrection && !canAutoCheckout) return <span />;
          const autoBusy = autoPending && autoVars?.id === r.id;
          return (
            <DropdownMenu>
              <DropdownMenuTrigger asChild>
                <Button variant="ghost" size="icon" className="h-8 w-8" aria-label={`Row actions for ${r.employeeName}`}>
                  <MoreHorizontal className="h-4 w-4" />
                </Button>
              </DropdownMenuTrigger>
              <DropdownMenuContent align="end">
                {canCorrection && (
                  <DropdownMenuItem
                    onClick={() => {
                      setCorrectionRecord(r);
                      setDialogOpen(true);
                    }}
                  >
                    Request correction
                  </DropdownMenuItem>
                )}
                {canAutoCheckout && (
                  <DropdownMenuItem
                    disabled={autoBusy}
                    onClick={() => applyAutoCheckout({ id: r.id, date: r.date })}
                  >
                    {autoBusy ? "Applying auto check-out…" : "Auto check-out"}
                  </DropdownMenuItem>
                )}
              </DropdownMenuContent>
            </DropdownMenu>
          );
        },
      },
    ],
    [
      showEmployeeCol,
      myEmployeeId,
      canManageShifts,
      autoPending,
      autoVars,
      applyAutoCheckout,
      setCorrectionRecord,
      setDialogOpen,
    ],
  );
  const handleRetry = useCallback(() => {
    void refetch();
  }, [refetch]);

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-end gap-3">
        <div className="space-y-1">
          <Label htmlFor="att-from">From</Label>
          <Input
            id="att-from"
            type="date"
            value={from}
            max={to}
            onChange={(e) => {
              setFromParam(isDateParam(e.target.value) ? e.target.value : defaultFrom);
              setPage(1);
            }}
            className="h-9 w-40 bg-card max-sm:min-h-11"
          />
        </div>
        <div className="space-y-1">
          <Label htmlFor="att-to">To</Label>
          <Input
            id="att-to"
            type="date"
            value={to}
            min={from}
            onChange={(e) => {
              setToParam(isDateParam(e.target.value) ? e.target.value : defaultTo);
              setPage(1);
            }}
            className="h-9 w-40 bg-card max-sm:min-h-11"
          />
        </div>
        <FilterSelect
          label="Status"
          value={status}
          onChange={(v) => {
            setStatus(v);
            setPage(1);
          }}
          options={STATUS_OPTIONS}
          placeholder="All statuses"
        />
        {readAll && canSeeEmployees && (
          <FilterSelect
            label="Employee"
            value={employeeId}
            onChange={(v) => {
              setEmployeeId(v);
              setPage(1);
            }}
            options={(employees?.rows ?? []).map((e) => ({
              value: e.id,
              label: `${e.name} (${e.employeeCode})`,
            }))}
            placeholder="All employees"
            className="min-w-52"
          />
        )}
        {employeesIsError && (
          <p className="text-xs text-muted-foreground">Couldn't load employees.</p>
        )}
        <p className="ml-auto self-center text-xs text-muted-foreground">
          {isFetching ? "Loading…" : `${data?.total ?? 0} records`}
        </p>
      </div>

      <DataTable
        columns={columns}
        rows={data?.rows ?? EMPTY_ATT_ROWS}
        loading={isLoading}
        error={isError}
        onRetry={handleRetry}
        rowKey={attRowKey}
        page={data?.page}
        total={data?.total}
        pageSize={data?.pageSize ?? 15}
        onPageChange={setPage}
        compact
        emptyTitle="No attendance records"
        emptyDescription="Adjust the date range or filters — records exist once employees check in."
      />

      <CorrectionDialog open={dialogOpen} onOpenChange={setDialogOpen} record={correctionRecord} />
    </div>
  );
}
