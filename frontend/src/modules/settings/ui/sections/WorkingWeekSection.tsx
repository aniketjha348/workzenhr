"use client";

// Working week (weekly off days) — extracted verbatim from `OrganizationTab`
// in `SettingsPage.tsx`; state stays in the tab.
import type { Dispatch, SetStateAction } from "react";
import { CalendarDays } from "lucide-react";
import { cn } from "@/shared/utils/cn";
import { Label } from "@/components/ui/label";
import { WEEKDAY_OPTIONS } from "./organization-constants";

export function WorkingWeekSection({
  weeklyOffDays,
  setWeeklyOffDays,
}: {
  weeklyOffDays: number[];
  setWeeklyOffDays: Dispatch<SetStateAction<number[]>>;
}) {
  return (
    <div className="space-y-3 border-t pt-4">
      <div className="flex items-center gap-2">
        <CalendarDays className="h-4 w-4 text-primary-strong" />
        <p className="text-sm font-semibold">Working week</p>
      </div>
      <div className="space-y-1.5">
        <Label id="org-settings-weekly-off-label">Weekly off days</Label>
        <div role="group" aria-labelledby="org-settings-weekly-off-label" className="flex flex-wrap items-center gap-1.5">
          {WEEKDAY_OPTIONS.map((d) => {
            const selected = weeklyOffDays.includes(d.value);
            return (
              <button
                key={d.value}
                type="button"
                aria-pressed={selected}
                onClick={() =>
                  setWeeklyOffDays((prev) =>
                    prev.includes(d.value) ? prev.filter((x) => x !== d.value) : [...prev, d.value]
                  )
                }
                className={cn(
                  "rounded-md border px-3 py-1.5 text-xs font-medium transition-colors",
                  selected
                    ? "border-primary bg-primary/10 text-primary-strong"
                    : "border-border bg-card text-muted-foreground hover:border-primary/50 hover:text-foreground"
                )}
              >
                {d.label}
              </button>
            );
          })}
        </div>
        <p className="text-xs text-muted-foreground">
          {weeklyOffDays.length === 0
            ? "No weekly off — every day counts as a working day."
            : "Excluded from attendance finalization, leave day counts, and payroll working days."}
        </p>
      </div>
    </div>
  );
}
