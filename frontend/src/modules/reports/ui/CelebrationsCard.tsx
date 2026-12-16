"use client";

// Dashboard — celebrations card, split from DashboardPage.tsx.
import { useState } from "react";
import { Award, Cake } from "lucide-react";
import { UserAvatar } from "@/components/shared/UserAvatar";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { fmtDate } from "@/shared/utils/format";
import { cn } from "@/shared/utils/cn";
import type { OverviewDTO } from "./DashboardShared";

export function CelebrationsCard({ data }: { data: OverviewDTO }) {
  const { upcomingBirthdays, upcomingAnniversaries } = data;
  const [now] = useState(() => Date.now());
  const soon = (date: string) => {
    const diff = Math.round((new Date(`${date}T00:00:00`).getTime() - now) / 86400000);
    return diff >= 0 && diff <= 7;
  };

  return (
    <Card className="shadow-xs">
      <CardHeader className="pb-3">
        <CardTitle className="text-sm font-medium">Upcoming celebrations</CardTitle>
        <p className="text-xs text-muted-foreground">Birthdays and work anniversaries in the next 30 days</p>
      </CardHeader>
      <CardContent className="space-y-4">
        {upcomingBirthdays.length === 0 && upcomingAnniversaries.length === 0 ? (
          <p className="py-8 text-center text-sm text-muted-foreground">No upcoming celebrations in the next 30 days.</p>
        ) : (
          <>
            {upcomingBirthdays.length > 0 && (
              <div>
                <p className="mb-2 text-xs font-semibold uppercase tracking-wide text-muted-foreground">Birthdays</p>
                <ul className="space-y-2.5">
                  {upcomingBirthdays.map((b) => (
                    <li key={b.employeeId} className="flex items-center gap-3">
                      <UserAvatar name={b.name} />
                      <div className="min-w-0 flex-1">
                        <p className="truncate text-sm font-medium">{b.name}</p>
                        <p className="text-xs text-muted-foreground">{fmtDate(b.date)} · turning {b.turning}</p>
                      </div>
                      <span className="flex items-center gap-1.5">
                        <Cake
                          className={cn("h-4 w-4 shrink-0", soon(b.date) ? "text-danger" : "text-muted-foreground/50")}
                          aria-hidden="true"
                        />
                        {soon(b.date) && <span className="sr-only">(within 7 days)</span>}
                      </span>
                    </li>
                  ))}
                </ul>
              </div>
            )}
            {upcomingAnniversaries.length > 0 && (
              <div>
                <p className="mb-2 text-xs font-semibold uppercase tracking-wide text-muted-foreground">Work anniversaries</p>
                <ul className="space-y-2.5">
                  {upcomingAnniversaries.map((a) => (
                    <li key={a.employeeId} className="flex items-center gap-3">
                      <UserAvatar name={a.name} />
                      <div className="min-w-0 flex-1">
                        <p className="truncate text-sm font-medium">{a.name}</p>
                        <p className="text-xs text-muted-foreground">{fmtDate(a.date)} · {a.years} {a.years === 1 ? "year" : "years"}</p>
                      </div>
                      <Award className="h-4 w-4 shrink-0 text-warning" aria-hidden="true" />
                    </li>
                  ))}
                </ul>
              </div>
            )}
          </>
        )}
      </CardContent>
    </Card>
  );
}
