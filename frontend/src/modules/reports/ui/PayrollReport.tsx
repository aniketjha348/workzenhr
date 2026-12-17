"use client";

// Reports — Payroll report, split from ReportsPage.tsx.
import { Suspense, useMemo } from "react";
import { useQuery } from "@tanstack/react-query";
import { Banknote, CalendarCheck, TrendingUp } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { CHART, inr } from "@/shared/utils/format";
import type { PayrollReport } from "@/modules/reports/types";
import { ChartCard } from "@/components/shared/ChartCard";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { EmptyState } from "@/components/shared/EmptyState";
import { KpiSkeleton } from "@/components/shared/KpiSkeleton";
import { StatCard } from "@/components/shared/StatCard";
import { BarsSkeleton, ChartFallback, ReportYearHeader, SimpleLineChart, shortMonth } from "./ReportsShared";

const PAYROLL_BY_MONTH_COLUMNS: Column<PayrollReport["byMonth"][number]>[] = [
  { key: "month", header: "Month", render: (m) => <span className="font-medium">{shortMonth(m.month)}</span> },
  { key: "employees", header: "Employees" },
  { key: "gross", header: "Gross", render: (m) => inr(m.gross) },
  { key: "deductions", header: "Deductions", render: (m) => inr(m.deductions) },
  { key: "net", header: "Net", render: (m) => <span className="font-semibold">{inr(m.net)}</span> },
];

export function PayrollReport({ year, onYearChange }: { year: string; onYearChange: (value: string) => void }) {
  const q = useQuery({
    queryKey: ["report-payroll", year],
    queryFn: () => api.get<PayrollReport>(`/api/v1/tenant/reports/payroll?year=${year}`),
  });

  const chartData = useMemo(
    () => (q.data?.byMonth ?? []).map((m) => ({ ...m, label: shortMonth(m.month) })),
    [q.data]
  );

  return (
    <div className="space-y-6">
      <ReportYearHeader
        idPrefix="payroll-report"
        year={year}
        onYearChange={onYearChange}
        exportUrl={`/api/v1/tenant/reports/payroll?format=csv&year=${year}`}
        exportFilename="payroll-report.csv"
      />

      {q.error ? (
        <InlineErrorMessage message={q.error.message} error={q.error} onRetry={() => void q.refetch()} />
      ) : q.isLoading ? (
        <div className="space-y-6">
          <KpiSkeleton count={4} className="sm:grid-cols-2 lg:grid-cols-4" />
          <BarsSkeleton />
        </div>
      ) : q.data ? (
        <>
          <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
            <StatCard label="Net paid (year)" value={inr(q.data.summary.totalNetYTD, { compact: true })} icon={Banknote} iconClassName="text-primary" />
            <StatCard label="Average per run" value={inr(q.data.summary.avgMonthly, { compact: true })} icon={Banknote} iconClassName="text-info" />
            <StatCard label="Payroll runs" value={q.data.summary.runs} icon={CalendarCheck} iconClassName="text-primary" />
            <StatCard
              label="Gross vs net"
              value={inr(q.data.byMonth.reduce((s, m) => s + m.gross, 0), { compact: true })}
              hint={`Net ${inr(q.data.byMonth.reduce((s, m) => s + m.net, 0), { compact: true })}`}
              icon={TrendingUp}
              iconClassName="text-warning"
            />
          </div>

          <ChartCard
            title="Net payout trend"
            headingLevel="h2"
            subtitle={`Net disbursed per processed month · ${year}`}
            height={240}
            aria-label={`Line chart showing net payout trend across processed months in ${year}`}
          >
            {chartData.length === 0 ? (
              <EmptyState title="No payroll data" description="Net payouts will appear once payroll runs are processed." className="border-0 bg-transparent h-full" />
            ) : (
              <Suspense fallback={<ChartFallback />}>
                <SimpleLineChart
                  label={`Net payout trend, ${year}`}
                  description={`Net disbursed amount per processed month in ${year}.`}
                  xLabel="Month"
                  data={chartData}
                  series={[{ key: "net", name: "Net", color: CHART.primary }]}
                  yWidth={70}
                  marginLeft={4}
                  yTickFormatter={(v) => inr(v, { compact: true })}
                  tooltipFormatter={(v) => [inr(Number(v)), "Net"]}
                  valueFormatter={(v) => inr(Number(v))}
                />
              </Suspense>
            )}
          </ChartCard>

          <section className="space-y-3">
            <h2 className="text-sm font-semibold">Monthly breakdown</h2>
            <DataTable
              columns={PAYROLL_BY_MONTH_COLUMNS}
              rows={q.data.byMonth}
              rowKey={(m) => String(m.month)}
              emptyTitle={`No payroll runs in ${year}`}
              emptyDescription="Processed and approved runs will be summarized here."
              compact
            />
          </section>
        </>
      ) : null}
    </div>
  );
}
