"use client";

// Reset-password flow for employees with a workspace login: confirms the
// action, calls the API and reveals the generated temporary password.
// State lives inside DialogContent (unmounted while closed), so each open
// starts fresh without reset effects.
import { useState } from "react";
import { Copy } from "lucide-react";
import { toast } from "sonner";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { MutButton } from "@/components/shared/MutButton";
import { useResetEmployeePassword } from "@/modules/employees/services/employee-queries";

export function ResetPasswordDialog({
  employee,
  open,
  onOpenChange,
}: {
  employee: { id: string; name: string } | null;
  open: boolean;
  onOpenChange: (open: boolean) => void;
}) {
  if (!employee) return null;
  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="rounded-lg">
        <ResetPasswordForm employee={employee} onClose={() => onOpenChange(false)} />
      </DialogContent>
    </Dialog>
  );
}

function ResetPasswordForm({ employee, onClose }: { employee: { id: string; name: string }; onClose: () => void }) {
  const [tempPassword, setTempPassword] = useState<string | null>(null);

  const mutation = useResetEmployeePassword({ onSuccess: setTempPassword });

  return (
    <>
      <DialogHeader>
        <DialogTitle>Reset password</DialogTitle>
        <DialogDescription>
          {tempPassword
            ? `Share the temporary password below with ${employee.name}. They can change it after signing in.`
            : `Generate a new temporary password for ${employee.name}'s workspace login? Their old password stops working immediately.`}
        </DialogDescription>
      </DialogHeader>

      {tempPassword ? (
        <div className="space-y-2">
          <div className="flex items-center justify-between gap-3 rounded-lg border bg-muted/40 px-3 py-2.5">
            <code className="text-sm font-semibold tracking-wide">{tempPassword}</code>
            <button
              type="button"
              onClick={() => {
                void navigator.clipboard?.writeText(tempPassword);
                toast.success("Password copied to clipboard");
              }}
              className="inline-flex items-center gap-1.5 rounded-md border bg-card px-2 py-1 text-xs font-medium hover:bg-muted"
            >
              <Copy className="h-3.5 w-3.5" /> Copy
            </button>
          </div>
          <p className="text-xs text-muted-foreground">This password is shown only once — copy it now.</p>
          <DialogFooter>
            <MutButton onClick={onClose}>Done</MutButton>
          </DialogFooter>
        </div>
      ) : (
        <DialogFooter>
          <MutButton variant="outline" onClick={onClose}>Cancel</MutButton>
          <MutButton loading={mutation.isPending} onClick={() => mutation.mutate(employee.id)}>Reset password</MutButton>
        </DialogFooter>
      )}
    </>
  );
}
