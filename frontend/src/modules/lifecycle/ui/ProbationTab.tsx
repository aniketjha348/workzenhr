"use client";

// WorkZen HR — Onboarding & Exit: Probation tab. Split from
// LifecyclePage.tsx (behavior-preserving refactor); the page shell lives
// in LifecyclePage.tsx and the Onboarding tab in OnboardingTab.tsx.

import { useCallback, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { CalendarCheck } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import type { ProbationDTO } from "@/modules/lifecycle/types";
import { fmtDate } from "@/shared/utils/format";
import { ExportButton, type ExportColumn } from "@/components/export/export-button";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import { EmptyState } from "@/components/shared/EmptyState";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { UserAvatar } from "@/components/shared/UserAvatar";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";

const PROBATION_URL = "/api/v1/tenant/lifecycle/probation";

const PROBATION_EXPORT_COLUMNS: ExportColumn<ProbationDTO>[] = [
  { key: "employeeName", label: "Employee" },
  { key: "employeeCode", label: "Code" },
  { key: "designationTitle", label: "Designation", format: (v) => (v == null ? "" : String(v)) },
  { key: "departmentName", label: "Department", format: (v) => (v == null ? "" : String(v)) },
  { key: "joiningDate", label: "Joined" },
  { key: "probationMonths", label: "Probation (months)" },
  { key: "probationEndDate", label: "Ends" },
  { key: "daysRemaining", label: "Days remaining" },
];

// ---------- Probation tab ----------

export function ProbationTab() {
  const qc = useQueryClient();
  const [confirming, setConfirming] = useState<ProbationDTO | null>(null);

  const { data, isLoading, isError, error, refetch } = useQuery({
    queryKey: ["lifecycle", "probation"],
    queryFn: () => api.get<{ rows: ProbationDTO[] }>(PROBATION_URL),
  });
  const handleRetry = useCallback(() => {
    void refetch();
  }, [refetch]);

  const confirm = useMutation({
    mutationFn: (p: ProbationDTO) => api.post(PROBATION_URL, { employeeId: p.employeeId }),
    onSuccess: (_d, p) => {
      toast.success(`${p.employeeName} confirmed — now an active employee.`);
      setConfirming(null);
      void qc.invalidateQueries({ queryKey: ["lifecycle"] });
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const rows = data?.rows ?? [];

  const columns: Column<ProbationDTO>[] = [
    {
      key: "employee",
      header: "Employee",
      render: (p) => (
        <div className="flex items-center gap-2.5">
          <UserAvatar name={p.employeeName} className="h-7 w-7" />
          <div className="min-w-0">
            <p className="truncate font-medium">{p.employeeName}</p>
            <p className="text-xs text-muted-foreground">{p.employeeCode}</p>
          </div>
        </div>
      ),
    },
    {
      key: "role",
      header: "Designation",
      render: (p) => (
        <div className="min-w-0">
          <p className="truncate text-sm">{p.designationTitle ?? "—"}</p>
          {p.departmentName && <p className="text-xs text-muted-foreground">{p.departmentName}</p>}
        </div>
      ),
    },
    { key: "joined", header: "Joined", render: (p) => fmtDate(p.joiningDate) },
    {
      key: "months",
      header: "Probation",
      render: (p) => <span className="tabular-nums">{p.probationMonths} mo</span>,
    },
    { key: "ends", header: "Ends", render: (p) => fmtDate(p.probationEndDate) },
    { key: "daysLeft", header: "Days left", render: (p) => <DaysLeftCell days={p.daysRemaining} /> },
    {
      key: "actions",
      header: "",
      className: "w-24 text-right",
      render: (p) => (
        <Button size="sm" variant="outline" onClick={() => setConfirming(p)}>
          Confirm
        </Button>
      ),
    },
  ];

  return (
    <div className="space-y-4">
      <p className="text-sm text-muted-foreground">
        Employees yet to be confirmed, sorted by urgency. Confirming moves an employee from probation to active
        employment and notifies them.
      </p>
      {isError ? (
        <InlineErrorMessage message={error.message} error={error} onRetry={handleRetry} />
      ) : (
        <DataTable
          columns={columns}
          rows={rows}
          loading={isLoading}
          rowKey={(p) => p.employeeId}
          compact
          exportSlot={
            <ExportButton rows={rows} columns={PROBATION_EXPORT_COLUMNS} filename="probation.csv" formats={["csv", "excel"]} />
          }
          emptyState={
            <EmptyState
              icon={CalendarCheck}
              title="No one is on probation"
              description="Employees added with a probation period appear here until they are confirmed."
            />
          }
        />
      )}
      <ConfirmDialog
        open={Boolean(confirming)}
        onOpenChange={(o) => !o && setConfirming(null)}
        title={`Confirm ${confirming?.employeeName ?? ""} from probation?`}
        description="Their employment status changes from probation to active and the confirmation is recorded on their timeline."
        confirmLabel="Confirm employee"
        onConfirm={async () => {
          if (confirming) await confirm.mutateAsync(confirming);
        }}
      />
    </div>
  );
}

/** Days remaining on probation — overdue turns amber, zero means "ends today". */
function DaysLeftCell({ days }: { days: number }) {
  if (days < 0) {
    return (
      <Badge
        variant="outline"
        className="border-warning/30 bg-warning-subtle font-medium text-warning dark:border-warning/30 dark:bg-warning-subtle dark:text-warning"
      >
        {days === -1 ? "1 day overdue" : `${-days} days overdue`}
      </Badge>
    );
  }
  if (days === 0) return <span className="font-medium text-warning dark:text-warning">Ends today</span>;
  return <span className="tabular-nums">{days} day{days === 1 ? "" : "s"}</span>;
}
