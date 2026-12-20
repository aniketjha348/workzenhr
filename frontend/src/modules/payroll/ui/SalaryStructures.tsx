"use client";

// Payroll — "Structures" tab (payroll:read_all). Pick an employee to see
// their salary structure history and add a new revision (history is
// immutable — each revision is a new row).

import { useCallback, useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Plus, Search } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { useEmployeeOptions } from "@/modules/employees/ui/use-employee-options";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import type { EmployeeOptionDTO } from "@/modules/employees/types";
import type { SalaryStructureDTO, SalaryTemplateDTO } from "@/modules/payroll/types";
import { normalizeFbpList } from "./fbp-helpers";
import { SALARY_TEMPLATES_QUERY_KEY } from "./SalaryTemplatesTab";
import { fmtDate, inr } from "@/shared/utils/format";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import { EmptyState } from "@/components/shared/EmptyState";
import { FormDialog } from "@/components/shared/FormDialog";
import { FormWizard, type FormWizardStep } from "@/components/shared/FormWizard";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select, SelectContent, SelectItem, SelectTrigger, SelectValue,
} from "@/components/ui/select";
import { todayStr } from "@/shared/utils/format";

const EMPTY_STRUCTURE_ROWS: SalaryStructureDTO[] = [];
const EMPTY_TEMPLATES: SalaryTemplateDTO[] = [];
const salaryStructureRowKey = (s: SalaryStructureDTO) => s.id;

export function StructuresTab() {
  const qc = useQueryClient();
  const permissions = usePermissions();
  const canProcess = hasPerm(permissions, "payroll:process");
  const [employeeId, setEmployeeId] = useState("");
  const [employeeSearch, setEmployeeSearch] = useState("");
  const [dialogOpen, setDialogOpen] = useState(false);

  const { data: employees, isError: employeesError, refetch: refetchEmployees } = useEmployeeOptions();

  const { data, isLoading, isError, refetch } = useQuery({
    queryKey: ["payroll", "structures", employeeId],
    // Backend returns ApiResponse<List<...>> — unwrapped to a bare array.
    queryFn: async () =>
      normalizeFbpList<SalaryStructureDTO>(
        await api.get<unknown>(`/api/v1/tenant/payroll/structures?employeeId=${employeeId}`),
      ),
    enabled: !!employeeId,
  });
  const rows = useMemo(() => data ?? EMPTY_STRUCTURE_ROWS, [data]);
  const handleRetry = useCallback(() => {
    void refetch();
  }, [refetch]);

  // Salary templates (Payroll → Salary templates tab share this cache):
  // the revision dialog can link the structure to one, or leave it empty
  // to use the tenant default at pay-run time.
  const { data: templatesData } = useQuery({
    queryKey: SALARY_TEMPLATES_QUERY_KEY,
    queryFn: async () =>
      normalizeFbpList<SalaryTemplateDTO>(
        await api.get<unknown>("/api/v1/tenant/payroll/salary-templates"),
      ),
    staleTime: 60_000,
  });
  const templates = useMemo(() => templatesData ?? EMPTY_TEMPLATES, [templatesData]);

  const create = useMutation({
    mutationFn: (form: StructureForm) =>
      api.post("/api/v1/tenant/payroll/structures", {
        employeeId: form.employeeId,
        basicMonthly: Number(form.basic),
        hraMonthly: Number(form.hra),
        otherAllowancesMonthly: Number(form.allowances),
        variablePayMonthly: Number(form.variable),
        effectiveFrom: form.effectiveFrom,
        note: form.note.trim() || undefined,
        templateId: form.templateId || undefined,
        ctcMonthly: form.ctcMonthly.trim() === "" ? undefined : Number(form.ctcMonthly),
      }),
    onSuccess: () => {
      toast.success("New salary revision recorded.");
      setDialogOpen(false);
      qc.invalidateQueries({ queryKey: ["payroll", "structures"] });
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const columns = useMemo<Column<SalaryStructureDTO>[]>(() => [
    { key: "effectiveFrom", header: "Effective from", render: (s) => <span className="font-medium">{fmtDate(s.effectiveFrom)}</span> },
    { key: "basic", header: "Basic", render: (s) => inr(s.basicMonthly) },
    { key: "hra", header: "HRA", render: (s) => inr(s.hraMonthly) },
    { key: "allowances", header: "Allowances", render: (s) => inr(s.otherAllowancesMonthly) },
    { key: "variable", header: "Variable", render: (s) => inr(s.variablePayMonthly) },
    {
      key: "total",
      header: "Total (monthly)",
      render: (s) => <span className="font-semibold tabular-nums">{inr(s.basicMonthly + s.hraMonthly + s.otherAllowancesMonthly + s.variablePayMonthly)}</span>,
    },
    {
      key: "template",
      header: "Template",
      render: (s) => (
        <span className="text-muted-foreground">
          {(s.templateId && templates.find((t) => t.id === s.templateId)?.name) ||
            "Tenant default / legacy"}
        </span>
      ),
    },
    { key: "note", header: "Note", render: (s) => <span className="text-muted-foreground">{s.note ?? "—"}</span> },
    { key: "createdAt", header: "Recorded", render: (s) => <span className="text-muted-foreground">{fmtDate(s.createdAt.slice(0, 10))}</span> },
  ], [templates]);

  const allEmployeeOptions = useMemo(
    () =>
      (employees ?? []).map((e) => ({
        value: e.id,
        label: `${e.name} (${e.employeeCode})`,
      })),
    [employees],
  );
  const employeeOptions = useMemo(() => {
    const query = employeeSearch.trim().toLowerCase();
    if (!query) return allEmployeeOptions;
    return allEmployeeOptions.filter(
      (o) => o.label.toLowerCase().includes(query) || o.value === employeeId,
    );
  }, [allEmployeeOptions, employeeSearch, employeeId]);
  const selectedName = allEmployeeOptions.find((o) => o.value === employeeId)?.label;

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div className="min-w-0 flex-1 space-y-1.5 sm:max-w-md">
          <Label htmlFor="structure-employee-search" className="text-xs font-medium text-muted-foreground">
            Employee
          </Label>
          <div className="relative">
            <Search
              className="pointer-events-none absolute left-2.5 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-muted-foreground"
              aria-hidden="true"
            />
            <Input
              id="structure-employee-search"
              type="search"
              value={employeeSearch}
              onChange={(e) => setEmployeeSearch(e.target.value)}
              placeholder="Search by name or code…"
              aria-label="Search employees"
              className="pl-8"
              disabled={employeesError}
            />
          </div>
          <Select value={employeeId} onValueChange={setEmployeeId} disabled={employeesError}>
            <SelectTrigger className="h-9 w-full bg-card" aria-label="Pick an employee">
              <SelectValue placeholder={employeesError ? "Employees unavailable" : "Pick an employee"} />
            </SelectTrigger>
            <SelectContent>
              {employeeOptions.map((o) => (
                <SelectItem key={o.value} value={o.value}>{o.label}</SelectItem>
              ))}
            </SelectContent>
          </Select>
          {employeeSearch.trim() !== "" && employeeOptions.length === 0 && !employeesError && (
            <p className="text-xs text-muted-foreground">
              No employees match &ldquo;{employeeSearch.trim()}&rdquo;.
            </p>
          )}
          {employeesError && (
            <p role="alert" className="text-xs text-destructive">
              Couldn&apos;t load employees.{" "}
              <button type="button" className="underline" onClick={() => void refetchEmployees()}>
                Try again
              </button>
            </p>
          )}
        </div>
        <div className="space-y-1.5">
          <Button disabled={!employeeId || !canProcess} onClick={() => setDialogOpen(true)}>
            <Plus className="mr-1.5 h-4 w-4" /> New revision
          </Button>
          {!canProcess && (
            <p className="text-xs text-muted-foreground">
              Adding a revision needs the payroll:process permission.
            </p>
          )}
        </div>
      </div>

      {!employeeId ? (
        <EmptyState
          title="Pick an employee"
          description="Select an employee to view their salary structure history and record a new revision."
        />
      ) : (
        <DataTable
          columns={columns}
          rows={rows}
          loading={isLoading}
          error={isError}
          onRetry={handleRetry}
          rowKey={salaryStructureRowKey}
          compact
          emptyTitle="No salary structure on record"
          emptyDescription="Add the first revision — payroll skips employees without an effective structure."
          emptyAction={
            canProcess ? (
              <Button size="sm" onClick={() => setDialogOpen(true)}>
                <Plus className="mr-1.5 h-4 w-4" aria-hidden="true" /> Add first revision
              </Button>
            ) : undefined
          }
        />
      )}

      <StructureDialog
        open={dialogOpen}
        onOpenChange={setDialogOpen}
        employees={employeeOptions}
        templates={templates}
        defaultEmployeeId={employeeId}
        defaultEmployeeLabel={selectedName}
        loading={create.isPending}
        onSave={(form) => create.mutate(form)}
      />
    </div>
  );
}

interface StructureForm {
  employeeId: string;
  basic: string;
  hra: string;
  allowances: string;
  variable: string;
  effectiveFrom: string;
  note: string;
  templateId: string;
  ctcMonthly: string;
}

function StructureDialog({
  open,
  onOpenChange,
  employees,
  templates,
  defaultEmployeeId,
  defaultEmployeeLabel,
  loading,
  onSave,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  employees: { value: string; label: string }[];
  templates: SalaryTemplateDTO[];
  defaultEmployeeId: string;
  defaultEmployeeLabel?: string;
  loading: boolean;
  onSave: (form: StructureForm) => void;
}) {
  const [form, setForm] = useState<StructureForm>({
    employeeId: "",
    basic: "",
    hra: "",
    allowances: "0",
    variable: "0",
    effectiveFrom: todayStr(),
    note: "",
    templateId: "",
    ctcMonthly: "",
  });

  // Reset on open (guarded render-phase re-seed).
  const seedKey = open ? defaultEmployeeId || "new" : null;
  const [seeded, setSeeded] = useState<string | null>(null);
  const [step, setStep] = useState(0);
  const [stepError, setStepError] = useState<string | null>(null);
  // Dirty baseline for the discard guard: the form as seeded on open.
  const [baseline, setBaseline] = useState("");
  if (seedKey !== seeded) {
    setSeeded(seedKey);
    setStep(0);
    setStepError(null);
    if (seedKey !== null) {
      const next: StructureForm = {
        employeeId: defaultEmployeeId,
        basic: "",
        hra: "",
        allowances: "0",
        variable: "0",
        effectiveFrom: todayStr(),
        note: "",
        templateId: "",
        ctcMonthly: "",
      };
      setForm(next);
      setBaseline(JSON.stringify(next));
    }
  }
  const dirty = baseline !== "" && JSON.stringify(form) !== baseline;

  const monthly = (Number(form.basic) || 0) + (Number(form.hra) || 0) + (Number(form.allowances) || 0) + (Number(form.variable) || 0);
  const ctcOk =
    form.ctcMonthly.trim() === "" ||
    (Number.isFinite(Number(form.ctcMonthly)) && Number(form.ctcMonthly) > 0);
  const effectiveOk = /^\d{4}-\d{2}-\d{2}$/.test(form.effectiveFrom);
  const valid = !!form.employeeId && Number(form.basic) > 0 && effectiveOk && ctcOk;

  // Enter / implicit form submission follows the wizard: advance while the
  // current step is valid, write only on the last step (employee-add pattern).
  function submit() {
    if (step === 0) {
      if (Number(form.basic) > 0 && ctcOk) {
        setStepError(null);
        setStep(1);
      } else {
        setStepError(Number(form.basic) <= 0
          ? "Enter the monthly basic pay to continue."
          : "Monthly CTC must be a positive number when set.");
      }
      return;
    }
    if (valid) {
      onSave(form);
    } else {
      setStepError(effectiveOk ? "Complete the revision details." : "Pick a valid effective date.");
    }
  }
  const templateLabel =
    (form.templateId && templates.find((t) => t.id === form.templateId)?.name) ||
    "Tenant default / legacy 4-bucket";

  // Two-step wizard (issue #107, same FormWizard pattern as the employee add):
  // the numbers first, then when it applies + a review before the write.
  const steps: FormWizardStep[] = [
    {
      id: "pay",
      title: "Pay",
      content: (
        <div className="space-y-4">
          {stepError && (
            <p role="alert" className="text-xs font-medium text-destructive">
              {stepError}
            </p>
          )}
          <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
            <div className="space-y-1.5">
              <Label htmlFor="st-basic">Basic (monthly)</Label>
              <Input
                id="st-basic"
                type="number"
                min={0}
                value={form.basic}
                aria-invalid={stepError !== null && Number(form.basic) <= 0}
                onChange={(e) => {
                  setStepError(null);
                  setForm({ ...form, basic: e.target.value });
                }}
                placeholder="45000"
              />
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="st-hra">HRA (monthly)</Label>
              <Input id="st-hra" type="number" min={0} value={form.hra} onChange={(e) => setForm({ ...form, hra: e.target.value })} placeholder="22500" />
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="st-allow">Other allowances</Label>
              <Input id="st-allow" type="number" min={0} value={form.allowances} onChange={(e) => setForm({ ...form, allowances: e.target.value })} />
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="st-variable">Variable pay</Label>
              <Input id="st-variable" type="number" min={0} value={form.variable} onChange={(e) => setForm({ ...form, variable: e.target.value })} />
            </div>
          </div>
          <p className="rounded-md border bg-muted/40 px-3 py-2 text-sm">
            Total monthly cost: <span className="font-semibold tabular-nums">{inr(monthly)}</span>
          </p>
          <div className="space-y-1.5">
            <Label htmlFor="st-ctc">Monthly CTC (optional)</Label>
            <Input
              id="st-ctc"
              type="number"
              min={0}
              value={form.ctcMonthly}
              onChange={(e) => {
                setStepError(null);
                setForm({ ...form, ctcMonthly: e.target.value });
              }}
              placeholder="Leave blank — uses Basic+HRA+Allowances+Variable"
            />
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="st-template">Salary template</Label>
            <Select
              value={form.templateId || "default"}
              onValueChange={(v) => setForm({ ...form, templateId: v === "default" ? "" : v })}
            >
              <SelectTrigger id="st-template" className="w-full" aria-label="Salary template">
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                <SelectItem value="default">
                  Tenant default / legacy 4-bucket
                </SelectItem>
                {templates.map((t) => (
                  <SelectItem key={t.id} value={t.id}>
                    {t.name}{t.isDefault === true ? " (default)" : ""}
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
            {templates.length === 0 && (
              <p className="text-xs text-muted-foreground">
                No templates yet — create one under Payroll → Salary templates.
              </p>
            )}
          </div>
        </div>
      ),
    },
    {
      id: "effective",
      title: "Effective date",
      content: (
        <div className="space-y-4">
          {stepError && (
            <p role="alert" className="text-xs font-medium text-destructive">
              {stepError}
            </p>
          )}
          <div className="space-y-1.5">
            <Label htmlFor="st-effective">Effective from</Label>
            <Input
              id="st-effective"
              type="date"
              value={form.effectiveFrom}
              onChange={(e) => {
                setStepError(null);
                setForm({ ...form, effectiveFrom: e.target.value });
              }}
            />
            <p className="text-xs text-muted-foreground">
              Payroll uses this structure from the first run that starts on or after this date.
            </p>
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="st-note">Note</Label>
            <Input id="st-note" value={form.note} onChange={(e) => setForm({ ...form, note: e.target.value })} placeholder="e.g. Annual increment 2027" />
          </div>
          <dl className="space-y-1.5 rounded-md border bg-muted/40 px-3 py-2 text-sm">
            <div className="flex justify-between gap-3">
              <dt className="text-muted-foreground">Employee</dt>
              <dd className="font-medium">{defaultEmployeeLabel ?? "employee"}</dd>
            </div>
            <div className="flex justify-between gap-3">
              <dt className="text-muted-foreground">Monthly total</dt>
              <dd className="font-semibold tabular-nums">{inr(monthly)}</dd>
            </div>
            <div className="flex justify-between gap-3">
              <dt className="text-muted-foreground">Template</dt>
              <dd className="text-right">{templateLabel}</dd>
            </div>
          </dl>
        </div>
      ),
    },
  ];

  return (
    <FormDialog
      open={open}
      onOpenChange={onOpenChange}
      title={`New salary revision — ${defaultEmployeeLabel ?? "employee"}`}
      description="Adds a new history row and updates the employee's monthly salary. Existing rows never change."
      maxWidth="lg"
      dirty={dirty}
      submitting={loading}
      onSubmit={submit}
      footer={null}
    >
      <FormWizard
        steps={steps}
        current={step}
        onStepChange={setStep}
        validateStep={(index) => {
          if (index === 0) {
            if (Number(form.basic) <= 0) {
              setStepError("Enter the monthly basic pay to continue.");
              return false;
            }
            if (!ctcOk) {
              setStepError("Monthly CTC must be a positive number when set.");
              return false;
            }
            setStepError(null);
            return true;
          }
          if (!effectiveOk) {
            setStepError("Pick a valid effective date.");
            return false;
          }
          setStepError(null);
          return true;
        }}
        submitLabel="Record revision"
      />
    </FormDialog>
  );
}
