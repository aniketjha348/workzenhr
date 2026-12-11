"use client";

// WorkZen HR — Reports module: headcount, attendance, leave, payroll,
// attrition and recruitment analytics with CSV export per report.
import { format, subDays } from "date-fns";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions, useTenantSession } from "@/modules/auth/services/session-store.client";
import { todayStr } from "@/shared/utils/format";
import { PageHeader } from "@/components/shared/PageHeader";
import { RestrictedState } from "@/components/shared/RestrictedState";
import { SegmentedTabs } from "@/components/shared/SegmentedTabs";
import { useUrlString } from "@/shared/utils/use-url-state.client";
import { AttritionReport } from "./AttritionReport";
import { AttendanceReport } from "./AttendanceReport";
import { HeadcountReport } from "./HeadcountReport";
import { LeaveReport } from "./LeaveReport";
import { PayrollReport } from "./PayrollReport";
import { RecruitmentReport } from "./RecruitmentReport";

// URL Batch 3: strict YYYY-MM-DD calendar-date check for seeded from/to
// params — garbage values fall back to the defaults WITHOUT write-back.
function isDateParam(value: string): boolean {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(value)) return false;
  const [y, m, d] = value.split("-").map(Number);
  const date = new Date(y, m - 1, d);
  return date.getFullYear() === y && date.getMonth() === m - 1 && date.getDate() === d;
}

type TabKey = "headcount" | "attendance" | "leave" | "payroll" | "attrition" | "recruitment";

const TABS: { key: TabKey; label: string }[] = [
  { key: "headcount", label: "Headcount" },
  { key: "attendance", label: "Attendance" },
  { key: "leave", label: "Leave" },
  { key: "payroll", label: "Payroll" },
  { key: "attrition", label: "Attrition" },
  { key: "recruitment", label: "Recruitment" },
];

export default function ReportsPage() {
  const session = useTenantSession();
  const permissions = usePermissions();
  // Payroll tab requires either payroll:read_all or employees:read_salary (server double-gate).
  const canViewPayroll = hasPerm(permissions, "payroll:read_all") || hasPerm(permissions, "employees:read_salary");
  const tabs = TABS.filter((t) => t.key !== "payroll" || canViewPayroll);
  // URL Batch 3: tab/year/from/to live in the URL (defaults stripped).
  // Shared report filters live here so they survive tab switches (tabs unmount).
  // Invalid seeded values narrow to the defaults WITHOUT write-back.
  const [tabParam, setTabParam] = useUrlString("tab", "headcount");
  const tab: TabKey = tabs.some((t) => t.key === tabParam) ? (tabParam as TabKey) : tabs[0]?.key ?? "headcount";
  const currentYear = String(new Date().getFullYear());
  const allowedYears = [currentYear, String(Number(currentYear) - 1), String(Number(currentYear) - 2)];
  const [yearParam, setYearParam] = useUrlString("year", currentYear);
  const year = allowedYears.includes(yearParam) ? yearParam : currentYear;
  const defaultFrom = format(subDays(new Date(), 29), "yyyy-MM-dd");
  const defaultTo = todayStr();
  const [fromParam, setFromParam] = useUrlString("from", defaultFrom);
  const [toParam, setToParam] = useUrlString("to", defaultTo);
  const attendanceFrom = isDateParam(fromParam) ? fromParam : defaultFrom;
  const attendanceTo = isDateParam(toParam) ? toParam : defaultTo;

  if (!hasPerm(permissions, "reports:read")) {
    return (
      <>
        <PageHeader title="Reports" description="Workforce analytics across every module." />
        <RestrictedState what="view reports" />
      </>
    );
  }
  if (session?.tenant.features?.reports === false) {
    return (
      <>
        <PageHeader title="Reports" description="Workforce analytics across every module." />
        <RestrictedState what="use reports — it is not enabled on your plan" />
      </>
    );
  }

  return (
    <>
      <PageHeader title="Reports" description="Workforce analytics across headcount, time, payroll and hiring." />
      <SegmentedTabs tabs={tabs} active={tab} onChange={(k) => setTabParam(k)} />
      {tab === "headcount" && <HeadcountReport />}
      {tab === "attendance" && (
        <AttendanceReport
          from={attendanceFrom}
          to={attendanceTo}
          onFromChange={(v) => setFromParam(isDateParam(v) ? v : defaultFrom)}
          onToChange={(v) => setToParam(isDateParam(v) ? v : defaultTo)}
        />
      )}
      {tab === "leave" && <LeaveReport year={year} onYearChange={setYearParam} />}
      {tab === "payroll" && canViewPayroll && <PayrollReport year={year} onYearChange={setYearParam} />}
      {tab === "attrition" && <AttritionReport />}
      {tab === "recruitment" && <RecruitmentReport />}
    </>
  );
}
