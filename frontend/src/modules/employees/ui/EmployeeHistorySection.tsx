"use client";

// Employee detail — effective-dated field-change history (V15). Read-only
// list from GET /employees/{id}/history, newest first (the API returns
// createdAt-desc; the client re-sorts defensively on createdAt/effectiveFrom).
import { useMemo } from "react";
import { useQuery } from "@tanstack/react-query";
import { ArrowRight } from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import { api } from "@/shared/middleware/client-api.client";
import { fmtDate } from "@/shared/utils/format";
import { unwrapList, type EmployeeHistoryDTO } from "./employee-profile-types";

/** departmentId -> "Department", employmentStatus -> "Employment status". */
function fieldLabel(fieldName: string): string {
  const spaced = fieldName
    .replace(/([a-z0-9])([A-Z])/g, "$1 $2")
    .replace(/_/g, " ")
    .trim();
  return spaced.charAt(0).toUpperCase() + spaced.slice(1).toLowerCase();
}

function valueLabel(value: string | null): string {
  return value == null || value === "" ? "—" : value;
}

const HISTORY_COLUMNS: Column<EmployeeHistoryDTO>[] = [
  { key: "field", header: "Field", render: (h) => <span className="font-medium">{fieldLabel(h.fieldName)}</span> },
  {
    key: "change", header: "Change",
    render: (h) => (
      <span className="inline-flex items-center gap-1.5">
        <span className="text-muted-foreground">{valueLabel(h.oldValue)}</span>
        <ArrowRight className="h-3.5 w-3.5 shrink-0 text-muted-foreground" />
        <span>{valueLabel(h.newValue)}</span>
      </span>
    ),
  },
  { key: "effective", header: "Effective from", render: (h) => (h.effectiveFrom ? fmtDate(h.effectiveFrom) : "—") },
  { key: "changedBy", header: "Changed by", render: (h) => h.changedBy ?? "—" },
];

const historyRowKey = (h: EmployeeHistoryDTO) => h.id;

export function EmployeeFieldHistory({ employeeId }: { employeeId: string }) {
  const query = useQuery<EmployeeHistoryDTO[]>({
    queryKey: ["tenant", "employee", employeeId, "history"],
    queryFn: async () =>
      unwrapList<EmployeeHistoryDTO>(await api.get<unknown>(`/api/v1/tenant/employees/${employeeId}/history`)),
  });

  const rows = useMemo(() => {
    const list = [...(query.data ?? [])];
    list.sort((a, b) => {
      const aTime = a.createdAt ?? a.effectiveFrom ?? "";
      const bTime = b.createdAt ?? b.effectiveFrom ?? "";
      return bTime < aTime ? -1 : bTime > aTime ? 1 : 0;
    });
    return list;
  }, [query.data]);

  return (
    <Card className="shadow-xs">
      <CardHeader className="pb-2">
        <CardTitle className="text-sm font-medium">Field history</CardTitle>
      </CardHeader>
      <CardContent className="pt-0">
        <DataTable
          columns={HISTORY_COLUMNS}
          rows={rows}
          rowKey={historyRowKey}
          loading={query.isLoading}
          error={query.isError}
          onRetry={() => void query.refetch()}
          emptyTitle="No field changes recorded"
          emptyDescription="Changes to this employee's profile fields appear here, newest first."
        />
      </CardContent>
    </Card>
  );
}
