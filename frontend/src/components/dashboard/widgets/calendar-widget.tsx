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

import { useState, type ReactNode } from "react";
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

function sameDay(a: Date, b: Date): boolean {
  return a.getFullYear() === b.getFullYear() && a.getMonth() === b.getMonth() && a.getDate() === b.getDate();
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
  const firstOfMonth = startOfMonth(currentMonth);
  const mondayOffset = (firstOfMonth.getDay() + 6) % 7;
  const gridStart = new Date(firstOfMonth.getFullYear(), firstOfMonth.getMonth(), 1 - mondayOffset);
  const days = Array.from({ length: 42 }, (_, i) =>
    new Date(gridStart.getFullYear(), gridStart.getMonth(), gridStart.getDate() + i),
  );
  const parsedEvents = events
    .map((event) => ({ event, date: parseEventDate(event.date) }))
    .filter((e): e is { event: CalendarWidgetEvent; date: Date } => e.date !== null);
  const eventsInMonth = parsedEvents.filter((e) => e.date.getMonth() === currentMonth.getMonth() && e.date.getFullYear() === currentMonth.getFullYear());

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
          <table aria-label={monthLabel} className="w-full table-fixed border-collapse">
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
                    const dayEvents = inMonth
                      ? parsedEvents.filter((e) => sameDay(e.date, day))
                      : [];
                    const dateLabel = `${MONTHS[day.getMonth()]} ${day.getDate()}, ${day.getFullYear()}`;
                    return (
                      <td
                        key={day.toISOString()}
                        data-calendar-day
                        aria-label={dateLabel}
                        className="border-border/60 h-12 border-t align-top"
                      >
                        <span className={cn("block px-1 pt-1 text-xs tabular-nums", !inMonth && "text-muted-foreground/60")}>
                          {day.getDate()}
                        </span>
                        {dayEvents.slice(0, 2).map(({ event }, eventIndex) => {
                          const chipClass =
                            "bg-primary/10 text-primary block w-full truncate rounded px-1 text-left text-[11px] leading-4";
                          const label = `${event.title} on ${dateLabel}`;
                          return onEventSelect ? (
                            <button
                              key={event.id ?? `${eventIndex}-${event.title}`}
                              type="button"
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
                        {dayEvents.length > 2 ? (
                          <span className="text-muted-foreground block px-1 text-[11px]">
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
          {eventsInMonth.length === 0 ? (
            <p className="text-muted-foreground text-xs">No events this month.</p>
          ) : null}
        </>
      )}
    </WidgetShell>
  );
}
