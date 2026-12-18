import { afterEach, describe, expect, test } from "bun:test";
import { fireEvent, render, screen } from "@testing-library/react";

import { SetupChecklist } from "@/modules/lifecycle/ui/SetupChecklist";

// Issue #107: every checklist row links to the existing setup screen for its
// stage, in the first-run order (org units → shifts/holidays → leave types →
// employees → salary structures).

afterEach(() => {
  window.history.pushState(null, "", "/");
});

function renderSingle(key: string, label: string) {
  render(
    <SetupChecklist
      items={[{ key, label, done: false, hint: "hint" }]}
      onDismiss={() => {}}
    />,
  );
  fireEvent.click(screen.getByRole("button", { name: `Go to ${label}` }));
}

describe("SetupChecklist links", () => {
  test("salary structures row opens Payroll → Structures", () => {
    renderSingle("salaryStructures", "Set up a salary structure");
    expect(window.location.pathname).toBe("/app/payroll");
    expect(window.location.search).toBe("?tab=structures");
  });

  test("shift/holiday row opens Attendance → Shifts", () => {
    renderSingle("shiftsAndHolidays", "Set your shift and holiday calendar");
    expect(window.location.pathname).toBe("/app/attendance");
    expect(window.location.search).toBe("?tab=shifts");
  });

  test("leave types row opens Leave → Types", () => {
    renderSingle("leaveTypes", "Configure leave types");
    expect(window.location.pathname).toBe("/app/leave");
    expect(window.location.search).toBe("?tab=types");
  });
});
