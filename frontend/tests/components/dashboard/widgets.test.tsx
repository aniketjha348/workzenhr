import {
  afterEach,
  beforeEach,
  describe,
  expect,
  spyOn,
  test,
} from "bun:test";
import { readFileSync } from "node:fs";
import { join } from "node:path";
import { act, fireEvent, render, screen } from "@testing-library/react";
import { Activity, CalendarDays, DollarSign, Target, Users } from "lucide-react";

import {
  ActivityFeedWidget,
  AIInsightWidget,
  CalendarWidget,
  ChartWidget,
  CustomWidget,
  KPIWidget,
  ListWidget,
  ProgressRingWidget,
  QuickActionsWidget,
  TableWidget,
  finitePercent,
  formatMetricValue,
  sanitizeNumericSeries,
  type ActivityFeedItem,
  type CalendarWidgetEvent,
  type ChartWidgetSeries,
  type ListWidgetItem,
  type QuickAction,
} from "@/components/dashboard/widgets";
import type { Column } from "@/components/shared/DataTable";
import type { InsightContextInput } from "@/lib/ai/context";
import type { InsightResult } from "@/lib/ai/neon-gateway";
import type { EventSourceFactory, EventSourceLike } from "@/hooks/use-notification-stream";

// Task C3 (rulings P11/P12/P13/P16, A3-M2/M4): the ten built-in widgets on
// A3 data components (KPICard/ChartCard/DataTable), D4 AIInsightPanel with
// an INJECTED gateway (never a neon-gateway value import in client code),
// and E12 ExportButton (complete-rows contract). Every widget: props only
// (no internal fetch), header (title/icon), loading -> skeleton,
// empty -> EmptyState, error -> InlineErrorMessage, non-finite (M4)
// values sanitized with a dropped-count note, never literal NaN/Infinity.

// DataTable picks its desktop branch via matchMedia (see data-components
// tests): pin desktop so the table branch + sort buttons render.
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

// InlineErrorMessage logs failures; keep test output clean.
const errorSpy = spyOn(console, "error");
beforeEach(() => {
  errorSpy.mockImplementation(() => {});
});
afterEach(() => {
  errorSpy.mockRestore();
});

function expectLoading(title: string) {
  const status = screen.getByRole("status", { name: `Loading ${title}` });
  expect(status.getAttribute("aria-busy")).toBe("true");
}

function expectError(message: string) {
  const alert = screen.getByRole("alert");
  expect(alert.textContent).toContain("Something went wrong");
  expect(alert.textContent).toContain(message);
}

// ---------------------------------------------------------------------------
// Pure helpers (A3-M4 non-finite guard)
// ---------------------------------------------------------------------------

describe("sanitizeNumericSeries (A3-M4)", () => {
  test("keeps finite numbers, drops and counts everything else", () => {
    expect(sanitizeNumericSeries([1, Number.NaN, "x", Infinity, null, 2, undefined])).toEqual({
      values: [1, 2],
      dropped: 5,
    });
    expect(sanitizeNumericSeries([])).toEqual({ values: [], dropped: 0 });
    expect(sanitizeNumericSeries(undefined)).toEqual({ values: [], dropped: 0 });
    expect(sanitizeNumericSeries([0, -3, 4.5])).toEqual({ values: [0, -3, 4.5], dropped: 0 });
  });
});

describe("formatMetricValue (A3-M4)", () => {
  test("groups finite numbers en-IN style, respects decimals/unit", () => {
    expect(formatMetricValue(1247)).toBe("1,247");
    expect(formatMetricValue(12.345, { decimals: 2, unit: "%" })).toBe("12.35%");
    expect(formatMetricValue(42, { unit: "people" })).toBe("42 people");
    expect(formatMetricValue(3.14159, { decimals: 0 })).toBe("3");
  });

  test("non-finite / non-numeric literals render as a placeholder, never NaN/Infinity", () => {
    expect(formatMetricValue(Number.NaN)).toBe("—");
    expect(formatMetricValue(Infinity)).toBe("—");
    expect(formatMetricValue(-Infinity)).toBe("—");
    expect(formatMetricValue(null)).toBe("—");
    expect(formatMetricValue(undefined)).toBe("—");
    expect(formatMetricValue("NaN")).toBe("—");
    expect(formatMetricValue("Infinity")).toBe("—");
    expect(formatMetricValue("")).toBe("—");
  });

  test("numeric strings are formatted; other strings pass through verbatim", () => {
    expect(formatMetricValue("1247")).toBe("1,247");
    expect(formatMetricValue("N/A")).toBe("N/A");
  });
});

describe("finitePercent (A3-M4)", () => {
  test("value/target percent, clamped to 0..100", () => {
    expect(finitePercent(75, 100)).toBe(75);
    expect(finitePercent(7, 10)).toBe(70);
    expect(finitePercent(150, 100)).toBe(100);
    expect(finitePercent(-5, 100)).toBe(0);
    // Percent mode: no target means the value itself is the percent.
    expect(finitePercent(42)).toBe(42);
    expect(finitePercent(142)).toBe(100);
  });

  test("non-finite inputs and non-positive targets yield undefined", () => {
    expect(finitePercent(Number.NaN, 100)).toBeUndefined();
    expect(finitePercent(10, Number.NaN)).toBeUndefined();
    expect(finitePercent(10, 0)).toBeUndefined();
    expect(finitePercent(10, -2)).toBeUndefined();
    expect(finitePercent(Infinity)).toBeUndefined();
  });
});

// ---------------------------------------------------------------------------
// KPIWidget (A3 KPICard + Sparkline)
// ---------------------------------------------------------------------------

describe("KPIWidget", () => {
  test("renders title/value/hint, icon, formatted value and fires onSelect", () => {
    let clicks = 0;
    const { container } = render(
      <KPIWidget
        title="Headcount"
        icon={Users}
        value={1247}
        hint="active employees"
        onSelect={() => {
          clicks += 1;
        }}
      />,
    );
    expect(screen.getByText("Headcount")).not.toBeNull();
    expect(screen.getByText("1,247")).not.toBeNull();
    expect(screen.getByText("active employees")).not.toBeNull();
    // Icon chip rendered (lucide svg inside the stat shell).
    expect(container.querySelector("svg")).not.toBeNull();
    fireEvent.click(screen.getByText("1,247"));
    expect(clicks).toBe(1);
  });

  test("formats decimals + unit and passes a sanitized trend with dropped-count notes", () => {
    const { container } = render(
      <KPIWidget
        title="Attrition"
        value={12.345}
        decimals={2}
        unit="%"
        trend={[10, Number.NaN, 12, Infinity, 13]}
      />,
    );
    expect(screen.getByText("12.35%")).not.toBeNull();
    // Visible footer note + sparkline aria-label both carry the drop count.
    expect(screen.getByText(/2 missing values omitted/)).not.toBeNull();
    const summary = screen.getByRole("img", { hidden: true });
    expect(summary.getAttribute("aria-label") ?? "").toContain("2 missing");
    expect(container.textContent).not.toContain("NaN");
    expect(container.textContent).not.toContain("Infinity");
  });

  test("non-finite value renders the placeholder, never literal NaN/Infinity", () => {
    const { container } = render(<KPIWidget title="Headcount" value={Number.NaN} />);
    expect(screen.getByText("—")).not.toBeNull();
    expect(container.textContent).not.toContain("NaN");
    expect(container.textContent).not.toContain("Infinity");
  });

  test("undefined value (derived empty) shows EmptyState", () => {
    render(<KPIWidget title="Headcount" />);
    expect(screen.getByText("No data yet")).not.toBeNull();
  });

  test("explicit empty prop shows EmptyState with custom copy", () => {
    render(
      <KPIWidget
        title="Headcount"
        value={5}
        empty
        emptyTitle="Nothing to show"
        emptyDescription="Metrics appear once data lands."
      />,
    );
    expect(screen.getByText("Nothing to show")).not.toBeNull();
    expect(screen.getByText("Metrics appear once data lands.")).not.toBeNull();
  });

  test("loading shows a labelled skeleton; error shows InlineErrorMessage + retry", () => {
    const { rerender } = render(<KPIWidget title="Headcount" value={5} loading />);
    expectLoading("Headcount");
    let retries = 0;
    rerender(
      <KPIWidget
        title="Headcount"
        value={5}
        error="Metrics failed to load."
        onRetry={() => {
          retries += 1;
        }}
      />,
    );
    expectError("Metrics failed to load.");
    fireEvent.click(screen.getByRole("button", { name: /try again/i }));
    expect(retries).toBe(1);
  });
});

// ---------------------------------------------------------------------------
// ChartWidget (A3 ChartCard + recharts composites, C1 series config)
// ---------------------------------------------------------------------------

const CHART_SERIES: ChartWidgetSeries[] = [{ key: "value", label: "Headcount" }];
const CHART_DATA = [
  { label: "Jan", value: 240 },
  { label: "Feb", value: 245 },
  { label: "Mar", value: 247 },
];

describe("ChartWidget", () => {
  test("renders title/subtitle and a recharts container for line charts", () => {
    const { container } = render(
      <ChartWidget
        title="Headcount trend"
        subtitle="Month-end"
        chartType="line"
        data={CHART_DATA}
        series={CHART_SERIES}
      />,
    );
    expect(screen.getByText("Headcount trend")).not.toBeNull();
    expect(screen.getByText("Month-end")).not.toBeNull();
    expect(container.querySelector(".recharts-responsive-container")).not.toBeNull();
  });

  test("bar, area and pie chart types all render their container", () => {
    for (const chartType of ["bar", "area", "pie"] as const) {
      const { container, unmount } = render(
        <ChartWidget title={`T-${chartType}`} chartType={chartType} data={CHART_DATA} series={CHART_SERIES} />,
      );
      expect(container.querySelector(".recharts-responsive-container")).not.toBeNull();
      unmount();
    }
  });

  test("seriesKeys convenience (C1 config shape) derives the series", () => {
    const { container } = render(
      <ChartWidget title="Trend" chartType="line" data={CHART_DATA} seriesKeys={["value"]} />,
    );
    expect(container.querySelector(".recharts-responsive-container")).not.toBeNull();
  });

  test("non-finite points are gapped out and counted in the aria-label note", () => {
    const dirty = [
      { label: "Jan", value: 240 },
      { label: "Feb", value: Number.NaN },
      { label: "Mar", value: Infinity },
      { label: "Apr", value: "oops" },
      { label: "May", value: 250 },
    ];
    const { container } = render(
      <ChartWidget title="Trend" chartType="line" data={dirty} series={CHART_SERIES} />,
    );
    const note = container.querySelector('[aria-label*="missing values omitted"]');
    expect(note).not.toBeNull();
    expect(note?.getAttribute("aria-label")).toContain("3 missing values omitted");
    expect(container.textContent).not.toContain("NaN");
    expect(container.textContent).not.toContain("Infinity");
  });

  test("all-non-finite data derives the empty state", () => {
    render(
      <ChartWidget
        title="Trend"
        chartType="bar"
        data={[{ label: "Jan", value: Number.NaN }]}
        series={CHART_SERIES}
      />,
    );
    expect(screen.getByText("No data yet")).not.toBeNull();
  });

  test("empty data, loading and error states", () => {
    const { rerender } = render(
      <ChartWidget title="Trend" chartType="line" data={[]} series={CHART_SERIES} />,
    );
    expect(screen.getByText("No data yet")).not.toBeNull();
    rerender(
      <ChartWidget title="Trend" chartType="line" data={CHART_DATA} series={CHART_SERIES} loading />,
    );
    expectLoading("Trend");
    rerender(
      <ChartWidget
        title="Trend"
        chartType="line"
        data={CHART_DATA}
        series={CHART_SERIES}
        error="Chart failed."
      />,
    );
    expectError("Chart failed.");
  });

  test("exportSlot renders in the ChartCard header; built-in export offers Export", () => {
    const { rerender } = render(
      <ChartWidget
        title="Trend"
        chartType="line"
        data={CHART_DATA}
        series={CHART_SERIES}
        exportSlot={<span>ExportSlotMarker</span>}
      />,
    );
    expect(screen.getByText("ExportSlotMarker")).not.toBeNull();
    rerender(
      <ChartWidget title="Trend" chartType="line" data={CHART_DATA} series={CHART_SERIES} exportable />,
    );
    expect(screen.getByRole("button", { name: /export/i })).not.toBeNull();
  });
});

// ---------------------------------------------------------------------------
// TableWidget (shared/DataTable, A3-M2)
// ---------------------------------------------------------------------------

interface PersonRow {
  id: number;
  name: string;
  status: string;
}

const PEOPLE: PersonRow[] = [
  { id: 2, name: "Bob", status: "pending" },
  { id: 1, name: "Alice", status: "active" },
  { id: 3, name: "Carol", status: "active" },
];

const PERSON_COLUMNS: Column<PersonRow>[] = [
  { key: "name", header: "Name" },
  { key: "status", header: "Status" },
];

function firstRowText(container: HTMLElement): string | null {
  return container.querySelector("[data-row-index='0']")?.textContent ?? null;
}

describe("TableWidget — client mode (M2: sort/filter over rows in hand only)", () => {
  test("clientSortable/clientFilterable enable DataTable sort + filter over the complete rows", () => {
    const { container } = render(
      <TableWidget
        title="Employees"
        columns={PERSON_COLUMNS}
        rows={PEOPLE}
        paginationMode="client"
        clientSortable
        clientFilterable
      />,
    );
    // Sort toggle header button exists and actually sorts the rows in hand.
    const sortButton = screen.getByRole("button", { name: /name/i });
    expect(firstRowText(container)).toContain("Bob");
    fireEvent.click(sortButton);
    expect(firstRowText(container)).toContain("Alice");
    // Filter input exists in client mode.
    expect(screen.getByLabelText("Filter by Name")).not.toBeNull();
  });

  test("client mode paginates over the complete set in hand", () => {
    render(
      <TableWidget
        title="Employees"
        columns={PERSON_COLUMNS}
        rows={PEOPLE}
        paginationMode="client"
        pageSize={2}
      />,
    );
    expect(screen.getByText(/Page 1 of 2/)).not.toBeNull();
  });

  test("built-in E12 export is offered over the complete client rows", () => {
    render(
      <TableWidget
        title="Employees"
        columns={PERSON_COLUMNS}
        rows={PEOPLE}
        paginationMode="client"
        exportable
      />,
    );
    expect(screen.getByRole("button", { name: /export/i })).not.toBeNull();
  });
});

describe("TableWidget — server mode (M2: client sort/filter visibly disabled)", () => {
  test("sort/filter controls are disabled with a visible server note; paging goes to the server", () => {
    const pages: number[] = [];
    render(
      <TableWidget
        title="Employees"
        columns={[
          { key: "name", header: "Name", sortable: true, filterable: true },
          { key: "status", header: "Status" },
        ]}
        rows={PEOPLE}
        paginationMode="server"
        clientSortable
        clientFilterable
        total={100}
        page={1}
        onPageChange={(p) => pages.push(p)}
      />,
    );
    // No client sort button / filter input over the page chunk…
    expect(screen.queryByRole("button", { name: /name/i })).toBeNull();
    expect(screen.queryByLabelText("Filter by Name")).toBeNull();
    // …and the reason is visible, not silent.
    expect(screen.getByText(/handled by the server/i)).not.toBeNull();
    // Paging delegates to the server callback.
    fireEvent.click(screen.getByRole("button", { name: /next page/i }));
    expect(pages).toEqual([2]);
  });

  test("built-in export is omitted for a page slice; offered only with complete exportRows", () => {
    const { rerender } = render(
      <TableWidget
        title="Employees"
        columns={PERSON_COLUMNS}
        rows={PEOPLE}
        paginationMode="server"
        total={100}
        exportable
      />,
    );
    // A page chunk must never be wired to ExportButton (E12 complete-rows).
    expect(screen.queryByRole("button", { name: /export/i })).toBeNull();
    rerender(
      <TableWidget
        title="Employees"
        columns={PERSON_COLUMNS}
        rows={PEOPLE}
        paginationMode="server"
        total={100}
        exportable
        exportRows={PEOPLE}
        expectedTotal={3}
      />,
    );
    expect(screen.getByRole("button", { name: /export/i })).not.toBeNull();
  });

  test("M2 contract is documented in the TableWidget source", () => {
    const src = readFileSync(
      join(process.cwd(), "src/components/dashboard/widgets/table-widget.tsx"),
      "utf8",
    );
    expect(src).toContain("sort-on-page");
    expect(src.toLowerCase()).toContain("rows in hand");
  });
});

describe("TableWidget states", () => {
  test("loading -> skeleton, error -> InlineErrorMessage + retry, empty rows -> EmptyState", () => {
    const { rerender } = render(
      <TableWidget title="Employees" columns={PERSON_COLUMNS} rows={PEOPLE} paginationMode="client" loading />,
    );
    expectLoading("Employees");
    let retries = 0;
    rerender(
      <TableWidget
        title="Employees"
        columns={PERSON_COLUMNS}
        rows={PEOPLE}
        paginationMode="client"
        error="Employees failed."
        onRetry={() => {
          retries += 1;
        }}
      />,
    );
    expectError("Employees failed.");
    fireEvent.click(screen.getByRole("button", { name: /try again/i }));
    expect(retries).toBe(1);
    rerender(
      <TableWidget title="Employees" columns={PERSON_COLUMNS} rows={[]} paginationMode="client" />,
    );
    expect(screen.getByText("No data yet")).not.toBeNull();
  });
});

// ---------------------------------------------------------------------------
// ListWidget (simple capped list + actions)
// ---------------------------------------------------------------------------

const LIST_ITEMS: ListWidgetItem[] = [
  { id: "1", title: "Alice Johnson", subtitle: "Engineering" },
  { id: "2", title: "Bob Smith", subtitle: "People Ops" },
  { id: "3", title: "Carol Danvers", subtitle: "Design" },
];

describe("ListWidget", () => {
  test("renders capped titles/subtitles; item action fires onSelect", () => {
    const picked: { current: string | null } = { current: null };
    const items = LIST_ITEMS.map((item) =>
      item.id === "1"
        ? {
            ...item,
            onSelect: () => {
              picked.current = item.title;
            },
          }
        : item,
    );
    render(<ListWidget title="People" items={items} maxItems={2} />);
    expect(screen.getByText("Alice Johnson")).not.toBeNull();
    expect(screen.getByText("Engineering")).not.toBeNull();
    expect(screen.getByText("Bob Smith")).not.toBeNull();
    // Capped: third item not rendered.
    expect(screen.queryByText("Carol Danvers")).toBeNull();
    fireEvent.click(screen.getByRole("button", { name: /alice johnson/i }));
    expect(picked.current).toBe("Alice Johnson");
  });

  test("href items render as links", () => {
    render(
      <ListWidget
        title="Links"
        items={[{ id: "a", title: "Open profile", href: "/employees/1" }]}
      />,
    );
    const link = screen.getByRole("link", { name: /open profile/i });
    expect(link.getAttribute("href")).toBe("/employees/1");
  });

  test("per-item action is a sibling outside the clickable row, not inside it (I1)", () => {
    let rowClicks = 0;
    let actionClicks = 0;
    render(
      <ListWidget
        title="People"
        items={[
          {
            id: "1",
            title: "Alice Johnson",
            subtitle: "Engineering",
            onSelect: () => {
              rowClicks += 1;
            },
            action: (
              <button
                type="button"
                data-testid="pin-action"
                onClick={() => {
                  actionClicks += 1;
                }}
              >
                Pin
              </button>
            ),
          },
        ]}
      />,
    );
    const rowButton = screen.getByRole("button", { name: "Alice Johnson" });
    const actionButton = screen.getByTestId("pin-action");
    // Structure: action is NOT a descendant of the row button (no
    // interactive-in-interactive nesting), and shares the row <li>.
    expect(rowButton.contains(actionButton)).toBe(false);
    expect(rowButton.closest("li")?.contains(actionButton)).toBe(true);
    // Clicking the action must not trigger the row handler.
    fireEvent.click(actionButton);
    expect(actionClicks).toBe(1);
    expect(rowClicks).toBe(0);
    // Row click still works.
    fireEvent.click(rowButton);
    expect(rowClicks).toBe(1);
  });

  test("per-item action sits outside href rows too (I1)", () => {
    render(
      <ListWidget
        title="Links"
        items={[
          {
            id: "a",
            title: "Open profile",
            href: "/employees/1",
            action: <button type="button" data-testid="pin-action">Pin</button>,
          },
        ]}
      />,
    );
    const link = screen.getByRole("link", { name: /open profile/i });
    expect(link.contains(screen.getByTestId("pin-action"))).toBe(false);
  });

  test("empty, loading and error states", () => {
    const { rerender } = render(<ListWidget title="People" items={[]} />);
    expect(screen.getByText("No data yet")).not.toBeNull();
    rerender(<ListWidget title="People" items={LIST_ITEMS} loading />);
    expectLoading("People");
    rerender(<ListWidget title="People" items={LIST_ITEMS} error="List failed." />);
    expectError("List failed.");
  });
});

// ---------------------------------------------------------------------------
// CalendarWidget (month grid, no new dep)
// ---------------------------------------------------------------------------

const CAL_EVENTS: CalendarWidgetEvent[] = [
  { id: "e1", title: "Payroll run", date: new Date(2026, 0, 10) },
  { id: "e2", title: "Town hall", date: "2026-01-20" },
  { id: "e3", title: "February kickoff", date: "2026-02-02" },
];

describe("CalendarWidget", () => {
  test("renders a 42-cell month grid with weekday headers, month label and in-month events only", () => {
    const { container } = render(
      <CalendarWidget title="Calendar" events={CAL_EVENTS} initialMonth={new Date(2026, 0, 15)} />,
    );
    expect(screen.getByText("January 2026")).not.toBeNull();
    for (const day of ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"]) {
      expect(screen.getByText(day)).not.toBeNull();
    }
    expect(container.querySelectorAll("[data-calendar-day]").length).toBe(42);
    expect(screen.getByText("Payroll run")).not.toBeNull();
    expect(screen.getByText("Town hall")).not.toBeNull();
    // Out-of-month event is not rendered in January's grid.
    expect(screen.queryByText("February kickoff")).toBeNull();
  });

  test("prev/next month buttons move the month and notify onMonthChange", () => {
    const months: Date[] = [];
    render(
      <CalendarWidget
        title="Calendar"
        events={CAL_EVENTS}
        initialMonth={new Date(2026, 0, 15)}
        onMonthChange={(d) => months.push(d)}
      />,
    );
    fireEvent.click(screen.getByRole("button", { name: /next month/i }));
    expect(screen.getByText("February 2026")).not.toBeNull();
    expect(screen.getByText("February kickoff")).not.toBeNull();
    expect(months.length).toBe(1);
    expect(months[0].getMonth()).toBe(1);
    fireEvent.click(screen.getByRole("button", { name: /previous month/i }));
    expect(screen.getByText("January 2026")).not.toBeNull();
  });

  test("clicking an event fires onEventSelect", () => {
    const picked: { current: string | null } = { current: null };
    render(
      <CalendarWidget
        title="Calendar"
        events={CAL_EVENTS}
        initialMonth={new Date(2026, 0, 15)}
        onEventSelect={(e) => {
          picked.current = e.title;
        }}
      />,
    );
    fireEvent.click(screen.getByRole("button", { name: /payroll run/i }));
    expect(picked.current).toBe("Payroll run");
  });

  test("zero events still renders the grid with a note; explicit empty/loading/error override", () => {
    const { rerender } = render(
      <CalendarWidget title="Calendar" events={[]} initialMonth={new Date(2026, 0, 15)} />,
    );
    expect(screen.getByText(/no events/i)).not.toBeNull();
    expect(screen.getByText("January 2026")).not.toBeNull();
    rerender(<CalendarWidget title="Calendar" events={CAL_EVENTS} initialMonth={new Date(2026, 0, 15)} empty />);
    expect(screen.getByText("No data yet")).not.toBeNull();
    rerender(<CalendarWidget title="Calendar" events={CAL_EVENTS} loading />);
    expectLoading("Calendar");
    rerender(<CalendarWidget title="Calendar" events={CAL_EVENTS} error="Calendar failed." />);
    expectError("Calendar failed.");
  });
});

// ---------------------------------------------------------------------------
// ActivityFeedWidget (props-fed; optional B2 live wiring)
// ---------------------------------------------------------------------------

const FEED_ITEMS: ActivityFeedItem[] = [
  { id: "1", title: "Leave approved", description: "Alice — 3 days", kind: "approval", timestamp: "2026-01-10 09:30" },
  { id: "2", title: "Payroll posted", description: "January run", kind: "payroll", timestamp: "2026-01-10 08:00" },
];

describe("ActivityFeedWidget", () => {
  test("renders props-fed items with kind + timestamp", () => {
    render(<ActivityFeedWidget title="Activity" items={FEED_ITEMS} />);
    expect(screen.getByText("Leave approved")).not.toBeNull();
    expect(screen.getByText("Alice — 3 days")).not.toBeNull();
    expect(screen.getByText(/2026-01-10 09:30/)).not.toBeNull();
    expect(screen.getByText("Payroll posted")).not.toBeNull();
  });

  test("filterTypes render chips that filter items by kind", () => {
    render(<ActivityFeedWidget title="Activity" items={FEED_ITEMS} filterTypes={["approval", "payroll"]} />);
    expect(screen.getByText("Leave approved")).not.toBeNull();
    fireEvent.click(screen.getByRole("button", { name: "payroll" }));
    expect(screen.queryByText("Leave approved")).toBeNull();
    expect(screen.getByText("Payroll posted")).not.toBeNull();
    fireEvent.click(screen.getByRole("button", { name: "All" }));
    expect(screen.getByText("Leave approved")).not.toBeNull();
  });

  test("kind filter applies BEFORE the cap so rare kinds are not starved (I2)", () => {
    const items: ActivityFeedItem[] = [
      { id: "1", title: "Approval one", kind: "approval" },
      { id: "2", title: "Approval two", kind: "approval" },
      { id: "3", title: "Approval three", kind: "approval" },
      { id: "4", title: "Rare payroll", kind: "payroll" },
    ];
    render(
      <ActivityFeedWidget title="Activity" items={items} filterTypes={["approval", "payroll"]} maxItems={2} />,
    );
    // Unfiltered: cap shows the first two approvals only.
    expect(screen.getByText("Approval one")).not.toBeNull();
    expect(screen.queryByText("Rare payroll")).toBeNull();
    fireEvent.click(screen.getByRole("button", { name: "payroll" }));
    // Filtered first, then capped: the rare payroll item is visible.
    expect(screen.getByText("Rare payroll")).not.toBeNull();
    expect(screen.queryByText("Approval one")).toBeNull();
  });

  test("filtered-empty keeps the chips mounted so the user can return to All (I2)", () => {
    render(
      <ActivityFeedWidget
        title="Activity"
        items={[{ id: "1", title: "Leave approved", kind: "approval" }]}
        filterTypes={["approval", "payroll"]}
      />,
    );
    fireEvent.click(screen.getByRole("button", { name: "payroll" }));
    expect(screen.getByText("No data yet")).not.toBeNull();
    // Not trapped: chips (incl. All) are still there and work.
    expect(screen.getByRole("button", { name: "All" })).not.toBeNull();
    fireEvent.click(screen.getByRole("button", { name: "All" }));
    expect(screen.getByText("Leave approved")).not.toBeNull();
  });

  test("selected kind clears when filterTypes drops it (I2)", () => {
    const items: ActivityFeedItem[] = [
      { id: "1", title: "Leave approved", kind: "approval" },
      { id: "2", title: "Payroll posted", kind: "payroll" },
    ];
    const { rerender } = render(
      <ActivityFeedWidget title="Activity" items={items} filterTypes={["approval", "payroll"]} />,
    );
    fireEvent.click(screen.getByRole("button", { name: "payroll" }));
    expect(screen.queryByText("Leave approved")).toBeNull();
    expect(screen.getByText("Payroll posted")).not.toBeNull();
    // filterTypes no longer offers payroll: selection must not strand
    // the feed on a phantom filter — effective kind falls back to All.
    rerender(<ActivityFeedWidget title="Activity" items={items} filterTypes={["approval"]} />);
    expect(screen.getByText("Leave approved")).not.toBeNull();
    expect(screen.getByText("Payroll posted")).not.toBeNull();
    expect(screen.getByRole("button", { name: "All" }).getAttribute("aria-pressed")).toBe("true");
  });

  test("B2 live wiring: factory only consulted when live, pushes prepend, close on unmount", () => {
    const listeners = new Map<string, (e: { data?: unknown }) => void>();
    let closed = 0;
    const urls: string[] = [];
    const factory: EventSourceFactory = (url) => {
      urls.push(url);
      const like: EventSourceLike = {
        addEventListener: (type, listener) => {
          listeners.set(type, listener);
        },
        close: () => {
          closed += 1;
        },
      };
      return like;
    };
    const { rerender, unmount } = render(
      <ActivityFeedWidget title="Activity" items={FEED_ITEMS} live={false} liveEventSourceFactory={factory} />,
    );
    // Not live: the stream factory is never consulted.
    expect(urls.length).toBe(0);
    rerender(
      <ActivityFeedWidget title="Activity" items={FEED_ITEMS} live liveEventSourceFactory={factory} />,
    );
    expect(urls[0]).toContain("/notifications/stream");
    const onNotification = listeners.get("notification");
    expect(onNotification).not.toBeUndefined();
    act(() => {
      onNotification?.({
        data: JSON.stringify({
          id: "push-1",
          title: "Live approval",
          body: "Carol — 1 day",
          kind: "approval",
          link: null,
          readAt: null,
          createdAt: "2026-01-11T10:00:00Z",
        }),
      });
    });
    expect(screen.getByText("Live approval")).not.toBeNull();
    unmount();
    expect(closed).toBe(1);
  });

  test("empty, loading and error states", () => {
    const { rerender } = render(<ActivityFeedWidget title="Activity" items={[]} />);
    expect(screen.getByText("No data yet")).not.toBeNull();
    rerender(<ActivityFeedWidget title="Activity" items={FEED_ITEMS} loading />);
    expectLoading("Activity");
    rerender(<ActivityFeedWidget title="Activity" items={FEED_ITEMS} error="Feed failed." />);
    expectError("Feed failed.");
  });
});

// ---------------------------------------------------------------------------
// QuickActionsWidget
// ---------------------------------------------------------------------------

describe("QuickActionsWidget", () => {
  test("renders labelled actions with icons; onSelect fires; href renders a link", () => {
    let clicks = 0;
    const actions: QuickAction[] = [
      {
        id: "add",
        label: "Add employee",
        icon: Users,
        onSelect: () => {
          clicks += 1;
        },
      },
      { id: "pay", label: "Run payroll", icon: DollarSign, href: "/payroll/run" },
    ];
    render(<QuickActionsWidget title="Quick actions" actions={actions} />);
    fireEvent.click(screen.getByRole("button", { name: /add employee/i }));
    expect(clicks).toBe(1);
    const link = screen.getByRole("link", { name: /run payroll/i });
    expect(link.getAttribute("href")).toBe("/payroll/run");
  });

  test("permission-gated actions are filtered with hasPerm semantics", () => {
    const actions: QuickAction[] = [
      { id: "view", label: "View team", onSelect: () => {} },
      { id: "pay", label: "Run payroll", permission: "payroll:run", onSelect: () => {} },
    ];
    const { rerender } = render(
      <QuickActionsWidget title="Quick actions" actions={actions} permissions={[]} />,
    );
    expect(screen.getByRole("button", { name: /view team/i })).not.toBeNull();
    expect(screen.queryByRole("button", { name: /run payroll/i })).toBeNull();
    rerender(<QuickActionsWidget title="Quick actions" actions={actions} permissions={["payroll:run"]} />);
    expect(screen.getByRole("button", { name: /run payroll/i })).not.toBeNull();
    rerender(<QuickActionsWidget title="Quick actions" actions={actions} permissions={["*"]} />);
    expect(screen.getByRole("button", { name: /run payroll/i })).not.toBeNull();
  });

  test("disabled actions render disabled; empty/loading/error states", () => {
    const { rerender } = render(
      <QuickActionsWidget
        title="Quick actions"
        actions={[{ id: "x", label: "Coming soon", disabled: true, onSelect: () => {} }]}
      />,
    );
    expect((screen.getByRole("button", { name: /coming soon/i }) as HTMLButtonElement).disabled).toBe(true);
    rerender(<QuickActionsWidget title="Quick actions" actions={[]} />);
    expect(screen.getByText("No data yet")).not.toBeNull();
    rerender(<QuickActionsWidget title="Quick actions" actions={[]} loading />);
    expectLoading("Quick actions");
    rerender(<QuickActionsWidget title="Quick actions" actions={[]} error="Actions failed." />);
    expectError("Actions failed.");
  });
});

// ---------------------------------------------------------------------------
// ProgressRingWidget (SVG ring, aria progressbar)
// ---------------------------------------------------------------------------

describe("ProgressRingWidget", () => {
  test("value/target renders a progressbar with clamped percent and center label", () => {
    const { container } = render(
      <ProgressRingWidget title="Onboarding" value={7} target={10} icon={Target} />,
    );
    const bar = screen.getByRole("progressbar");
    expect(bar.getAttribute("aria-valuenow")).toBe("70");
    expect(bar.getAttribute("aria-valuemin")).toBe("0");
    expect(bar.getAttribute("aria-valuemax")).toBe("100");
    expect(screen.getByText("70%")).not.toBeNull();
    expect(container.querySelectorAll("circle").length).toBeGreaterThanOrEqual(2);
    expect(screen.getByText("Onboarding")).not.toBeNull();
  });

  test("percent-mode value and >100 clamping", () => {
    const { rerender } = render(<ProgressRingWidget title="Completion" value={42} />);
    expect(screen.getByRole("progressbar").getAttribute("aria-valuenow")).toBe("42");
    rerender(<ProgressRingWidget title="Completion" value={150} target={100} />);
    expect(screen.getByRole("progressbar").getAttribute("aria-valuenow")).toBe("100");
    expect(screen.getByText("100%")).not.toBeNull();
  });

  test("non-finite value/target -> placeholder text, no aria-valuenow, no literal NaN", () => {
    const { container } = render(<ProgressRingWidget title="Completion" value={Number.NaN} target={100} />);
    const bar = screen.getByRole("progressbar");
    expect(bar.getAttribute("aria-valuenow")).toBeNull();
    expect(screen.getByText("—")).not.toBeNull();
    expect(container.textContent).not.toContain("NaN");
    expect(container.textContent).not.toContain("Infinity");
  });

  test("loading, error and empty states", () => {
    const { rerender } = render(<ProgressRingWidget title="Completion" value={10} loading />);
    expectLoading("Completion");
    rerender(<ProgressRingWidget title="Completion" value={10} error="Ring failed." />);
    expectError("Ring failed.");
    rerender(<ProgressRingWidget title="Completion" value={10} empty />);
    expect(screen.getByText("No data yet")).not.toBeNull();
  });
});

// ---------------------------------------------------------------------------
// AIInsightWidget (D4 panel, injected gateway — never a value import)
// ---------------------------------------------------------------------------

const AI_CONTEXT: InsightContextInput = {
  widgetId: "kpi-headcount",
  metricLabel: "Headcount",
  role: "executive",
  periodLabel: "Last 30 days",
  currentValue: 247,
  previousValue: 240,
};

describe("AIInsightWidget", () => {
  test("stub gateway ok -> panel renders summary + AI-generated label", async () => {
    const gateway = async (): Promise<InsightResult> => ({
      status: "ok",
      model: "test-model",
      text: JSON.stringify({ summary: "Headcount spiked this month", anomalies: [], confidence: 0.9 }),
    });
    render(<AIInsightWidget title="AI Insight" context={AI_CONTEXT} gateway={gateway} />);
    fireEvent.click(screen.getByRole("button", { name: /generate insight/i }));
    expect(await screen.findByText("Headcount spiked this month")).not.toBeNull();
    expect(screen.getByText(/AI-generated/)).not.toBeNull();
  });

  test("stub gateway unavailable -> panel unavailable state (P12, never fake)", async () => {
    const gateway = async (): Promise<InsightResult> => ({
      status: "unavailable",
      reason: "AI insights are not configured on this workspace.",
    });
    render(<AIInsightWidget title="AI Insight" context={AI_CONTEXT} gateway={gateway} />);
    fireEvent.click(screen.getByRole("button", { name: /generate insight/i }));
    expect(await screen.findByText("AI insights are unavailable.")).not.toBeNull();
    expect(screen.getByText(/not configured/)).not.toBeNull();
  });

  test("no gateway injected -> unavailable note, no Generate button (clean omission)", () => {
    render(<AIInsightWidget title="AI Insight" context={AI_CONTEXT} />);
    expect(screen.queryByRole("button", { name: /generate insight/i })).toBeNull();
    expect(screen.getByText(/AI insights are unavailable/i)).not.toBeNull();
  });

  test("unknown promptKey -> unavailable note instead of mounting the panel", () => {
    let calls = 0;
    const gateway = async (): Promise<InsightResult> => {
      calls += 1;
      return { status: "unavailable", reason: "x" };
    };
    render(
      <AIInsightWidget title="AI Insight" context={AI_CONTEXT} promptKey="bogus" gateway={gateway} />,
    );
    expect(screen.getByText(/unknown insight template/i)).not.toBeNull();
    expect(calls).toBe(0);
  });

  test("widget loading/error props take precedence over the panel", () => {
    const gateway = async (): Promise<InsightResult> => ({ status: "unavailable", reason: "x" });
    const { rerender } = render(
      <AIInsightWidget title="AI Insight" context={AI_CONTEXT} gateway={gateway} loading />,
    );
    expectLoading("AI Insight");
    rerender(
      <AIInsightWidget title="AI Insight" context={AI_CONTEXT} gateway={gateway} error="Insight failed." />,
    );
    expectError("Insight failed.");
  });
});

// ---------------------------------------------------------------------------
// CustomWidget (children slot only — no iframe sandbox in C3)
// ---------------------------------------------------------------------------

describe("CustomWidget", () => {
  test("renders children in the shell; never an iframe", () => {
    const { container } = render(
      <CustomWidget title="Ops board" icon={Activity}>
        <p>Tenant content here</p>
      </CustomWidget>,
    );
    expect(screen.getByText("Ops board")).not.toBeNull();
    expect(screen.getByText("Tenant content here")).not.toBeNull();
    expect(container.querySelector("iframe")).toBeNull();
  });

  test("loading/error/empty states replace children", () => {
    const { rerender } = render(
      <CustomWidget title="Ops board" loading>
        <p>Body</p>
      </CustomWidget>,
    );
    expectLoading("Ops board");
    expect(screen.queryByText("Body")).toBeNull();
    rerender(
      <CustomWidget title="Ops board" error="Custom content failed.">
        <p>Body</p>
      </CustomWidget>,
    );
    expectError("Custom content failed.");
    rerender(
      <CustomWidget title="Ops board" empty>
        <p>Body</p>
      </CustomWidget>,
    );
    expect(screen.getByText("No data yet")).not.toBeNull();
    expect(screen.queryByText("Body")).toBeNull();
  });
});

// ---------------------------------------------------------------------------
// Shell consistency
// ---------------------------------------------------------------------------

describe("widget shell consistency", () => {
  test("ListWidget shell carries card tokens: border, bg-card, shadow-card, padding", () => {
    const { container } = render(<ListWidget title="People" items={LIST_ITEMS} />);
    const shell = container.querySelector('[data-slot="widget-shell"]');
    expect(shell).not.toBeNull();
    expect(shell?.className).toContain("border");
    expect(shell?.className).toContain("bg-card");
    expect(shell?.className).toContain("shadow-card");
    expect(shell?.className).toContain("rounded-lg");
    // Header icon plumbing on shell widgets (title + icon render).
    const { container: iconContainer } = render(
      <CalendarWidget title="Cal" events={[]} icon={CalendarDays} />,
    );
    expect(screen.getByText("Cal")).not.toBeNull();
    expect(iconContainer.querySelector('[data-slot="widget-shell"] svg')).not.toBeNull();
  });
});
