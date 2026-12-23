"use client";

// ERP TimetableGrid (ported from @erp/common data-display/TimetableGrid):
// day × time-slot planning grid with lock/unlock, slot click, shift and
// delete affordances. Rebuilt on WorkZen Card/Button/Badge/Skeleton with
// CSS transitions (reduced-motion safe).

import { useMemo, type ElementType, type ReactNode } from "react";
import { ArrowRightLeft, Calendar, CalendarDays, Clock, Lock, Plus, RefreshCw, Trash2, Unlock } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card } from "@/components/ui/card";
import { Skeleton } from "@/components/ui/skeleton";
import { cn } from "@/shared/utils/cn";

export interface TimetableSlotDisplay {
  id: string;
  dayOfWeek: number;
  slotNumber: number;
  title: string;
  subtitle?: string;
  type: string;
  startTime: string;
  endTime: string;
  color?: string;
  icon?: ReactNode;
  isLocked?: boolean;
  metadata?: { room?: string; [key: string]: unknown };
}

export interface TimetableGridProps {
  days: { value: number; label: string; shortLabel: string }[];
  timeSlots: { number: number; start: string; end: string; label?: string }[];
  slots: TimetableSlotDisplay[];
  onSlotClick?: (day: number, slotNumber: number, existingSlot?: TimetableSlotDisplay) => void;
  onSlotShift?: (slotId: string, toDay: number, toSlot: number) => void;
  onDeleteSlot?: (slotId: string) => void;
  onRefresh?: () => void;
  isRefreshing?: boolean;
  isLoading?: boolean;
  isLocked?: boolean;
  onToggleLock?: () => void;
  title?: string;
  subtitle?: string;
  slotTypeConfig?: Record<string, { bg: string; text: string; icon: ElementType }>;
  className?: string;
}

const DEFAULT_SLOT_CONFIG: Record<string, { bg: string; text: string; icon: ElementType }> = {
  REGULAR: { bg: "bg-primary/10", text: "text-primary-strong", icon: Calendar },
  BREAK: { bg: "bg-warning/10", text: "text-warning-foreground dark:text-warning", icon: Clock },
};

export function TimetableGrid({
  days,
  timeSlots,
  slots,
  onSlotClick,
  onSlotShift,
  onDeleteSlot,
  onRefresh,
  isRefreshing = false,
  isLoading = false,
  isLocked = false,
  onToggleLock,
  title,
  subtitle,
  slotTypeConfig = DEFAULT_SLOT_CONFIG,
  className,
}: TimetableGridProps) {
  const slotMap = useMemo(() => {
    const map = new Map<string, TimetableSlotDisplay>();
    slots.forEach((slot) => map.set(`${slot.dayOfWeek}-${slot.slotNumber}`, slot));
    return map;
  }, [slots]);

  if (isLoading) {
    return (
      <div className={cn("space-y-4", className)}>
        <div className="mb-2 flex items-center justify-between">
          <Skeleton className="h-8 w-48" />
          <Skeleton className="h-10 w-32" />
        </div>
        <div className="grid gap-2" style={{ gridTemplateColumns: `100px repeat(${days.length}, 1fr)` }}>
          {Array.from({ length: (timeSlots.length + 1) * (days.length + 1) }).map((_, i) => (
            <Skeleton key={i} className="h-20 rounded-lg" />
          ))}
        </div>
      </div>
    );
  }

  return (
    <div className={cn("flex flex-col space-y-4", className)}>
      <div className="flex flex-col justify-between gap-4 sm:flex-row sm:items-center">
        <div>
          {title && (
            <div className="flex items-center gap-2">
              <h2 className="text-xl font-bold uppercase tracking-tight text-foreground">{title}</h2>
              {isLocked && (
                <Badge variant="danger" className="h-5 py-0">
                  <Lock className="mr-1 h-2.5 w-2.5" aria-hidden="true" /> Locked
                </Badge>
              )}
            </div>
          )}
          {subtitle && <p className="text-xs font-medium text-muted-foreground">{subtitle}</p>}
        </div>

        <div className="flex items-center gap-3">
          {onRefresh && (
            <button
              type="button"
              onClick={onRefresh}
              disabled={isRefreshing}
              className="flex items-center gap-1 text-2xs font-bold uppercase text-primary-strong hover:underline disabled:opacity-50"
            >
              <RefreshCw className={cn("h-3 w-3", isRefreshing && "animate-spin")} aria-hidden="true" />
              Refresh Grid
            </button>
          )}
          {onToggleLock && (
            <Button variant={isLocked ? "destructive" : "outline"} size="sm" onClick={onToggleLock}>
              {isLocked ? <Lock className="h-3.5 w-3.5" aria-hidden="true" /> : <Unlock className="h-3.5 w-3.5" aria-hidden="true" />}
              {isLocked ? "Unlock Grid" : "Lock Grid"}
            </Button>
          )}
        </div>
      </div>

      <Card className="overflow-x-auto p-4">
        <div className="min-w-[800px]">
          <div className="grid gap-2" style={{ gridTemplateColumns: `100px repeat(${days.length}, 1fr)` }}>
            <div className="flex items-center justify-center rounded-lg bg-muted/50 p-3">
              <CalendarDays className="h-4 w-4 text-muted-foreground/60" aria-hidden="true" />
            </div>
            {days.map((day) => (
              <div key={day.value} className="rounded-lg border border-primary/10 bg-primary/5 p-3 text-center">
                <span className="text-xs font-bold uppercase tracking-wider text-primary-strong">{day.label}</span>
              </div>
            ))}
          </div>

          <div className="mt-3 space-y-2">
            {timeSlots.map((timeSlot) => (
              <div key={timeSlot.number} className="grid gap-2" style={{ gridTemplateColumns: `100px repeat(${days.length}, 1fr)` }}>
                <div className="flex flex-col items-center justify-center rounded-lg border border-border/60 bg-muted/30 p-3">
                  <span className="text-2xs font-bold text-foreground">{timeSlot.start}</span>
                  <div className="my-1 h-px w-4 bg-border" />
                  <span className="text-2xs font-bold text-foreground">{timeSlot.end}</span>
                  {timeSlot.label && (
                    <span className="mt-1 text-2xs font-bold uppercase text-muted-foreground">{timeSlot.label}</span>
                  )}
                </div>

                {days.map((day) => {
                  const slot = slotMap.get(`${day.value}-${timeSlot.number}`);
                  const config = slot ? slotTypeConfig[slot.type] || DEFAULT_SLOT_CONFIG.REGULAR : null;
                  const Icon = config?.icon || Calendar;
                  return (
                    <div
                      key={`${day.value}-${timeSlot.number}`}
                      role={!isLocked ? "button" : undefined}
                      tabIndex={!isLocked ? 0 : undefined}
                      onClick={() => !isLocked && onSlotClick?.(day.value, timeSlot.number, slot)}
                      onKeyDown={(e) => {
                        if (!isLocked && (e.key === "Enter" || e.key === " ")) {
                          e.preventDefault();
                          onSlotClick?.(day.value, timeSlot.number, slot);
                        }
                      }}
                      className={cn(
                        "group relative min-h-[90px] rounded-lg border-2 p-2 transition-[color,background-color,border-color,box-shadow,transform,opacity] focus-visible:outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50",
                        slot
                          ? cn(config?.bg, "border-transparent shadow-xs")
                          : "cursor-pointer border-dashed border-border hover:border-primary/30 hover:bg-primary/5",
                        isLocked && slot && "cursor-default opacity-90",
                        !isLocked && "hover:shadow-pop motion-safe:hover:scale-[1.01]"
                      )}
                    >
                      {slot ? (
                        <div className="flex h-full flex-col">
                          <div className="mb-1 flex items-start justify-between">
                            <div className={cn("rounded-lg p-1.5", config?.bg, config?.text)}>
                              <Icon className="h-3.5 w-3.5" aria-hidden="true" />
                            </div>
                            {!isLocked && (
                              <div className="flex items-center gap-1 opacity-0 transition-opacity group-hover:opacity-100 group-focus-within:opacity-100 max-lg:opacity-100">
                                {onSlotShift && (
                                  <Button
                                    variant="ghost"
                                    size="icon"
                                    className="h-6 w-6"
                                    title="Shift/Swap"
                                    aria-label="Shift or swap slot"
                                    onClick={(e) => {
                                      e.stopPropagation();
                                      onSlotShift(slot.id, day.value, timeSlot.number);
                                    }}
                                  >
                                    <ArrowRightLeft className="h-3 w-3 text-muted-foreground" aria-hidden="true" />
                                  </Button>
                                )}
                                {onDeleteSlot && (
                                  <Button
                                    variant="ghost"
                                    size="icon"
                                    className="h-6 w-6 hover:bg-danger/10"
                                    aria-label="Delete slot"
                                    onClick={(e) => {
                                      e.stopPropagation();
                                      onDeleteSlot(slot.id);
                                    }}
                                  >
                                    <Trash2 className="h-3 w-3 text-danger" aria-hidden="true" />
                                  </Button>
                                )}
                              </div>
                            )}
                            {isLocked && <Lock className="mt-1 h-2.5 w-2.5 text-muted-foreground/50" aria-hidden="true" />}
                          </div>

                          <div className="mt-auto">
                            <p className={cn("line-clamp-1 text-xs font-bold uppercase", config?.text)}>{slot.title}</p>
                            {slot.subtitle && <p className="mt-0.5 truncate text-2xs font-bold text-muted-foreground">{slot.subtitle}</p>}
                          </div>

                          {slot.metadata?.room && (
                            <div className="absolute bottom-1.5 right-1.5">
                              <Badge variant="outline" className="bg-background/60 px-1 py-0 text-2xs backdrop-blur-sm">
                                R: {slot.metadata.room}
                              </Badge>
                            </div>
                          )}
                        </div>
                      ) : (
                        <div className="flex h-full items-center justify-center opacity-0 transition-[color,background-color,border-color,box-shadow,transform,opacity] group-hover:opacity-100 max-lg:opacity-100">
                          <div className="rounded-full bg-primary/10 p-2">
                            <Plus className="h-5 w-5 text-primary-strong" aria-hidden="true" />
                          </div>
                        </div>
                      )}
                    </div>
                  );
                })}
              </div>
            ))}
          </div>
        </div>
      </Card>

      <div className="flex flex-wrap items-center justify-between gap-4 px-2">
        <div className="flex flex-wrap gap-2">
          {Object.entries(slotTypeConfig).map(([type, config]) => (
            <div
              key={type}
              className={cn(
                "flex items-center gap-2 rounded-full border border-current/10 px-3 py-1 text-2xs font-bold uppercase tracking-tight",
                config.bg,
                config.text
              )}
            >
              <div className="h-1.5 w-1.5 rounded-full bg-current" />
              {type}
            </div>
          ))}
        </div>
        <div className="flex items-center gap-4 text-2xs font-bold uppercase text-muted-foreground">
          <div className="flex items-center gap-1.5">
            <div className="h-2.5 w-2.5 rounded border border-dashed border-border bg-primary/5" />
            <span>Empty Slot</span>
          </div>
          <div className="flex items-center gap-1.5">
            <div className="h-2.5 w-2.5 rounded bg-primary/20" />
            <span>Occupied</span>
          </div>
        </div>
      </div>
    </div>
  );
}
