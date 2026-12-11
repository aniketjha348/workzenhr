import { useState } from "react";
import { beforeEach, describe, expect, test } from "bun:test";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";

import { DrillDownModal } from "@/components/dashboard/drill-down-modal";
import { Button } from "@/components/ui/button";

// Task C5 (ruling P11): drill-down modal on the existing audited
// ui/dialog (Radix). Controlled props {open, onOpenChange, title,
// children, fullReportHref?}; full-screen on mobile via responsive
// classes; Esc closes (Radix default); focus returns to the trigger
// on close (Radix default, via the optional trigger slot). URL state
// deliberately NOT wired here (page-level concern, see modal header).

beforeEach(() => {
  document.body.innerHTML = "";
});

describe("DrillDownModal", () => {
  test("closed: renders neither title nor children", () => {
    render(
      <DrillDownModal open={false} onOpenChange={() => {}} title="Headcount">
        <p>Drill body</p>
      </DrillDownModal>,
    );
    expect(screen.queryByText("Headcount")).toBeNull();
    expect(screen.queryByText("Drill body")).toBeNull();
  });

  test("open: renders parent-widget title stack, subtitle and children", () => {
    render(
      <DrillDownModal
        open
        onOpenChange={() => {}}
        title="Headcount"
        subtitle="Last 6 months"
      >
        <p>Drill body</p>
      </DrillDownModal>,
    );
    expect(screen.getByRole("dialog")).toBeTruthy();
    expect(screen.getByText("Headcount")).toBeTruthy();
    // Breadcrumb-ish stack: dashboard parent label above the widget title.
    expect(screen.getByText("Dashboard")).toBeTruthy();
    expect(screen.getByText("Last 6 months")).toBeTruthy();
    expect(screen.getByText("Drill body")).toBeTruthy();
  });

  test("custom parentLabel replaces the default breadcrumb parent", () => {
    render(
      <DrillDownModal
        open
        onOpenChange={() => {}}
        title="Attendance"
        parentLabel="Reports"
      >
        <p>Body</p>
      </DrillDownModal>,
    );
    expect(screen.getByText("Reports")).toBeTruthy();
    expect(screen.queryByText("Dashboard")).toBeNull();
  });

  test("mobile full-screen classes + desktop wide cap on the dialog content", () => {
    render(
      <DrillDownModal open onOpenChange={() => {}} title="Headcount">
        <p>Body</p>
      </DrillDownModal>,
    );
    const dialog = screen.getByRole("dialog");
    const className = dialog.className;
    // Full-screen below sm, wide-but-centered from sm up.
    expect(className).toContain("max-sm:h-dvh");
    expect(className).toContain("max-sm:rounded-none");
    expect(className).toContain("sm:max-w-3xl");
  });

  test("Esc closes: onOpenChange(false) fires", () => {
    const calls: boolean[] = [];
    render(
      <DrillDownModal
        open
        onOpenChange={(open) => calls.push(open)}
        title="Headcount"
      >
        <p>Body</p>
      </DrillDownModal>,
    );
    fireEvent.keyDown(screen.getByRole("dialog"), { key: "Escape" });
    expect(calls).toEqual([false]);
  });

  test("close button closes: onOpenChange(false) fires", () => {
    const calls: boolean[] = [];
    render(
      <DrillDownModal
        open
        onOpenChange={(open) => calls.push(open)}
        title="Headcount"
      >
        <p>Body</p>
      </DrillDownModal>,
    );
    fireEvent.click(screen.getByRole("button", { name: "Close" }));
    expect(calls).toEqual([false]);
  });

  test("fullReportHref given: 'View full report' link-button rendered with the href", () => {
    render(
      <DrillDownModal
        open
        onOpenChange={() => {}}
        title="Headcount"
        fullReportHref="/app/reports?metric=headcount"
      >
        <p>Body</p>
      </DrillDownModal>,
    );
    const link = screen.getByRole("link", { name: "View full report" });
    expect(link.getAttribute("href")).toContain("/app/reports");
    expect(link.getAttribute("href")).toContain("metric=headcount");
  });

  test("fullReportHref absent: no full-report link rendered", () => {
    render(
      <DrillDownModal open onOpenChange={() => {}} title="Headcount">
        <p>Body</p>
      </DrillDownModal>,
    );
    expect(screen.queryByRole("link", { name: "View full report" })).toBeNull();
  });

  test("focus returns to the trigger on close (Radix default)", async () => {
    function Harness() {
      const [open, setOpen] = useState(false);
      return (
        <DrillDownModal
          open={open}
          onOpenChange={setOpen}
          title="Headcount"
          trigger={<Button type="button">Open drill</Button>}
        >
          <p>Body</p>
        </DrillDownModal>
      );
    }
    render(<Harness />);
    const trigger = screen.getByRole("button", { name: "Open drill" });
    // A real pointer click focuses the button before opening; Radix
    // returns focus to whatever was focused when the dialog mounted.
    // fireEvent.click alone does not move focus in happy-dom, so focus
    // explicitly first (mirroring the browser).
    trigger.focus();
    expect(document.activeElement === trigger).toBe(true);
    fireEvent.click(trigger);
    expect(screen.getByRole("dialog")).toBeTruthy();
    fireEvent.keyDown(screen.getByRole("dialog"), { key: "Escape" });
    expect(screen.queryByRole("dialog")).toBeNull();
    // Radix restores focus to the trigger on unmount — asynchronously
    // (Presence/animation flush), hence waitFor as in the A4 tests.
    await waitFor(() => {
      expect(document.activeElement === trigger).toBe(true);
    });
  });
});
