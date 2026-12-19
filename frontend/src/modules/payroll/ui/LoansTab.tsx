"use client";

// Payroll — Loans & advances tab (payroll:read_all). Lists employee loans
// and advances, creates facilities (payroll:process), approves / cancels
// them (payroll:approve for approve/settle), and shows the full EMI
// schedule. EMI recovery itself happens inside payroll runs: the pending
// installment of a period is deducted as "other deductions" and recorded
// against the loan when the run is marked paid.

import { useCallback, useEffect, useMemo, useState } from "react";
import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Plus } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { useEmployeeOptions } from "@/modules/employees/ui/use-employee-options";
import type { ListResponse } from "@/shared/types/common.types";
import type { EmployeeOptionDTO } from "@/modules/employees/types";
import type { EmployeeLoanDetailWireDTO, EmployeeLoanDTO, EmployeeLoanDetailDTO } from "@/modules/payroll/types";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import { DataTable } from "@/components/shared/DataTable";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { Button } from "@/components/ui/button";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import {
  EMPTY_LOANS, PAGE_SIZE, STATUS_OPTIONS, emptyForm, loanRowKey, type LoanForm,
} from "./LoanShared";
import { LoanCreateDialog } from "./LoanCreateDialog";
import { LoanDetailDialog } from "./LoanDetailDialog";
import { buildLoanColumns } from "./LoanListColumns";

export function LoansTab() {
  const permissions = usePermissions();
  const canProcess = hasPerm(permissions, "payroll:process");
  const canApprove = hasPerm(permissions, "payroll:approve");
  const qc = useQueryClient();

  const [status, setStatus] = useState<string>("ALL");
  const [page, setPage] = useState(1);
  const [createOpen, setCreateOpen] = useState(false);
  const [form, setForm] = useState<LoanForm>(emptyForm);
  const [detailId, setDetailId] = useState<string | null>(null);
  const [employeeSearchInput, setEmployeeSearchInput] = useState("");
  const [employeeSearch, setEmployeeSearch] = useState("");

  // Debounced (~300ms) employee search for the create-loan picker; the
  // settled value drives the options query (server `search` matches name/code).
  useEffect(() => {
    const t = window.setTimeout(() => setEmployeeSearch(employeeSearchInput.trim()), 300);
    return () => window.clearTimeout(t);
  }, [employeeSearchInput]);

  const { data: employees, isError: employeesIsError, error: employeesError, refetch: refetchEmployees } = useEmployeeOptions({ search: employeeSearch });

  const loansQ = useQuery({
    queryKey: ["payroll", "loans", status, page],
    queryFn: () =>
      api.get<ListResponse<EmployeeLoanDTO>>(
        `/api/v1/tenant/payroll/loans?page=${page}&pageSize=${PAGE_SIZE}${status !== "ALL" ? `&status=${status}` : ""}`
      ),
    placeholderData: keepPreviousData,
  });

  const detailQ = useQuery({
    queryKey: ["payroll", "loans", "detail", detailId],
    // Task 13: the BE detail endpoint wraps {loan, installments} — unwrap at
    // this fetch boundary into the flat EmployeeLoanDetailDTO the dialog consumes.
    queryFn: async (): Promise<EmployeeLoanDetailDTO> => {
      const wire = await api.get<EmployeeLoanDetailWireDTO>(`/api/v1/tenant/payroll/loans/${detailId}`);
      return { ...wire.loan, installments: wire.installments };
    },
    enabled: !!detailId,
  });

  const invalidate = () => qc.invalidateQueries({ queryKey: ["payroll", "loans"] });

  const create = useMutation({
    mutationFn: (body: unknown) => api.post("/api/v1/tenant/payroll/loans", body),
    onSuccess: () => {
      toast.success("Loan created — awaiting approval.");
      setCreateOpen(false);
      setForm(emptyForm());
      void invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const approve = useMutation({
    mutationFn: (id: string) => api.post(`/api/v1/tenant/payroll/loans/${id}/approve`),
    onSuccess: () => {
      toast.success("Loan approved and activated.");
      void invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const cancel = useMutation({
    mutationFn: (id: string) => api.del(`/api/v1/tenant/payroll/loans/${id}`),
    onSuccess: () => {
      toast.success("Loan cancelled.");
      setDetailId(null);
      void invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const settle = useMutation({
    mutationFn: ({ id, recoveredAmount, note }: { id: string; recoveredAmount: number; note: string }) =>
      api.post(`/api/v1/tenant/payroll/loans/${id}/settle`, { recoveredAmount, note: note || undefined }),
    onSuccess: () => {
      toast.success("Loan settled and closed.");
      setDetailId(null);
      void invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const handleRetry = useCallback(() => {
    void loansQ.refetch();
  }, [loansQ]);
  const handleRetryEmployees = useCallback(() => {
    void refetchEmployees();
  }, [refetchEmployees]);

  const rows = loansQ.data?.rows ?? EMPTY_LOANS;

  const columns = useMemo(() => buildLoanColumns(setDetailId), []);

  const submit = async () => {
    const tenure = Number(form.tenureMonths);
    if (!form.employeeId || !form.startDate || !(Number(form.principal) > 0)) {
      toast.error("Employee, principal and start date are required.");
      return;
    }
    if (!form.tenureMonths.trim() || !Number.isInteger(tenure) || tenure < 1 || tenure > 120) {
      toast.error("Tenure must be a whole number of months between 1 and 120.");
      return;
    }
    try {
      await create.mutateAsync({
        employeeId: form.employeeId,
        kind: form.kind,
        principal: Number(form.principal),
        interestRate: Number(form.interestRate) || 0,
        tenureMonths: tenure,
        emiAmount: form.emiAmount ? Number(form.emiAmount) : undefined,
        startDate: form.startDate,
        reason: form.reason.trim() || undefined,
      });
    } catch {
      // Surfaced by the mutation's onError toast; the dialog stays open.
    }
  };

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <Select
          value={status}
          onValueChange={(v) => {
            setStatus(v);
            setPage(1);
          }}
        >
          <SelectTrigger className="h-9 w-44 bg-card" aria-label="Filter by status">
            <SelectValue />
          </SelectTrigger>
          <SelectContent>
            {STATUS_OPTIONS.map((s) => (
              <SelectItem key={s} value={s}>
                {s === "ALL" ? "All statuses" : s.replace(/_/g, " ")}
              </SelectItem>
            ))}
          </SelectContent>
        </Select>
        {canProcess && (
          <Button onClick={() => setCreateOpen(true)}>
            <Plus className="mr-1.5 h-4 w-4" /> New loan
          </Button>
        )}
      </div>

      {loansQ.error ? (
        <InlineErrorMessage message={loansQ.error.message} error={loansQ.error} onRetry={handleRetry} />
      ) : (
        <DataTable
          columns={columns}
          rows={rows}
          loading={loansQ.isLoading}
          rowKey={loanRowKey}
          onRowClick={(l) => setDetailId(l.id)}
          page={loansQ.data?.page}
          total={loansQ.data?.total}
          pageSize={PAGE_SIZE}
          onPageChange={setPage}
          emptyTitle="No loans yet"
          emptyDescription="Salary advances and loans appear here once created."
        />
      )}

      <LoanCreateDialog
        open={createOpen}
        onOpenChange={(next) => {
          setCreateOpen(next);
          if (!next) setForm(emptyForm());
        }}
        onSubmit={submit}
        submitting={create.isPending}
        employeeSearchInput={employeeSearchInput}
        setEmployeeSearchInput={setEmployeeSearchInput}
        employees={{ rows: employees ?? [] }}
        employeesIsError={employeesIsError}
        employeesError={employeesError}
        handleRetryEmployees={handleRetryEmployees}
        form={form}
        setForm={setForm}
      />

      <LoanDetailDialog
        key={detailId ?? "none"}
        detail={detailQ.data}
        loading={detailQ.isLoading}
        error={detailQ.error?.message}
        canApprove={canApprove}
        canProcess={canProcess}
        approving={approve.isPending}
        cancelling={cancel.isPending}
        settling={settle.isPending}
        onApprove={() => detailId && approve.mutate(detailId)}
        onCancel={() => detailId && cancel.mutate(detailId)}
        onSettle={(recoveredAmount, note) => detailId && settle.mutate({ id: detailId, recoveredAmount, note })}
        onClose={() => setDetailId(null)}
      />
    </div>
  );
}
