"use client";

// WorkZen HR — stepped form shell for FormDialog.
//
// Owns only presentation + step navigation: the parent keeps the form state
// and decides what each step validates (validateStep) so the same wizard
// works for controlled state, RHF, or server-backed forms. Place it inside a
// <FormDialog footer={null}> — the wizard renders its own footer with
// Cancel + Back + Next/Submit, where Submit is the shared FormDialogSubmit
// (inherits the dialog's submit label and submitting spinner).
import { useEffect, useRef, type ReactNode } from "react";
import { ArrowLeft, Check } from "lucide-react";
import { Button } from "@/components/ui/button";
import { DialogFooter } from "@/components/ui/dialog";
import { cn } from "@/shared/utils/cn";
import { FormDialogCancel, FormDialogSubmit } from "./FormDialogParts";

export interface FormWizardStep {
  id: string;
  /** Short step name shown in the stepper and announced on step change. */
  title: string;
  content: ReactNode;
}

export interface FormWizardProps {
  steps: FormWizardStep[];
  /** Zero-based index of the visible step (parent-owned so Enter can advance). */
  current: number;
  onStepChange: (next: number) => void;
  /**
   * Validate the given step; return false to keep the user there.
   * The parent owns error rendering and focus — the wizard only blocks Next.
   */
  validateStep?: (index: number) => boolean;
  /** Let the user click an earlier step to go back to it. Default true. */
  allowStepJump?: boolean;
  /** Overrides the dialog's submit label on the final step. */
  submitLabel?: string;
  cancelLabel?: string;
  className?: string;
}

export function FormWizard({
  steps,
  current,
  onStepChange,
  validateStep,
  allowStepJump = true,
  submitLabel,
  cancelLabel,
  className,
}: FormWizardProps) {
  const safeCurrent = Math.min(Math.max(current, 0), steps.length - 1);
  const step = steps[safeCurrent];
  const isLast = safeCurrent === steps.length - 1;
  const headingRef = useRef<HTMLHeadingElement>(null);
  const mountedRef = useRef(false);

  // Move focus to the step heading when the visible step changes so
  // keyboard/screen-reader users land on the new step (not on the button
  // that advanced them). Skipped on first mount so opening the dialog keeps
  // its normal initial focus.
  useEffect(() => {
    if (!mountedRef.current) {
      mountedRef.current = true;
      return;
    }
    headingRef.current?.focus();
  }, [safeCurrent]);

  function next() {
    if (validateStep && !validateStep(safeCurrent)) return;
    if (!isLast) onStepChange(safeCurrent + 1);
  }

  function back() {
    if (safeCurrent > 0) onStepChange(safeCurrent - 1);
  }

  function jump(index: number) {
    if (index === safeCurrent) return;
    if (index < safeCurrent && allowStepJump) onStepChange(index);
  }

  return (
    <div className={cn("space-y-4", className)}>
      <nav aria-label="Form steps">
        <ol className="flex items-center gap-2">
          {steps.map((s, index) => {
            const done = index < safeCurrent;
            const active = index === safeCurrent;
            const clickable = done && allowStepJump;
            return (
              <li
                key={s.id}
                aria-current={active ? "step" : undefined}
                className="flex min-w-0 flex-1 items-center gap-2"
              >
                <button
                  type="button"
                  onClick={() => jump(index)}
                  disabled={!clickable}
                  className={cn(
                    "flex min-w-0 items-center gap-2 rounded-md outline-none focus-visible:ring-2 focus-visible:ring-ring/50 max-sm:min-h-11",
                    clickable ? "cursor-pointer" : "cursor-default"
                  )}
                >
                  <span
                    aria-hidden="true"
                    className={cn(
                      "flex h-6 w-6 shrink-0 items-center justify-center rounded-full border text-2xs font-semibold",
                      active
                        ? "border-primary bg-primary text-primary-foreground"
                        : done
                          ? "border-primary/40 bg-primary/10 text-primary-strong"
                          : "border-border text-muted-foreground"
                    )}
                  >
                    {done ? <Check className="h-3.5 w-3.5" /> : index + 1}
                  </span>
                  <span
                    className={cn(
                      "truncate text-xs font-medium",
                      active ? "text-foreground" : "text-muted-foreground"
                    )}
                  >
                    {s.title}
                  </span>
                </button>
                {index < steps.length - 1 && (
                  <span aria-hidden="true" className="h-px min-w-2 flex-1 bg-border" />
                )}
              </li>
            );
          })}
        </ol>
      </nav>

      <div role="group" aria-labelledby={`wizard-step-${step.id}`}>
        <h3
          id={`wizard-step-${step.id}`}
          ref={headingRef}
          tabIndex={-1}
          className="sr-only"
        >
          Step {safeCurrent + 1} of {steps.length}: {step.title}
        </h3>
        {step.content}
      </div>

      <DialogFooter className="gap-2 sm:justify-between">
        <div className="flex items-center">
          {safeCurrent > 0 && (
            <Button type="button" variant="ghost" onClick={back}>
              <ArrowLeft aria-hidden="true" className="h-4 w-4" />
              Back
            </Button>
          )}
        </div>
        <div className="flex items-center gap-2">
          <FormDialogCancel>{cancelLabel}</FormDialogCancel>
          {isLast ? (
            <FormDialogSubmit>{submitLabel}</FormDialogSubmit>
          ) : (
            <Button type="button" onClick={next}>
              Next
            </Button>
          )}
        </div>
      </DialogFooter>
    </div>
  );
}
