import { beforeEach, describe, expect, test } from "bun:test";
import { fireEvent, render, screen } from "@testing-library/react";

import { DashboardGrid } from "@/components/dashboard/dashboard-grid";
import {
  DASHBOARD_LAYOUT_VERSION,
  clearLayout,
  loadLayout,
  moveAvailability,
  moveWidget,
  packPlacedWidgets,
  reorderWidgets,
  saveLayout,
  storageKeyForRole,
  type WidgetMoveDirection,
} from "@/components/dashboard/layout-persistence";
import type {
  DashboardLayout,
  PlacedWidget,
  WidgetDefinition,
} from "@/lib/widgets/types";

// Task C2 (rulings P11, A3-M2): DashboardGrid renders C1 PlacedWidget[]
// containers on a 12-column grid, reorders via dnd-kit sortable (wiring
// typechecked; drag simulation in happy-dom is unreliable so the pure
// move/reorder helpers carry the logic tests), mirrors the same moves on
// keyboard Move buttons, and persists layouts to localStorage only
// (no server sync endpoint exists). A3-M2 concerns DATA widgets (C3) —
// C2 renders containers only and passes no server-paginated props.

function makeDef(
  id: string,
  title: string,
  type: WidgetDefinition["type"],
): WidgetDefinition {
  return {
    id,
    type,
    title,
    gridConfig: { w: 3, h: 4 },
    dataSource:
      type === "table"
        ? { kind: "none", pagination: "client" }
        : { kind: "none" },
    permissions: [],
    config: {},
  } as WidgetDefinition;
}

const DEFS: WidgetDefinition[] = [
  makeDef("kpi-headcount", "Headcount", "kpi"),
  makeDef("chart-attendance", "Attendance Trend", "chart"),
  makeDef("quick-actions", "Quick Actions", "quick-actions"),
  makeDef("table-employees", "Employees", "table"),
];

function makeLayout(): DashboardLayout {
  return {
    role: "manager",
    version: DASHBOARD_LAYOUT_VERSION,
    widgets: [
      { widgetId: "kpi-headcount", x: 0, y: 0, w: 3, h: 4 },
      { widgetId: "chart-attendance", x: 3, y: 0, w: 6, h: 8 },
      { widgetId: "quick-actions", x: 9, y: 0, w: 3, h: 4 },
      { widgetId: "table-employees", x: 0, y: 8, w: 12, h: 6 },
    ],
  };
}

const ids = (widgets: readonly PlacedWidget[]): string[] =>
  widgets.map((w) => w.widgetId);

// ---------------------------------------------------------------------------
// Pure move logic (brief: tested directly; dnd drag simulation is unreliable)
// ---------------------------------------------------------------------------

describe("moveWidget (pure)", () => {
  test("down swaps slots with the next widget only, without mutating input (I1)", () => {
    const widgets = makeLayout().widgets;
    const before = JSON.stringify(widgets);
    const moved = moveWidget(widgets, "kpi-headcount", "down");
    expect(ids(moved)).toEqual([
      "chart-attendance",
      "kpi-headcount",
      "quick-actions",
      "table-employees",
    ]);
    // Only the two involved widgets exchange geometry (full x/y/w/h slots).
    expect(moved[0]).toEqual({ widgetId: "chart-attendance", x: 0, y: 0, w: 3, h: 4 });
    expect(moved[1]).toEqual({ widgetId: "kpi-headcount", x: 3, y: 0, w: 6, h: 8 });
    // Untouched placements are the very same objects — byte-identical.
    expect(moved[2]).toBe(widgets[2]);
    expect(moved[3]).toBe(widgets[3]);
    expect(JSON.stringify(widgets)).toBe(before);
  });

  test("up swaps slots with the previous widget only", () => {
    const widgets = makeLayout().widgets;
    const moved = moveWidget(widgets, "chart-attendance", "up");
    expect(ids(moved)).toEqual([
      "chart-attendance",
      "kpi-headcount",
      "quick-actions",
      "table-employees",
    ]);
    expect(moved[0]).toEqual({ widgetId: "chart-attendance", x: 0, y: 0, w: 3, h: 4 });
    expect(moved[1]).toEqual({ widgetId: "kpi-headcount", x: 3, y: 0, w: 6, h: 8 });
    expect(moved[2]).toBe(widgets[2]);
    expect(moved[3]).toBe(widgets[3]);
  });

  test("right swaps within the same row; left swaps back to the exact original placements", () => {
    const widgets = makeLayout().widgets;
    const right = moveWidget(widgets, "kpi-headcount", "right");
    expect(ids(right)).toEqual([
      "chart-attendance",
      "kpi-headcount",
      "quick-actions",
      "table-employees",
    ]);
    const left = moveWidget(right, "kpi-headcount", "left");
    expect(ids(left)).toEqual(ids(widgets));
    expect(left).toEqual(widgets);
  });

  test("boundary moves are no-ops: up/left on the first-in-row, down/right on the last", () => {
    const widgets = makeLayout().widgets;
    expect(ids(moveWidget(widgets, "kpi-headcount", "up"))).toEqual(ids(widgets));
    expect(ids(moveWidget(widgets, "kpi-headcount", "left"))).toEqual(ids(widgets));
    // quick-actions is last in row y=0 — right would cross the row edge.
    expect(ids(moveWidget(widgets, "quick-actions", "right"))).toEqual(ids(widgets));
    expect(ids(moveWidget(widgets, "table-employees", "down"))).toEqual(ids(widgets));
    expect(ids(moveWidget(widgets, "table-employees", "left"))).toEqual(ids(widgets));
  });

  test("unknown widget id is a no-op copy", () => {
    const widgets = makeLayout().widgets;
    const moved = moveWidget(widgets, "does-not-exist", "down");
    expect(moved).toEqual(widgets);
    expect(moved).not.toBe(widgets);
  });

  test("moveAvailability mirrors the permitted directions per widget", () => {
    const widgets = makeLayout().widgets;
    expect(moveAvailability(widgets, "kpi-headcount")).toEqual({
      up: false,
      down: true,
      left: false,
      right: true,
    });
    expect(moveAvailability(widgets, "quick-actions")).toEqual({
      up: true,
      down: true,
      left: true,
      right: false,
    });
    expect(moveAvailability(widgets, "table-employees")).toEqual({
      up: true,
      down: false,
      left: false,
      right: false,
    });
    expect(moveAvailability(widgets, "nope")).toEqual({
      up: false,
      down: false,
      left: false,
      right: false,
    });
  });
});

// Fix round 1 / I1 regression: a move/drag over deliberately gapped and
// staggered placements must leave every uninvolved placement byte-identical
// (same object), so seeded gaps survive and persist unchanged.
describe("geometry preservation on gapped/staggered layouts (I1 regression)", () => {
  const gapped: PlacedWidget[] = [
    { widgetId: "a", x: 0, y: 0, w: 3, h: 4 },
    { widgetId: "b", x: 5, y: 2, w: 4, h: 5 }, // gap before it, staggered down
    { widgetId: "c", x: 1, y: 9, w: 6, h: 3 },
    { widgetId: "d", x: 8, y: 20, w: 3, h: 2 },
    { widgetId: "e", x: 0, y: 30, w: 12, h: 4 },
  ];

  test("moveWidget leaves gapped/staggered untouched placements identical", () => {
    const moved = moveWidget(gapped, "a", "down");
    expect(ids(moved)).toEqual(["b", "a", "c", "d", "e"]);
    // Involved pair exchanged slots.
    expect(moved[0]).toEqual({ widgetId: "b", x: 0, y: 0, w: 3, h: 4 });
    expect(moved[1]).toEqual({ widgetId: "a", x: 5, y: 2, w: 4, h: 5 });
    // Untouched: gaps/stagger intact, same object references.
    expect(moved[2]).toBe(gapped[2]);
    expect(moved[3]).toBe(gapped[3]);
    expect(moved[4]).toBe(gapped[4]);
    expect(moved[2]).toEqual({ widgetId: "c", x: 1, y: 9, w: 6, h: 3 });
    expect(moved[3]).toEqual({ widgetId: "d", x: 8, y: 20, w: 3, h: 2 });
  });

  test("reorderWidgets rotates geometry only across the involved range", () => {
    const reordered = reorderWidgets(gapped, "a", "c");
    expect(ids(reordered)).toEqual(["b", "c", "a", "d", "e"]);
    expect(reordered[0]).toEqual({ widgetId: "b", x: 0, y: 0, w: 3, h: 4 });
    expect(reordered[1]).toEqual({ widgetId: "c", x: 5, y: 2, w: 4, h: 5 });
    expect(reordered[2]).toEqual({ widgetId: "a", x: 1, y: 9, w: 6, h: 3 });
    // Outside the drag range: untouched, same references/values.
    expect(reordered[3]).toBe(gapped[3]);
    expect(reordered[4]).toBe(gapped[4]);
  });
});

describe("reorderWidgets / packPlacedWidgets (pure, dnd onDragEnd logic)", () => {
  test("reorderWidgets moves the active widget to the over position, rotating involved slots only (I1)", () => {
    const widgets = makeLayout().widgets;
    const reordered = reorderWidgets(widgets, "table-employees", "kpi-headcount");
    expect(ids(reordered)).toEqual([
      "table-employees",
      "kpi-headcount",
      "chart-attendance",
      "quick-actions",
    ]);
    // Slot geometries rotate across the whole involved range (all four).
    expect(reordered[0]).toEqual({ widgetId: "table-employees", x: 0, y: 0, w: 3, h: 4 });
    expect(reordered[1]).toEqual({ widgetId: "kpi-headcount", x: 3, y: 0, w: 6, h: 8 });
    expect(reordered[2]).toEqual({ widgetId: "chart-attendance", x: 9, y: 0, w: 3, h: 4 });
    expect(reordered[3]).toEqual({ widgetId: "quick-actions", x: 0, y: 8, w: 12, h: 6 });
    expect(JSON.stringify(widgets)).not.toBe(JSON.stringify(reordered));
  });

  test("reorder with unknown id or same id is a no-op copy", () => {
    const widgets = makeLayout().widgets;
    expect(reorderWidgets(widgets, "kpi-headcount", "kpi-headcount")).toEqual(widgets);
    expect(reorderWidgets(widgets, "kpi-headcount", "nope")).toEqual(widgets);
  });

  // packPlacedWidgets remains the explicit seed normaliser only — move,
  // reorder and load paths must never call it (I1).
  test("packPlacedWidgets shelf-packs 12 columns, advancing by the tallest widget per row", () => {
    const packed = packPlacedWidgets([
      { widgetId: "a", x: 5, y: 9, w: 4, h: 2 },
      { widgetId: "b", x: 0, y: 0, w: 4, h: 5 },
      { widgetId: "c", x: 0, y: 0, w: 6, h: 1 },
      { widgetId: "d", x: 0, y: 0, w: 12, h: 3 },
    ]);
    expect(packed).toEqual([
      { widgetId: "a", x: 0, y: 0, w: 4, h: 2 },
      { widgetId: "b", x: 4, y: 0, w: 4, h: 5 },
      { widgetId: "c", x: 0, y: 5, w: 6, h: 1 },
      { widgetId: "d", x: 0, y: 6, w: 12, h: 3 },
    ]);
  });
});

// ---------------------------------------------------------------------------
// Persistence (localStorage only — no server sync endpoint exists in C2)
// ---------------------------------------------------------------------------

describe("layout persistence", () => {
  beforeEach(() => {
    window.localStorage.clear();
  });

  test("storage key is role-scoped under the wzh-dashboard prefix", () => {
    expect(storageKeyForRole("manager")).toBe("wzh-dashboard:manager");
    expect(DASHBOARD_LAYOUT_VERSION).toBe(1);
  });

  test("saveLayout/loadLayout roundtrip through localStorage", () => {
    const layout = makeLayout();
    expect(saveLayout(layout)).toBe(true);
    expect(window.localStorage.getItem("wzh-dashboard:manager")).toContain(
      "kpi-headcount",
    );
    const fallback: DashboardLayout = { role: "manager", version: 1, widgets: [] };
    expect(loadLayout("manager", fallback)).toEqual(layout);
  });

  test("missing entry falls back to the passed initial layout", () => {
    const fallback = makeLayout();
    expect(loadLayout("manager", fallback)).toBe(fallback);
  });

  test("corrupt JSON falls back instead of throwing", () => {
    window.localStorage.setItem("wzh-dashboard:manager", "{not json!");
    const fallback = makeLayout();
    expect(loadLayout("manager", fallback)).toBe(fallback);
  });

  test("version mismatch falls back to the passed initial layout", () => {
    const stale = { ...makeLayout(), version: 99 };
    window.localStorage.setItem("wzh-dashboard:manager", JSON.stringify(stale));
    const fallback = makeLayout();
    expect(loadLayout("manager", fallback)).toBe(fallback);
  });

  test("a layout stored for another role is not served for this role", () => {
    expect(saveLayout({ ...makeLayout(), role: "executive" })).toBe(true);
    const fallback = makeLayout();
    expect(loadLayout("manager", fallback)).toBe(fallback);
  });

  test("malformed widget entries are dropped/clamped on load, never crash", () => {
    const raw = {
      role: "manager",
      version: 1,
      widgets: [
        { widgetId: "ok", x: 10, y: 0, w: 6, h: 2 }, // w clamped to 12 - x
        { widgetId: "", x: 0, y: 0, w: 3, h: 2 }, // empty id dropped
        { widgetId: "neg", x: -1, y: 0, w: 3, h: 2 }, // negative x dropped
        { widgetId: "flat", x: 0, y: 0, w: 3, h: 0 }, // h < 1 dropped
        "garbage",
        null,
      ],
    };
    window.localStorage.setItem("wzh-dashboard:manager", JSON.stringify(raw));
    const fallback = makeLayout();
    const loaded = loadLayout("manager", fallback);
    expect(loaded.widgets).toEqual([{ widgetId: "ok", x: 10, y: 0, w: 2, h: 2 }]);
  });

  test("storage failures never throw: save returns false, load falls back", () => {
    const throwing = {
      getItem: () => {
        throw new Error("denied");
      },
      setItem: () => {
        throw new Error("quota");
      },
      removeItem: () => {
        throw new Error("denied");
      },
    };
    expect(saveLayout(makeLayout(), throwing)).toBe(false);
    const fallback = makeLayout();
    expect(loadLayout("manager", fallback, throwing)).toBe(fallback);
    expect(() => clearLayout("manager", throwing)).not.toThrow();
  });

  test("clearLayout removes the stored layout so the fallback applies again", () => {
    expect(saveLayout(makeLayout())).toBe(true);
    clearLayout("manager");
    const fallback = makeLayout();
    expect(loadLayout("manager", fallback)).toBe(fallback);
  });
});

// ---------------------------------------------------------------------------
// Rendering + keyboard Move buttons
// ---------------------------------------------------------------------------

describe("DashboardGrid rendering", () => {
  test("renders one container per placed widget on a 12-column grid with explicit placement", () => {
    const { container } = render(
      <DashboardGrid layout={makeLayout()} widgets={DEFS} />,
    );
    const grid = container.querySelector("[data-dashboard-grid]");
    expect(grid?.className).toContain("grid-cols-12");
    for (const id of ids(makeLayout().widgets)) {
      expect(screen.getByTestId(`widget-${id}`)).not.toBeNull();
    }
    // Definition titles render in the default container (C2 = containers only).
    expect(screen.getByText("Headcount")).not.toBeNull();
    expect(screen.getByText("Attendance Trend")).not.toBeNull();
    // Responsive placement (I2): base col-span-12, lg span/start from the
    // static maps; row span is the inline grid-row-end longhand.
    const chart = screen.getByTestId("widget-chart-attendance");
    expect(chart.className).toContain("col-span-12");
    expect(chart.className).toContain("lg:col-span-6");
    expect(chart.className).toContain("lg:col-start-4");
    expect(chart.className).toContain("lg:row-start-1");
    expect(chart.style.gridRowEnd).toContain("span 8");
    expect(chart.style.gridColumn).toBe("");
  });

  test("responsive spans: base is always col-span-12 and lg span follows each widget width (I2)", () => {
    const widths: Array<[string, number]> = [
      ["kpi-headcount", 3],
      ["chart-attendance", 6],
      ["table-employees", 12],
    ];
    render(<DashboardGrid layout={makeLayout()} widgets={DEFS} editable={false} />);
    for (const [id, w] of widths) {
      const el = screen.getByTestId(`widget-${id}`);
      expect(el.className).toContain("col-span-12");
      expect(el.className).toContain(`lg:col-span-${w}`);
    }
    // Untouched-by-width widgets get their lg column starts from x.
    expect(screen.getByTestId("widget-kpi-headcount").className).toContain(
      "lg:col-start-1",
    );
    expect(screen.getByTestId("widget-quick-actions").className).toContain(
      "lg:col-start-10",
    );
    expect(screen.getByTestId("widget-table-employees").className).toContain(
      "lg:row-start-9",
    );
  });

  test("renderWidget overrides the container content (C3 seam); unknown ids use the widgetId as title", () => {
    render(
      <DashboardGrid
        layout={{
          role: "manager",
          version: 1,
          widgets: [
            { widgetId: "kpi-headcount", x: 0, y: 0, w: 3, h: 4 },
            { widgetId: "mystery-widget", x: 3, y: 0, w: 3, h: 4 },
          ],
        }}
        widgets={DEFS}
        renderWidget={({ placed, definition }) => (
          <p>{definition ? `Def:${definition.title}` : `Custom:${placed.widgetId}`}</p>
        )}
      />,
    );
    expect(screen.getByText("Def:Headcount")).not.toBeNull();
    expect(screen.getByText("Custom:mystery-widget")).not.toBeNull();
  });

  test("empty layout renders an empty grid without crashing", () => {
    const { container } = render(
      <DashboardGrid
        layout={{ role: "manager", version: 1, widgets: [] }}
        widgets={DEFS}
      />,
    );
    expect(container.querySelector("[data-dashboard-grid]")).not.toBeNull();
    expect(screen.queryByTestId(/widget-/)).toBeNull();
  });

  test("editable=false renders containers only — no move buttons, no drag handle", () => {
    render(<DashboardGrid layout={makeLayout()} widgets={DEFS} editable={false} />);
    expect(screen.queryByRole("button", { name: /move .* (up|down|left|right)/i })).toBeNull();
    expect(screen.queryByRole("button", { name: /reorder/i })).toBeNull();
    expect(screen.getByTestId("widget-kpi-headcount")).not.toBeNull();
  });
});

describe("DashboardGrid keyboard Move buttons", () => {
  test("every widget exposes labelled Move buttons; edges are disabled and controls show on hover/focus/coarse pointers", () => {
    render(<DashboardGrid layout={makeLayout()} widgets={DEFS} />);
    const up = screen.getByRole("button", { name: "Move Headcount up" }) as HTMLButtonElement;
    const down = screen.getByRole("button", {
      name: "Move Headcount down",
    }) as HTMLButtonElement;
    const left = screen.getByRole("button", {
      name: "Move Headcount left",
    }) as HTMLButtonElement;
    const right = screen.getByRole("button", {
      name: "Move Headcount right",
    }) as HTMLButtonElement;
    expect(up.disabled).toBe(true); // first widget
    expect(left.disabled).toBe(true); // first in its row
    expect(down.disabled).toBe(false);
    expect(right.disabled).toBe(false);
    // Controls reveal on hover/focus-within and are always visible on coarse pointers.
    const controls = down.parentElement as HTMLElement;
    expect(controls.className).toContain("group-hover:opacity-100");
    expect(controls.className).toContain("group-focus-within:opacity-100");
    expect(controls.className).toContain("[@media(pointer:coarse)]:opacity-100");
    // I3: while hidden the cluster must not intercept pointer events over
    // widget content; it re-enables exactly under the reveal variants.
    expect(controls.className).toContain("pointer-events-none");
    expect(controls.className).toContain("group-hover:pointer-events-auto");
    expect(controls.className).toContain("group-focus-within:pointer-events-auto");
    expect(controls.className).toContain("[@media(pointer:coarse)]:pointer-events-auto");
    // I2/I3: on coarse pointers the always-visible cluster gets a reserved
    // strip so it does not cover widget content.
    const content = controls.parentElement?.lastElementChild as HTMLElement;
    expect(content.className).toContain("[@media(pointer:coarse)]:pt-14");
  });

  test("clicking Move down reorders and calls onLayoutChange with the new layout order", () => {
    const calls: DashboardLayout[] = [];
    render(
      <DashboardGrid
        layout={makeLayout()}
        widgets={DEFS}
        onLayoutChange={(next) => calls.push(next)}
      />,
    );
    fireEvent.click(screen.getByRole("button", { name: "Move Headcount down" }));
    expect(calls.length).toBe(1);
    expect(ids(calls[0].widgets)).toEqual([
      "chart-attendance",
      "kpi-headcount",
      "quick-actions",
      "table-employees",
    ]);
    // Layout identity fields are preserved.
    expect(calls[0].role).toBe("manager");
    expect(calls[0].version).toBe(DASHBOARD_LAYOUT_VERSION);
    // I1: widgets not involved in the move keep identical placements in
    // the emitted layout (what the caller then persists via saveLayout).
    const original = makeLayout().widgets;
    expect(calls[0].widgets[2]).toEqual(original[2]);
    expect(calls[0].widgets[3]).toEqual(original[3]);
    expect(calls[0].widgets[0]).toEqual({
      widgetId: "chart-attendance",
      x: 0,
      y: 0,
      w: 3,
      h: 4,
    });
  });

  test("clicking Move right swaps within the row via onLayoutChange", () => {
    const calls: DashboardLayout[] = [];
    render(
      <DashboardGrid
        layout={makeLayout()}
        widgets={DEFS}
        onLayoutChange={(next) => calls.push(next)}
      />,
    );
    fireEvent.click(
      screen.getByRole("button", { name: "Move Attendance Trend right" }),
    );
    expect(calls.length).toBe(1);
    expect(ids(calls[0].widgets)).toEqual([
      "kpi-headcount",
      "quick-actions",
      "chart-attendance",
      "table-employees",
    ]);
  });

  test("drag handle is present for dnd-kit reordering (drag simulation itself is not exercised in happy-dom)", () => {
    render(<DashboardGrid layout={makeLayout()} widgets={DEFS} />);
    const handle = screen.getByRole("button", { name: /reorder Headcount/i });
    expect(handle).not.toBeNull();
  });
});

// Keep the direction union referenced so its export is part of the contract.
const _dirCheck: WidgetMoveDirection = "down";
void _dirCheck;
