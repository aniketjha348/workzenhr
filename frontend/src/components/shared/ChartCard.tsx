"use client";

import type { ReactNode } from "react";
import { Card, CardContent, CardHeader } from "@/components/ui/card";
import { cn } from "@/shared/utils/cn";

// ---------- ChartCard ----------

export function ChartCard({
  title,
  subtitle,
  action,
  children,
  className,
  height = 260,
}: {
  title: string;
  subtitle?: string;
  action?: ReactNode;
  children: ReactNode;
  className?: string;
  height?: number;
}) {
  return (
    <Card className={cn(className)}>
      <CardHeader className="flex flex-row items-start justify-between gap-3 space-y-0 pb-3">
        <div className="min-w-0">
          <h3 className="truncate text-sm font-semibold leading-none tracking-tight">{title}</h3>
          {subtitle && <p className="mt-1.5 truncate text-xs text-muted-foreground">{subtitle}</p>}
        </div>
        {action}
      </CardHeader>
      <CardContent>
        <div style={{ height }} className="mt-1">
          {children}
        </div>
      </CardContent>
    </Card>
  );
}
