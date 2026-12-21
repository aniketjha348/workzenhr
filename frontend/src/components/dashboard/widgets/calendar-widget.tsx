"use client";

// CalendarWidget (Task C3): a dependency-free MONDAY-FIRST month grid
// built from an `events` prop (no new calendar dep). 42 cells (6 weeks)
// with other-month days muted; events render as chips in their local
// date cell. Month paging is uncontrolled (`initialMonth` + internal
// state) unless a controlled `month` + `onMonthChange` pair is given.
//
// Zero events is NOT the empty state — a calendar with no events is
// still a calendar (grid + "No events this month." note). The shared
// empty state appears only for an explicit `empty` prop.

import { useMemo, useState, type ReactNode } from "react";
import { ChevronLeft, ChevronRight, type LucideIcon } from "lucide-react";

import { Button } from "@/components/ui/button";
import { cn } from "@/shared/utils/cn";
import type { WidgetGridConfig } from "@/lib/widgets/types";

import {
  WidgetShell,
  WidgetStateView,
  hasWidgetState,
  type WidgetStateProps,
} from "./widget-shell";

export interface CalendarWidgetEvent {
  id?: string;
  title: string;
  /** Date instance or string ("2026-01-10" parsed as a LOCAL date). */
  date: string | Date;
  description?: string;
}

export interface CalendarWidgetProps extends WidgetStateProps {
  title: string;
  icon?: LucideIcon;
  subtitle?: string;
  action?: ReactNode;
  exportSlot?: ReactNode;
  events: readonly CalendarWidgetEvent[];
  /** Uncontrolled starting month (default: current month). */
  initialMonth?: Date;
  /** Controlled month; pair with onMonthChange. */
  month?: Date;
  onMonthChange?: (month: Date) => void;
  onEventSelect?: (event: CalendarWidgetEvent) => void;
  gridConfig?: WidgetGridConfig;
  className?: string;
}

const WEEKDAYS = ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"] as const;
const MONTHS = [
  "January", "February", "March", "April", "May", "June",
  "July", "August", "September", "October", "November", "December",
] as const;

/** Parse an event date to a local Date, or null when unparseable. */
function parseEventDate(value: string | Date): Date | null {
  if (value instanceof Date) return Number.isNaN(value.getTime()) ? null : value;
  const iso = /^(\d{4})-(\d{2})-(\d{2})/.exec(value);
  if (iso) return new Date(Number(iso[1]), Number(iso[2]) - 1, Number(iso[3]));
  const parsed = new Date(value);
  return Number.isNaN(parsed.getTime()) ? null : parsed;
}

function dayKey(d: Date): string {
  return `${d.getFullYear()}-${d.getMonth()}-${d.getDate()}`;
}

function startOfMonth(d: Date): Date {
  return new Date(d.getFullYear(), d.getMonth(), 1);
}

export function CalendarWidget({
  title,
  icon,
  subtitle,
  action,
  exportSlot,
  events,
  initialMonth,
  month,
  onMonthChange,
  onEventSelect,
  loading,
  empty,
  error,
  onRetry,
  emptyTitle,
  emptyDescription,
  gridConfig,
  className,
}: CalendarWidgetProps) {
  const [internalMonth, setInternalMonth] = useState<Date>(() =>
    startOfMonth(initialMonth ?? new Date()),
  );
  const currentMonth = month ? startOfMonth(month) : internalMonth;
  const showState = hasWidgetState({ loading, error, empty: empty === true });

  const monthLabel = `${MONTHS[currentMonth.getMonth()]} ${currentMonth.getFullYear()}`;

  const goToMonth = (next: Date) => {
    const normalized = startOfMonth(next);
    if (!month) setInternalMonth(normalized);
    onMonthChange?.(normalized);
  };
  const previous = <Button type="button" variant="ghost" size="icon" aria-label="Previous month" onClick={() => goToMonth(new Date(currentMonth.getFullYear(), currentMonth.getMonth() - 1, 1))}><ChevronLeft aria-hidden="true" /></Button>;
  const next = <Button type="button" variant="ghost" size="icon" aria-label="Next month" onClick={() => goToMonth(new Date(currentMonth.getFullYear(), currentMonth.getMonth() + 1, 1))}><ChevronRight aria-hidden="true" /></Button>;

  // Monday-first 42-cell window covering the current month.
  const monthTime = currentMonth.getTime();
  const days = useMemo(() => {
    const firstOfMonth = new Date(monthTime);
    const mondayOffset = (firstOfMonth.getDay() + 6) % 7;
    const gridStart = new Date(firstOfMonth.getFullYear(), firstOfMonth.getMonth(), 1 - mondayOffset);
    return Array.from({ length: 42 }, (_, i) =>
      new Date(gridStart.getFullYear(), gridStart.getMonth(), gridStart.getDate() + i),
    );
  }, [monthTime]);

  const { eventsByDay, eventsInMonth } = useMemo(() => {
    const byDay = new Map<string, { event: CalendarWidgetEvent; date: Date }[]>();
    const inMonth: { event: CalendarWidgetEvent; date: Date }[] = [];
    const targetMonth = currentMonth.getMonth();
    const targetYear = currentMonth.getFullYear();
    for (const event of events) {
      const date = parseEventDate(event.date);
      if (!date) continue;
      const entry = { event, date };
      const k = dayKey(date);
      const bucket = byDay.get(k);
      if (bucket) bucket.push(entry);
      else byDay.set(k, [entry]);
      if (date.getMonth() === targetMonth && date.getFullYear() === targetYear) {
        inMonth.push(entry);
      }
    }
    return { eventsByDay: byDay, eventsInMonth: inMonth };
  }, [events, currentMonth]);

  return (
    <WidgetShell
      title={title}
      icon={icon}
      subtitle={subtitle}
      action={action}
      exportSlot={exportSlot}
      gridConfig={gridConfig}
      fallbackMinRows={3}
      className={className}
    >
      {showState ? (
        <WidgetStateView
          title={title}
          loading={loading}
          error={error}
          onRetry={onRetry}
          empty={empty === true}
          emptyTitle={emptyTitle}
          emptyDescription={emptyDescription}
        />
      ) : (
        <>
          <div className="flex items-center justify-between gap-2">
            {previous}
            <h4 className="text-sm font-semibold">{monthLabel}</h4>
            {next}
          </div>
          <div className="min-h-0 flex-1 overflow-auto">
            <table aria-label={monthLabel} className="w-full min-w-0 table-fixed border-collapse sm:min-w-[26rem]">
              <thead>
                <tr>
                  {WEEKDAYS.map((day) => (
                    <th key={day} scope="col" className="text-muted-foreground px-1 py-1 text-left text-xs font-medium">
                      {day}
                    </th>
                  ))}
                </tr>
              </thead>
              <tbody>
                {Array.from({ length: 6 }).map((_, rowIndex) => (
                  <tr key={rowIndex}>
                    {days.slice(rowIndex * 7, rowIndex * 7 + 7).map((day) => {
                      const inMonth = day.getMonth() === currentMonth.getMonth();
                      // Adjacent-month filler days stay blank (their events
                      // appear when that month is paged to).
                      const dayEvents = inMonth ? (eventsByDay.get(dayKey(day)) ?? []) : [];
                      const dateLabel = `${MONTHS[day.getMonth()]} ${day.getDate()}, ${day.getFullYear()}`;
                      return (
                        <td
                          key={day.toISOString()}
                          data-calendar-day
                          aria-label={dateLabel}
                          className="border-border/60 h-14 border-t align-top"
                        >
                          <span className={cn("block px-1 pt-1 text-xs tabular-nums", !inMonth && "text-muted-foreground/60")}>
                            {day.getDate()}
                          </span>
                          <div className="mt-0.5 space-y-1 px-0.5 pb-1">
                          {dayEvents.slice(0, 2).map(({ event }, eventIndex) => {
                            const chipClass =
                              "bg-primary/10 text-primary-strong block min-h-6 w-full truncate rounded px-1 py-1 text-left text-2xs leading-4";
                            const label = `${event.title} on ${dateLabel}`;
                            return onEventSelect ? (
                              <button
                                key={event.id ?? `${eventIndex}-${event.title}`}
                                type="button"
                                data-compact=""
                                aria-label={label}
                                title={event.title}
                                onClick={() => onEventSelect(event)}
                                className={cn(chipClass, "cursor-pointer hover:bg-primary/20")}
                              >
                                {event.title}
                              </button>
                            ) : (
                              <span
                                key={event.id ?? `${eventIndex}-${event.title}`}
                                aria-label={label}
                                title={event.title}
                                className={chipClass}
                              >
                                {event.title}
                              </span>
                            );
                          })}
                          </div>
                          {dayEvents.length > 2 ? (
                            <span className="text-muted-foreground block px-1 text-2xs">
                              +{dayEvents.length - 2} more
                            </span>
                          ) : null}
                        </td>
                      );
                    })}
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          {eventsInMonth.length === 0 ? (
            <p className="text-muted-foreground text-xs">No events this month.</p>
          ) : null}
        </>
      )}
    </WidgetShell>
  );
}
