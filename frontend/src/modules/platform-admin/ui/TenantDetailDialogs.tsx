"use client";

// Tenant detail dialogs — suspend/activate/restore confirmation and the
// type-the-slug delete confirmation.
import type { TenantDTO } from "@/modules/platform-admin/types";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { MutButton } from "@/components/shared/MutButton";
import { Button } from "@/components/ui/button";
import {
  Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";

export type TenantLifecycleAction = "suspend" | "activate" | "restore";

export function TenantDetailDialogs({
  confirmAction,
  onConfirmActionChange,
  onConfirmAction,
  tenant,
  deleteOpen,
  onDeleteOpenChange,
  deleteInput,
  onDeleteInputChange,
  actionPending,
  onDelete,
}: {
  confirmAction: TenantLifecycleAction | null;
  onConfirmActionChange: (action: TenantLifecycleAction | null) => void;
  onConfirmAction: () => Promise<void>;
  tenant: TenantDTO | undefined;
  deleteOpen: boolean;
  onDeleteOpenChange: (open: boolean) => void;
  deleteInput: string;
  onDeleteInputChange: (value: string) => void;
  actionPending: boolean;
  onDelete: () => void;
}) {
  return (
    <>
      {/* Suspend / activate / restore */}
      <ConfirmDialog
        open={confirmAction !== null}
        onOpenChange={(o) => !o && onConfirmActionChange(null)}
        title={
          confirmAction === "suspend"
            ? "Suspend this workspace?"
            : confirmAction === "activate"
              ? "Activate this workspace?"
              : "Restore this workspace?"
        }
        description={
          confirmAction === "suspend"
            ? `All ${tenant?.name ?? ""} users will be blocked from signing in until the workspace is reactivated.`
            : confirmAction === "activate"
              ? "Users of this workspace will be able to sign in again immediately."
              : "The workspace will be returned to the active state with its data intact."
        }
        confirmLabel={confirmAction === "suspend" ? "Suspend workspace" : confirmAction === "activate" ? "Activate" : "Restore"}
        destructive={confirmAction === "suspend"}
        onConfirm={onConfirmAction}
      />

      {/* Delete (type the slug to confirm) */}
      <Dialog open={deleteOpen} onOpenChange={(o) => !actionPending && onDeleteOpenChange(o)}>
        <DialogContent className="max-w-lg rounded-lg">
          <DialogHeader>
            <DialogTitle>Delete {tenant?.name ?? "workspace"}?</DialogTitle>
            <DialogDescription>
              This is a soft delete — the workspace is hidden from the directory and all tenant APIs are disabled. Type the
              workspace slug <span className="font-mono font-medium text-foreground">{tenant?.slug}</span> to confirm.
            </DialogDescription>
          </DialogHeader>
          <div className="grid gap-1.5">
            <Label htmlFor="delete-slug">Workspace slug</Label>
            <Input
              id="delete-slug"
              value={deleteInput}
              onChange={(e) => onDeleteInputChange(e.target.value.trim())}
              placeholder={tenant?.slug}
              className="font-mono"
              autoComplete="off"
            />
          </div>
          <DialogFooter>
            <Button variant="outline" onClick={() => onDeleteOpenChange(false)} disabled={actionPending}>
              Cancel
            </Button>
            <MutButton
              variant="destructive"
              loading={actionPending}
              disabled={!tenant || deleteInput !== tenant.slug}
              onClick={onDelete}
            >
              Delete workspace
            </MutButton>
          </DialogFooter>
        </DialogContent>
      </Dialog>
    </>
  );
}
