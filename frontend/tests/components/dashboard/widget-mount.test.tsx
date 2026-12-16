import { describe, expect, test } from "bun:test";
import { render, screen, within } from "@testing-library/react";

import { DashboardGrid } from "@/components/dashboard/dashboard-grid";
import {
  DashboardWidget,
  resolveWidgetProps,
  type WidgetMountInput,
} from "@/components/dashboard/widget-mount";
import { DEFAULT_WIDGET_DEFINITIONS } from "@/lib/widgets/registry";
import { defaultDashboardLayout } from "@/lib/widgets/role-layouts";
import type {
  ActivityFeedWidgetDefinition,
  ChartWidgetDefinition,
  KpiWidgetDefinition,
  ListWidgetDefinition,
  ProgressRingWidgetDefinition,
  QuickActionsWidgetDefinition,
  TableWidgetDefinition,
  WidgetDefinition,
} from "@/lib/widgets/types";

// Tasks C3+C4 mount seam: DashboardGrid's renderWidget receives
// {placed, definition}; C3 widgets are props-only. This file pins the
// definition -> props mapping helper (resolveWidgetProps) + the
// DashboardWidget renderer DashboardPage/F will mount via renderWidget.
// DashboardPage itself is deliberately NOT rewired by this task.

function defById(id: string): WidgetDefinition {
  const def = DEFAULT_WIDGET_DEFINITIONS.find((d) => d.id === id);
  if (!def) throw new Error(`no default definition ${id}`);
  return def;
}

/** Typed variant of defById so config overrides stay type-correct. */
function defOf<T extends WidgetDefinition>(id: string): T {
  return defById(id) as T;
}

describe("resolveWidgetProps (definition -> props)", () => {
  test("kpi: title/config from the definition, value/trend/hint from input", () => {
    const def: WidgetDefinition = {
      ...defOf<KpiWidgetDefinition>("kpi"),
      title: "Headcount",
      config: { unit: "people", decimals: 0, showTrend: false },
    };
    const resolved = resolveWidgetProps(def, {
      value: 42,
      trend: [1, 2],
      hint: "vs last month",
      onSelect: () => {},
    });
    expect(resolved.type).toBe("kpi");
    if (resolved.type !== "kpi") throw new Error("expected kpi");
    expect(resolved.props.title).toBe("Headcount");
    expect(resolved.props.unit).toBe("people");
    expect(resolved.props.decimals).toBe(0);
    expect(resolved.props.showTrend).toBe(false);
    expect(resolved.props.value).toBe(42);
    expect(resolved.props.hint).toBe("vs last month");
  });

  test("kpi: shared state props (loading/error/onRetry) pass through", () => {
    const onRetry = () => {};
    const resolved = resolveWidgetProps(defById("kpi"), {
      loading: true,
      error: "boom",
      onRetry,
    });
    if (resolved.type !== "kpi") throw new Error("expected kpi");
    expect(resolved.props.loading).toBe(true);
    expect(resolved.props.error).toBe("boom");
    expect(resolved.props.onRetry).toBe(onRetry);
  });

  test("chart: chartType/xKey/seriesKeys from config, data from input, export formats gated by definition.export", () => {
    const def: WidgetDefinition = {
      ...defOf<ChartWidgetDefinition>("chart"),
      title: "Trend",
      config: { chartType: "bar", xKey: "month", seriesKeys: ["headcount"] },
      export: { pdf: false, excel: false, csv: true },
    };
    const data = [{ month: "Jan", headcount: 3 }];
    const resolved = resolveWidgetProps(def, { chartData: data });
    if (resolved.type !== "chart") throw new Error("expected chart");
    expect(resolved.props.chartType).toBe("bar");
    expect(resolved.props.xKey).toBe("month");
    expect(resolved.props.seriesKeys).toEqual(["headcount"]);
    expect(resolved.props.data).toEqual(data);
    expect(resolved.props.exportable).toBe(true);
    expect(resolved.props.exportFormats).toEqual(["csv"]);
  });

  test("chart: no export flags on the definition -> not exportable", () => {
    const def: WidgetDefinition = {
      ...defOf<ChartWidgetDefinition>("chart"),
      export: { pdf: false, excel: false, csv: false },
    };
    const resolved = resolveWidgetProps(def, { chartData: [] });
    if (resolved.type !== "chart") throw new Error("expected chart");
    expect(resolved.props.exportable).toBe(false);
  });

  test("table (M2): paginationMode from the definition dataSource; client sort/filter only in client mode", () => {
    const clientDef: WidgetDefinition = {
      ...defOf<TableWidgetDefinition>("table"),
      dataSource: { kind: "none", pagination: "client" },
      config: { pageSize: 25, clientSortable: true, clientFilterable: true },
    };
    const serverDef: WidgetDefinition = {
      ...defOf<TableWidgetDefinition>("table"),
      // Deliberately invalid per the C1 validator (server + client flags):
      // the mount seam must still never forward them (defense in depth).
      dataSource: { kind: "none", pagination: "server" },
      config: { pageSize: 25, clientSortable: true, clientFilterable: true },
    } as WidgetDefinition;

    const client = resolveWidgetProps(clientDef, {
      table: { rows: [{ id: "1" }], columns: [] },
    });
    if (client.type !== "table") throw new Error("expected table");
    expect(client.props.paginationMode).toBe("client");
    expect(client.props.clientSortable).toBe(true);
    expect(client.props.clientFilterable).toBe(true);
    expect(client.props.pageSize).toBe(25);

    const server = resolveWidgetProps(serverDef, {
      table: { rows: [{ id: "1" }], columns: [], total: 99, page: 2 },
    });
    if (server.type !== "table") throw new Error("expected table");
    expect(server.props.paginationMode).toBe("server");
    expect(server.props.clientSortable).toBeUndefined();
    expect(server.props.clientFilterable).toBeUndefined();
    expect(server.props.total).toBe(99);
    expect(server.props.page).toBe(2);
  });

  test("list/activity/calendar/quick-actions: data from input, filterTypes/pageSize from config", () => {
    const list = resolveWidgetProps(
      { ...defOf<ListWidgetDefinition>("list"), config: { pageSize: 5 } },
      { listItems: [{ title: "A" }] },
    );
    if (list.type !== "list") throw new Error("expected list");
    expect(list.props.pageSize).toBe(5);
    expect(list.props.items).toEqual([{ title: "A" }]);

    const feed = resolveWidgetProps(
      {
        ...defOf<ActivityFeedWidgetDefinition>("activity-feed"),
        config: { filterTypes: ["leave"] },
      },
      { activityItems: [{ title: "B", kind: "leave" }] },
    );
    if (feed.type !== "activity-feed") throw new Error("expected feed");
    expect(feed.props.filterTypes).toEqual(["leave"]);
    expect(feed.props.items).toEqual([{ title: "B", kind: "leave" }]);

    const cal = resolveWidgetProps(defById("calendar"), {
      events: [{ title: "Holiday", date: "2026-01-01" }],
    });
    if (cal.type !== "calendar") throw new Error("expected calendar");
    expect(cal.props.events).toEqual([{ title: "Holiday", date: "2026-01-01" }]);

    // Quick actions: definition-config actions map by default; richer
    // input actions (icons/handlers) win when supplied.
    const qaDef: WidgetDefinition = {
      ...defOf<QuickActionsWidgetDefinition>("quick-actions"),
      config: {
        actions: [{ id: "req", label: "Request leave", permission: "leave:request" }],
      },
    };
    const qa = resolveWidgetProps(qaDef, { permissions: ["leave:request"] });
    if (qa.type !== "quick-actions") throw new Error("expected qa");
    expect(qa.props.actions).toEqual([
      { id: "req", label: "Request leave", href: undefined, permission: "leave:request" },
    ]);
    expect(qa.props.permissions).toEqual(["leave:request"]);
  });

  test("progress-ring: numeric value/target; ai-insight promptKey from config; custom children pass through", () => {
    const ring = resolveWidgetProps(
      {
        ...defOf<ProgressRingWidgetDefinition>("progress-ring"),
        config: { unit: "%", decimals: 1 },
      },
      { value: 55, target: 100 },
    );
    if (ring.type !== "progress-ring") throw new Error("expected ring");
    expect(ring.props.value).toBe(55);
    expect(ring.props.target).toBe(100);
    expect(ring.props.unit).toBe("%");

    const ai = resolveWidgetProps(defById("ai-insight"), {});
    if (ai.type !== "ai-insight") throw new Error("expected ai");
    expect(ai.props.promptKey).toBe("anomaly");

    const custom = resolveWidgetProps(defById("custom"), {
      customChildren: "tenant content",
    });
    if (custom.type !== "custom") throw new Error("expected custom");
    expect(custom.props.children).toBe("tenant content");
  });

  test("placed overrides gridConfig w/h (chart height follows the placement); defaults to definition gridConfig", () => {
    const placed = resolveWidgetProps(defById("chart"), {}, {
      widgetId: "chart",
      x: 0,
      y: 0,
      w: 12,
      h: 6,
    });
    if (placed.type !== "chart") throw new Error("expected chart");
    expect(placed.props.gridConfig?.w).toBe(12);
    expect(placed.props.gridConfig?.h).toBe(6);

    const unplaced = resolveWidgetProps(defById("chart"), {});
    if (unplaced.type !== "chart") throw new Error("expected chart");
    expect(unplaced.props.gridConfig).toEqual(defById("chart").gridConfig);
  });

  test("missing input data defaults to empty collections (widgets derive their empty states)", () => {
    const chart = resolveWidgetProps(defById("chart"));
    if (chart.type === "chart") expect(chart.props.data).toEqual([]);
    const table = resolveWidgetProps(defById("table"));
    if (table.type === "table") {
      expect(table.props.rows).toEqual([]);
      expect(table.props.columns).toEqual([]);
    }
    const list = resolveWidgetProps(defById("list"));
    if (list.type === "list") expect(list.props.items).toEqual([]);
  });
});

describe("DashboardWidget renderer", () => {
  test("kpi renders its resolved value under the definition title", () => {
    render(
      <DashboardWidget
        definition={{ ...defOf<KpiWidgetDefinition>("kpi"), title: "Headcount" }}
        input={{ value: 42 }}
      />,
    );
    expect(screen.getByText("Headcount")).toBeTruthy();
    expect(screen.getByText("42")).toBeTruthy();
  });

  test("table in server mode shows the M2 server-handled note", () => {
    render(
      <DashboardWidget
        definition={
          {
            ...defOf<TableWidgetDefinition>("table"),
            title: "Employees",
            dataSource: { kind: "none", pagination: "server" },
          } as WidgetDefinition
        }
        input={{
          table: {
            columns: [{ key: "name", header: "Name" }],
            rows: [{ name: "Asha" }],
            total: 1,
            page: 1,
          },
        }}
      />,
    );
    expect(screen.getByText(/handled by the server/i)).toBeTruthy();
    expect(screen.getByText("Asha")).toBeTruthy();
  });

  test("ai-insight without context/gateway renders the unavailable note (no fake insight)", () => {
    render(<DashboardWidget definition={defById("ai-insight")} input={{}} />);
    expect(screen.getByText(/unavailable/i)).toBeTruthy();
  });

  test("custom renders caller children; unknown definition falls back to the placed id", () => {
    const { rerender } = render(
      <DashboardWidget
        definition={defById("custom")}
        input={{ customChildren: <p>Tenant block</p> }}
      />,
    );
    expect(screen.getByText("Tenant block")).toBeTruthy();

    rerender(
      <DashboardWidget
        definition={undefined}
        placed={{ widgetId: "ghost-widget", x: 0, y: 0, w: 3, h: 4 }}
      />,
    );
    expect(screen.getByText(/ghost-widget/)).toBeTruthy();
  });

  test("prototype-key widget ids never resolve inherited members as mount input (I1 audit)", () => {
    // dataByWidgetId is a plain caller record: id "toString" must not
    // surface Object.prototype.toString as the widget's input, and an
    // unknown prototype-id placement must render its fallback cleanly.
    render(
      <DashboardWidget
        definition={undefined}
        placed={{ widgetId: "toString", x: 0, y: 0, w: 3, h: 4 }}
        dataByWidgetId={{}}
      />,
    );
    expect(screen.getByText("toString")).toBeTruthy();
  });

  test("dataByWidgetId lookup resolves input by definition id", () => {
    render(
      <DashboardWidget
        definition={{
          ...defOf<ProgressRingWidgetDefinition>("progress-ring"),
          title: "Goal",
        }}
        dataByWidgetId={{ "progress-ring": { value: 75, target: 100 } }}
      />,
    );
    expect(screen.getByText("75%")).toBeTruthy();
  });
});

describe("DashboardGrid integration (the seam F mounts)", () => {
  test("employee role layout + registry definitions render real C3 widgets via DashboardWidget", () => {
    const dataByWidgetId: Record<string, WidgetMountInput> = {
      kpi: { value: 12 },
      calendar: { events: [{ title: "Diwali", date: "2026-10-20" }] },
      "quick-actions": { actions: [{ label: "Request leave", href: "/app/leave" }] },
    };
    render(
      <DashboardGrid
        layout={defaultDashboardLayout("employee")}
        widgets={[...DEFAULT_WIDGET_DEFINITIONS]}
        editable={false}
        renderWidget={({ placed, definition }) => (
          <DashboardWidget
            definition={definition}
            placed={placed}
            input={dataByWidgetId[placed.widgetId]}
          />
        )}
      />,
    );
    // KPI value formatted by the C3 widget (scoped: the calendar also
    // renders a "12" day cell), calendar month chrome, QA link.
    const kpiRegion = document.querySelector('[data-widget-id="kpi"]');
    expect(kpiRegion).toBeTruthy();
    if (!kpiRegion) throw new Error("kpi region missing");
    expect(within(kpiRegion as HTMLElement).getByText("12")).toBeTruthy();
    expect(
      screen.getByRole("link", { name: /Request leave/ }),
    ).toBeTruthy();
    expect(screen.getByText("Mon")).toBeTruthy();
  });

  test("embedded placement drops nested WidgetShell border and avoids duplicate AIInsight headings", () => {
    const aiDef = defById("ai-insight");
    const gateway = async () => ({ status: "unavailable" as const, reason: "Off" });
    render(
      <DashboardGrid
        layout={{
          role: "manager",
          version: 1,
          widgets: [{ widgetId: aiDef.id, x: 0, y: 0, w: 4, h: 4 }],
        }}
        widgets={[aiDef]}
        editable={false}
        renderWidget={({ placed, definition }) => (
          <DashboardWidget
            definition={definition}
            placed={placed}
            input={{
              insightContext: {
                widgetId: "kpi-headcount",
                metricLabel: "Headcount",
                role: "manager",
                periodLabel: "Last 30 days",
                currentValue: 42,
              },
              gateway,
            }}
          />
        )}
      />,
    );
    const widget = screen.getByTestId(`widget-${aiDef.id}`);
    const shell = widget.querySelector('[data-slot="widget-shell"]');
    const panel = widget.querySelector('[data-slot="ai-insight-panel"]');
    expect(shell?.className).not.toContain("shadow-card");
    expect(panel?.className).not.toContain("shadow-card");
    // Heading appears once in WidgetShell, not duplicated in AIInsightPanel.
    expect(within(widget).getAllByRole("heading", { name: aiDef.title }).length).toBe(1);
  });
});
