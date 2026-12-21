"use client";

// Payroll run cockpit — pre-flight checks panel (issue #106, evolved from the
// Wave R1 validation report).
//
// GET /api/v1/tenant/payroll/runs/{id}/validation-report returns per-employee
// blockers: {employeeId, payslipId, code, severity, message} plus counters.
// Before approval the panel opens by itself for DRAFT/PENDING_APPROVAL runs,
// so blockers are visible before submit/approve instead of after.
//
// Every row offers the shortest fix path we actually have:
//   - missing profile/bank/IFSC/PAN/UAN -> the employee detail page
//   - negative net / zero gross           -> the payslip, or (draft) a
//     recalculation that explicitly allows the negative net
// The report itself carries ids only; names come from the run's payslips.

import { useCallback, useMemo, useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { AlertTriangle, CheckCircle2, ClipboardCheck, ExternalLink, RefreshCw, SlidersHorizontal } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { navigate } from "@/components/layout/router.client";
import type { PayrollValidationIssueDTO, PayrollValidationReportDTO } from "@/modules/payroll/types";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";

interface NormalizedIssue {
  key: string;
  employeeId: string | null;
  employeeLabel: string;
  payslipId: string | null;
  severity: string;
  message: string;
  code: string | null;
}

const PROFILE_CODES = new Set([
  "MISSING_EMPLOYEE_PROFILE",
  "MISSING_UAN",
  "MISSING_BANK_ACCOUNT",
  "MISSING_IFSC",
  "MISSING_PAN",
]);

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
    const employeeId = issue.employeeId?.trim() || null;
    const employeeLabel =
      (employeeId ? employeeNameById?.get(employeeId) : undefined) ||
      employeeId ||
      "Run-level";
    return {
      key: `${issue.employeeId ?? "run"}-${issue.payslipId ?? "none"}-${issue.code ?? "issue"}-${i}`,
      employeeId,
      employeeLabel,
      payslipId: issue.payslipId?.trim() || null,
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
  runStatus,
  autoOpen = false,
  employeeNameById,
  onReviewPayslip,
  onRecalculateConsent,
  onEditLop,
}: {
  runId: string;
  runStatus?: string;
  /** Open (and therefore query) immediately — true for draft/submitted runs. */
  autoOpen?: boolean;
  employeeNameById?: ReadonlyMap<string, string>;
  onReviewPayslip?: (payslipId: string) => void;
  /** Draft runs only: recalculate with `allowNegativeNet` after consent. */
  onRecalculateConsent?: () => void;
  /** Draft runs only: open the bulk LOP editor. */
  onEditLop?: () => void;
}) {
  const [open, setOpen] = useState(autoOpen);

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

  const fixFor = (issue: NormalizedIssue): { label: string; onClick: () => void } | null => {
    if (issue.code && PROFILE_CODES.has(issue.code) && issue.employeeId) {
      return {
        label: "Fix employee",
        onClick: () => navigate(`/app/employees/${issue.employeeId}`),
      };
    }
    if (issue.code === "NEGATIVE_NET") {
      if (runStatus === "DRAFT" && onRecalculateConsent) {
        return { label: "Allow & recalculate", onClick: onRecalculateConsent };
      }
      if (issue.payslipId && onReviewPayslip) {
        return { label: "View payslip", onClick: () => onReviewPayslip(issue.payslipId as string) };
      }
    }
    if (issue.code === "ZERO_GROSS") {
      if (issue.payslipId && onReviewPayslip) {
        return { label: "View payslip", onClick: () => onReviewPayslip(issue.payslipId as string) };
      }
      if (issue.employeeId) {
        return { label: "Open employee", onClick: () => navigate(`/app/employees/${issue.employeeId}`) };
      }
    }
    if (issue.employeeId && !issue.payslipId) {
      return { label: "Open employee", onClick: () => navigate(`/app/employees/${issue.employeeId}`) };
    }
    return null;
  };

  return (
    <Card className="overflow-hidden rounded-2xl shadow-xs">
      <CardHeader className="flex flex-row flex-wrap items-center justify-between space-y-0 pb-3">
        <CardTitle as="h3" className="flex items-center gap-2 text-sm font-semibold">
          <ClipboardCheck className="h-4 w-4 text-primary-strong" />
          Pre-flight checks
          {open && !isLoading && !isError && (
            <span className="text-xs font-normal text-muted-foreground">
              {issues.length === 0
                ? "all clear"
                : `${issues.length} blocker${issues.length === 1 ? "" : "s"}`}
              {errorCount > 0 && <> · {errorCount} error{errorCount === 1 ? "" : "s"}</>}
              {warningCount > 0 && <> · {warningCount} warning{warningCount === 1 ? "" : "s"}</>}
            </span>
          )}
        </CardTitle>
        <div className="flex flex-wrap items-center gap-2">
          {open && runStatus === "DRAFT" && onEditLop && (
            <Button variant="outline" size="sm" onClick={onEditLop}>
              <SlidersHorizontal className="mr-1.5 h-3.5 w-3.5" /> Bulk LOP
            </Button>
          )}
          {open ? (
            <Button variant="outline" size="sm" onClick={handleRetry} disabled={isFetching}>
              <RefreshCw className={`mr-1.5 h-3.5 w-3.5 ${isFetching ? "animate-spin" : ""}`} /> Refresh
            </Button>
          ) : (
            <Button variant="outline" size="sm" onClick={() => setOpen(true)}>
              <ClipboardCheck className="mr-1.5 h-3.5 w-3.5" /> Run checks
            </Button>
          )}
        </div>
      </CardHeader>
      {open && (
        <CardContent>
          {isLoading ? (
            <div className="h-24 animate-pulse rounded-lg border bg-muted/30" />
          ) : isError ? (
            <InlineErrorMessage message="Couldn't load the pre-flight checks for this run." error={error} onRetry={handleRetry} />
          ) : issues.length === 0 ? (
            <div className="flex items-center gap-2.5 rounded-lg border border-success/25 bg-success-subtle p-4 text-sm text-success dark:border-success/25 dark:bg-success-subtle dark:text-success">
              <CheckCircle2 className="h-4 w-4 shrink-0" />
              <p>No blockers — checks passed for this run.</p>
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
                    {employeeIssues.map((issue) => {
                      const fix = fixFor(issue);
                      return (
                        <li key={issue.key} className="flex flex-wrap items-start gap-2.5 px-3 py-3 text-sm">
                          {severityBadge(issue.severity)}
                          <span className="min-w-0 flex-1 leading-5">{issue.message}</span>
                          {issue.code && <span className="text-xs text-muted-foreground">{issue.code}</span>}
                          {fix && (
                            <Button variant="outline" size="sm" className="h-7" onClick={fix.onClick}>
                              <ExternalLink className="mr-1 h-3 w-3" /> {fix.label}
                            </Button>
                          )}
                        </li>
                      );
                    })}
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
