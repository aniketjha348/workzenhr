"use client";

import type { ReactNode } from "react";
import { FormDialogFrame, type FormDialogMaxWidth } from "./FormDialogFrame";
import { FormDialogCancel, FormDialogFooter, FormDialogHeader, FormDialogSubmit } from "./FormDialogParts";

export type { FormDialogFrameProps, FormDialogMaxWidth } from "./FormDialogFrame";
export type { FormDialogCancelProps, FormDialogFooterProps, FormDialogHeaderProps, FormDialogSubmitProps } from "./FormDialogParts";

export type FormDialogProps = {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  /** See FormDialogFrameProps.onSubmit — presence switches the shell to a <form>. */
  onSubmit?: () => void | Promise<void>;
  submitting?: boolean;
  /** Opt-in unsaved-changes guard (see FormDialogFrame). */
  dirty?: boolean;
  title: ReactNode;
  description?: ReactNode;
  children: ReactNode;
  submitLabel?: string;
  cancelLabel?: string;
  maxWidth?: FormDialogMaxWidth;
  /**
   * Replaces the default footer entirely. Omit for the default
   * Cancel + Submit pair; pass `null` to render no footer.
   */
  footer?: ReactNode;
  className?: string;
};

/**
 * Flat dialog shell: Dialog > DialogContent > Header(Title + Description)
 * + children + Footer(Cancel + Submit), delegating to the compound parts
 * below so both APIs share one implementation (and one guard — see
 * FormDialogFrame for the critical submitting-guard semantics).
 *
 * ```tsx
 * <FormDialog
 *   open={open}
 *   onOpenChange={setOpen}            // caller's own ref: direct calls bypass the guard
 *   submitting={mutation.isPending}
 *   title="Edit employee"
 *   onSubmit={async () => { await mutation.mutateAsync(form); setOpen(false); }}
 * >
 *   …fields…
 * </FormDialog>
 * ```
 */
function FormDialogInner({
  open,
  onOpenChange,
  onSubmit,
  submitting,
  dirty,
  title,
  description,
  children,
  submitLabel,
  cancelLabel,
  maxWidth,
  footer,
  className,
}: FormDialogProps) {
  return (
    <FormDialogFrame
      open={open}
      onOpenChange={onOpenChange}
      onSubmit={onSubmit}
      submitting={submitting}
      dirty={dirty}
      maxWidth={maxWidth}
      cancelLabel={cancelLabel}
      submitLabel={submitLabel}
      className={className}
    >
      <FormDialogHeader title={title} description={description} />
      {children}
      {footer !== undefined ? footer : <FormDialogFooter />}
    </FormDialogFrame>
  );
}

/**
 * Flat shell (`<FormDialog …>`) with the compound escape hatch attached:
 * `FormDialog.Frame`, `.Header`, `.Footer`, `.Cancel`, `.Submit` share the
 * NULL-default context described above.
 */
export const FormDialog = Object.assign(FormDialogInner, {
  Frame: FormDialogFrame,
  Header: FormDialogHeader,
  Footer: FormDialogFooter,
  Cancel: FormDialogCancel,
  Submit: FormDialogSubmit,
});
