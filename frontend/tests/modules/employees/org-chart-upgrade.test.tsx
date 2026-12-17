import { afterEach, describe, expect, spyOn, test } from "bun:test";
import { fireEvent, render, screen } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import type { ReactNode } from "react";

import { api } from "@/shared/middleware/client-api.client";
import { OrgChartSection } from "@/modules/employees/ui/organization/OrgChartSection";

// Org chart upgrade: view/layout toggles, search with reporting chain,
// collapse/expand, directory, details popover, persisted preferences.

type Restore = () => void;
const restores: Restore[] = [];
afterEach(() => {
  while (restores.length) restores.pop()!();
  window.localStorage.clear();
});

function makeWrapper() {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return function Wrapper({ children }: { children: ReactNode }) {
    return <QueryClientProvider client={qc}>{children}</QueryClientProvider>;
  };
}

function mockChart() {
  const spy = spyOn(api, "get").mockImplementation((async (url: string) => {
    if (url.includes("/org-chart")) {
      return {
        nodes: [
          { id: "e1", name: "Ada Lovelace", employeeCode: "E001", designationTitle: "CEO", departmentName: "Exec", managerId: null },
          { id: "e2", name: "Grace Hopper", employeeCode: "E002", designationTitle: "CTO", departmentName: "Exec", managerId: "e1" },
          { id: "e3", name: "Alan Turing", employeeCode: "E003", designationTitle: "Engineer", departmentName: "Eng", managerId: "e2" },
          { id: "e4", name: "Katherine Johnson", employeeCode: "E004", designationTitle: "Analyst", departmentName: "Eng", managerId: "e1" },
        ],
        departments: [],
      };
    }
    throw new Error(`unexpected GET ${url}`);
  }) as never);
  restores.push(() => spy.mockRestore());
}

describe("OrgChartSection — search", () => {
  test("search keeps matches and their reporting chain, and clearing restores the tree", async () => {
    mockChart();
    render(<OrgChartSection canOpenProfile={false} />, { wrapper: makeWrapper() });
    await screen.findByText("Ada Lovelace");

    const search = screen.getByRole("searchbox", { name: "Search people" });
    fireEvent.change(search, { target: { value: "turing" } });

    expect(screen.getByText("1 of 4 employees match")).not.toBeNull();
    expect(screen.getByText("Alan Turing")).not.toBeNull();
    // Grace (manager) and Ada (manager's manager) stay to show the chain.
    expect(screen.getByText("Grace Hopper")).not.toBeNull();
    expect(screen.getByText("Ada Lovelace")).not.toBeNull();
    // Katherine is neither a match nor an ancestor.
    expect(screen.queryByText("Katherine Johnson")).toBeNull();

    fireEvent.click(screen.getByRole("button", { name: "Clear search" }));
    expect(screen.getByText("Katherine Johnson")).not.toBeNull();
    expect(screen.queryByRole("button", { name: "Clear search" })).toBeNull();
  });

  test("no matches shows the count and an empty hint instead of a bare chart", async () => {
    mockChart();
    render(<OrgChartSection canOpenProfile={false} />, { wrapper: makeWrapper() });
    await screen.findByText("Ada Lovelace");

    fireEvent.change(screen.getByRole("searchbox", { name: "Search people" }), {
      target: { value: "zzzz" },
    });
    expect(screen.getByText("No employees match your search.")).not.toBeNull();
    expect(screen.getByText("Try a different name, code, department, or designation.")).not.toBeNull();
    expect(screen.queryByText("Ada Lovelace")).toBeNull();
  });
});

describe("OrgChartSection — collapse and expand", () => {
  test("collapsing a team hides its reports; Expand all / Collapse all work", async () => {
    mockChart();
    render(<OrgChartSection canOpenProfile={false} />, { wrapper: makeWrapper() });
    await screen.findByText("Ada Lovelace");
    expect(screen.getByText("Katherine Johnson")).not.toBeNull();

    fireEvent.click(screen.getByRole("button", { name: "2 reports" }));
    expect(screen.queryByText("Grace Hopper")).toBeNull();
    expect(screen.queryByText("Katherine Johnson")).toBeNull();

    fireEvent.click(screen.getByRole("button", { name: "Expand all" }));
    expect(screen.getByText("Katherine Johnson")).not.toBeNull();

    fireEvent.click(screen.getByRole("button", { name: "Collapse all" }));
    expect(screen.queryByText("Grace Hopper")).toBeNull();
    expect(screen.getByText("Ada Lovelace")).not.toBeNull();
  });
});

describe("OrgChartSection — layouts and directory", () => {
  test("left-to-right layout renders nested list controls and collapses a team", async () => {
    mockChart();
    render(<OrgChartSection canOpenProfile={false} />, { wrapper: makeWrapper() });
    await screen.findByText("Ada Lovelace");

    fireEvent.click(screen.getByRole("button", { name: "Left to right" }));
    // Ada and Grace both manage teams in this fixture.
    const toggles = screen.getAllByRole("button", { name: "Collapse team" });
    expect(toggles.length).toBe(2);

    fireEvent.click(toggles[0]);
    expect(screen.queryByText("Katherine Johnson")).toBeNull();
    expect(screen.getByRole("button", { name: "Expand team" })).not.toBeNull();
  });

  test("directory lists every employee and filters by name, code, designation or department", async () => {
    mockChart();
    render(<OrgChartSection canOpenProfile={true} />, { wrapper: makeWrapper() });
    await screen.findByText("Ada Lovelace");

    fireEvent.click(screen.getByRole("button", { name: "Directory" }));
    expect(screen.getByRole("list", { name: "Employee directory" })).not.toBeNull();
    expect(screen.getByRole("button", { name: /Katherine Johnson/ })).not.toBeNull();

    fireEvent.change(screen.getByRole("searchbox", { name: "Search people" }), {
      target: { value: "analyst" },
    });
    expect(screen.getByRole("button", { name: /Katherine Johnson/ })).not.toBeNull();
    expect(screen.queryByRole("button", { name: /Ada Lovelace/ })).toBeNull();
  });

  test("directory cards are not buttons without employees:read", async () => {
    mockChart();
    render(<OrgChartSection canOpenProfile={false} />, { wrapper: makeWrapper() });
    await screen.findByText("Ada Lovelace");

    fireEvent.click(screen.getByRole("button", { name: "Directory" }));
    expect(screen.getByText("Katherine Johnson")).not.toBeNull();
    expect(screen.queryByRole("button", { name: /Ada Lovelace/ })).toBeNull();
  });

  test("view and layout choices persist across mounts", async () => {
    mockChart();
    const first = render(<OrgChartSection canOpenProfile={false} />, { wrapper: makeWrapper() });
    await screen.findByText("Ada Lovelace");

    fireEvent.click(screen.getByRole("button", { name: "Left to right" }));
    fireEvent.click(screen.getByRole("button", { name: "Directory" }));
    first.unmount();

    render(<OrgChartSection canOpenProfile={false} />, { wrapper: makeWrapper() });
    expect(await screen.findByRole("list", { name: "Employee directory" })).not.toBeNull();
    expect(screen.getByRole("button", { name: "Directory" }).getAttribute("aria-pressed")).toBe("true");
  });
});

describe("OrgChartSection — deep link", () => {
  test("?employee=<id> opens the chart on that person's reporting line", async () => {
    mockChart();
    window.history.replaceState(null, "", "/app/organization?tab=chart&employee=e3");
    restores.push(() => window.history.replaceState(null, "", "/"));

    render(<OrgChartSection canOpenProfile={false} />, { wrapper: makeWrapper() });
    await screen.findByText("Alan Turing");

    const search = screen.getByRole("searchbox", { name: "Search people" }) as HTMLInputElement;
    expect(search.value).toBe("E003");
    expect(screen.getByText("1 of 4 employees match")).not.toBeNull();
    expect(screen.getByText("Grace Hopper")).not.toBeNull();
    expect(screen.queryByText("Katherine Johnson")).toBeNull();
  });
});

describe("OrgChartSection — directory export", () => {
  test("Export appears in directory view only and offers CSV and Excel", async () => {
    mockChart();
    render(<OrgChartSection canOpenProfile={false} />, { wrapper: makeWrapper() });
    await screen.findByText("Ada Lovelace");

    expect(screen.queryByRole("button", { name: "Export" })).toBeNull();

    fireEvent.click(screen.getByRole("button", { name: "Directory" }));
    const exportButton = await screen.findByRole("button", { name: "Export" });
    fireEvent.pointerDown(exportButton);
    fireEvent.click(exportButton);

    expect(await screen.findByRole("menuitem", { name: "CSV" })).not.toBeNull();
    expect(screen.getByRole("menuitem", { name: "Excel" })).not.toBeNull();
  });
});

describe("OrgChartSection — details", () => {
  test("every person has a details trigger and the popover shows manager and direct reports", async () => {
    mockChart();
    render(<OrgChartSection canOpenProfile={false} />, { wrapper: makeWrapper() });
    await screen.findByText("Ada Lovelace");

    const triggers = screen.getAllByRole("button", { name: "Employee details" });
    expect(triggers.length).toBe(4);

    fireEvent.click(triggers[0]);
    expect(await screen.findByText("Reports to")).not.toBeNull();
    expect(screen.getByText("Direct reports")).not.toBeNull();
    // Ada is the root: her name renders on the card and again inside the popover.
    expect(screen.getAllByText("Ada Lovelace").length).toBeGreaterThan(1);
    expect(screen.getByRole("button", { name: "Copy employee code" })).not.toBeNull();
  });
});
