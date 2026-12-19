"use client";

// ESS — upcoming holidays card.
// Extracted verbatim from `EssPage.tsx` (behavior-preserving split).

import { CalendarDays } from "lucide-react";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { EmptyState } from "@/components/shared/EmptyState";
import { daysUntil, fmtDate } from "@/shared/utils/format";
import type { HolidayDTO } from "@/modules/attendance/types";


export function HolidaysCard({ holidays }: { holidays: HolidayDTO[] }) {
  const until = (date: string) => {
    const d = daysUntil(date);
    if (d === null) return "";
    if (d <= 0) return "today";
    if (d === 1) return "tomorrow";
    return `in ${d} days`;
  };
  return (
    <Card className="shadow-xs">
      <CardHeader className="pb-3">
        <CardTitle as="h3" className="text-sm font-medium">Upcoming holidays</CardTitle>
        <p className="mt-1 text-xs text-muted-foreground">Next dates on the company calendar</p>
      </CardHeader>
      <CardContent>
        {holidays.length === 0 ? (
          <EmptyState title="No upcoming holidays scheduled." className="py-6" />
        ) : (
          <ul className="divide-y">
            {holidays.map((h) => (
              <li key={h.id} className="flex items-center gap-3 py-2.5 first:pt-0 last:pb-0">
                <div className="flex h-9 w-9 shrink-0 items-center justify-center rounded-lg border bg-muted/40">
                  <CalendarDays className="h-4 w-4 text-primary" />
                </div>
                <div className="min-w-0 flex-1">
                  <p className="truncate text-sm font-medium">{h.name}</p>
                  <p className="text-xs text-muted-foreground">{fmtDate(h.date)}</p>
                </div>
                <span className="shrink-0 text-xs font-medium text-primary">{until(h.date)}</span>
              </li>
            ))}
          </ul>
        )}
      </CardContent>
    </Card>
  );
}
