"use client";

import type { ReactNode } from "react";
import { Card, CardContent, CardHeader } from "@/components/ui/card";
import { cn } from "@/shared/utils/cn";

// ---------- ChartCard ----------

export interface ChartCardProps {
  title: string;
  subtitle?: string;
  action?: ReactNode;
  /** Export affordance rendered beside `action` in the header (A3 slot; E3 fills it). */
  exportSlot?: ReactNode;
  children: ReactNode;
  className?: string;
  height?: number;
}

export function ChartCard({ title, subtitle, action, exportSlot, children, className, height = 260 }: ChartCardProps) {
  return (
    <Card className={cn(className)}>
      <CardHeader className="flex flex-row items-start justify-between gap-3 space-y-0 pb-3">
        <div className="min-w-0">
          <h3 className="truncate text-sm font-semibold leading-none tracking-tight">{title}</h3>
          {subtitle && <p className="mt-1.5 truncate text-xs text-muted-foreground">{subtitle}</p>}
        </div>
        {(action || exportSlot) && (
          <div className="flex shrink-0 items-center gap-2">
            {action}
            {exportSlot}
          </div>
        )}
      </CardHeader>
      <CardContent>
        <div style={{ height }} className="mt-1">
          {children}
        </div>
      </CardContent>
    </Card>
  );
}
