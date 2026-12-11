"use client";

import { cloneElement, isValidElement, type ReactElement, type ReactNode } from "react";
import { Label } from "@/components/ui/label";
import { cn } from "@/shared/utils/cn";

// ---------- Field (label wrapper with explicit ids) ----------

/** Ids handed to a `labelledBy` render-prop child. */
export type FieldRenderIds = {
  labelId: string;
  hintId: string;
  errorId: string;
};

type FieldBaseProps = {
  label: ReactNode;
  hint?: ReactNode;
  /**
   * RHF-style error string (e.g. `errors.name?.message`). Rendered as a
   * plain <p> — deliberately NOT role="alert", so validation errors do
   * not interrupt; the control points at it via aria-describedby instead.
   */
  error?: string;
  /** Visual "*" marker only; the control itself should carry required/aria-required. */
  required?: boolean;
  className?: string;
};

/**
 * Props are a discriminated union on `labelMode`:
 * - default ("for"): pass `controlId`; the <label> gets htmlFor={controlId}
 *   and `children` is the control node. The caller gives the control
 *   `id={controlId}` and wires aria itself (Field never clones children):
 *   `aria-invalid={!!error}` and
 *   `aria-describedby={error ? \`${controlId}-error\` : hint ? \`${controlId}-hint\` : undefined}`
 *   (compose both ids when hint and error are shown together).
 * - "labelledBy": pass `labelId`; the <label> gets `id={labelId}` and NO
 *   htmlFor, and `children` is a render prop receiving
 *   `{ labelId, hintId, errorId }` (hintId/errorId are `${labelId}-hint` /
 *   `${labelId}-error`, rendered only when hint/error is present). Use
 *   this for controls that cannot be labelled by htmlFor — e.g. a Select
 *   trigger — wiring `aria-labelledby={labelId}` and
 *   `aria-describedby={error ? errorId : hintId}` (or undefined) on it.
 *
 * Use the default mode whenever the control is a real form element that
 * takes an `id` (Input, Textarea, native select, …). Use "labelledBy"
 * only when htmlFor cannot reach the focusable element.
 */
export type FieldProps = FieldBaseProps &
  (
    | { labelMode?: "for"; controlId: string; children: ReactNode }
    | { labelMode: "labelledBy"; labelId: string; children: (ids: FieldRenderIds) => ReactNode }
  );

export function Field(props: FieldProps) {
  const { label, hint, error, required, className } = props;
  const labelledBy = props.labelMode === "labelledBy";
  const baseId = labelledBy ? props.labelId : props.controlId;
  const hintId = `${baseId}-hint`;
  const errorId = `${baseId}-error`;
  // Auto-wire accessibility attributes onto the control in the default
  // ("for") mode so every Field-backed input is announced correctly even
  // when the caller forgets the manual aria wiring. We never override an
  // attribute the caller already set.
  const describedBy = [hint ? hintId : null, error ? errorId : null].filter(Boolean).join(" ") || undefined;
  const rawChildren = props.children as ReactNode;
  const control =
    !labelledBy && isValidElement(rawChildren)
      ? cloneElement(rawChildren as ReactElement<Record<string, unknown>>, {
          "aria-invalid": (rawChildren as ReactElement<Record<string, unknown>>).props["aria-invalid"] ?? (error ? true : undefined),
          "aria-describedby": (rawChildren as ReactElement<Record<string, unknown>>).props["aria-describedby"] ?? describedBy,
          "aria-required": (rawChildren as ReactElement<Record<string, unknown>>).props["aria-required"] ?? (required ? true : undefined),
        })
      : rawChildren;
  const labelContent = (
    <>
      {label}
      {required && (
        <>
          {" "}
          <span aria-hidden="true" className="text-destructive">
            *
          </span>
        </>
      )}
    </>
  );
  return (
    <div className={cn("grid gap-1.5", className)}>
      {labelledBy ? <Label id={props.labelId}>{labelContent}</Label> : <Label htmlFor={props.controlId}>{labelContent}</Label>}
      {labelledBy ? (props.children as (ids: FieldRenderIds) => ReactNode)({ labelId: props.labelId, hintId, errorId }) : control}
      {hint && (
        <p id={hintId} className="text-xs text-muted-foreground">
          {hint}
        </p>
      )}
      {error && (
        <p id={errorId} className="text-xs font-medium text-destructive">
          {error}
        </p>
      )}
    </div>
  );
}
