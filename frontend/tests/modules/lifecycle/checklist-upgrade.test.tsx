import { describe, expect, test } from "bun:test";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";

import { TaskGroupCard, type TaskGroup } from "@/modules/lifecycle/ui/TaskGroupCard";
import type { HrTaskDTO } from "@/modules/lifecycle/types";

// Onboarding checklist upgrade: progress header, status menu, expandable
// details drawer (inert when closed), editable due date, inline add task.

function makeTask(overrides: Partial<HrTaskDTO> & { id: string; title: string }): HrTaskDTO {
  return {
    employeeId: "e1",
    employeeName: "Priya Sharma",
    employeeCode: "E010",
    exitRecordId: null,
    kind: "ONBOARDING",
    templateId: null,
    description: null,
    category: "HR",
    status: "PENDING",
    dueDate: null,
    assigneeEmail: null,
    note: null,
    completedAt: null,
    completedBy: null,
    createdAt: "2026-11-01T00:00:00Z",
    ...overrides,
  };
}

const group: TaskGroup = {
  employeeId: "e1",
  employeeName: "Priya Sharma",
  employeeCode: "E010",
  tasks: [
    makeTask({
      id: "t1",
      title: "Prepare laptop",
      status: "DONE",
      dueDate: "2026-11-20",
      description: "Asset + access badge",
      completedAt: "2026-11-18T10:00:00Z",
      completedBy: "hr@example.com",
    }),
    makeTask({ id: "t2", title: "Sign NDA", status: "PENDING", description: "Legal document" }),
    makeTask({
      id: "t3",
      title: "Payroll setup",
      status: "BLOCKED",
      assigneeEmail: "ops@example.com",
      note: "Bank details missing",
    }),
  ],
};

const noop = () => {};

describe("TaskGroupCard — header", () => {
  test("shows done/blocked counts and a named progress bar", () => {
    render(<TaskGroupCard group={group} onToggle={noop} onDelete={noop} />);
    expect(screen.getByText("1 of 3 done · 1 blocked")).not.toBeNull();
    expect(screen.getByText("2 open")).not.toBeNull();
    const progress = screen.getByRole("progressbar", { name: "Priya Sharma checklist progress" });
    expect(progress.getAttribute("aria-valuenow")).toBe("33");
  });

  test("all-done group shows All done", () => {
    const doneGroup: TaskGroup = {
      ...group,
      tasks: [makeTask({ id: "t1", title: "Prepare laptop", status: "DONE" })],
    };
    render(<TaskGroupCard group={doneGroup} onToggle={noop} onDelete={noop} />);
    expect(screen.getByText("1 of 1 done")).not.toBeNull();
    expect(screen.getByText("All done")).not.toBeNull();
  });
});

describe("TaskGroupCard — details drawer", () => {
  test("one item opens at a time, toggles aria-expanded, and the closed drawer is inert", () => {
    render(<TaskGroupCard group={group} onToggle={noop} onDelete={noop} />);
    const laptop = screen.getByRole("button", { name: /^Prepare laptop/ });
    const nda = screen.getByRole("button", { name: /^Sign NDA/ });
    expect(laptop.getAttribute("aria-expanded")).toBe("false");

    // The row shows a one-line preview; the drawer holds the full description.
    const laptopDetails = screen.getAllByText("Asset + access badge").at(-1)!;
    expect(laptopDetails.closest("[inert]") === null).toBe(false);

    fireEvent.click(laptop);
    expect(laptop.getAttribute("aria-expanded")).toBe("true");
    expect(laptopDetails.closest("[inert]") === null).toBe(true);

    fireEvent.click(nda);
    expect(nda.getAttribute("aria-expanded")).toBe("true");
    expect(laptop.getAttribute("aria-expanded")).toBe("false");

    fireEvent.click(nda);
    expect(nda.getAttribute("aria-expanded")).toBe("false");
  });

  test("due date edits inside the drawer call onDueDateChange (empty clears)", () => {
    const calls: Array<[string, string | null]> = [];
    render(
      <TaskGroupCard
        group={group}
        onToggle={noop}
        onDelete={noop}
        onDueDateChange={(task, date) => calls.push([task.id, date])}
      />,
    );
    const input = document.getElementById("task-due-t1") as HTMLInputElement;
    expect(input).not.toBeNull();
    expect(input.value).toBe("2026-11-20");
    fireEvent.change(input, { target: { value: "2026-12-01" } });
    fireEvent.change(input, { target: { value: "" } });
    expect(calls).toEqual([
      ["t1", "2026-12-01"],
      ["t1", null],
    ]);
  });
});

describe("TaskGroupCard — status menu", () => {
  test("status trigger opens a menu and picking a status calls onStatusChange", async () => {
    const calls: Array<[string, string]> = [];
    render(
      <TaskGroupCard
        group={group}
        onToggle={noop}
        onDelete={noop}
        onStatusChange={(task, status) => calls.push([task.id, status])}
      />,
    );

    fireEvent.pointerDown(screen.getByRole("button", { name: "Set status for Prepare laptop" }));
    const blocked = await screen.findByRole("menuitem", { name: /Blocked/ });
    fireEvent.click(blocked);
    expect(calls).toEqual([["t1", "BLOCKED"]]);
  });
});

describe("TaskGroupCard — inline add", () => {
  test("Enter submits through onAdd and clears the input on success", async () => {
    const added: string[] = [];
    render(
      <TaskGroupCard
        group={group}
        onToggle={noop}
        onDelete={noop}
        onAdd={async (title) => {
          added.push(title);
        }}
      />,
    );
    const input = screen.getByLabelText("Add task for Priya Sharma") as HTMLInputElement;
    fireEvent.change(input, { target: { value: "  Issue ID card  " } });
    fireEvent.submit(input.closest("form")!);
    await waitFor(() => expect(added).toEqual(["Issue ID card"]));
    await waitFor(() => expect(input.value).toBe(""));
  });

  test("Esc clears the draft without calling onAdd", () => {
    const added: string[] = [];
    render(
      <TaskGroupCard
        group={group}
        onToggle={noop}
        onDelete={noop}
        onAdd={(title) => {
          added.push(title);
        }}
      />,
    );
    const input = screen.getByLabelText("Add task for Priya Sharma") as HTMLInputElement;
    fireEvent.change(input, { target: { value: "Draft task" } });
    fireEvent.keyDown(input, { key: "Escape" });
    expect(input.value).toBe("");
    expect(added).toEqual([]);
  });

  test("no inline add row without onAdd", () => {
    render(<TaskGroupCard group={group} onToggle={noop} onDelete={noop} />);
    expect(screen.queryByLabelText("Add task for Priya Sharma")).toBeNull();
  });
});
