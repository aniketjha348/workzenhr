"use client";

// Payroll — "Structures" tab (payroll:read_all). Pick an employee to see
// their salary structure history and add a new revision (history is
// immutable — each revision is a new row).

import { useCallback, useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Plus } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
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
import { MutButton } from "@/components/shared/MutButton";
import { Button } from "@/components/ui/button";
import {
  Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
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
  const [dialogOpen, setDialogOpen] = useState(false);

  const { data: employees, isError: employeesError, refetch: refetchEmployees } = useQuery({
    queryKey: ["tm", "employees", "options"],
    queryFn: () => api.get<{ rows: EmployeeOptionDTO[] }>("/api/v1/tenant/employees/options?limit=200"),
    staleTime: 5 * 60_000,
  });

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

  const employeeOptions = (employees?.rows ?? []).map((e) => ({
    value: e.id,
    label: `${e.name} (${e.employeeCode})`,
  }));
  const selectedName = employeeOptions.find((o) => o.value === employeeId)?.label;

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div className="space-y-1.5">
          <p className="text-xs font-medium text-muted-foreground">Employee</p>
          <Select value={employeeId} onValueChange={setEmployeeId} disabled={employeesError}>
            <SelectTrigger className="h-9 w-full min-w-64 bg-card" aria-label="Pick an employee">
              <SelectValue placeholder={employeesError ? "Employees unavailable" : "Pick an employee"} />
            </SelectTrigger>
            <SelectContent>
              {employeeOptions.map((o) => (
                <SelectItem key={o.value} value={o.value}>{o.label}</SelectItem>
              ))}
            </SelectContent>
          </Select>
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
  if (seedKey !== seeded) {
    setSeeded(seedKey);
    if (seedKey !== null) {
      setForm({
        employeeId: defaultEmployeeId,
        basic: "",
        hra: "",
        allowances: "0",
        variable: "0",
        effectiveFrom: todayStr(),
        note: "",
        templateId: "",
        ctcMonthly: "",
      });
    }
  }

  const monthly = (Number(form.basic) || 0) + (Number(form.hra) || 0) + (Number(form.allowances) || 0) + (Number(form.variable) || 0);
  const ctcOk =
    form.ctcMonthly.trim() === "" ||
    (Number.isFinite(Number(form.ctcMonthly)) && Number(form.ctcMonthly) > 0);
  const valid = !!form.employeeId && Number(form.basic) > 0 && /^\d{4}-\d{2}-\d{2}$/.test(form.effectiveFrom) && ctcOk;

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-lg">
        <DialogHeader>
          <DialogTitle>New salary revision — {defaultEmployeeLabel ?? "employee"}</DialogTitle>
          <DialogDescription>
            Adds a new history row and updates the employee&apos;s monthly salary. Existing rows never change.
          </DialogDescription>
        </DialogHeader>
        <div className="space-y-4">
          <div className="grid grid-cols-2 gap-4">
            <div className="space-y-1.5">
              <Label htmlFor="st-basic">Basic (monthly)</Label>
              <Input id="st-basic" type="number" min={0} value={form.basic} onChange={(e) => setForm({ ...form, basic: e.target.value })} placeholder="45000" />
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
          <div className="space-y-1.5">
            <Label htmlFor="st-effective">Effective from</Label>
            <Input id="st-effective" type="date" value={form.effectiveFrom} onChange={(e) => setForm({ ...form, effectiveFrom: e.target.value })} />
          </div>
          <p className="rounded-md border bg-muted/40 px-3 py-2 text-sm">
            Total monthly cost: <span className="font-semibold tabular-nums">{inr(monthly)}</span>
          </p>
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
          <div className="space-y-1.5">
            <Label htmlFor="st-ctc">Monthly CTC (optional)</Label>
            <Input id="st-ctc" type="number" min={0} value={form.ctcMonthly} onChange={(e) => setForm({ ...form, ctcMonthly: e.target.value })} placeholder="Leave blank — uses Basic+HRA+Allowances+Variable" />
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="st-note">Note</Label>
            <Input id="st-note" value={form.note} onChange={(e) => setForm({ ...form, note: e.target.value })} placeholder="e.g. Annual increment 2027" />
          </div>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)}>Cancel</Button>
          <MutButton loading={loading} disabled={!valid} onClick={() => onSave(form)}>
            Record revision
          </MutButton>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
