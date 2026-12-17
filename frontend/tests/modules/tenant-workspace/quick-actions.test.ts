import { describe, expect, test } from "bun:test";

import { quickActionsFor } from "@/modules/tenant-workspace/services/quick-actions";

// Issue #65: the Request leave quick action must be gated exactly like the
// Leave page and sidebar — `leave:request` permission plus the Leave module
// being enabled and included in the plan. Without this, every user saw an
// action that did not lead to a usable flow.

const LEAVE_LABEL = "Request leave";
const ALL_MODULES = ["payroll", "recruitment", "leave"];

function labels(
  permissions: string[],
  features: Record<string, boolean> = {},
  planModules: string[] = ALL_MODULES,
): string[] {
  return quickActionsFor(permissions, features, planModules).map((a) => a.label);
}

describe("quickActionsFor — Request leave gating (issue #65)", () => {
  test("shown for a user who can request leave with Leave enabled and entitled", () => {
    expect(labels(["leave:request"])).toContain(LEAVE_LABEL);
  });

  test("hidden for a read-only user without leave:request", () => {
    expect(labels(["leave:read"])).not.toContain(LEAVE_LABEL);
  });

  test("hidden when the user has no permissions at all", () => {
    expect(labels([])).not.toContain(LEAVE_LABEL);
  });

  test("hidden when the Leave feature is disabled even with permission", () => {
    expect(labels(["leave:request"], { leave: false })).not.toContain(LEAVE_LABEL);
  });

  test("hidden when Leave is not entitled in the plan even with permission", () => {
    expect(labels(["leave:request"], {}, ["payroll", "recruitment"])).not.toContain(LEAVE_LABEL);
  });

  test("still deep-links to the apply dialog when shown", () => {
    const action = quickActionsFor(["leave:request"], {}, ALL_MODULES).find(
      (a) => a.label === LEAVE_LABEL,
    );
    expect(action?.to).toBe("/app/leave?action=new");
  });

  test("unrelated actions are unaffected by the leave gate", () => {
    const result = labels(["leave:read", "employees:write"]);
    expect(result).toContain("Add employee");
    expect(result).not.toContain(LEAVE_LABEL);
  });
});
