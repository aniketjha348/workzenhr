"use client";

// Attendance — "Today" tab (attendance:read_all). Live board of today's
// punches with status chips; auto-refreshes every 60 seconds.

import { useMemo, useState } from "react";
import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { MoreHorizontal } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import type { ListResponse } from "@/shared/types/common.types";
import type { AttendanceRecordDTO } from "@/modules/attendance/types";
import { fmtTime, fmtMinutes, todayStr } from "@/shared/utils/format";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { UserAvatar } from "@/components/shared/UserAvatar";
import { useUrlInt, useUrlString } from "@/shared/utils/use-url-state.client";
import { CorrectionChip } from "@/modules/attendance/ui/CorrectionChip";
import { OtBadge } from "@/modules/attendance/ui/OtBadge";
import { StatChip } from "@/modules/attendance/ui/StatChip";
import { attStatusDot } from "@/modules/attendance/ui/attendance-colors";
import { CorrectionDialog } from "./CorrectionDialog";
import { useTenantSession } from "@/modules/auth/services/session-store.client";
import { Button } from "@/components/ui/button";
import {
  DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu";

const COLUMNS: Column<AttendanceRecordDTO>[] = [
  {
    key: "employee",
    header: "Employee",
    render: (r) => (
      <div className="flex items-center gap-2.5">
        <UserAvatar name={r.employeeName} className="h-7 w-7" />
        <span className="font-medium">{r.employeeName}</span>
      </div>
    ),
  },
  { key: "employeeCode", header: "Code", className: "text-muted-foreground" },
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
];

// URL Batch 3: strict YYYY-MM-DD calendar-date check for the seeded
// ?date= param — garbage falls back to today WITHOUT write-back.
function isDateParam(value: string): boolean {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(value)) return false;
  const [y, m, d] = value.split("-").map(Number);
  const date = new Date(y, m - 1, d);
  return date.getFullYear() === y && date.getMonth() === m - 1 && date.getDate() === d;
}

const BOARD_PAGE_SIZE = 50;
const EMPTY_ROWS: AttendanceRecordDTO[] = [];
const ROW_KEY = (r: AttendanceRecordDTO) => r.id;

export function TodayTab() {
  const myEmployeeId = useTenantSession()?.user.employeeId ?? null;
  const [correctionRecord, setCorrectionRecord] = useState<AttendanceRecordDTO | null>(null);
  const [dialogOpen, setDialogOpen] = useState(false);

  // URL Batch 3: ?date= seeds the board date (no in-page control sets it —
  // deep-link/Back only). Absent = today, exactly as before.
  const [dateParam] = useUrlString("date", todayStr());
  const today = isDateParam(dateParam) ? dateParam : todayStr();
  // Server-side paging: the board used to fetch only the first 100 rows and
  // silently hide the rest on larger tenants (the chip counts were already
  // whole-tenant via the summary endpoint, so the board contradicted them).
  const [rawPage, setPage] = useUrlInt("page", 1);
  const page = Math.max(1, rawPage);
  const { data, isLoading, isError, error, refetch, isFetching } = useQuery({
    queryKey: ["att", "today", today, page],
    queryFn: ({ signal }) =>
      api.get<ListResponse<AttendanceRecordDTO>>(
        `/api/v1/tenant/attendance?date=${today}&page=${page}&pageSize=${BOARD_PAGE_SIZE}`,
        signal
      ),
    refetchInterval: () =>
      typeof document !== "undefined" && document.visibilityState === "visible" ? 60_000 : false,
    refetchIntervalInBackground: false,
    placeholderData: keepPreviousData,
  });

  // Counts come from the summary endpoint (all of today's records), not the
  // first 100 rows of the board — tenants with >100 punches got understated
  // chips. Falls back to row counts while the summary loads.
  const { data: summaryData, isError: summaryIsError } = useQuery({
    queryKey: ["att", "today-summary", today],
    queryFn: ({ signal }) =>
      api.get<{ totals: { present: number; late: number; absent: number; onLeave: number } }>(
        `/api/v1/tenant/attendance/summary?from=${today}&to=${today}`,
        signal
      ),
    refetchInterval: () =>
      typeof document !== "undefined" && document.visibilityState === "visible" ? 60_000 : false,
    refetchIntervalInBackground: false,
  });

  const rows = useMemo(() => data?.rows ?? EMPTY_ROWS, [data]);

  // Audit: the actions column captures `myEmployeeId` (reactive session id)
  // plus `setCorrectionRecord`/`setDialogOpen`, which are React state setters
  // with stable identity across renders — so `myEmployeeId` is the only dep.
  const columns = useMemo<Column<AttendanceRecordDTO>[]>(
    () => [
      ...COLUMNS,
      {
        key: "actions",
        header: "",
        className: "w-10",
        render: (r) =>
          r.employeeId === myEmployeeId ? (
            <DropdownMenu>
              <DropdownMenuTrigger asChild>
                <Button variant="ghost" size="icon" className="h-8 w-8" aria-label={`Row actions for ${r.employeeName}`} onClick={(e) => e.stopPropagation()}>
                  <MoreHorizontal className="h-4 w-4" aria-hidden="true" />
                </Button>
              </DropdownMenuTrigger>
              <DropdownMenuContent align="end">
                <DropdownMenuItem
                  onClick={() => {
                    setCorrectionRecord(r);
                    setDialogOpen(true);
                  }}
                >
                  Request correction
                </DropdownMenuItem>
              </DropdownMenuContent>
            </DropdownMenu>
          ) : (
            <span />
          ),
      },
    ],
    [myEmployeeId],
  );
  const counts = useMemo(() => {
    if (summaryData?.totals) return summaryData.totals;
    const by = (s: string) => rows.filter((r) => r.status === s).length;
    return { present: by("PRESENT"), late: by("LATE"), absent: by("ABSENT"), onLeave: by("ON_LEAVE") };
  }, [rows, summaryData]);

  return (
    <div className="space-y-4">
      <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
        <StatChip label="Present" value={counts.present} dot={attStatusDot("PRESENT")} />
        <StatChip label="Late" value={counts.late} dot={attStatusDot("LATE")} />
        <StatChip label="Absent" value={counts.absent} dot={attStatusDot("ABSENT")} />
        <StatChip label="On leave" value={counts.onLeave} dot={attStatusDot("ON_LEAVE")} />
      </div>

      <div className="flex items-center justify-between gap-2 px-1">
        <p className="text-sm text-muted-foreground">
          {rows.length} of {data?.total ?? rows.length} employees with records today.
          {isFetching && !isLoading ? " Refreshing…" : ""}
        </p>
        <Button variant="ghost" size="sm" onClick={() => refetch()} disabled={isFetching}>
          Refresh
        </Button>
      </div>

      {summaryIsError && (
        <p className="text-xs text-muted-foreground">Summary unavailable — counts shown from board rows.</p>
      )}

      {isError ? (
        <InlineErrorMessage message={(error as Error).message} onRetry={() => void refetch()} />
      ) : (
        <DataTable
          columns={columns}
          rows={rows}
          loading={isLoading}
          rowKey={ROW_KEY}
          compact
          page={page}
          total={data?.total}
          pageSize={BOARD_PAGE_SIZE}
          onPageChange={setPage}
          emptyTitle="No attendance records today"
          emptyDescription="Records appear once employees check in or the nightly sync marks absentees."
        />
      )}

      <CorrectionDialog
        open={dialogOpen}
        onOpenChange={setDialogOpen}
        record={correctionRecord}
      />
    </div>
  );
}
