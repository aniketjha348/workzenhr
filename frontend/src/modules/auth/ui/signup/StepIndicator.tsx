"use client";

// Wizard step indicator — moved verbatim from `SignupPage.tsx`.
import { Check } from "lucide-react";
import { cn } from "@/shared/utils/cn";
import { STEP_LABELS } from "./signup-schema";

export function StepIndicator({ active }: { active: number }) {
  return (
    <ol aria-label="Signup progress" className="mt-8 flex items-center gap-1.5 sm:gap-3">
      {STEP_LABELS.map((label, i) => {
        const state = i < active ? "done" : i === active ? "current" : "todo";
        return (
          <li
            key={label}
            aria-current={state === "current" ? "step" : undefined}
            className="flex min-w-0 flex-1 items-center gap-1.5 sm:gap-3"
          >
            <span
              className={cn(
                "flex h-5 w-5 shrink-0 items-center justify-center rounded-full border text-xs font-semibold tabular-nums",
                state === "done" && "border-primary bg-primary text-primary-foreground",
                state === "current" && "border-primary text-primary-strong",
                state === "todo" && "border-border text-muted-foreground"
              )}
            >
              {state === "done" ? <Check className="h-3 w-3" aria-hidden="true" /> : i + 1}
            </span>
            <span
              className={cn(
                "truncate text-xs sm:text-xs",
                state === "current" ? "font-medium text-foreground" : "text-muted-foreground"
              )}
            >
              {label}
            </span>
            {i < STEP_LABELS.length - 1 && (
              <span className={cn("h-px flex-1", i < active ? "bg-primary/60" : "bg-border")} />
            )}
          </li>
        );
      })}
    </ol>
  );
}
