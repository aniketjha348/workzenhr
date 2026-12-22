"use client";

// Employee detail — job & salary tab section.
// Split from EmployeeDetailPage.tsx (behavior-preserving).
import { Lock, TrendingUp } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { TabsContent } from "@/components/ui/tabs";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import { navigate } from "@/components/layout/router.client";
import { RevealValue } from "@/components/shared/RevealValue";
import { fmtDate, inr } from "@/shared/utils/format";
import { DefRow, StructureRow } from "./EmployeeDetailBits";
import type { EmployeeDTO } from "@/modules/employees/types";
import type { SalaryStructureDTO } from "@/modules/payroll/types";
import type { EmployeeDetailDTO } from "./employee-detail-types";

// Tier A: neither column set captures anything from the component — the
// salary renders use only fmtDate/inr and the document renders only
// statusLabel/fmtDate/formatBytes plus the module `api`/`toast` imports.
// The salary table's permission gate (`canReadSalary`) lives outside the
// DataTable, so a module const cannot strand gated columns.
const SALARY_REVISION_COLUMNS: Column<SalaryStructureDTO>[] = [
  { key: "effectiveFrom", header: "Effective from", render: (s) => fmtDate(s.effectiveFrom) },
  { key: "basic", header: "Basic", render: (s) => <span className="tabular-nums">{inr(s.basicMonthly)}</span>, className: "text-right" },
  { key: "hra", header: "HRA", render: (s) => <span className="tabular-nums">{inr(s.hraMonthly)}</span>, className: "text-right" },
  { key: "allowances", header: "Allowances", render: (s) => <span className="tabular-nums">{inr(s.otherAllowancesMonthly)}</span>, className: "text-right" },
  { key: "note", header: "Note", render: (s) => s.note ?? "—" },
];

const salaryRevisionRowKey = (s: SalaryStructureDTO) => s.id;

export function JobTab({
  employee, department, designation, manager, salaryStructures,
  canReadSalary, canProcessPayroll, onNewRevision,
}: {
  employee: EmployeeDTO;
  department: EmployeeDetailDTO["department"];
  designation: EmployeeDetailDTO["designation"];
  manager: EmployeeDetailDTO["manager"];
  salaryStructures: SalaryStructureDTO[];
  canReadSalary: boolean;
  canProcessPayroll: boolean;
  onNewRevision: () => void;
}) {
  return (
    <TabsContent value="job" className="mt-4 space-y-4">
      <div className="grid gap-4 md:grid-cols-2">
        <Card className="shadow-xs">
          <CardHeader className="pb-2"><CardTitle as="h3" className="text-sm font-medium">Organization</CardTitle></CardHeader>
          <CardContent className="pt-0">
            <dl>
              <DefRow label="Department">
                {department ? (
                  <button type="button" onClick={() => navigate("/app/organization")} className="font-medium text-primary-strong hover:underline">
                    {department.name}
                  </button>
                ) : "—"}
              </DefRow>
              <DefRow label="Designation">{designation?.title ?? "—"}</DefRow>
              <DefRow label="Reporting manager">
                {manager ? (
                  <button type="button" onClick={() => navigate(`/app/employees/${employee.managerId}`)} className="font-medium text-primary-strong hover:underline">
                    {manager.name}
                  </button>
                ) : "—"}
              </DefRow>
              <DefRow label="Work location">{employee.workLocation ?? "—"}</DefRow>
            </dl>
          </CardContent>
        </Card>

        {canReadSalary ? (
          <Card className="shadow-xs">
            <CardHeader className="flex flex-row items-center justify-between space-y-0 pb-2">
              <CardTitle as="h3" className="text-sm font-medium">Salary</CardTitle>
              {canProcessPayroll && (
                <Button size="sm" variant="outline" onClick={() => onNewRevision()}>
                  <TrendingUp className="mr-1.5 h-3.5 w-3.5" /> New revision
                </Button>
              )}
            </CardHeader>
            <CardContent className="space-y-3 pt-0">
              <div>
                <p className="text-2xs font-semibold uppercase tracking-wider text-muted-foreground">Monthly salary (CTC basis)</p>
                <p className="mt-0.5 font-display text-2xl font-semibold tracking-tight tabular-nums text-foreground">{employee.salaryMonthly != null ? inr(employee.salaryMonthly) : "Not set"}</p>
              </div>
              {salaryStructures[0] ? (
                <div className="overflow-x-auto rounded-lg border border-border/80">
                  <table className="w-full text-sm">
                    <tbody className="divide-y divide-border/60">
                      <StructureRow label="Basic" value={salaryStructures[0].basicMonthly} />
                      <StructureRow label="HRA" value={salaryStructures[0].hraMonthly} />
                      <StructureRow label="Other allowances" value={salaryStructures[0].otherAllowancesMonthly} />
                      {salaryStructures[0].variablePayMonthly > 0 && (
                        <StructureRow label="Variable pay" value={salaryStructures[0].variablePayMonthly} />
                      )}
                      <tr className="border-t border-border bg-muted/35">
                        <td className="px-3 py-2 font-semibold text-foreground">Monthly gross</td>
                        <td className="px-3 py-2 text-right font-semibold tabular-nums text-foreground">
                          {inr(
                            salaryStructures[0].basicMonthly +
                              salaryStructures[0].hraMonthly +
                              salaryStructures[0].otherAllowancesMonthly +
                              salaryStructures[0].variablePayMonthly
                          )}
                        </td>
                      </tr>
                    </tbody>
                  </table>
                  <p className="border-t border-border/80 bg-surface-sunken/60 px-3 py-2 text-xs text-muted-foreground">
                    Effective from {fmtDate(salaryStructures[0].effectiveFrom)}
                  </p>
                </div>
              ) : (
                <p className="rounded-lg border border-dashed px-3 py-6 text-center text-sm text-muted-foreground">
                  No salary structure recorded yet.
                </p>
              )}
            </CardContent>
          </Card>
        ) : (
          <Card className="p-0 shadow-xs">
            <CardContent className="flex flex-col items-center justify-center gap-2 py-10 text-center">
              <div className="flex h-10 w-10 items-center justify-center rounded-full bg-muted">
                <Lock className="h-4 w-4 text-muted-foreground" />
              </div>
              <p className="text-sm font-medium">Salary details are restricted</p>
              <p className="max-w-xs text-xs text-muted-foreground">
                Your role does not include salary permission, so compensation data is hidden for this employee.
              </p>
            </CardContent>
          </Card>
        )}
      </div>

      {canReadSalary && (
        <Card className="shadow-xs">
          <CardHeader className="pb-2">
            <CardTitle as="h3" className="text-sm font-medium">Bank &amp; statutory details</CardTitle>
          </CardHeader>
          <CardContent className="pt-0">
            {/* Salary-gated data: each value stays masked until revealed,
                so a shoulder-surfer never sees the full number by default. */}
            <dl className="grid gap-x-8 sm:grid-cols-2">
              <DefRow label="Bank">{employee.bankName ?? "—"}</DefRow>
              <DefRow label="Account number">
                <RevealValue value={employee.bankAccountNumber} label="bank account number" />
              </DefRow>
              <DefRow label="IFSC">{employee.ifscCode ?? "—"}</DefRow>
              <DefRow label="PAN">
                <RevealValue value={employee.pan} label="PAN" />
              </DefRow>
              <DefRow label="UAN">
                <RevealValue value={employee.uan} label="UAN" />
              </DefRow>
              <DefRow label="PF number">
                <RevealValue value={employee.pfNumber} label="PF number" />
              </DefRow>
              <DefRow label="ESI number">
                <RevealValue value={employee.esiNumber} label="ESI number" />
              </DefRow>
            </dl>
            <p className="mt-2 text-xs text-muted-foreground">
              Full numbers are shown only to roles with salary permission, and each value is masked until revealed.
            </p>
          </CardContent>
        </Card>
      )}

      {canReadSalary && (
        <Card className="shadow-xs">
          <CardHeader className="pb-2"><CardTitle as="h3" className="text-sm font-medium">Revision history</CardTitle></CardHeader>
          <CardContent className="pt-0">
            <DataTable
              compact
              columns={SALARY_REVISION_COLUMNS}
              rows={salaryStructures}
              rowKey={salaryRevisionRowKey}
              emptyTitle="No salary revisions"
              emptyDescription="Salary structures appear here once payroll adds them."
            />
          </CardContent>
        </Card>
      )}
    </TabsContent>
  );
}
