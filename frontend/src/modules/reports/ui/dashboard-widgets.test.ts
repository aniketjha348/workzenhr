import { describe, expect, test } from "bun:test";
import {
  dashboardPersona,
  defaultDashboardWidgets,
  visibleDashboardWidgets,
} from "./dashboard-widgets";

function ids(widgets: { widgetId: string }[]): string[] {
  return widgets.map((widget) => widget.widgetId);
}

describe("dashboard widget defaults", () => {
  test("each persona gets a role-appropriate default layout", () => {
    const executive = ids(defaultDashboardWidgets("executive"));
    expect(executive).toContain("kpi");
    expect(executive).toContain("chart");
    expect(executive).toContain("list");

    const manager = ids(defaultDashboardWidgets("manager"));
    expect(manager).toContain("table");

    const employee = ids(defaultDashboardWidgets("employee"));
    expect(employee).toContain("quick-actions");
    expect(employee).not.toContain("table");
    expect(employee).not.toContain("kpi");
  });

  test("defaults have no duplicate placements", () => {
    for (const persona of ["executive", "manager", "employee", "tenant-admin"] as const) {
      const widgets = defaultDashboardWidgets(persona);
      expect(new Set(ids(widgets)).size).toBe(widgets.length);
    }
  });

  test("permission filtering hides widgets the user cannot access", () => {
    const manager = defaultDashboardWidgets("manager");
    const visible = ids(visibleDashboardWidgets(manager, ["employees:read"]));
    expect(visible).toContain("kpi");
    expect(visible).toContain("activity-feed");
    expect(visible).not.toContain("table"); // leave:approve
    expect(visible).not.toContain("list"); // leave:read_all
  });

  test("unknown roles fall back to the least-privilege persona", () => {
    expect(dashboardPersona("SOMETHING_NEW")).toBe("employee");
    expect(dashboardPersona(null)).toBe("employee");
  });
});
