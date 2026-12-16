// Payroll runs - CSV/statement downloads. Split from PayrollRuns.tsx
// (behavior-preserving): each helper downloads one export for a run.
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import type { PayrollRunDTO } from "@/modules/payroll/types";

export async function exportCsv(run: PayrollRunDTO) {
  try {
    await api.download(
      `/api/v1/tenant/payroll/runs/${run.id}/export`,
      `payslips-${run.periodYear}-${String(run.periodMonth).padStart(2, "0")}.csv`
    );
    toast.success("Payslip CSV downloaded.");
  } catch (err) {
    toast.error((err as Error).message);
  }
}

export async function exportEcr(run: PayrollRunDTO) {
  try {
    await api.download(
      `/api/v1/tenant/payroll/runs/${run.id}/export?format=ecr`,
      `ecr-${run.periodYear}-${String(run.periodMonth).padStart(2, "0")}.txt`
    );
    toast.success("Draft PF ECR downloaded.");
  } catch (err) {
    toast.error((err as Error).message);
  }
}

export async function exportEsi(run: PayrollRunDTO) {
  try {
    await api.download(
      `/api/v1/tenant/payroll/runs/${run.id}/export?format=esi`,
      `esi-mc-${run.periodYear}-${String(run.periodMonth).padStart(2, "0")}.csv`
    );
    toast.success("ESI MC sheet downloaded.");
  } catch (err) {
    toast.error((err as Error).message);
  }
}

export async function exportPt(run: PayrollRunDTO) {
  try {
    await api.download(
      `/api/v1/tenant/payroll/runs/${run.id}/export?format=pt`,
      `pt-${run.periodYear}-${String(run.periodMonth).padStart(2, "0")}.csv`
    );
    toast.success("PT statement downloaded.");
  } catch (err) {
    toast.error((err as Error).message);
  }
}

export async function exportBankAdvice(run: PayrollRunDTO) {
  try {
    await api.download(
      `/api/v1/tenant/payroll/runs/${run.id}/export?format=bank-advice`,
      `bank-advice-${run.periodYear}-${String(run.periodMonth).padStart(2, "0")}.csv`
    );
    toast.success("Bank advice (NEFT) downloaded.");
  } catch (err) {
    toast.error((err as Error).message);
  }
}
