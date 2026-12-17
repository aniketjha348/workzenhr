import { describe, expect, test } from "bun:test";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";

import { CareersOpenRoles } from "@/modules/marketing/ui/sections/CareersSections";
import {
  applyCareersFilters,
  careersJobFacets,
  EMPTY_CAREERS_FILTERS,
} from "@/modules/marketing/ui/careers-filtering";
import type { CareersJob, LookupState } from "@/modules/marketing/ui/careers-types";

const JOBS: CareersJob[] = [
  {
    id: "j1",
    title: "Frontend Engineer",
    department: "Engineering",
    location: "Pune",
    employmentType: "FULL_TIME",
    workMode: "REMOTE",
    description: "Build the React design system",
    postedAt: "2026-01-10",
  },
  {
    id: "j2",
    title: "Product Designer",
    department: "Design",
    location: "Remote",
    employmentType: "CONTRACT",
    workMode: "REMOTE",
    description: "Own end-to-end product flows",
    postedAt: "2026-02-15",
  },
  {
    id: "j3",
    title: "Backend Engineer",
    department: "Engineering",
    location: "Bengaluru",
    employmentType: "FULL_TIME",
    workMode: "ONSITE",
    description: "Java and Postgres APIs",
    postedAt: "2026-01-01",
  },
];

function foundState(jobs: CareersJob[] = JOBS): LookupState {
  return { kind: "found", company: "Acme", slug: "acme", jobs };
}

function jobHeadings() {
  return screen.getAllByRole("heading", { level: 3 }).map((h) => h.textContent);
}

describe("careers filtering helpers", () => {
  test("builds unique sorted facets from jobs", () => {
    expect(careersJobFacets(JOBS)).toEqual({
      departments: ["Design", "Engineering"],
      locations: ["Bengaluru", "Pune", "Remote"],
      workModes: ["ONSITE", "REMOTE"],
      employmentTypes: ["CONTRACT", "FULL_TIME"],
    });
  });

  test("sorts newest first by default and oldest when asked", () => {
    const newest = applyCareersFilters(JOBS, EMPTY_CAREERS_FILTERS).map((j) => j.title);
    expect(newest).toEqual(["Product Designer", "Frontend Engineer", "Backend Engineer"]);
    const oldest = applyCareersFilters(JOBS, { ...EMPTY_CAREERS_FILTERS, sort: "oldest" }).map(
      (j) => j.title,
    );
    expect(oldest).toEqual(["Backend Engineer", "Frontend Engineer", "Product Designer"]);
  });

  test("search matches formatted work mode labels and description text", () => {
    const remote = applyCareersFilters(JOBS, { ...EMPTY_CAREERS_FILTERS, query: "remote" }).map(
      (j) => j.title,
    );
    expect(remote).toEqual(["Product Designer", "Frontend Engineer"]);
    const postgres = applyCareersFilters(JOBS, { ...EMPTY_CAREERS_FILTERS, query: "postgres" }).map(
      (j) => j.title,
    );
    expect(postgres).toEqual(["Backend Engineer"]);
  });
});

describe("CareersOpenRoles — search, filters and sort", () => {
  test("search narrows the list and shows the filtered count", () => {
    render(<CareersOpenRoles state={foundState()} onApplyJob={() => {}} />);
    const search = screen.getByRole("searchbox", { name: "Search open roles" });

    fireEvent.change(search, { target: { value: "engineer" } });

    expect(screen.getByText("2 of 3 roles")).not.toBeNull();
    expect(jobHeadings()).toEqual(["Frontend Engineer", "Backend Engineer"]);
    expect(screen.queryByRole("heading", { name: "Product Designer" })).toBeNull();
  });

  test("department facets multi-select, and Clear all resets them", () => {
    render(<CareersOpenRoles state={foundState()} onApplyJob={() => {}} />);

    const engineering = screen.getByRole("checkbox", { name: "Engineering" });
    fireEvent.click(engineering);
    expect(screen.getByText("2 of 3 roles")).not.toBeNull();
    expect(screen.queryByRole("heading", { name: "Product Designer" })).toBeNull();

    fireEvent.click(screen.getByRole("checkbox", { name: "Design" }));
    expect(screen.getByText("3 of 3 roles")).not.toBeNull();
    expect(jobHeadings().length).toBe(3);

    fireEvent.click(screen.getByRole("button", { name: "Clear all" }));
    expect(screen.getByText("3 roles")).not.toBeNull();
    expect((screen.getByRole("checkbox", { name: "Engineering" }) as HTMLInputElement).checked).toBe(false);
    expect((screen.getByRole("checkbox", { name: "Design" }) as HTMLInputElement).checked).toBe(false);
  });

  test("sort select switches to oldest first", async () => {
    render(<CareersOpenRoles state={foundState()} onApplyJob={() => {}} />);
    expect(jobHeadings()).toEqual(["Product Designer", "Frontend Engineer", "Backend Engineer"]);

    const trigger = screen.getByRole("combobox", { name: "Sort roles" });
    fireEvent.pointerDown(trigger);
    fireEvent.click(trigger);
    const option = await screen.findByRole("option", { name: "Oldest first" });
    fireEvent.pointerUp(option);
    fireEvent.click(option);

    await waitFor(() =>
      expect(jobHeadings()).toEqual(["Backend Engineer", "Frontend Engineer", "Product Designer"]),
    );
  });

  test("mobile Filters button toggles the filter panel and reports active facets", () => {
    render(<CareersOpenRoles state={foundState()} onApplyJob={() => {}} />);
    const panel = document.getElementById("careers-filters");
    expect(panel?.className).toContain("hidden");

    const toggle = screen.getByRole("button", { name: "Filters" });
    expect(toggle.getAttribute("aria-expanded")).toBe("false");
    fireEvent.click(toggle);
    expect(toggle.getAttribute("aria-expanded")).toBe("true");
    expect(panel?.className).not.toContain("hidden");

    fireEvent.click(screen.getByRole("checkbox", { name: "Engineering" }));
    expect(screen.getByRole("button", { name: "Filters (1)" })).not.toBeNull();
  });

  test("empty filtered result offers a Clear all filters action", () => {
    render(<CareersOpenRoles state={foundState()} onApplyJob={() => {}} />);
    fireEvent.change(screen.getByRole("searchbox", { name: "Search open roles" }), {
      target: { value: "zzzz" },
    });

    expect(screen.getByText("0 of 3 roles")).not.toBeNull();
    expect(screen.getByRole("heading", { name: "No roles match your search" })).not.toBeNull();

    fireEvent.click(screen.getByRole("button", { name: "Clear all filters" }));
    expect(screen.getByText("3 roles")).not.toBeNull();
    expect((screen.getByRole("searchbox", { name: "Search open roles" }) as HTMLInputElement).value).toBe("");
    expect(jobHeadings().length).toBe(3);
  });

  test("Apply still hands the chosen job to the callback", () => {
    const applied: CareersJob[] = [];
    render(<CareersOpenRoles state={foundState()} onApplyJob={(job) => applied.push(job)} />);

    const applyButtons = screen.getAllByRole("button", { name: "Apply" });
    fireEvent.click(applyButtons[0]);
    expect(applied.length).toBe(1);
    expect(applied[0].id).toBe("j2");
  });

  test("a single role hides the filter toolbar", () => {
    render(<CareersOpenRoles state={foundState([JOBS[0]])} onApplyJob={() => {}} />);
    expect(screen.queryByRole("searchbox", { name: "Search open roles" })).toBeNull();
    expect(screen.getByText("1 role")).not.toBeNull();
  });
});
