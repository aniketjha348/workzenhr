import { describe, expect, test } from "bun:test";

import {
  DASHBOARD_WIDGET_DEFINITIONS,
  DASHBOARD_WIDGET_IDS,
  dashboardPersona,
  dashboardQuickActions,
  dashboardWidgetRegistry,
  defaultDashboardLayoutFor,
  defaultDashboardWidgets,
  storageRoleFor,
  visibleDashboardWidgets,
} from "@/modules/reports/ui/dashboard-widgets";
import { ROLE_KEYS } from "@/lib/widgets/role-layouts";
import { validateWidgetDefinition } from "@/lib/widgets/registry";

// Issue #41: the tenant dashboard mounts through the existing widget
// framework - concrete catalog valid, persona defaults safe, per-user
// storage identity, permission filtering.

describe("dashboard widget catalog", () => {
  test("every concrete definition passes the framework validator", () => {
    for (const definition of DASHBOARD_WIDGET_DEFINITIONS) {
      expect(() => validateWidgetDefinition(definition)).not.toThrow();
      expect(dashboardWidgetRegistry.get(definition.id)?.id).toBe(definition.id);
    }
    expect(new Set(DASHBOARD_WIDGET_IDS).size).toBe(DASHBOARD_WIDGET_IDS.length);
  });

  test("persona defaults reference known widgets within a 12-column, overlap-free grid", () => {
    for (const persona of ROLE_KEYS) {
      const placements = defaultDashboardWidgets(persona);
      expect(placements.length).toBeGreaterThan(0);
      const occupied = new Set<string>();
      for (const placed of placements) {
        expect(DASHBOARD_WIDGET_IDS).toContain(placed.widgetId);
        expect(placed.x + placed.w).toBeLessThanOrEqual(12);
        for (let x = placed.x; x < placed.x + placed.w; x++) {
          for (let y = placed.y; y < placed.y + placed.h; y++) {
            const key = `${x}:${y}`;
            expect(occupied.has(key)).toBe(false);
            occupied.add(key);
          }
        }
      }
    }
  });

  test("storage identity is per user, so same-role users never share a layout", () => {
    expect(storageRoleFor("manager", "u1")).toBe("manager:u1");
    expect(storageRoleFor("manager", "u1")).not.toBe(storageRoleFor("manager", "u2"));
    // No user id (defensive) falls back to the shared persona key.
    expect(storageRoleFor("manager", null)).toBe("manager");
    const layout = defaultDashboardLayoutFor("manager", "manager:u1");
    expect(layout.role).toBe("manager:u1");
    expect(layout.version).toBe(1);
  });

  test("permissions hide widgets without touching the stored list", () => {
    const widgets = defaultDashboardWidgets("manager");
    const ids = (perms: string[]) => visibleDashboardWidgets(widgets, perms).map((w) => w.widgetId);

    // Manager defaults include the approver-only leave table.
    expect(ids(["employees:read", "leave:approve", "leave:read_all"])).toContain("table");
    // Without leave:approve it disappears; the rest keep their order.
    const withoutApprove = ids(["employees:read", "leave:read_all"]);
    expect(withoutApprove).not.toContain("table");
    expect(withoutApprove[0]).toBe("kpi");
    // Wildcard holders see everything.
    expect(ids(["*"]).length).toBe(widgets.length);
  });

  test("role strings map onto the existing persona vocabulary", () => {
    expect(dashboardPersona("OWNER")).toBe("executive");
    expect(dashboardPersona("HR_ADMIN")).toBe("tenant-admin");
    expect(dashboardPersona("DEPT_MANAGER")).toBe("manager");
    expect(dashboardPersona("EMPLOYEE")).toBe("employee");
    expect(dashboardPersona("WEIRD")).toBe("employee");
    expect(dashboardPersona(null)).toBe("employee");
  });
});

describe("dashboard quick actions", () => {
  test("leave shortcut requires leave:request, an enabled feature and plan entitlement", () => {
    const all = dashboardQuickActions(["leave:request"], { leave: true }, ["leave"]);
    expect(all.map((a) => a.id)).toEqual(["workspace", "leave", "notifications"]);
    expect(all.find((a) => a.id === "leave")?.to).toBe("/app/leave?action=new");

    // Missing permission
    expect(dashboardQuickActions([], { leave: true }, ["leave"]).map((a) => a.id)).toEqual([
      "workspace",
      "notifications",
    ]);
    // Feature flag off
    expect(
      dashboardQuickActions(["leave:request"], { leave: false }, ["leave"]).map((a) => a.id),
    ).toEqual(["workspace", "notifications"]);
    // Module not in the tenant plan
    expect(dashboardQuickActions(["leave:request"], {}, []).map((a) => a.id)).toEqual([
      "workspace",
      "notifications",
    ]);
  });
});
