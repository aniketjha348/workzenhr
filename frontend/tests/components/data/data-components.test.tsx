import { afterEach, beforeEach, describe, expect, test } from "bun:test";
import { fireEvent, render, screen } from "@testing-library/react";
import { useState } from "react";

import { DataGrid, DataTable, type Column } from "@/components/shared/DataTable";
import { StatCard } from "@/components/shared/StatCard";
import { ChartCard } from "@/components/shared/ChartCard";
import { KPICard } from "@/components/shared/KPICard";
import { Sparkline, buildSparklinePath } from "@/components/shared/Sparkline";

// DataTable picks its desktop table branch via matchMedia("(min-width: 768px)").
// happy-dom's viewport is not the app's, so pin the desktop branch for these
// tests (the mobile card branch renders the same processed rows).
const originalMatchMedia = window.matchMedia;
beforeEach(() => {
  window.matchMedia = ((query: string) => ({
    matches: true,
    media: query,
    onchange: null,
    addListener: () => {},
    removeListener: () => {},
    addEventListener: () => {},
    removeEventListener: () => {},
    dispatchEvent: () => false,
  })) as typeof window.matchMedia;
});
afterEach(() => {
  window.matchMedia = originalMatchMedia;
});

interface Person {
  id: number;
  name: string;
  status: string;
}

const people: Person[] = [
  { id: 2, name: "Bob", status: "pending" },
  { id: 1, name: "Alice", status: "active" },
];

const rowKey = (row: Person) => String(row.id);

function rowIndexOf(text: string): string | null {
  return screen.getByText(text).closest("tr")?.getAttribute("data-row-index") ?? null;
}

describe("DataTable sorting (A3, via @tanstack/react-table inside DataTable)", () => {
  const columns: Column<Person>[] = [
    { key: "name", header: "Name", sortable: true },
    { key: "status", header: "Status", render: (row) => <span>{row.status}</span> },
  ];

  test("header click toggles asc/desc/none, sets aria-sort and data-row-index order", () => {
    render(<DataTable columns={columns} rows={people} rowKey={rowKey} />);
    // Insertion order first.
    expect(rowIndexOf("Bob")).toBe("0");
    expect(rowIndexOf("Alice")).toBe("1");

    const nameHeader = screen.getByRole("columnheader", { name: /name/i });
    fireEvent.click(screen.getByRole("button", { name: /name/i }));
    expect(rowIndexOf("Alice")).toBe("0");
    expect(rowIndexOf("Bob")).toBe("1");
    expect(nameHeader.getAttribute("aria-sort")).toBe("ascending");

    fireEvent.click(screen.getByRole("button", { name: /name/i }));
    expect(rowIndexOf("Bob")).toBe("0");
    expect(nameHeader.getAttribute("aria-sort")).toBe("descending");

    fireEvent.click(screen.getByRole("button", { name: /name/i }));
    expect(rowIndexOf("Bob")).toBe("0");
    expect(rowIndexOf("Alice")).toBe("1");
    expect(nameHeader.getAttribute("aria-sort")).toBe("none");
  });

  test("non-sortable column header is plain text, not a button", () => {
    render(<DataTable columns={columns} rows={people} rowKey={rowKey} />);
    const statusHeader = screen.getByRole("columnheader", { name: /status/i });
    expect(statusHeader.querySelector("button")).toBeNull();
  });

  test("numeric column sorts numerically (9 < 10 < 100), not lexically", () => {
    const numeric: Person[] = [
      { id: 9, name: "Nine", status: "active" },
      { id: 100, name: "Hundred", status: "active" },
      { id: 10, name: "Ten", status: "active" },
    ];
    const numericCols: Column<Person>[] = [
      { key: "id", header: "ID", sortable: true },
      { key: "name", header: "Name" },
    ];
    render(<DataTable columns={numericCols} rows={numeric} rowKey={rowKey} />);
    fireEvent.click(screen.getByRole("button", { name: /id/i }));
    expect(rowIndexOf("Nine")).toBe("0");
    expect(rowIndexOf("Ten")).toBe("1");
    expect(rowIndexOf("Hundred")).toBe("2");
  });

  test("legacy Column.ariaSort still renders on a non-sortable header (back-compat)", () => {
    const legacy: Column<Person>[] = [
      { key: "name", header: "Name", ariaSort: "ascending" },
      { key: "status", header: "Status" },
    ];
    render(<DataTable columns={legacy} rows={people} rowKey={rowKey} />);
    expect(screen.getByRole("columnheader", { name: /name/i }).getAttribute("aria-sort")).toBe("ascending");
    expect(screen.getByRole("columnheader", { name: /name/i }).querySelector("button")).toBeNull();
  });
});

describe("DataTable filtering (A3)", () => {
  const columns: Column<Person>[] = [
    { key: "name", header: "Name", filterable: true },
    { key: "status", header: "Status", render: (row) => <span>{row.status}</span> },
  ];

  test("text filter input filters rows by the filterable column", () => {
    render(<DataTable columns={columns} rows={people} rowKey={rowKey} />);
    const input = screen.getByPlaceholderText("Filter Name…");
    fireEvent.change(input, { target: { value: "Ali" } });
    expect(screen.getByText("Alice")).not.toBeNull();
    expect(screen.queryByText("Bob")).toBeNull();

    fireEvent.change(input, { target: { value: "" } });
    expect(screen.getByText("Bob")).not.toBeNull();
  });

  test("filtering to zero rows shows the no-results empty state", () => {
    render(<DataTable columns={columns} rows={people} rowKey={rowKey} />);
    fireEvent.change(screen.getByPlaceholderText("Filter Name…"), { target: { value: "Zzz" } });
    expect(screen.queryByText("Alice")).toBeNull();
    expect(screen.getByText("No results match your filters")).not.toBeNull();
    fireEvent.click(screen.getByRole("button", { name: "Clear filters" }));
    expect(screen.getByText("Alice")).not.toBeNull();
  });

  test("no filter inputs when no column is filterable", () => {
    const plain: Column<Person>[] = [{ key: "name", header: "Name" }];
    render(<DataTable columns={plain} rows={people} rowKey={rowKey} />);
    expect(screen.queryByPlaceholderText(/filter/i)).toBeNull();
  });
});

describe("DataTable client pagination (A3)", () => {
  const many: Person[] = Array.from({ length: 25 }, (_, i) => ({
    id: i,
    name: `User ${i}`,
    status: "active",
  }));
  const columns: Column<Person>[] = [{ key: "name", header: "Name" }];

  test("pagination slices rows client-side with page controls", () => {
    render(<DataTable columns={columns} rows={many} rowKey={(r) => String(r.id)} pagination pageSize={10} />);
    expect(screen.getAllByRole("row").length).toBe(11); // 10 data + header
    expect(screen.getByText("User 0")).not.toBeNull();
    expect(screen.queryByText("User 10")).toBeNull();
    expect(screen.getByText("Page 1 of 3")).not.toBeNull();

    fireEvent.click(screen.getByRole("button", { name: "Next page" }));
    expect(screen.getByText("User 10")).not.toBeNull();
    expect(screen.queryByText("User 0")).toBeNull();
    expect(screen.getByText("Page 2 of 3")).not.toBeNull();

    fireEvent.click(screen.getByRole("button", { name: "Previous page" }));
    expect(screen.getByText("User 0")).not.toBeNull();
  });

  test("server pagination (page/total/onPageChange) wins over client pagination", () => {
    const calls: number[] = [];
    const spy = (p: number) => {
      calls.push(p);
    };
    render(
      <DataTable
        columns={columns}
        rows={many.slice(10, 13)}
        rowKey={(r) => String(r.id)}
        pagination
        page={2}
        total={25}
        pageSize={10}
        onPageChange={spy}
      />,
    );
    // Caller-supplied page chunk renders as-is; controls drive the caller.
    expect(screen.getByText("User 10")).not.toBeNull();
    expect(screen.getByText("User 12")).not.toBeNull();
    expect(screen.getByText("Page 2 of 3")).not.toBeNull();
    fireEvent.click(screen.getByRole("button", { name: "Next page" }));
    expect(calls).toEqual([3]);
  });
});

describe("DataTable slots and empty state (A3)", () => {
  const columns: Column<Person>[] = [{ key: "name", header: "Name" }];

  test("exportSlot renders above the table", () => {
    render(
      <DataTable
        columns={columns}
        rows={people}
        rowKey={rowKey}
        exportSlot={<button type="button">Export</button>}
      />,
    );
    expect(screen.getByRole("button", { name: "Export" })).not.toBeNull();
    expect(screen.getByText("Alice")).not.toBeNull();
  });

  test("empty rows keep the existing default empty state", () => {
    render(<DataTable columns={columns} rows={[]} rowKey={rowKey} />);
    const heading = screen.getByRole("heading", { level: 2, name: "Nothing here yet" });
    expect(heading.tagName).toBe("H2");
  });

  test("DataGrid alias renders the same enhanced DataTable", () => {
    render(<DataGrid columns={columns} rows={people} rowKey={rowKey} />);
    expect(screen.getByText("Alice")).not.toBeNull();
    expect(screen.getByText("Bob")).not.toBeNull();
  });
});

describe("DataTable selection (#47)", () => {
  const columns: Column<Person>[] = [{ key: "name", header: "Name" }];

  function Harness({ initial = [] as string[], disabledId }: { initial?: string[]; disabledId?: number }) {
    const [selected, setSelected] = useState<Set<string>>(new Set(initial));
    return (
      <DataTable
        columns={columns}
        rows={people}
        rowKey={rowKey}
        selection={{
          selected,
          onChange: setSelected,
          rowLabel: (row) => `Select ${row.name}`,
          isRowSelectable: (row) => row.id !== disabledId,
        }}
        exportSlot={<output aria-label="Selected ids">{[...selected].sort().join(",")}</output>}
      />
    );
  }

  test("row and select-all checkboxes drive the controlled set on the desktop table", () => {
    render(<Harness />);

    fireEvent.click(screen.getByRole("checkbox", { name: "Select Alice" }));
    expect(screen.getByLabelText("Selected ids").textContent).toBe("1");

    fireEvent.click(screen.getByRole("checkbox", { name: "Select Bob" }));
    expect(screen.getByLabelText("Selected ids").textContent).toBe("1,2");

    // Select-all toggles the page: everything selected -> clears.
    fireEvent.click(screen.getByRole("checkbox", { name: "Select all rows on this page" }));
    expect(screen.getByLabelText("Selected ids").textContent).toBe("");

    fireEvent.click(screen.getByRole("checkbox", { name: "Select all rows on this page" }));
    expect(screen.getByLabelText("Selected ids").textContent).toBe("1,2");
  });

  test("unselectable rows keep a disabled checkbox and are skipped by select-all", () => {
    render(<Harness disabledId={2} />);

    const bob = screen.getByRole("checkbox", { name: "Select Bob" }) as HTMLInputElement;
    expect(bob.disabled).toBe(true);

    fireEvent.click(screen.getByRole("checkbox", { name: "Select all rows on this page" }));
    expect(screen.getByLabelText("Selected ids").textContent).toBe("1");
  });

  test("mobile card list renders per-card checkboxes too", () => {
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
    render(<Harness />);

    // Two cards, each with an accessible checkbox + visible label.
    expect(screen.getAllByRole("checkbox").length).toBe(2);
    fireEvent.click(screen.getByRole("checkbox", { name: "Select Alice" }));
    expect(screen.getByLabelText("Selected ids").textContent).toBe("1");
  });
});

describe("StatCard (A3 extensions)", () => {
  test("footer renders below the hint; trend chip and onClick unchanged", () => {
    let clicks = 0;
    render(
      <StatCard
        label="Headcount"
        value={247}
        hint="active employees"
        trend={<span>+3%</span>}
        footer={<span>Footer meta</span>}
        onClick={() => {
          clicks += 1;
        }}
      />,
    );
    expect(screen.getByText("Footer meta")).not.toBeNull();
    expect(screen.getByText("+3%")).not.toBeNull();
    fireEvent.click(screen.getByText("247"));
    expect(clicks).toBe(1);
    expect(screen.getByRole("button").tagName).toBe("BUTTON");
  });

  test("without onClick it renders a plain div, not a button", () => {
    const { container } = render(<StatCard label="Headcount" value={247} />);
    expect(container.querySelector("button")).toBeNull();
    expect(screen.getByText("247")).not.toBeNull();
  });
});

describe("KPICard (A3 contract for C3: label/value/hint/trend/onClick/footer)", () => {
  test("renders label, value, hint, trend sparkline and footer; click fires", () => {
    let clicks = 0;
    const { container } = render(
      <KPICard
        label="Headcount"
        value={247}
        hint="active employees"
        trend={[240, 242, 245, 247]}
        footer={<span>vs 231 last quarter</span>}
        onClick={() => {
          clicks += 1;
        }}
      />,
    );
    expect(screen.getByText("Headcount")).not.toBeNull();
    expect(screen.getByText("247")).not.toBeNull();
    expect(screen.getByText("active employees")).not.toBeNull();
    expect(screen.getByText("vs 231 last quarter")).not.toBeNull();

    // Sparkline is a pure aria-hidden visual; the parent (KPICard) provides
    // the accessible summary via role="img" + aria-label.
    const svg = container.querySelector("svg");
    expect(svg).not.toBeNull();
    expect(svg?.getAttribute("aria-hidden")).toBe("true");
    const summary = screen.getByRole("img", { hidden: true });
    expect(summary.getAttribute("aria-label") ?? "").toContain("Trend");

    fireEvent.click(screen.getByText("247"));
    expect(clicks).toBe(1);
  });

  test("without trend there is no sparkline; trend with <2 points renders none", () => {
    const { container, rerender } = render(<KPICard label="Headcount" value={247} />);
    expect(container.querySelector("svg")).toBeNull();
    rerender(<KPICard label="Headcount" value={247} trend={[247]} />);
    expect(container.querySelector("svg")).toBeNull();
  });
});

describe("Sparkline (A3 shared, pure)", () => {
  test("renders an aria-hidden svg with line and area paths, no role/label of its own", () => {
    const { container } = render(<Sparkline values={[1, 3, 2, 4]} />);
    const svg = container.querySelector("svg");
    expect(svg).not.toBeNull();
    expect(svg?.getAttribute("aria-hidden")).toBe("true");
    expect(svg?.getAttribute("role")).toBeNull();
    expect(container.querySelectorAll("path").length).toBe(2);
  });

  test("fewer than 2 values renders nothing", () => {
    const { container } = render(<Sparkline values={[5]} />);
    expect(container.querySelector("svg")).toBeNull();
  });

  test("buildSparklinePath: empty input, flat series, and area closure", () => {
    expect(buildSparklinePath([], 100, 30)).toEqual({ line: "", area: "" });
    const flat = buildSparklinePath([10, 10, 10], 100, 30);
    expect(flat.line.startsWith("M 3.0 27.0")).toBe(true);
    expect(flat.area.endsWith("Z")).toBe(true);
    expect(flat.area).not.toBe(flat.line);
    const rising = buildSparklinePath([0, 10], 100, 30);
    expect(rising.line.startsWith("M 3.0 27.0")).toBe(true);
    expect(rising.line).toContain("97.0 3.0");
  });
});

describe("ChartCard (A3 extensions)", () => {
  test("renders title, subtitle, action, exportSlot and children at the given height", () => {
    const { container } = render(
      <ChartCard
        title="Net payout trend"
        subtitle="Per processed month"
        height={240}
        action={<button type="button">Range</button>}
        exportSlot={<button type="button">Export chart</button>}
      >
        <div>chart body</div>
      </ChartCard>,
    );
    expect(screen.getByText("Net payout trend")).not.toBeNull();
    expect(screen.getByText("Per processed month")).not.toBeNull();
    expect(screen.getByRole("button", { name: "Range" })).not.toBeNull();
    expect(screen.getByRole("button", { name: "Export chart" })).not.toBeNull();
    const body = screen.getByText("chart body");
    expect(body.parentElement?.getAttribute("style") ?? "").toContain("240px");
    expect(container.querySelector("svg")).toBeNull();
  });
});
