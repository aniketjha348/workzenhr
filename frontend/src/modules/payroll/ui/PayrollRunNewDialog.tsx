"use client";

// Payroll runs - new run dialog. Split from PayrollRuns.tsx
// (behavior-preserving). Slice F10: optional pay-group scoping and run
// type threaded into the create payload. The pay-group list is fetched
// with the shared ["payroll","pay-groups"] key and fails soft — if the
// R1 endpoints are not live yet (or none exist), the select shows only
// "All employees" and creation is unaffected.
// Slice F19: FINAL_SETTLEMENT runs additionally offer manual settlement
// lines (CSV import via the V6 transform endpoint, or manual adds — see
// SettlementManualLinesEditor); the lines are attached to the create
// payload only for that run type and are never sent otherwise.
import { useMemo, useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { FormDialog } from "@/components/shared/FormDialog";
import { Label } from "@/components/ui/label";
import {
  Select, SelectContent, SelectItem, SelectTrigger, SelectValue,
} from "@/components/ui/select";
import { PAYROLL_RUN_TYPE_LABELS, type ManualSettlementLineDTO, type PayrollRunType } from "@/modules/payroll/types";
import { MONTH_NAMES } from "@/shared/utils/date-utils";
import { LopInputs, toLopMap, type LopEntry } from "./PayrollLopInputs";
import { SettlementManualLinesEditor } from "./SettlementManualLinesEditor";
import { isPayGroupActive, loadPayGroups, PAY_GROUPS_QUERY_KEY } from "./PayGroupsTab";

const ALL_EMPLOYEES = "all";

/** Run kinds offered in creation — all four are accepted by the backend
 *  create DTO (`PayrollRunCreateRequest.runType`, R1). */
export const RUN_TYPE_OPTIONS: PayrollRunType[] = ["REGULAR", "OFF_CYCLE", "BONUS", "FINAL_SETTLEMENT"];

export function NewRunDialog({
  open,
  onOpenChange,
  loading,
  onCreate,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  loading: boolean;
  onCreate: (month: number, year: number, employeeLopDays?: Record<string, number>, payGroupId?: string, runType?: PayrollRunType, manualSettlementLines?: ManualSettlementLineDTO[]) => void;
}) {
  const now = new Date();
  const [month, setMonth] = useState(String(now.getMonth() + 1));
  const [year, setYear] = useState(String(now.getFullYear()));
  const years = [now.getFullYear() - 1, now.getFullYear(), now.getFullYear() + 1];
  const [lopEntries, setLopEntries] = useState<LopEntry[]>([]);
  const [payGroupId, setPayGroupId] = useState<string>(ALL_EMPLOYEES);
  const [runType, setRunType] = useState<PayrollRunType>("REGULAR");
  // Slice F19: attached manual settlement lines (FINAL_SETTLEMENT only —
  // the section is hidden for other run types and nothing is sent then).
  const [manualSettlementLines, setManualSettlementLines] = useState<ManualSettlementLineDTO[]>([]);

  // Dirty baseline: snapshot of the fields as they stand when the dialog
  // opens (values deliberately persist across opens — only edits made
  // during this session prompt for discard confirmation).
  const [baseline, setBaseline] = useState("");
  const seedKey = open ? "open" : null;
  const [seeded, setSeeded] = useState<string | null>(null);
  if (seedKey !== seeded) {
    setSeeded(seedKey);
    if (seedKey !== null) {
      setBaseline(JSON.stringify({ month, year, lopEntries, payGroupId, runType, manualSettlementLines }));
    }
  }
  const dirty =
    baseline !== "" &&
    JSON.stringify({ month, year, lopEntries, payGroupId, runType, manualSettlementLines }) !== baseline;

  const { data: payGroupsPayload, isError: payGroupsError } = useQuery({
    queryKey: PAY_GROUPS_QUERY_KEY,
    queryFn: loadPayGroups,
    enabled: open,
    retry: false,
  });
  const payGroups = useMemo(
    () => (payGroupsPayload ?? []).filter(isPayGroupActive),
    [payGroupsPayload],
  );

  return (
    <FormDialog
      open={open}
      onOpenChange={onOpenChange}
      title="New payroll run"
      description="Creates a draft with payslips computed from the active rule version. Duplicate periods are rejected."
      maxWidth={runType === "FINAL_SETTLEMENT" ? "2xl" : "md"}
      className={runType === "FINAL_SETTLEMENT" ? "max-h-[90vh] overflow-y-auto" : undefined}
      dirty={dirty}
      submitting={loading}
      footer={null}
      onSubmit={() => {
        if (!loading) {
          onCreate(
            Number(month),
            Number(year),
            toLopMap(lopEntries),
            payGroupId === ALL_EMPLOYEES ? undefined : payGroupId,
            runType,
            runType === "FINAL_SETTLEMENT" && manualSettlementLines.length > 0
              ? manualSettlementLines
              : undefined,
          );
        }
      }}
    >
        <div className="grid grid-cols-2 gap-4">
          <div className="space-y-1.5">
            <Label id="payroll-run-month-label">Month</Label>
            <Select value={month} onValueChange={setMonth}>
              <SelectTrigger id="payroll-run-month" aria-labelledby="payroll-run-month-label" className="w-full">
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                {MONTH_NAMES.map((m, i) => (
                  <SelectItem key={m} value={String(i + 1)}>{m}</SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>
          <div className="space-y-1.5">
            <Label id="payroll-run-year-label">Year</Label>
            <Select value={year} onValueChange={setYear}>
              <SelectTrigger id="payroll-run-year" aria-labelledby="payroll-run-year-label" className="w-full">
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                {years.map((y) => (
                  <SelectItem key={y} value={String(y)}>{y}</SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>
        </div>
        <div className="grid grid-cols-2 gap-4">
          <div className="space-y-1.5">
            <Label id="payroll-run-group-label">Pay group</Label>
            <Select value={payGroupId} onValueChange={setPayGroupId} disabled={payGroupsError}>
              <SelectTrigger id="payroll-run-group" aria-labelledby="payroll-run-group-label" className="w-full">
                <SelectValue placeholder={payGroupsError ? "Pay groups unavailable" : undefined} />
              </SelectTrigger>
              <SelectContent>
                <SelectItem value={ALL_EMPLOYEES}>All employees</SelectItem>
                {payGroups.map((g) => (
                  <SelectItem key={g.id} value={g.id}>{g.name}</SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>
          <div className="space-y-1.5">
            <Label id="payroll-run-type-label">Run type</Label>
            <Select value={runType} onValueChange={(v) => setRunType(v as PayrollRunType)}>
              <SelectTrigger id="payroll-run-type" aria-labelledby="payroll-run-type-label" className="w-full">
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                {RUN_TYPE_OPTIONS.map((t) => (
                  <SelectItem key={t} value={t}>{PAYROLL_RUN_TYPE_LABELS[t] ?? t}</SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>
        </div>
        {runType === "FINAL_SETTLEMENT" && (
          <SettlementManualLinesEditor lines={manualSettlementLines} onChange={setManualSettlementLines} />
        )}
        <LopInputs entries={lopEntries} onChange={setLopEntries} />
        <FormDialog.Footer>
          <FormDialog.Cancel />
          <FormDialog.Submit>Create draft run</FormDialog.Submit>
        </FormDialog.Footer>
    </FormDialog>
  );
}
