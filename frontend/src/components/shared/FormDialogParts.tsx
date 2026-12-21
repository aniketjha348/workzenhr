"use client";

import { useContext, type MouseEventHandler, type ReactNode } from "react";
import { Button } from "@/components/ui/button";
import {
  DialogDescription, DialogFooter, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
import { MutButton } from "./MutButton";
import { FormDialogContext } from "./FormDialogFrame";
import { cn } from "@/shared/utils/cn";

export type FormDialogHeaderProps = {
  title: ReactNode;
  description?: ReactNode;
  className?: string;
};

/**
 * DialogHeader + Title (+ Description when given). Reads no context, so it
 * renders the same markup outside a Frame — but DialogTitle still needs a
 * Radix Dialog ancestor, so use it inside Frame (or a raw Dialog).
 */
export function FormDialogHeader({ title, description, className }: FormDialogHeaderProps) {
  return (
    <DialogHeader className={cn("border-b border-border/60 pb-4", className)}>
      <DialogTitle className="text-lg font-bold tracking-tight">{title}</DialogTitle>
      {description && <DialogDescription className="text-sm text-muted-foreground">{description}</DialogDescription>}
    </DialogHeader>
  );
}

export type FormDialogCancelProps = {
  children?: ReactNode;
  disabled?: boolean;
  className?: string;
  onClick?: MouseEventHandler<HTMLButtonElement>;
};

/**
 * Outline cancel button. Inside a Frame it calls the guarded
 * open-change handler with `false` (and is disabled while submitting);
 * a caller `onClick` runs first and may `preventDefault()` to stop the
 * close. Outside a Frame it is disabled unless the caller supplied its
 * own `onClick`, in which case it behaves as a plain standalone button.
 */
export function FormDialogCancel({ children, disabled, className, onClick }: FormDialogCancelProps) {
  const ctx = useContext(FormDialogContext);
  return (
    <Button
      type="button"
      variant="outline"
      className={className}
      disabled={disabled || ctx?.submitting || (!ctx && !onClick)}
      onClick={(event) => {
        onClick?.(event);
        if (!event.defaultPrevented) ctx?.onOpenChange(false);
      }}
    >
      {children !== undefined ? children : ctx?.cancelLabel ?? "Cancel"}
    </Button>
  );
}

export type FormDialogSubmitProps = {
  children?: ReactNode;
  /** Overrides the context `submitting` when given; otherwise inherits it. */
  loading?: boolean;
  disabled?: boolean;
  variant?: "default" | "destructive" | "outline" | "secondary" | "ghost" | "link";
  size?: "default" | "sm" | "lg" | "icon";
  className?: string;
  /** Defaults to "submit" inside a Frame that rendered a <form>, else "button". */
  type?: "button" | "submit";
  onClick?: MouseEventHandler<HTMLButtonElement>;
};

/**
 * Submit button (MutButton loading pattern: spinner + aria-busy + disabled
 * while loading). `loading` falls back to the context `submitting`.
 * Outside a Frame it is disabled unless wired up explicitly — a caller
 * `onClick`, or `type="submit"` against an ancestor <form> — in which
 * case it behaves as a plain standalone MutButton.
 */
export function FormDialogSubmit({ children, loading, disabled, variant, size, className, type, onClick }: FormDialogSubmitProps) {
  const ctx = useContext(FormDialogContext);
  const effectiveLoading = loading ?? ctx?.submitting ?? false;
  const effectiveType = type ?? (ctx?.onSubmit ? "submit" : "button");
  return (
    <MutButton
      type={effectiveType}
      variant={variant}
      size={size}
      className={className}
      loading={effectiveLoading}
      disabled={disabled || (!ctx && !onClick && effectiveType !== "submit")}
      onClick={onClick}
    >
      {children !== undefined ? children : ctx?.submitLabel ?? "Save"}
    </MutButton>
  );
}

export type FormDialogFooterProps = {
  /** Omit for the default Cancel + Submit pair; pass `null` for an empty footer. */
  children?: ReactNode;
  className?: string;
  /** Labels for the default pair; fall back to Frame's, then "Cancel"/"Save". */
  cancelLabel?: string;
  submitLabel?: string;
};

/**
 * DialogFooter. With no `children`, renders the default Cancel + Submit
 * pair (labels from these props, else Frame's, else "Cancel"/"Save").
 * Outside a Frame the pair renders gracefully disabled (see Cancel/Submit).
 */
export function FormDialogFooter({ children, className, cancelLabel, submitLabel }: FormDialogFooterProps) {
  const ctx = useContext(FormDialogContext);
  return (
    <DialogFooter className={cn("border-t border-border/60 pt-4 sm:border-t sm:pt-4", className)}>
      {children !== undefined ? (
        children
      ) : (
        <>
          <FormDialogCancel>{cancelLabel ?? ctx?.cancelLabel}</FormDialogCancel>
          <FormDialogSubmit>{submitLabel ?? ctx?.submitLabel}</FormDialogSubmit>
        </>
      )}
    </DialogFooter>
  );
}
