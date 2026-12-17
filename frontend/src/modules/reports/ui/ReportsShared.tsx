"use client";

// Reports — shared pieces (lazy charts, month helpers, export button,
// grid/skeleton helpers). Split from ReportsPage.tsx.
import { lazy, useState } from "react";
import { toast } from "sonner";
import { Download } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { MutButton } from "@/components/shared/MutButton";
import { Card, CardContent } from "@/components/ui/card";
import { Label } from "@/components/ui/label";
import { Segmented } from "@/components/shared/SegmentedTabs";
import { Skeleton } from "@/components/ui/skeleton";

// Recharts (~170KB compressed) loads lazily with the first chart a
// report tab actually renders; report shells/KPIs paint immediately.
export const GradientAreaChart = lazy(() =>
  import("@/components/shared/Charts").then((m) => ({ default: m.GradientAreaChart })),
);
export const SimpleBarChart = lazy(() =>
  import("@/components/shared/Charts").then((m) => ({ default: m.SimpleBarChart })),
);
export const SimpleLineChart = lazy(() =>
  import("@/components/shared/Charts").then((m) => ({ default: m.SimpleLineChart })),
);
export function ChartFallback() {
  return <div className="h-full w-full animate-pulse rounded-md bg-muted/40" aria-hidden />;
}

const MONTHS_SHORT = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"];

export function monthLabel(value: string): string {
  const [y, m] = value.split("-");
  const idx = Number(m) - 1;
  return MONTHS_SHORT[idx] ? `${MONTHS_SHORT[idx]} '${y.slice(2)}` : value;
}

export function shortMonth(value: number): string {
  return MONTHS_SHORT[value - 1] ?? String(value);
}

export function ExportButton({ url, filename }: { url: string; filename: string }) {
  const [busy, setBusy] = useState(false);
  return (
    <MutButton
      variant="outline"
      size="sm"
      loading={busy}
      onClick={async () => {
        try {
          setBusy(true);
          await api.download(url, filename);
        } catch (err) {
          toast.error(err instanceof Error ? err.message : "Export failed.");
        } finally {
          setBusy(false);
        }
      }}
    >
      <Download className="mr-1.5 h-4 w-4" /> Export CSV
    </MutButton>
  );
}

/**
 * Year selector + CSV export header shared by the reports that are scoped to
 * a fiscal year (leave, payroll, attendance). `idPrefix` keeps the
 * aria-labelledby wiring unique on a page that renders several reports.
 */
export function ReportYearHeader({
  idPrefix,
  year,
  onYearChange,
  exportUrl,
  exportFilename,
}: {
  idPrefix: string;
  year: string;
  onYearChange: (value: string) => void;
  exportUrl: string;
  exportFilename: string;
}) {
  const currentYear = new Date().getFullYear();
  const labelId = `${idPrefix}-year-label`;
  return (
    <div className="flex flex-wrap items-end justify-between gap-3">
      <div className="space-y-1.5">
        <Label id={labelId} className="text-xs text-muted-foreground">Year</Label>
        <Segmented
          aria-labelledby={labelId}
          value={year}
          onChange={onYearChange}
          options={[currentYear, currentYear - 1, currentYear - 2].map((y) => ({ value: String(y), label: String(y) }))}
        />
      </div>
      <ExportButton url={exportUrl} filename={exportFilename} />
    </div>
  );
}

export function ReportGrid({ children }: { children: React.ReactNode }) {
  return <div className="grid gap-4 md:grid-cols-2">{children}</div>;
}

export function BarsSkeleton() {
  return (
    <Card>
      <CardContent className="space-y-3 p-5">
        <Skeleton className="h-4 w-36" />
        {Array.from({ length: 5 }).map((_, i) => (
          <Skeleton key={i} className="h-5 w-full" />
        ))}
      </CardContent>
    </Card>
  );
}
