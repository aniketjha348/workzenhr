"use client"
import { useState } from "react"
import { money, compactMoney, periodLabel } from "@/lib/client/format"
import { PageHeader, StatCard, StatusBadge, DataTable, EmptyState, ErrorState, LoadingRows, type Column } from "@/components/hrms/primitives"
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs"
import { Button } from "@/components/ui/button"
import { useApi, downloadViaApi, ApiClientError } from "@/lib/client/api"
import { toast } from "sonner"
import { Users, FileText, Wallet, CalendarCheck, UserSearch, TrendingDown, Download, Inbox } from "lucide-react"
import { Bar, BarChart, CartesianGrid, Line, LineChart, ResponsiveContainer, Tooltip as ChartTooltip, XAxis, YAxis } from "recharts"

export function ReportsPage() {
  const [type, setType] = useState("headcount")
  const { data, loading, error, refresh } = useApi<Record<string, unknown>>(`/api/v1/tenant/reports?type=${type}`, [type])

  const exportCsv = async () => {
    try {
      await downloadViaApi(`/api/v1/tenant/reports/export?type=${type}`, `report_${type}_${new Date().toISOString().slice(0, 10)}.csv`)
    } catch (e) {
      toast.error(e instanceof ApiClientError ? e.message : "Export failed")
    }
  }

  // Panel-level empty states: a report can load successfully yet have no rows
  // (new workspace, no activity in the window, etc.).
  const panelEmpty = (title: string, description?: string) => (
    <div className="py-4"><EmptyState title={title} description={description} icon={<Inbox className="h-5 w-5" />} /></div>
  )

  const REPORTS = [
    { key: "headcount", label: "Headcount", icon: Users },
    { key: "attendance", label: "Attendance", icon: CalendarCheck },
    { key: "leave", label: "Leave", icon: FileText },
    { key: "payroll", label: "Payroll", icon: Wallet },
    { key: "attrition", label: "Attrition", icon: TrendingDown },
    { key: "recruitment", label: "Recruitment", icon: UserSearch },
  ]

  return (
    <div className="space-y-5">
      <PageHeader
        title="Reports & analytics"
        description="Computed live from your organization's data. CSV exports available per module."
        breadcrumbs={["Insights", "Reports"]}
        actions={
          <Button variant="outline" size="sm" className="border-stone-200" onClick={exportCsv} aria-label={`Export ${type} report as CSV`}>
            <Download className="mr-1.5 h-4 w-4" />CSV
          </Button>
        }
      />
      <Tabs value={type} onValueChange={setType}>
        <TabsList className="h-auto flex-wrap">
          {REPORTS.map((r) => <TabsTrigger key={r.key} value={r.key} className="text-sm"><r.icon className="mr-1.5 h-4 w-4" />{r.label}</TabsTrigger>)}
        </TabsList>
      </Tabs>

      {loading ? <LoadingRows rows={6} /> : error ? <ErrorState message={error} onRetry={refresh} /> : data ? (
        <div className="space-y-4">
          {type === "headcount" && (
            <>
              <div className="grid grid-cols-2 gap-4 sm:grid-cols-4">
                <StatCard label="Total employees" value={String(data.total)} />
                <StatCard label="Departments" value={String((data.byDepartment as Array<{ name: string; count: number }>).length)} />
              </div>
              <div className="rounded-lg border border-stone-200 bg-white p-5">
                <h3 className="mb-4 text-sm font-semibold">Hires — last 12 months</h3>
                {(data.hires as Array<{ month: string; count: number }>).length > 0 ? (
                  <div className="h-56">
                    <ResponsiveContainer width="100%" height="100%">
                      <BarChart data={data.hires as Array<{ month: string; count: number }>} margin={{ top: 4, right: 4, bottom: 0, left: -22 }}>
                        <CartesianGrid strokeDasharray="3 3" stroke="var(--border)" vertical={false} />
                        <XAxis dataKey="month" tick={{ fontSize: 11, fill: "var(--muted-foreground)" }} axisLine={false} tickLine={false} />
                        <YAxis tick={{ fontSize: 11, fill: "var(--muted-foreground)" }} axisLine={false} tickLine={false} allowDecimals={false} />
                        <ChartTooltip contentStyle={{ fontSize: 12, borderRadius: 8, border: "1px solid var(--border)", backgroundColor: "var(--card)", color: "var(--foreground)" }} />
                        <Bar dataKey="count" name="Hires" fill="var(--chart-1)" radius={[4, 4, 0, 0]} maxBarSize={22} />
                      </BarChart>
                    </ResponsiveContainer>
                  </div>
                ) : panelEmpty("No hires in the last 12 months")}
              </div>
              <div className="grid gap-4 sm:grid-cols-2">
                <div className="rounded-lg border border-stone-200 bg-white p-5">
                  <h3 className="mb-3 text-sm font-semibold">By department</h3>
                  {(data.byDepartment as Array<{ name: string; count: number }>).length ? (
                    <ul className="space-y-1.5 text-sm">
                      {(data.byDepartment as Array<{ name: string; count: number }>).map((d) => (
                        <li key={d.name} className="flex justify-between"><span className="text-stone-600">{d.name}</span><span className="font-medium tabular-nums">{d.count}</span></li>
                      ))}
                    </ul>
                  ) : panelEmpty("No departments to report")}
                </div>
                <div className="rounded-lg border border-stone-200 bg-white p-5">
                  <h3 className="mb-3 text-sm font-semibold">By employment type</h3>
                  {(data.byType as Array<{ type: string; count: number }>).length ? (
                    <ul className="space-y-1.5 text-sm">
                      {(data.byType as Array<{ type: string; count: number }>).map((d) => (
                        <li key={d.type} className="flex justify-between"><span className="text-stone-600">{d.type.replace(/_/g, " ").toLowerCase()}</span><span className="font-medium tabular-nums">{d.count}</span></li>
                      ))}
                    </ul>
                  ) : panelEmpty("No employment types to report")}
                </div>
              </div>
            </>
          )}

          {type === "attendance" && (
            <>
              <div className="grid grid-cols-2 gap-4 sm:grid-cols-3">
                <StatCard label="Attendance rate (30d)" value={`${data.attendanceRate}%`} tone="positive" />
                <StatCard label="Records" value={String(data.totalRecords)} />
              </div>
              <div className="rounded-lg border border-stone-200 bg-white p-5">
                <h3 className="mb-4 text-sm font-semibold">Daily attendance — last 14 days</h3>
                {(data.daily as Array<{ date: string; present: number; absent: number }>).length > 0 ? (
                  <div className="h-56">
                    <ResponsiveContainer width="100%" height="100%">
                      <BarChart data={data.daily as Array<{ date: string; present: number; absent: number }>} margin={{ top: 4, right: 4, bottom: 0, left: -22 }}>
                        <CartesianGrid strokeDasharray="3 3" stroke="var(--border)" vertical={false} />
                        <XAxis dataKey="date" tick={{ fontSize: 11, fill: "var(--muted-foreground)" }} axisLine={false} tickLine={false} />
                        <YAxis tick={{ fontSize: 11, fill: "var(--muted-foreground)" }} axisLine={false} tickLine={false} allowDecimals={false} />
                        <ChartTooltip contentStyle={{ fontSize: 12, borderRadius: 8, border: "1px solid var(--border)", backgroundColor: "var(--card)", color: "var(--foreground)" }} />
                        <Bar dataKey="present" name="Present" stackId="a" fill="var(--chart-1)" radius={[0, 0, 0, 0]} maxBarSize={22} />
                        <Bar dataKey="absent" name="Absent" stackId="a" fill="var(--status-danger)" radius={[4, 4, 0, 0]} maxBarSize={22} />
                      </BarChart>
                    </ResponsiveContainer>
                  </div>
                ) : panelEmpty("No attendance records in the last 14 days")}
              </div>
            </>
          )}

          {type === "leave" && (
            <div className="grid gap-4 sm:grid-cols-2">
              <div className="rounded-lg border border-stone-200 bg-white p-5">
                <h3 className="mb-3 text-sm font-semibold">By status</h3>
                {(data.byStatus as Array<{ status: string; count: number }>).length ? (
                  <ul className="space-y-1.5 text-sm">
                    {(data.byStatus as Array<{ status: string; count: number }>).map((s) => (
                      <li key={s.status} className="flex items-center justify-between"><StatusBadge status={s.status} /><span className="font-medium tabular-nums">{s.count}</span></li>
                    ))}
                  </ul>
                ) : panelEmpty("No leave requests to report")}
              </div>
              <div className="rounded-lg border border-stone-200 bg-white p-5">
                <h3 className="mb-3 text-sm font-semibold">By leave type</h3>
                {(data.byType as Array<{ name: string; count: number }>).length ? (
                  <ul className="space-y-1.5 text-sm">
                    {(data.byType as Array<{ name: string; count: number }>).map((s) => (
                      <li key={s.name} className="flex justify-between"><span className="text-stone-600">{s.name}</span><span className="font-medium tabular-nums">{s.count}</span></li>
                    ))}
                  </ul>
                ) : panelEmpty("No leave types to report")}
              </div>
            </div>
          )}

          {type === "payroll" && (
            <>
              <StatCard label="Total paid out" value={compactMoney(Number(data.totalPaid))} tone="positive" />
              <DataTable
                columns={[
                  { key: "period", header: "Period", render: (r) => <span className="font-medium">{periodLabel(String(r.period))}</span> },
                  { key: "status", header: "Status", render: (r) => <StatusBadge status={String(r.status)} /> },
                  { key: "employees", header: "Employees", render: (r) => <span className="tabular-nums">{String(r.employees)}</span> },
                  { key: "gross", header: "Gross", render: (r) => <span className="tabular-nums">{money(Number(r.gross))}</span> },
                  { key: "ded", header: "Deductions", render: (r) => <span className="tabular-nums text-rose-600">{money(Number(r.deductions))}</span> },
                  { key: "net", header: "Net", render: (r) => <span className="font-medium tabular-nums">{money(Number(r.net))}</span> },
                ] as Column<Record<string, unknown>>[]}
                rows={(data.runs as Array<Record<string, unknown>>) || []} pageSize={12} emptyTitle="No approved runs yet" />
            </>
          )}

          {type === "attrition" && (
            <>
              <div className="grid grid-cols-2 gap-4 sm:grid-cols-4">
                <StatCard label="Active employees" value={String(data.activeEmployees)} />
                <StatCard label="Total exits" value={String(data.totalExits)} tone="danger" />
                <StatCard label="Attrition rate" value={`${data.attritionRate}%`} tone="warning" />
                <StatCard label="Avg tenure" value={`${data.avgTenureMonths} mo`} />
              </div>
              <div className="rounded-lg border border-stone-200 bg-white p-5">
                <h3 className="mb-4 text-sm font-semibold">Exits — last 12 months</h3>
                {(data.exits as Array<{ month: string; count: number }>).length > 0 ? (
                  <div className="h-48">
                    <ResponsiveContainer width="100%" height="100%">
                      <LineChart data={data.exits as Array<{ month: string; count: number }>} margin={{ top: 4, right: 4, bottom: 0, left: -22 }}>
                        <CartesianGrid strokeDasharray="3 3" stroke="#e7e5e4" vertical={false} />
                        <XAxis dataKey="month" tick={{ fontSize: 11, fill: "#78716c" }} axisLine={false} tickLine={false} />
                        <YAxis tick={{ fontSize: 11, fill: "#78716c" }} axisLine={false} tickLine={false} allowDecimals={false} />
                        <ChartTooltip contentStyle={{ fontSize: 12, borderRadius: 8, border: "1px solid #e7e5e4" }} />
                        <Line type="monotone" dataKey="count" name="Exits" stroke="#e11d48" strokeWidth={2} dot={false} />
                      </LineChart>
                    </ResponsiveContainer>
                  </div>
                ) : panelEmpty("No exits in the last 12 months")}
              </div>
            </>
          )}

          {type === "recruitment" && (
            <div className="grid gap-4 sm:grid-cols-2">
              <div className="rounded-lg border border-stone-200 bg-white p-5">
                <h3 className="mb-3 text-sm font-semibold">Pipeline by stage</h3>
                {(data.byStage as Array<{ stage: string; count: number }>).length ? (
                  <ul className="space-y-1.5 text-sm">
                    {(data.byStage as Array<{ stage: string; count: number }>).map((s) => (
                      <li key={s.stage} className="flex items-center justify-between"><StatusBadge status={s.stage} /><span className="font-medium tabular-nums">{s.count}</span></li>
                    ))}
                  </ul>
                ) : panelEmpty("No applications in the pipeline")}
              </div>
              <div className="rounded-lg border border-stone-200 bg-white p-5">
                <h3 className="mb-3 text-sm font-semibold">Applications per job</h3>
                {(data.jobs as Array<{ title: string; applications: number }>).length ? (
                  <ul className="space-y-1.5 text-sm">
                    {(data.jobs as Array<{ title: string; applications: number }>).map((j) => (
                      <li key={j.title} className="flex justify-between"><span className="truncate text-stone-600">{j.title}</span><span className="font-medium tabular-nums">{j.applications}</span></li>
                    ))}
                  </ul>
                ) : panelEmpty("No job openings to report")}
              </div>
            </div>
          )}
        </div>
      ) : null}
    </div>
  )
}
