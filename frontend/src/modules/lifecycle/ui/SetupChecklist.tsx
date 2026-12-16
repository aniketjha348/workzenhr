"use client";

// Owner onboarding checklist — shown at the top of the tenant dashboard while
// setup is incomplete. Dismissable (state managed by the parent).
import { Check, ChevronRight, X } from "lucide-react";
import { Card, CardContent } from "@/components/ui/card";
import { navigate } from "@/components/layout/router.client";
import { cn } from "@/shared/utils/cn";

export interface OnboardingItem {
  key: string;
  label: string;
  done: boolean;
  hint: string;
}

const ROUTES: Record<string, string> = {
  profile: "/app/settings",
  departments: "/app/organization",
  employees: "/app/employees",
  leaveTypes: "/app/leave",
  payrollRule: "/app/payroll",
  locations: "/app/organization",
};

export function SetupChecklist({ items, onDismiss }: { items: OnboardingItem[]; onDismiss: () => void }) {
  const done = items.filter((i) => i.done).length;
  const total = items.length;
  if (total === 0 || done === total) return null;

  return (
    <Card className="border-primary/30 shadow-xs">
      <CardContent className="p-5">
        <div className="flex items-start justify-between gap-3">
          <div>
            <p className="text-sm font-semibold">Set up your workspace</p>
            <p className="mt-0.5 text-xs text-muted-foreground">
              {done}/{total} complete — finish the basics to get the most out of WorkZen HR.
            </p>
          </div>
          <button
            onClick={onDismiss}
            className="rounded-md p-1 text-muted-foreground hover:bg-muted hover:text-foreground"
            aria-label="Dismiss setup checklist"
          >
            <X className="h-4 w-4" />
          </button>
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
                <button
                  aria-label={`Go to ${item.label}`}
                  onClick={() => navigate(ROUTES[item.key] ?? "/app/dashboard")}
                  className="mt-0.5 inline-flex shrink-0 items-center gap-0.5 text-xs font-semibold text-primary hover:underline"
                >
                  Go <ChevronRight className="h-3 w-3" />
                </button>
              )}
            </li>
          ))}
        </ul>
      </CardContent>
    </Card>
  );
}
