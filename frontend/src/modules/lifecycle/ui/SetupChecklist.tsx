"use client";

// Owner onboarding checklist — shown at the top of the tenant dashboard while
// setup is incomplete. Dismissable (state managed by the parent).
import { Check, ChevronRight, X } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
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

export function SetupChecklist({ items, onDismiss }: { items: OnboardingItem[]; onDismiss: () => void }) {
  const done = items.filter((i) => i.done).length;
  const total = items.length;
  if (total === 0 || done === total) return null;

  return (
    <Card className="border-primary/30">
      <CardContent className="p-5">
        <div className="flex items-start justify-between gap-3">
          <div>
            <h2 className="text-sm font-semibold">Set up your workspace</h2>
            <p className="mt-0.5 text-xs text-muted-foreground">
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
          className="mt-3 h-1.5 overflow-hidden rounded-full bg-muted"
          role="progressbar"
          aria-valuenow={Math.round((done / total) * 100)}
          aria-valuemin={0}
          aria-valuemax={100}
          aria-label={`Workspace setup: ${done} of ${total} complete`}
        >
          <div className="h-full rounded-full bg-primary transition-[width] duration-200" style={{ width: `${(done / total) * 100}%` }} />
        </div>

        <ul className="mt-4 grid gap-2 sm:grid-cols-2">
          {items.map((item) => (
            <li
              key={item.key}
              className={cn("flex items-start gap-3 rounded-lg border p-3", item.done ? "border-primary/20 bg-primary/5" : "bg-card")}
            >
              {item.done ? (
                <span className="mt-0.5 flex h-5 w-5 shrink-0 items-center justify-center rounded-full bg-primary text-primary-foreground">
                  <Check className="h-3 w-3" />
                </span>
              ) : (
                <span className="mt-0.5 h-5 w-5 shrink-0 rounded-full border-2 border-muted-foreground/40" />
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
                  aria-label={`Go to ${item.label}`}
                  onClick={() => navigate(ROUTES[item.key] ?? "/app/dashboard")}
                  className="mt-0.5 h-auto shrink-0 gap-0.5 p-0 text-xs font-semibold"
                >
                  Go <ChevronRight className="h-3 w-3" aria-hidden="true" />
                </Button>
              )}
            </li>
          ))}
        </ul>
      </CardContent>
    </Card>
  );
}
