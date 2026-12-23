"use client";

import { useState } from "react";
import { AlertCircle } from "lucide-react";
import { Button } from "@/components/ui/button";
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from "@/components/ui/alert-dialog";
import { cn } from "@/shared/utils/cn";

// ---------- ConfirmDialog ----------

export function ConfirmDialog({
  open,
  onOpenChange,
  title,
  description,
  confirmLabel = "Confirm",
  destructive,
  confirmDisabled = false,
  onConfirm,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  title: string;
  description?: string;
  confirmLabel?: string;
  destructive?: boolean;
  confirmDisabled?: boolean;
  onConfirm: () => Promise<void> | void;
}) {
  const [busy, setBusy] = useState(false);
  return (
    <AlertDialog
      open={open}
      onOpenChange={(next) => {
        if (!busy) onOpenChange(next);
      }}
    >
      <AlertDialogContent className="rounded-lg border-border/60 p-6">
        <AlertDialogHeader>
          <div className="flex items-start gap-4 text-left">
            <div
              aria-hidden="true"
              className={cn(
                "flex h-11 w-11 shrink-0 items-center justify-center rounded-lg",
                destructive ? "bg-danger-subtle text-danger" : "bg-primary/10 text-primary-strong",
              )}
            >
              <AlertCircle className="h-5 w-5" />
            </div>
            <div className="min-w-0 flex-1 space-y-1.5 pt-0.5">
              <AlertDialogTitle className="text-lg font-bold tracking-tight">{title}</AlertDialogTitle>
              {description && (
                <AlertDialogDescription className="text-sm leading-relaxed text-muted-foreground">
                  {description}
                </AlertDialogDescription>
              )}
            </div>
          </div>
        </AlertDialogHeader>
        <AlertDialogFooter className="mt-4 border-t border-border/50 pt-4">
          <AlertDialogCancel disabled={busy}>Cancel</AlertDialogCancel>
          <AlertDialogAction asChild>
            <Button
              type="button"
              variant={destructive ? "destructive" : "default"}
              loading={busy}
              disabled={confirmDisabled}
              onClick={async (e) => {
                e.preventDefault();
                if (confirmDisabled) return;
                try {
                  setBusy(true);
                  await onConfirm();
                  onOpenChange(false);
                } catch {
                  // Keep the dialog open so the user can retry; mutation
                  // hooks surface their own error toasts.
                } finally {
                  setBusy(false);
                }
              }}
            >
              {confirmLabel}
            </Button>
          </AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  );
}
