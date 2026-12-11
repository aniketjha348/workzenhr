"use client";

// Employment lifecycle actions (activate / deactivate / exit / reinstate) —
// shared by the employees directory row menu and the employee detail page.
// The inner form mounts only while an action target is set, so each open
// starts fresh without reset effects.
import { useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Input } from "@/components/ui/input";
import { Field } from "@/components/shared/Field";
import { FormDialog } from "@/components/shared/FormDialog";
import { api } from "@/shared/middleware/client-api.client";
import { todayStr } from "@/shared/utils/format";
import type { EmployeeDTO } from "@/modules/employees/types";

export type StatusAction = "activate" | "deactivate" | "exit" | "reinstate";

const CONFIG: Record<StatusAction, { title: string; description: string; confirm: string }> = {
  activate: {
    title: "Activate employee",
    description: "Set employment status to ACTIVE and clear any recorded exit date.",
    confirm: "Activate",
  },
  deactivate: {
    title: "Deactivate login",
    description: "Disables this employee's workspace login. Employment status and records are unchanged.",
    confirm: "Deactivate",
  },
  exit: {
    title: "Record exit",
    description: "Marks this employee as EXITED from the chosen date. Their login and active sessions are revoked.",
    confirm: "Record exit",
  },
  reinstate: {
    title: "Reinstate employee",
    description: "Return this employee to ACTIVE status and clear the exit date.",
    confirm: "Reinstate",
  },
};

export function EmployeeStatusDialog({
  employee,
  action,
  open,
  onOpenChange,
}: {
  employee: EmployeeDTO | null;
  action: StatusAction | null;
  open: boolean;
  onOpenChange: (open: boolean) => void;
}) {
  if (!action || !employee) return null;
  return <StatusActionForm employee={employee} action={action} open={open} onOpenChange={onOpenChange} />;
}

function StatusActionForm({
  employee, action, open, onOpenChange,
}: {
  employee: EmployeeDTO;
  action: StatusAction;
  open: boolean;
  onOpenChange: (open: boolean) => void;
}) {
  const qc = useQueryClient();
  const [exitDate, setExitDate] = useState(todayStr());
  const [exitDateError, setExitDateError] = useState<string | undefined>(undefined);
  const cfg = CONFIG[action];
  const onClose = () => onOpenChange(false);

  const mutation = useMutation({
    mutationFn: () =>
      api.post<{ employee: EmployeeDTO }>(`/api/v1/tenant/employees/${employee.id}/status`, {
        action,
        ...(action === "exit" ? { exitDate } : {}),
      }),
    onSuccess: (res) => {
      toast.success(`${res.employee.name ?? "Employee"} — ${cfg.title.toLowerCase()} completed`);
      void qc.invalidateQueries({ queryKey: ["tenant", "employees"] });
      void qc.invalidateQueries({ queryKey: ["tenant", "employee"] });
      void qc.invalidateQueries({ queryKey: ["tenant", "overview"] });
      void qc.invalidateQueries({ queryKey: ["tenant", "org-chart"] });
      void qc.invalidateQueries({ queryKey: ["tenant", "onboarding"] });
      // Direct call on the caller's own handler — bypasses FormDialog's
      // submitting guard by design so a successful action can close.
      onClose();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  function submit() {
    if (action === "exit" && !exitDate) {
      setExitDateError("Choose an exit date.");
      document.getElementById("status-exit-date")?.focus();
      return;
    }
    mutation.mutate();
  }

  return (
    <FormDialog
      open={open}
      onOpenChange={onOpenChange}
      submitting={mutation.isPending}
      onSubmit={submit}
      title={cfg.title}
      description={`${employee.name} (${employee.employeeCode}) — ${cfg.description}`}
      className="rounded-lg"
      footer={
        <FormDialog.Footer>
          <FormDialog.Cancel />
          <FormDialog.Submit variant={action === "exit" ? "destructive" : "default"}>{cfg.confirm}</FormDialog.Submit>
        </FormDialog.Footer>
      }
    >
      {action === "exit" && (
        <Field label="Exit date" required error={exitDateError} controlId="status-exit-date">
          <Input id="status-exit-date" aria-required type="date" value={exitDate} onChange={(e) => { setExitDate(e.target.value); setExitDateError(undefined); }} />
        </Field>
      )}
    </FormDialog>
  );
}
