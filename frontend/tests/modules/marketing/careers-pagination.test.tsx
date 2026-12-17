import { describe, expect, test } from "bun:test";
import { fireEvent, render, screen } from "@testing-library/react";

import { CareersOpenRoles } from "@/modules/marketing/ui/sections/CareersSections";
import { paginationWindow, ROLES_PAGE_SIZE } from "@/modules/marketing/ui/careers-filtering";
import type { CareersJob, LookupState } from "@/modules/marketing/ui/careers-types";

function makeJobs(count: number): CareersJob[] {
  return Array.from({ length: count }, (_, index) => {
    const n = String(index + 1).padStart(2, "0");
    return {
      id: `j${n}`,
      title: `Role ${n}`,
      department: "Engineering",
      location: "Pune",
      employmentType: "FULL_TIME",
      workMode: "ONSITE",
      description: `Description ${n}`,
      postedAt: "2026-01-01",
    };
  });
}

function foundState(jobs: CareersJob[]): LookupState {
  return { kind: "found", company: "Acme", slug: "acme", jobs };
}

function jobHeadings() {
  return screen.getAllByRole("heading", { level: 3 }).map((h) => h.textContent);
}

describe("paginationWindow", () => {
  test("returns every page when the total is small", () => {
    expect(paginationWindow(1, 1)).toEqual([1]);
    expect(paginationWindow(2, 3)).toEqual([1, 2, 3]);
  });

  test("keeps first/last and siblings around the current page with gaps", () => {
    expect(paginationWindow(5, 10)).toEqual([1, "gap", 4, 5, 6, "gap", 10]);
    expect(paginationWindow(1, 8)).toEqual([1, 2, "gap", 8]);
    expect(paginationWindow(8, 8)).toEqual([1, "gap", 7, 8]);
  });
});

describe("CareersOpenRoles — pagination", () => {
  test("pages roles, shows the range, and navigates prev/next/page numbers", () => {
    render(<CareersOpenRoles state={foundState(makeJobs(12))} onApplyJob={() => {}} />);

    expect(ROLES_PAGE_SIZE).toBe(5);
    expect(screen.getByText("Showing 1–5 of 12")).not.toBeNull();
    expect(jobHeadings()).toEqual(["Role 01", "Role 02", "Role 03", "Role 04", "Role 05"]);

    const previous = screen.getByRole("button", { name: "Previous page" }) as HTMLButtonElement;
    const next = screen.getByRole("button", { name: "Next page" }) as HTMLButtonElement;
    expect(previous.disabled).toBe(true);
    expect(next.disabled).toBe(false);
    expect(screen.getByRole("button", { name: "Go to page 1" }).getAttribute("aria-current")).toBe("page");

    fireEvent.click(next);
    expect(screen.getByText("Showing 6–10 of 12")).not.toBeNull();
    expect(jobHeadings()).toEqual(["Role 06", "Role 07", "Role 08", "Role 09", "Role 10"]);

    fireEvent.click(screen.getByRole("button", { name: "Go to page 3" }));
    expect(screen.getByText("Showing 11–12 of 12")).not.toBeNull();
    expect(jobHeadings()).toEqual(["Role 11", "Role 12"]);
    expect((screen.getByRole("button", { name: "Next page" }) as HTMLButtonElement).disabled).toBe(true);

    fireEvent.click(screen.getByRole("button", { name: "Previous page" }));
    expect(screen.getByText("Showing 6–10 of 12")).not.toBeNull();
  });

  test("changing search or filters returns to page 1", () => {
    render(<CareersOpenRoles state={foundState(makeJobs(12))} onApplyJob={() => {}} />);

    fireEvent.click(screen.getByRole("button", { name: "Go to page 3" }));
    expect(screen.getByText("Showing 11–12 of 12")).not.toBeNull();

    fireEvent.change(screen.getByRole("searchbox", { name: "Search open roles" }), {
      target: { value: "Role 01" },
    });

    expect(screen.getByText("1 of 12 roles")).not.toBeNull();
    expect(jobHeadings()).toEqual(["Role 01"]);
    expect(screen.queryByRole("navigation", { name: "Roles pagination" })).toBeNull();
  });

  test("pagination is hidden when everything fits on one page", () => {
    render(<CareersOpenRoles state={foundState(makeJobs(3))} onApplyJob={() => {}} />);
    expect(screen.queryByRole("navigation", { name: "Roles pagination" })).toBeNull();
  });
});
