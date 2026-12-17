import { describe, expect, test } from "bun:test";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";

import { CareersOpenRoles } from "@/modules/marketing/ui/sections/CareersSections";
import {
  buildCareerFilterQuery,
  EMPTY_CAREERS_URL_FILTERS,
  parseCareerFiltersFromQuery,
} from "@/modules/marketing/ui/careers-filtering";
import type { CareersJob, LookupState } from "@/modules/marketing/ui/careers-types";

function makeJobs(count: number): CareersJob[] {
  return Array.from({ length: count }, (_, index) => {
    const n = String(index + 1).padStart(2, "0");
    return {
      id: `j${n}`,
      title: `Role ${n}`,
      department: index === 0 ? "Design" : "Engineering",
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

describe("careers URL query helpers", () => {
  test("defaults serialize to an empty string", () => {
    expect(buildCareerFilterQuery(EMPTY_CAREERS_URL_FILTERS)).toBe("");
    expect(parseCareerFiltersFromQuery({})).toEqual(EMPTY_CAREERS_URL_FILTERS);
  });

  test("serializes and parses filters, sort and page round-trip", () => {
    const built = buildCareerFilterQuery({
      departments: ["Engineering", "Design"],
      locations: ["Pune"],
      workModes: ["REMOTE"],
      employmentTypes: ["FULL_TIME"],
      sort: "oldest",
      page: 3,
    });
    expect(built).toBe(
      "dept=Design,Engineering&loc=Pune&mode=REMOTE&type=FULL_TIME&sort=oldest&page=3",
    );

    const parsed = parseCareerFiltersFromQuery(Object.fromEntries(new URLSearchParams(built)));
    expect(parsed).toEqual({
      departments: ["Design", "Engineering"],
      locations: ["Pune"],
      workModes: ["REMOTE"],
      employmentTypes: ["FULL_TIME"],
      sort: "oldest",
      page: 3,
    });
  });

  test("invalid sort/page values fall back to defaults and unknown keys are ignored", () => {
    expect(
      parseCareerFiltersFromQuery({
        sort: "sideways",
        page: "abc",
        q: "ignored",
        dept: " Engineering , , Engineering ",
      }),
    ).toEqual({
      departments: ["Engineering"],
      locations: [],
      workModes: [],
      employmentTypes: [],
      sort: "newest",
      page: 1,
    });
    expect(parseCareerFiltersFromQuery({ page: "0" }).page).toBe(1);
    expect(parseCareerFiltersFromQuery({ page: "-4" }).page).toBe(1);
  });
});

describe("CareersOpenRoles — URL state", () => {
  test("hydrates filters, sort and page from the initial query and reports the canonical query", async () => {
    const calls: string[] = [];
    render(
      <CareersOpenRoles
        state={foundState(makeJobs(12))}
        onApplyJob={() => {}}
        initialQuery={{ dept: "Engineering", sort: "oldest", page: "2" }}
        onFiltersChange={(query) => calls.push(query)}
      />,
    );

    // Design role is filtered out, so 11 roles remain → page 2 covers 6–10.
    expect(screen.getByText("11 of 12 roles")).not.toBeNull();
    expect(screen.getByText("Showing 6–10 of 11")).not.toBeNull();
    expect(jobHeadings()).toEqual(["Role 07", "Role 08", "Role 09", "Role 10", "Role 11"]);
    expect((screen.getByRole("checkbox", { name: "Engineering" }) as HTMLInputElement).checked).toBe(
      true,
    );
    expect(screen.getByRole("combobox", { name: "Sort roles" }).textContent).toContain("Oldest first");

    await waitFor(() =>
      expect(calls[calls.length - 1]).toBe("dept=Engineering&sort=oldest&page=2"),
    );
  });

  test("an out-of-range page in the URL clamps and canonicalizes to the last page", async () => {
    const calls: string[] = [];
    render(
      <CareersOpenRoles
        state={foundState(makeJobs(12))}
        onApplyJob={() => {}}
        initialQuery={{ page: "99" }}
        onFiltersChange={(query) => calls.push(query)}
      />,
    );

    expect(screen.getByText("Showing 11–12 of 12")).not.toBeNull();
    await waitFor(() => expect(calls[calls.length - 1]).toBe("page=3"));
  });

  test("page clicks and filter resets update the serialized query, while search stays local", async () => {
    const calls: string[] = [];
    render(
      <CareersOpenRoles
        state={foundState(makeJobs(12))}
        onApplyJob={() => {}}
        initialQuery={{ dept: "Engineering", sort: "oldest", page: "2" }}
        onFiltersChange={(query) => calls.push(query)}
      />,
    );
    await waitFor(() => expect(calls.length).toBeGreaterThan(0));

    fireEvent.click(screen.getByRole("button", { name: "Next page" }));
    await waitFor(() =>
      expect(calls[calls.length - 1]).toBe("dept=Engineering&sort=oldest&page=3"),
    );

    fireEvent.change(screen.getByRole("searchbox", { name: "Search open roles" }), {
      target: { value: "Role 07" },
    });
    // Search is local (no q param) and returns to page 1.
    await waitFor(() => expect(calls[calls.length - 1]).toBe("dept=Engineering&sort=oldest"));
    expect(calls.some((call) => call.includes("q="))).toBe(false);
    expect(screen.getByText("1 of 12 roles")).not.toBeNull();

    fireEvent.click(screen.getByRole("button", { name: "Clear all" }));
    await waitFor(() => expect(calls[calls.length - 1]).toBe(""));
  });
});
