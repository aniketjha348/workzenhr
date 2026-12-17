import { afterEach, describe, expect, test } from "bun:test";
import { render, screen } from "@testing-library/react";

import { DataTable, type Column } from "@/components/shared/DataTable";

// Issue #58: on phones the card listed every column with raw keys as labels.
// Columns can now mark a compact primary set and a labelled Details section.

const originalMatchMedia = window.matchMedia;
afterEach(() => {
  window.matchMedia = originalMatchMedia;
});

function forceMobile() {
  window.matchMedia = ((query: string) => ({
    matches: false,
    media: query,
    onchange: null,
    addListener: () => {},
    removeListener: () => {},
    addEventListener: () => {},
    removeEventListener: () => {},
    dispatchEvent: () => false,
  })) as typeof window.matchMedia;
}

interface Row {
  id: string;
  employee: string;
  code: string;
  department: string;
  internalNote: string;
}

const rows: Row[] = [
  { id: "1", employee: "Asha Rao", code: "E-101", department: "Engineering", internalNote: "secret" },
];

const columns: Column<Row>[] = [
  // React-node header (sortable-style) must get a readable mobile label.
  { key: "employee", header: <span>Employee</span>, mobile: "primary", render: (r) => r.employee },
  { key: "code", header: "Code", mobile: "primary", render: (r) => r.code },
  { key: "department", header: <span>Department</span>, render: (r) => r.department },
  { key: "internalNote", header: "Note", mobile: "hidden", render: (r) => r.internalNote },
];

describe("DataTable mobile card priority (#58)", () => {
  test("primary columns are visible and bare-node header falls back to text", () => {
    forceMobile();
    render(<DataTable columns={columns} rows={rows} rowKey={(r) => r.id} />);
    expect(screen.getByText("Asha Rao") !== null).toBe(true);
    expect(screen.getByText("E-101") !== null).toBe(true);
  });

  test("secondary columns sit behind an accessible Details disclosure", () => {
    forceMobile();
    render(<DataTable columns={columns} rows={rows} rowKey={(r) => r.id} />);
    const toggle = screen.getByText("Details");
    expect(toggle.closest("summary") !== null).toBe(true);
    // Label comes from the React header's text, not the raw key.
    expect(screen.getByText("Department") !== null).toBe(true);
    expect(screen.queryByText("department") === null).toBe(true);
  });

  test("hidden columns never render in the card", () => {
    forceMobile();
    render(<DataTable columns={columns} rows={rows} rowKey={(r) => r.id} />);
    expect(screen.queryByText("secret") === null).toBe(true);
  });

  test("tables without mobile hints keep listing every column (no Details)", () => {
    forceMobile();
    const plain: Column<Row>[] = [
      { key: "employee", header: "Employee" },
      { key: "code", header: "Code" },
    ];
    render(<DataTable columns={plain} rows={rows} rowKey={(r) => r.id} />);
    expect(screen.queryByText("Details") === null).toBe(true);
    expect(screen.getByText("Employee") !== null).toBe(true);
    expect(screen.getByText("Code") !== null).toBe(true);
  });

  test("custom mobile label wins over header and key", () => {
    forceMobile();
    const custom: Column<Row>[] = [
      { key: "employee", header: "Employee", mobile: "primary", render: (r) => r.employee },
      { key: "code", header: <span>Code</span>, mobile: "Employee ID", render: (r) => r.code },
    ];
    render(<DataTable columns={custom} rows={rows} rowKey={(r) => r.id} />);
    expect(screen.getByText("Employee ID") !== null).toBe(true);
  });
});
