"use client";

// Payroll run cockpit — variance vs the previous comparable run (issue #106).
// Backend contract: GET /api/v1/tenant/payroll/runs/{id}/variance
// (payroll:read_all) -> PayrollRunVarianceResponse. Run-level metrics come
// from persisted run totals; per-employee rows from the two runs' payslips.
// Read-only: this panel never blocks submit/approve, it just makes a change
// visible before the approver signs off.

import { useMemo, useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { ArrowDownRight, ArrowUpRight, Minus, TrendingUp } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import type {
  PayrollEmployeeVarianceDTO, PayrollRunVarianceDTO,
} from "@/modules/payroll/types";
import { inr } from "@/shared/utils/format";
import { periodLabel } from "@/shared/utils/date-utils";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";

const EMPTY_ROWS: PayrollEmployeeVarianceDTO[] = [];
const DEFAULT_VISIBLE_ROWS = 8;

const CHANGE_LABELS: Record<string, string> = {
  NEW: "New joiner",
  LEFT: "Left",
  CHANGED: "Changed",
  UNCHANGED: "Unchanged",
};

export function RunVariancePanel({
  runId,
  employeeNameById,
}: {
  runId: string;
  employeeNameById?: ReadonlyMap<string, string>;
}) {
  const [showAll, setShowAll] = useState(false);
  const { data, error, isLoading, isError, refetch } = useQuery({
    queryKey: ["payroll", "run", runId, "variance"],
    queryFn: () => api.get<PayrollRunVarianceDTO>(`/api/v1/tenant/payroll/runs/${runId}/variance`),
    retry: false,
  });

  const rows = data?.employees ?? EMPTY_ROWS;
  const changedRows = useMemo(() => rows.filter((row) => row.change !== "UNCHANGED"), [rows]);
  const visibleRows = showAll ? rows : (changedRows.length > 0 ? changedRows : rows).slice(0, DEFAULT_VISIBLE_ROWS);
  const hasPrevious = !!data?.previousRunId;

  return (
    <Card className="overflow-hidden rounded-2xl shadow-xs">
      <CardHeader className="flex flex-row flex-wrap items-center justify-between space-y-0 pb-3">
        <CardTitle as="h3" className="flex items-center gap-2 text-sm font-semibold">
          <TrendingUp className="h-4 w-4 text-primary" />
          Variance vs previous run
          {hasPrevious && data?.previousPeriodMonth != null && data?.previousPeriodYear != null && (
            <span className="text-xs font-normal text-muted-foreground">
              comparing with {periodLabel(data.previousPeriodMonth, data.previousPeriodYear)}
            </span>
          )}
        </CardTitle>
      </CardHeader>
      <CardContent className="space-y-4">
        {isLoading ? (
          <div className="h-24 animate-pulse rounded-lg border bg-muted/30" />
        ) : isError ? (
          <InlineErrorMessage
            message="Couldn't load the variance report for this run."
            error={error}
            onRetry={() => void refetch()}
          />
        ) : !data ? null : !hasPrevious ? (
          <p className="rounded-lg border p-3 text-sm text-muted-foreground">
            No earlier comparable run (same run type and pay group) to compare against. Variance
            appears from the second run onward.
          </p>
        ) : (
          <>
            <div className="grid gap-2 sm:grid-cols-2 xl:grid-cols-3">
              <MetricCell
                label="Headcount"
                current={data.headcount?.current}
                delta={data.headcount?.delta}
                previous={data.headcount?.previous}
                format={(value) => String(value)}
              />
              <MetricCell label="Gross" current={data.gross?.current} delta={data.gross?.delta} previous={data.gross?.previous} />
              <MetricCell label="Deductions" current={data.deductions?.current} delta={data.deductions?.delta} previous={data.deductions?.previous} />
              <MetricCell label="Net" current={data.net?.current} delta={data.net?.delta} previous={data.net?.previous} />
              <MetricCell label="TDS" current={data.tds?.current} delta={data.tds?.delta} previous={data.tds?.previous} />
              <MetricCell label="Employer cost" current={data.employerCost?.current} delta={data.employerCost?.delta} previous={data.employerCost?.previous} />
            </div>

            {rows.length > 0 && (
              <div className="space-y-2">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <p className="text-xs font-semibold uppercase tracking-wide text-muted-foreground">
                    Employee movements ({changedRows.length} changed of {rows.length})
                  </p>
                  {rows.length > DEFAULT_VISIBLE_ROWS && (
                    <Button variant="ghost" size="sm" onClick={() => setShowAll((value) => !value)}>
                      {showAll ? "Show only changed" : `Show all ${rows.length}`}
                    </Button>
                  )}
                </div>
                <div className="overflow-x-auto rounded-lg border">
                  <table className="w-full min-w-[560px] text-sm">
                    <thead className="bg-muted/40 text-xs uppercase tracking-wide text-muted-foreground">
                      <tr>
                        <th className="px-3 py-2 text-left font-medium">Employee</th>
                        <th className="px-3 py-2 text-left font-medium">Change</th>
                        <th className="px-3 py-2 text-right font-medium">Gross</th>
                        <th className="px-3 py-2 text-right font-medium">Net</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y">
                      {visibleRows.map((row) => (
                        <tr key={row.employeeId}>
                          <td className="px-3 py-2">
                            {employeeNameById?.get(row.employeeId) ?? row.employeeId}
                          </td>
                          <td className="px-3 py-2">
                            <Badge variant="outline">{CHANGE_LABELS[row.change ?? ""] ?? row.change ?? "—"}</Badge>
                          </td>
                          <td className="px-3 py-2 text-right tabular-nums">
                            <DeltaValue value={row.grossDelta} />
                          </td>
                          <td className="px-3 py-2 text-right tabular-nums">
                            <DeltaValue value={row.netDelta} />
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              </div>
            )}
          </>
        )}
      </CardContent>
    </Card>
  );
}

function MetricCell({
  label,
  current,
  delta,
  previous,
  format = (value) => inr(value),
}: {
  label: string;
  current: number | null | undefined;
  delta?: number | null;
  previous?: number | null;
  format?: (value: number) => string;
}) {
  const currentValue = current ?? 0;
  return (
    <div className="rounded-lg border p-3">
      <p className="text-xs text-muted-foreground">{label}</p>
      <p className="text-base font-semibold tabular-nums">{format(currentValue)}</p>
      {delta != null ? (
        <p className="mt-0.5 flex items-center gap-1 text-xs text-muted-foreground">
          <DeltaIcon value={delta} />
          <span className="tabular-nums">
            {delta > 0 ? "+" : delta < 0 ? "−" : ""}
            {format(Math.abs(delta))}
          </span>
          {previous != null && <span>vs {format(previous)}</span>}
        </p>
      ) : (
        <p className="mt-0.5 text-xs text-muted-foreground">no earlier run</p>
      )}
    </div>
  );
}

function DeltaIcon({ value }: { value: number }) {
  if (value > 0) return <ArrowUpRight className="h-3.5 w-3.5" aria-hidden="true" />;
  if (value < 0) return <ArrowDownRight className="h-3.5 w-3.5" aria-hidden="true" />;
  return <Minus className="h-3.5 w-3.5" aria-hidden="true" />;
}

function DeltaValue({ value }: { value: number | null }) {
  if (value == null) return <span className="text-muted-foreground">—</span>;
  return (
    <span className="inline-flex items-center gap-1">
      <DeltaIcon value={value} />
      {value > 0 ? "+" : value < 0 ? "−" : ""}
      {inr(Math.abs(value))}
    </span>
  );
}
