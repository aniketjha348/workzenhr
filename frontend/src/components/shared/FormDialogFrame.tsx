"use client";

import { createContext, useEffect, useRef, useState, type FormEvent, type ReactNode } from "react";
import { Button } from "@/components/ui/button";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { cn } from "@/shared/utils/cn";

// ---------- FormDialog (flat shell + compound escape hatch) ----------

/**
 * Width tokens for FormDialog. Each maps to the breakpoint-scoped
 * `sm:max-w-*` class the ui/dialog primitive already uses (its default is
 * `sm:max-w-lg`), so the mobile `max-w-[calc(100%-2rem)]` cap still applies
 * below `sm`, and twMerge in `cn()` lets the token replace the primitive's
 * `sm:max-w-lg`. Omitting `maxWidth` adds no class at all — the primitive
 * default is left exactly as-is.
 */
export type FormDialogMaxWidth = "sm" | "md" | "lg" | "xl" | "2xl" | "3xl" | "4xl" | "5xl";

const FORM_DIALOG_MAX_WIDTH: Record<FormDialogMaxWidth, string> = {
  sm: "sm:max-w-sm",
  md: "sm:max-w-md",
  lg: "sm:max-w-lg",
  xl: "sm:max-w-xl",
  "2xl": "sm:max-w-2xl",
  "3xl": "sm:max-w-3xl",
  "4xl": "sm:max-w-4xl",
  "5xl": "sm:max-w-5xl",
};

type FormDialogContextValue = {
  submitting: boolean;
  /** Wrapped submit handler; present only when Frame got `onSubmit` (a <form> was rendered). */
  onSubmit?: (event: FormEvent<HTMLFormElement>) => void;
  /** The guarded open-change handler wired to the Radix Dialog root (see FormDialogFrame). */
  onOpenChange: (open: boolean) => void;
  cancelLabel: string;
  submitLabel: string;
};

/**
 * NULL default — deliberately NOT the `{} as FormFieldContextValue` cast
 * used in ui/form.tsx. Subcomponents read this with plain `useContext`
 * (the codebase style; shared/ has no createContext precedent) and degrade
 * gracefully when it is null, instead of reading `undefined` fields off a
 * fake object.
 */
export const FormDialogContext = createContext<FormDialogContextValue | null>(null);

export type FormDialogFrameProps = {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  /**
   * When provided, Frame's content is wrapped in a <form> whose submit
   * handler preventDefaults and calls this. The handler owns its errors
   * (there is nowhere for a rejection to propagate to) and owns closing:
   * on success it calls its own `onOpenChange(false)` — see the guard note.
   */
  onSubmit?: () => void | Promise<void>;
  submitting?: boolean;
  /**
   * Opt-in unsaved-changes guard. When true, Esc / overlay click / the X /
   * Cancel route through a "Discard changes?" confirmation instead of
   * closing silently. Callers pass their form's dirty state.
   */
  dirty?: boolean;
  maxWidth?: FormDialogMaxWidth;
  /** Labels consumed by a bare `<FormDialog.Footer />` with no children. */
  cancelLabel?: string;
  submitLabel?: string;
  className?: string;
  children: ReactNode;
};

/**
 * Compound shell: `<Dialog><DialogContent>` + the FormDialog context.
 * Render `<FormDialog.Header>`, fields and `<FormDialog.Footer>` as
 * children. When `onSubmit` is provided the children are wrapped in a
 * <form> (Submit defaults to type="submit"); without it there is no form
 * element and Submit defaults to type="button".
 *
 * CRITICAL guard semantics: the `submitting` guard wraps ONLY the handler
 * handed to the Radix Dialog root. Esc, overlay click, the X (DialogClose)
 * and Cancel (which calls the same guarded handler) while `submitting`
 * are all ignored. The guard does NOT wrap the caller's own
 * `onOpenChange` reference, so a caller invoking `onOpenChange(false)`
 * directly from its own success handler still closes — even while
 * `submitting` is still true at that instant (e.g. a mutation's
 * `isPending` has not flipped yet). That bypass is intentional; later
 * batches rely on it. Do not "fix" it by routing the success path through
 * Radix state.
 */
export function FormDialogFrame({
  open,
  onOpenChange,
  onSubmit,
  submitting = false,
  dirty = false,
  maxWidth,
  cancelLabel = "Cancel",
  submitLabel = "Save",
  className,
  children,
}: FormDialogFrameProps) {
  const [confirmDiscard, setConfirmDiscard] = useState(false);
  const [prevOpen, setPrevOpen] = useState(open);
  const keepEditingRef = useRef<HTMLButtonElement>(null);

  if (open !== prevOpen) {
    setPrevOpen(open);
    if (!open && confirmDiscard) {
      setConfirmDiscard(false);
    }
  }

  useEffect(() => {
    if (!open || !dirty || submitting) return;
    const onBeforeUnload = (event: BeforeUnloadEvent) => {
      event.preventDefault();
      event.returnValue = "";
    };
    window.addEventListener("beforeunload", onBeforeUnload);
    return () => window.removeEventListener("beforeunload", onBeforeUnload);
  }, [open, dirty, submitting]);

  useEffect(() => {
    if (confirmDiscard) {
      keepEditingRef.current?.focus();
    }
  }, [confirmDiscard]);

  const handleOpenChange = (next: boolean) => {
    if (submitting) return;
    if (!next && confirmDiscard) {
      // Esc / overlay / X while already confirming discard returns to editing
      // instead of trapping the user on the confirmation prompt.
      setConfirmDiscard(false);
      return;
    }
    if (!next && dirty) {
      setConfirmDiscard(true);
      return;
    }
    onOpenChange(next);
  };
  const handleSubmit = onSubmit
    ? (event: FormEvent<HTMLFormElement>) => {
        event.preventDefault();
        void onSubmit();
      }
    : undefined;
  const value: FormDialogContextValue = {
    submitting,
    onSubmit: handleSubmit,
    onOpenChange: handleOpenChange,
    cancelLabel,
    submitLabel,
  };
  return (
    <Dialog open={open} onOpenChange={handleOpenChange}>
      <DialogContent
        className={cn(
          confirmDiscard ? "sm:max-w-md" : maxWidth && FORM_DIALOG_MAX_WIDTH[maxWidth],
          className,
        )}
      >
        <FormDialogContext.Provider value={value}>
          {/* Keep the form mounted (hidden when confirming discard) so form state
              survives if the user chooses "Keep editing", while avoiding a nested
              competing Radix AlertDialog focus trap. */}
          <div className={cn(confirmDiscard ? "hidden" : !handleSubmit && "grid gap-4")}>
            {handleSubmit ? (
              <form onSubmit={handleSubmit} className="grid gap-4">
                {children}
              </form>
            ) : (
              children
            )}
          </div>
          {confirmDiscard && (
            <div className="grid gap-4">
              <DialogHeader>
                <DialogTitle>Discard unsaved changes?</DialogTitle>
                <DialogDescription>
                  Unsaved changes will be lost if you close this form.
                </DialogDescription>
              </DialogHeader>
              <DialogFooter>
                <Button ref={keepEditingRef} type="button" variant="outline" onClick={() => setConfirmDiscard(false)}>
                  Keep editing
                </Button>
                <Button
                  type="button"
                  variant="destructive"
                  onClick={() => {
                    setConfirmDiscard(false);
                    onOpenChange(false);
                  }}
                >
                  Discard changes
                </Button>
              </DialogFooter>
            </div>
          )}
        </FormDialogContext.Provider>
      </DialogContent>
    </Dialog>
  );
}
