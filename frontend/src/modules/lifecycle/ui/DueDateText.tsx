"use client";

// WorkZen HR — task due-date text with overdue highlighting. Split from
// lifecycle-bits.tsx (Wave 10, plan §6).
import { daysUntil, fmtDate } from "@/shared/utils/format";

/** Due date with amber overdue highlighting; completed tasks render muted. */
export function DueDateText({ date, done = false }: { date: string | null; done?: boolean }) {
  if (!date) return <span className="text-muted-foreground">No due date</span>;
  const days = daysUntil(date);
  if (days === null) return <span className="text-muted-foreground">{fmtDate(date)}</span>;
  if (!done && days < 0) {
    return (
      <span className="font-medium text-warning dark:text-warning">
        {fmtDate(date)} · {days === -1 ? "1 day overdue" : `${-days} days overdue`}
      </span>
    );
  }
  if (!done && days === 0) {
    return <span className="font-medium text-warning dark:text-warning">{fmtDate(date)} · due today</span>;
  }
  return <span className="text-muted-foreground">{fmtDate(date)}</span>;
}
