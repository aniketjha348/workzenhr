"use client";

// Dashboard — who's out card, split from DashboardPage.tsx.
import { CalendarCheck, CalendarOff } from "lucide-react";
import { EmptyState } from "@/components/shared/EmptyState";
import { FadeIn } from "@/components/shared/Motion";
import { UserAvatar } from "@/components/shared/UserAvatar";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { LeaveTypePill } from "@/modules/leave/ui/LeaveTypePill";
import { fmtDate } from "@/shared/utils/format";
import { navigate } from "@/components/layout/router.client";
import type { HolidayDTO } from "@/modules/attendance/types";
import type { WhosOutEntryDTO } from "@/modules/leave/types";

export function WhosOutCard({
  whosOut,
  whosOutTotal,
  upcomingHolidays,
}: {
  whosOut: WhosOutEntryDTO[];
  whosOutTotal: number;
  upcomingHolidays: HolidayDTO[];
}) {
  const more = Math.max(0, whosOutTotal - whosOut.length);
  return (
    <FadeIn className="h-full">
      <Card className="h-full gap-0 rounded-lg p-5 shadow-xs">
        <CardHeader className="flex flex-row items-start justify-between space-y-0 px-0 pb-4">
          <div>
            <CardTitle as="h3" className="flex items-center gap-2 text-base font-semibold">
              <CalendarOff className="h-5 w-5 shrink-0 text-info" aria-hidden="true" />
              Who&apos;s out today
            </CardTitle>
            <p className="mt-1 text-sm text-muted-foreground">Employees on approved leave covering today</p>
          </div>
          <Button
            type="button"
            variant="link"
            size="sm"
            data-compact=""
            className="h-auto p-0 text-xs"
            onClick={() => navigate("/app/leave")}
          >
            View all
          </Button>
        </CardHeader>
        <CardContent className="space-y-4 px-0">
          {whosOut.length === 0 ? (
            <EmptyState
              icon={CalendarCheck}
              title="Everyone's in today"
              description="No approved leave covers today."
              className="border-0 bg-transparent py-8"
            />
          ) : (
            <>
              <ul className="space-y-3">
                {whosOut.map((o) => (
                  <li key={o.employeeId} className="flex items-center gap-3 rounded-lg bg-muted p-3">
                    <UserAvatar name={o.name} />
                    <div className="min-w-0 flex-1">
                      <p className="truncate text-sm font-medium">{o.name}</p>
                      <p className="text-xs text-muted-foreground">back on {fmtDate(o.returnsOn)}</p>
                    </div>
                    <LeaveTypePill name={o.leaveTypeName} colorKey={o.colorKey} className="shrink-0" />
                  </li>
                ))}
              </ul>
              {more > 0 && <p className="text-xs text-muted-foreground">+{more} more on leave today</p>}
            </>
          )}
          {upcomingHolidays.length > 0 && (
            <div className="border-t border-border pt-4">
              <p className="mb-2 text-sm font-semibold text-foreground">Upcoming holidays</p>
              <ul className="space-y-2">
                {upcomingHolidays.map((h) => (
                  <li key={h.id} className="flex items-center justify-between gap-3 rounded-lg bg-muted p-3">
                    <span className="text-sm font-medium">{h.name}</span>
                    <span className="shrink-0 text-xs text-muted-foreground">{fmtDate(h.date)}</span>
                  </li>
                ))}
              </ul>
            </div>
          )}
        </CardContent>
      </Card>
    </FadeIn>
  );
}
