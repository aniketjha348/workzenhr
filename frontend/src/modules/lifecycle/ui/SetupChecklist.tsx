"use client";

// Owner onboarding checklist — shown at the top of the tenant dashboard while
// setup is incomplete. Dismissable (state managed by the parent).
import { Check, ChevronRight, ListChecks, X } from "lucide-react";
import { FadeIn } from "@/components/shared/Motion";
import { Button } from "@/components/ui/button";
import { navigate } from "@/components/layout/router.client";
import { cn } from "@/shared/utils/cn";

export interface OnboardingItem {
  key: string;
  label: string;
  done: boolean;
  hint: string;
}

// Mirrors the backend item order (OnboardingServiceImpl DEFERRED_ITEMS):
// org units → shift/holiday calendar → leave types → employees → structures.
const ROUTES: Record<string, string> = {
  profile: "/app/settings?tab=organization",
  departments: "/app/organization?tab=departments",
  locations: "/app/organization?tab=locations",
  shiftsAndHolidays: "/app/attendance?tab=shifts",
  leaveTypes: "/app/leave?tab=types",
  employees: "/app/employees",
  salaryStructures: "/app/payroll?tab=structures",
  payrollRule: "/app/payroll?tab=rules",
};

// Specific verbs for actions whose generic "Go" was ambiguous.
const ACTION_LABELS: Record<string, string> = {
  profile: "Complete profile",
  payrollRule: "Set up payroll",
};

export function SetupChecklist({ items, onDismiss }: { items: OnboardingItem[]; onDismiss: () => void }) {
  const done = items.filter((i) => i.done).length;
  const total = items.length;
  if (total === 0 || done === total) return null;

  return (
    <FadeIn>
      <section
        aria-labelledby="setup-checklist-title"
        className="rounded-lg border border-border bg-card p-5 shadow-xs"
      >
        <div className="flex items-start justify-between gap-3">
          <div>
            <h2 id="setup-checklist-title" className="flex items-center gap-2 text-lg font-semibold text-foreground">
              <ListChecks className="h-5 w-5 shrink-0 text-primary" aria-hidden="true" />
              Set up your workspace
            </h2>
            <p className="mt-1 text-sm text-muted-foreground">
              {done}/{total} complete — finish the basics to get the most out of WorkZen HR.
            </p>
          </div>
          <Button
            type="button"
            variant="ghost"
            size="icon"
            onClick={onDismiss}
            className="h-8 w-8 text-muted-foreground hover:text-foreground"
            aria-label="Dismiss setup checklist"
          >
            <X className="h-4 w-4" aria-hidden="true" />
          </Button>
        </div>

        <div
          className="mt-4 h-2 overflow-hidden rounded-full bg-muted"
          role="progressbar"
          aria-valuenow={Math.round((done / total) * 100)}
          aria-valuemin={0}
          aria-valuemax={100}
          aria-label={`Workspace setup: ${done} of ${total} complete`}
        >
          <div
            className="h-full w-full origin-left rounded-full bg-primary transition-transform duration-(--motion-duration-standard) motion-reduce:transition-none"
            style={{ transform: `scaleX(${done / total})` }}
          />
        </div>

        <ul className="mt-5 grid gap-3 sm:grid-cols-2">
          {items.map((item) => (
            <li
              key={item.key}
              className={cn(
                "flex items-start gap-3 rounded-lg border border-border p-3",
                item.done ? "bg-success-subtle/50" : "bg-muted",
              )}
            >
              {item.done ? (
                <span className="mt-0.5 flex h-5 w-5 shrink-0 items-center justify-center rounded-full bg-success text-success-foreground">
                  <Check className="h-3 w-3" />
                </span>
              ) : (
                <span className="mt-0.5 h-5 w-5 shrink-0 rounded-full border-2 border-border bg-card" />
              )}
              <div className="min-w-0 flex-1">
                <p className={cn("text-sm font-medium leading-snug", item.done && "text-muted-foreground")}>{item.label}</p>
                {!item.done && <p className="mt-0.5 text-xs text-muted-foreground">{item.hint}</p>}
              </div>
              {!item.done && (
                <Button
                  type="button"
                  variant="link"
                  size="sm"
                  data-compact=""
                  aria-label={ACTION_LABELS[item.key] ?? `Go to ${item.label}`}
                  onClick={() => navigate(ROUTES[item.key] ?? "/app/dashboard")}
                  className="mt-0.5 h-auto shrink-0 gap-0.5 whitespace-nowrap p-0 text-xs font-semibold"
                >
                  {ACTION_LABELS[item.key] ?? "Go"} <ChevronRight className="h-3 w-3" aria-hidden="true" />
                </Button>
              )}
            </li>
          ))}
        </ul>
      </section>
    </FadeIn>
  );
}
