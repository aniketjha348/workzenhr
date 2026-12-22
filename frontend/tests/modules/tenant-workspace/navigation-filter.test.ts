import { describe, expect, test } from "bun:test";

import {
  NAV,
  isNavItemVisible,
  visibleNavGroups,
  type NavGroup,
  type NavItem,
} from "@/modules/tenant-workspace/services/navigation";
import { ROLE_PERMISSIONS } from "@/shared/permissions/permissions";

const ALL_FEATURES = {
  attendance: true,
  leave: true,
  payroll: true,
  recruitment: true,
  performance: true,
  documents: true,
  reports: true,
};
const ALL_MODULES = ["attendance", "leave", "payroll", "recruitment", "performance", "documents", "reports"];

function topLabels(groups: NavGroup[]): string[] {
  return groups.flatMap((g) => g.items.map((item) => item.label));
}

function findItem(groups: NavGroup[], label: string): NavItem | undefined {
  for (const group of groups) {
    for (const item of group.items) {
      if (item.label === label) return item;
      const child = item.children?.find((c) => c.label === label);
      if (child) return child;
    }
  }
  return undefined;
}

function childLabels(groups: NavGroup[], parentLabel: string): string[] {
  return findItem(groups, parentLabel)?.children?.map((child) => child.label) ?? [];
}

describe("tenant navigation permission filtering", () => {
  test("employee navigation hides manager and admin destinations", () => {
    const nav = visibleNavGroups(NAV, {
      permissions: ROLE_PERMISSIONS.EMPLOYEE,
      features: ALL_FEATURES,
      planModules: ALL_MODULES,
      devTools: false,
    });
    const labels = topLabels(nav);

    // Allowed self-service surfaces
    expect(labels).toContain("My Workspace");
    expect(labels).toContain("Expenses");
    expect(labels).toContain("Letters");
    expect(labels).toContain("Helpdesk");
    expect(labels).toContain("Announcements");
    expect(labels).toContain("Team feed");

    // No workforce/admin surfaces without the matching permission
    expect(labels).not.toContain("Dashboard");
    expect(labels).not.toContain("Employees");
    expect(labels).not.toContain("Approvals");
    expect(labels).not.toContain("Settings");
    expect(labels).not.toContain("Integrations");
    expect(labels).not.toContain("UI Kit");
    expect(labels).not.toContain("Recruitment");
    expect(labels).not.toContain("Reports");
    expect(labels).not.toContain("Assets");

    // Payroll is self-service only: no org-wide payroll runs or setup.
    expect(childLabels(nav, "Payroll")).toEqual(["My Payslips"]);

    // Attendance admin tabs stay hidden for employees.
    const attendance = childLabels(nav, "Attendance");
    expect(attendance).toContain("My Attendance");
    expect(attendance).toContain("Records");
    expect(attendance).not.toContain("Today");
    expect(attendance).not.toContain("Shifts");
    expect(attendance).not.toContain("Holidays");
    expect(attendance).not.toContain("Biometric");
    expect(attendance).not.toContain("Work from Home");
  });

  test("HR admin sees the corrected attendance admin tabs and only permitted settings", () => {
    const nav = visibleNavGroups(NAV, {
      permissions: ROLE_PERMISSIONS.HR_ADMIN,
      features: ALL_FEATURES,
      planModules: ALL_MODULES,
      devTools: false,
    });

    // Regression: permission keys used to be shifts:manage / holidays:manage /
    // biometric:manage, which no role actually held.
    const attendance = childLabels(nav, "Attendance");
    expect(attendance).toContain("Shifts");
    expect(attendance).toContain("Holidays");
    expect(attendance).toContain("Biometric");
    expect(attendance).toContain("Today");

    // HR_ADMIN has settings:manage + audit:read, but not roles:manage.
    expect(childLabels(nav, "Settings")).toEqual(["Organization", "Audit Log"]);

    const labels = topLabels(nav);
    expect(labels).toContain("Approvals");
    expect(labels).toContain("Integrations");
    expect(labels).toContain("Payroll");
    expect(childLabels(nav, "Payroll")).toContain("Payroll Runs");
    expect(childLabels(nav, "Payroll")).toContain("Salary Structures");
  });

  test("wildcard owner can reach every admin destination and developer surface", () => {
    const nav = visibleNavGroups(NAV, {
      permissions: ["*"],
      features: ALL_FEATURES,
      planModules: ALL_MODULES,
      devTools: true,
    });
    const labels = topLabels(nav);

    for (const label of [
      "Dashboard",
      "Employees",
      "Approvals",
      "Expenses",
      "Letters",
      "Settings",
      "Integrations",
      "UI Kit",
    ]) {
      expect(labels).toContain(label);
    }
    expect(childLabels(nav, "Settings")).toEqual(["Organization", "Roles & Permissions", "Audit Log"]);
    expect(childLabels(nav, "Payroll")).toHaveLength(6);
    expect(childLabels(nav, "Attendance")).toEqual(
      expect.arrayContaining(["Today", "Shifts", "Holidays", "Biometric", "Work from Home"]),
    );
  });

  test("a payroll reader sees payroll setup, while other admin surfaces stay hidden", () => {
    const nav = visibleNavGroups(NAV, {
      permissions: ["payroll:read_all"],
      features: { payroll: true },
      planModules: ["payroll"],
      devTools: true,
    });
    const labels = topLabels(nav);

    expect(labels).toContain("Payroll");
    expect(childLabels(nav, "Payroll")).toEqual([
      "Payroll Runs",
      "My Payslips",
      "Salary Structures",
      "TDS & Tax",
      "Loans & Advances",
      "Contractors",
    ]);
    expect(labels).toContain("UI Kit");
    expect(labels).not.toContain("Approvals");
    expect(labels).not.toContain("Settings");
    expect(labels).not.toContain("Expenses");
    expect(labels).not.toContain("Attendance");
  });

  test("anyPerm child gating and empty-parent removal", () => {
    const wfhOnly = visibleNavGroups(NAV, {
      permissions: ["ess:access", "attendance:request_wfh"],
      features: { attendance: true },
      planModules: ["attendance"],
      devTools: false,
    });
    expect(childLabels(wfhOnly, "Attendance")).toContain("Work from Home");
    expect(childLabels(wfhOnly, "Attendance")).not.toContain("Shifts");

    const rolesOnly = visibleNavGroups(NAV, {
      permissions: ["roles:manage"],
      features: {},
      planModules: [],
      devTools: false,
    });
    expect(topLabels(rolesOnly)).toContain("Settings");
    expect(childLabels(rolesOnly, "Settings")).toEqual(["Roles & Permissions"]);

    const noAdminPerms = visibleNavGroups(NAV, {
      permissions: ["ess:access"],
      features: ALL_FEATURES,
      planModules: ALL_MODULES,
      devTools: false,
    });
    expect(topLabels(noAdminPerms)).not.toContain("Settings");
    expect(topLabels(noAdminPerms)).not.toContain("Approvals");
    expect(topLabels(noAdminPerms)).not.toContain("UI Kit");
  });

  test("run is not tied to one hard-coded feature: feature off or plan missing hides the item", () => {
    const item = NAV.flatMap((g) => g.items).find((i) => i.label === "Attendance")!;
    expect(isNavItemVisible(item, { permissions: ["*"], features: { attendance: false }, planModules: ["attendance"] })).toBe(false);
    expect(isNavItemVisible(item, { permissions: ["*"], features: { attendance: true }, planModules: [] })).toBe(false);
    expect(isNavItemVisible(item, { permissions: ["*"], features: { attendance: true }, planModules: ["attendance"] })).toBe(true);
  });
});
