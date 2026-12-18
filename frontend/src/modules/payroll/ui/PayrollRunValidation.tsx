"use client";

// Payroll run detail — validation report panel (slice F10).
// GET /api/v1/tenant/payroll/runs/{id}/validation-report (slice R1,
// `PayrollRunValidationReportResponse`): `errors`/`warnings` lists of
// {employeeId, payslipId, code, severity, message} plus server counters.
// The query is enabled once the panel is opened; the run detail's
// recalculate action invalidates ["payroll"] (and this key explicitly),
// so an open panel refreshes after a recalculation. Employee ids are
// resolved to names via the optional name map built from the run's
// payslips (the report itself carries ids only).

import { useCallback, useMemo, useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { AlertTriangle, CheckCircle2, ClipboardCheck, RefreshCw } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import type { PayrollValidationIssueDTO, PayrollValidationReportDTO } from "@/modules/payroll/types";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";

interface NormalizedIssue {
  key: string;
  employeeLabel: string;
  severity: string;
  message: string;
  code: string | null;
}

function normalizeIssues(
  payload: PayrollValidationReportDTO | undefined,
  employeeNameById?: ReadonlyMap<string, string>,
): NormalizedIssue[] {
  if (!payload) return [];
  const errors = payload.errors ?? [];
  const warnings = payload.warnings ?? [];
  const tagged: { issue: PayrollValidationIssueDTO; fallbackSeverity: string }[] = [
    ...errors.map((issue) => ({ issue, fallbackSeverity: "ERROR" })),
    ...warnings.map((issue) => ({ issue, fallbackSeverity: "WARNING" })),
  ];
  return tagged.map(({ issue, fallbackSeverity }, i) => {
    const employeeLabel =
      (issue.employeeId ? employeeNameById?.get(issue.employeeId) : undefined) ||
      issue.employeeId?.trim() ||
      "Run-level";
    return {
      key: `${issue.employeeId ?? "run"}-${issue.payslipId ?? "none"}-${issue.code ?? "issue"}-${i}`,
      employeeLabel,
      severity: (issue.severity?.trim() || fallbackSeverity).toUpperCase(),
      message: issue.message?.trim() || issue.code?.trim() || "Validation issue",
      code: issue.code?.trim() || null,
    };
  });
}

function severityBadge(severity: string) {
  if (severity === "ERROR" || severity === "CRITICAL" || severity === "HIGH") {
    return (
      <Badge variant="outline" className="bg-danger-subtle text-danger dark:bg-danger-subtle dark:text-danger">
        {severity}
      </Badge>
    );
  }
  if (severity === "WARNING" || severity === "WARN" || severity === "MEDIUM") {
    return (
      <Badge variant="outline" className="bg-warning-subtle text-warning dark:bg-warning-subtle dark:text-warning">
        {severity}
      </Badge>
    );
  }
  return <Badge variant="outline">{severity}</Badge>;
}

export function RunValidationPanel({
  runId,
  employeeNameById,
}: {
  runId: string;
  employeeNameById?: ReadonlyMap<string, string>;
}) {
  const [open, setOpen] = useState(false);

  const { data, error, isLoading, isError, refetch, isFetching } = useQuery({
    queryKey: ["payroll", "run", runId, "validation-report"],
    queryFn: () => api.get<PayrollValidationReportDTO>(`/api/v1/tenant/payroll/runs/${runId}/validation-report`),
    enabled: open,
    retry: false,
  });

  const issues = useMemo(() => normalizeIssues(data, employeeNameById), [data, employeeNameById]);
  const grouped = useMemo(() => {
    const groups = new Map<string, NormalizedIssue[]>();
    for (const issue of issues) {
      const list = groups.get(issue.employeeLabel);
      if (list) list.push(issue);
      else groups.set(issue.employeeLabel, [issue]);
    }
    return [...groups.entries()];
  }, [issues]);
  const errorCount = data?.errorCount ?? issues.filter((i) => ["ERROR", "CRITICAL", "HIGH"].includes(i.severity)).length;
  const warningCount = data?.warningCount ?? issues.filter((i) => ["WARNING", "WARN", "MEDIUM"].includes(i.severity)).length;

  const handleRetry = useCallback(() => {
    void refetch();
  }, [refetch]);

  return (
    <Card className="overflow-hidden rounded-2xl shadow-xs">
      <CardHeader className="flex flex-row flex-wrap items-center justify-between space-y-0 pb-3">
        <CardTitle className="flex items-center gap-2 text-sm font-semibold">
          <ClipboardCheck className="h-4 w-4 text-primary" />
          Validation report
          {open && !isLoading && !isError && issues.length > 0 && (
            <span className="text-xs font-normal text-muted-foreground">
              {issues.length} issue{issues.length === 1 ? "" : "s"}
              {errorCount > 0 && <> · {errorCount} error{errorCount === 1 ? "" : "s"}</>}
              {warningCount > 0 && <> · {warningCount} warning{warningCount === 1 ? "" : "s"}</>}
            </span>
          )}
        </CardTitle>
        {open ? (
          <Button variant="outline" size="sm" onClick={handleRetry} disabled={isFetching}>
            <RefreshCw className={`mr-1.5 h-3.5 w-3.5 ${isFetching ? "animate-spin" : ""}`} /> Refresh
          </Button>
        ) : (
          <Button variant="outline" size="sm" onClick={() => setOpen(true)}>
            <ClipboardCheck className="mr-1.5 h-3.5 w-3.5" /> Run validation
          </Button>
        )}
      </CardHeader>
      {open && (
        <CardContent>
          {isLoading ? (
            <div className="h-24 animate-pulse rounded-lg border bg-muted/30" />
          ) : isError ? (
            <InlineErrorMessage message="Couldn't load the validation report for this run." error={error} onRetry={handleRetry} />
          ) : issues.length === 0 ? (
            <div className="flex items-center gap-2.5 rounded-lg border border-success/25 bg-success-subtle p-4 text-sm text-success dark:border-success/25 dark:bg-success-subtle dark:text-success">
              <CheckCircle2 className="h-4 w-4 shrink-0" />
              <p>No issues — validation passed for this run.</p>
            </div>
          ) : (
            <div className="space-y-4">
              {grouped.map(([employeeLabel, employeeIssues]) => (
                <div key={employeeLabel}>
                  <p className="flex items-center gap-1.5 text-xs font-semibold uppercase tracking-wide text-muted-foreground">
                    <AlertTriangle className="h-3.5 w-3.5" />
                    {employeeLabel}
                  </p>
                  <ul className="mt-2 divide-y rounded-lg border bg-card">
                    {employeeIssues.map((issue) => (
                      <li key={issue.key} className="flex flex-wrap items-start gap-2.5 px-3 py-3 text-sm">
                        {severityBadge(issue.severity)}
                        <span className="min-w-0 flex-1 leading-5">{issue.message}</span>
                        {issue.code && <span className="text-xs text-muted-foreground">{issue.code}</span>}
                      </li>
                    ))}
                  </ul>
                </div>
              ))}
            </div>
          )}
        </CardContent>
      )}
    </Card>
  );
}
