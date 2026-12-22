// Team F (Reports) characterization tests.
// Pins the permission-gated KPI/card behavior landed in the F-Reports audit
// fixes (audit-reports.md; brief task-F-reports-notifications-brief.md):
// - DashboardKpis: leave KPI requires canViewLeave (leave:read_all), the
//   recruitment KPI requires canViewRecruitment (recruitment:read); both
//   degrade to an em-dash with a "requires <perm>" hint and no navigation.
// - LeaveSummaryCard / PendingLeavesCard hide their leave links unless
//   canViewLeave.
// - Absence meter is exposed as role="meter" with a named value.
import { describe, expect, test } from "bun:test";
import { render } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { DashboardKpis } from "@/modules/reports/ui/DashboardKpis";
import { LeaveSummaryCard } from "@/modules/reports/ui/LeaveSummaryCard";
import { PendingLeavesCard } from "@/modules/reports/ui/PendingLeavesCard";
import type { OverviewDTO } from "@/modules/reports/ui/DashboardShared";
import type { LeaveRequestDTO } from "@/modules/leave/types";

const overview = {
  kpis: {
    totalEmployees: 40,
    presentToday: 30,
    absentToday: 2,
    onLeaveToday: 3,
    pendingApprovals: 7,
    openPositions: 4,
  },
  attendanceTrend: [{ date: "2026-12-01", present: 30, absent: 2, onLeave: 3 }],
  deptDistribution: [],
  pendingLeaveRequests: [],
  whosOut: [],
  whosOutTotal: 0,
  upcomingHolidays: [],
  recentActivities: [],
  recruitmentSnapshot: { openJobs: 1, activeCandidates: 2, interviewsThisWeek: 0 },
} as unknown as OverviewDTO;

const leaveRequest = {
  id: "r1",
  employeeName: "Asha Rao",
  leaveTypeName: "Casual",
  days: 2,
  startDate: "2026-12-15",
  endDate: "2026-12-16",
  status: "PENDING",
} as unknown as LeaveRequestDTO;

describe("DashboardKpis permission gating", () => {
  test("without canViewLeave/canViewRecruitment the KPIs show em-dash + requires hint, not values", () => {
    const { container } = render(
      <DashboardKpis data={overview} canViewRecruitment={false} canViewLeave={false} />,
    );
    const text = container.textContent ?? "";
    expect(text).toContain("Restricted — ask admin");
    expect(text).not.toContain("requires leave:read_all");
    expect(text).not.toContain("requires recruitment:read");
    expect(text).not.toContain("awaiting decision");
    // Pending approvals value 7 must not leak when gated (label, then value).
    expect(text).not.toMatch(/Approvals pending\s*7/);
  });

  test("with permissions the KPIs show live values and hints", () => {
    const { container } = render(
      <DashboardKpis data={overview} canViewRecruitment canViewLeave />,
    );
    const text = container.textContent ?? "";
    expect(text).toContain("awaiting decision");
    expect(text).toContain("active requisitions");
    expect(text).not.toContain("Restricted — ask admin");
  });

  test("all six KPI tiles are navigable when their gates are open", () => {
    const { getAllByRole } = render(
      <DashboardKpis data={overview} canViewRecruitment canViewLeave canViewAttendance canViewEmployees />,
    );
    expect(getAllByRole("button").length).toBe(6);
  });

  test("absence meter exposes role=meter with a named value", () => {
    const { container } = render(
      <DashboardKpis data={overview} canViewRecruitment canViewLeave />,
    );
    const meter = container.querySelector('[role="meter"]');
    expect(meter).not.toBeNull();
    expect(meter?.getAttribute("aria-label")).toBe("Absence rate: 5%");
  });
});

describe("leave cards permission gating", () => {
  test("LeaveSummaryCard hides View details without canViewLeave", () => {
    const { container, rerender } = render(<LeaveSummaryCard requests={[leaveRequest]} canViewLeave={false} />);
    expect(container.textContent).not.toContain("View details");
    rerender(<LeaveSummaryCard requests={[leaveRequest]} canViewLeave />);
    expect(container.textContent).toContain("View details");
  });

  test("PendingLeavesCard hides the leave link without canViewLeave (approve stays gated by canApprove)", () => {
    const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    const wrap = (node: React.ReactNode) => <QueryClientProvider client={qc}>{node}</QueryClientProvider>;
    const { container, rerender } = render(
      wrap(<PendingLeavesCard requests={[leaveRequest]} canApprove={false} canViewLeave={false} />),
    );
    expect(container.textContent).not.toContain("View all");
    rerender(wrap(<PendingLeavesCard requests={[leaveRequest]} canApprove={false} canViewLeave />));
    expect(container.textContent).toContain("View all");
  });
});
