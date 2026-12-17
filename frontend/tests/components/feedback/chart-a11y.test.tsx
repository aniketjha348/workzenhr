import { describe, expect, test } from "bun:test";
import { render, screen } from "@testing-library/react";

import { ChartCard } from "@/components/shared/ChartCard";
import {
  ChartDataTable,
  DonutChart,
  GradientAreaChart,
  SeriesPieChart,
  SimpleBarChart,
  SimpleLineChart,
  StackedAreaChart,
} from "@/components/shared/Charts";

// Issue #37 — every chart exposes an accessible name/description, a hidden
// data table with the plotted numbers, and donut slices identifiable without
// relying on colour alone.

describe("ChartCard accessible name", () => {
  test("defaults to title + subtitle when no explicit aria-label is supplied", () => {
    render(
      <ChartCard title="Headcount trend" subtitle="Last 12 months">
        <div>chart</div>
      </ChartCard>,
    );
    const region = screen.getByRole("region", { name: "Headcount trend — Last 12 months" });
    expect(region).not.toBeNull();
  });

  test("explicit aria-label wins", () => {
    render(
      <ChartCard title="Growth" aria-label="Area chart showing cumulative organizations and employees">
        <div>chart</div>
      </ChartCard>,
    );
    expect(screen.getByRole("region", { name: "Area chart showing cumulative organizations and employees" })).not.toBeNull();
  });
});

describe("ChartDataTable", () => {
  test("renders a caption, column headers and formatted rows", () => {
    render(
      <ChartDataTable
        caption="Leave days data"
        columns={[
          { key: "month", label: "Month" },
          { key: "days", label: "Days" },
        ]}
        data={[
          { month: "Jan", days: 1200 },
          { month: "Feb", days: null },
        ]}
      />,
    );
    expect(screen.getByText("Leave days data")).not.toBeNull();
    expect(screen.getByRole("columnheader", { name: "Month" })).not.toBeNull();
    expect(screen.getByRole("cell", { name: "1,200" })).not.toBeNull();
    expect(screen.getByRole("cell", { name: "—" })).not.toBeNull();
  });
});

describe("chart composites announce name + data table", () => {
  const data = [
    { label: "Jan", present: 40, onLeave: 3 },
    { label: "Feb", present: 42, onLeave: 1 },
  ];
  const series = [
    { key: "present", name: "Present", color: "var(--chart-1)" },
    { key: "onLeave", name: "On leave", color: "var(--chart-2)" },
  ];

  test("SimpleBarChart wraps the plot in a labelled role=img figure and mirrors rows in an sr-only table", () => {
    const { container } = render(
      <SimpleBarChart
        data={data}
        xKey="label"
        xLabel="Month"
        series={series}
        label="Attendance per month"
        description="Present and on-leave employees."
      />,
    );
    expect(container.querySelector("figure")).not.toBeNull();
    const img = screen.getByRole("img", { name: "Attendance per month. Present and on-leave employees." });
    expect(img.querySelector(".recharts-responsive-container")).not.toBeNull();
    expect(container.querySelector(".sr-only table")).not.toBeNull();
    expect(screen.getByRole("cell", { name: "Jan" })).not.toBeNull();
    expect(screen.getByRole("cell", { name: "40" })).not.toBeNull();
  });

  test("SimpleLineChart, StackedAreaChart and GradientAreaChart all produce a named figure and table", () => {
    const { rerender, container } = render(
      <SimpleLineChart data={data} series={[series[0]]} label="Present trend" />,
    );
    expect(screen.getByRole("img", { name: "Present trend" })).not.toBeNull();
    expect(container.querySelector(".sr-only table caption")?.textContent).toBe("Present trend data");

    rerender(<StackedAreaChart xKey="label" data={data} series={series} label="Attendance mix" description="Stacked daily." />);
    expect(screen.getByRole("img", { name: "Attendance mix. Stacked daily." })).not.toBeNull();

    rerender(
      <GradientAreaChart xKey="label" data={data} series={[series[0]]} gradientId="g" label="Headcount" description="Monthly." />,
    );
    expect(screen.getByRole("img", { name: "Headcount. Monthly." })).not.toBeNull();
    expect(screen.getAllByRole("cell").length).toBeGreaterThan(0);
  });

  test("SeriesPieChart names each category and value in the hidden table", () => {
    render(
      <SeriesPieChart
        data={[
          { name: "Engineering", count: 30 },
          { name: "Sales", count: 12 },
        ]}
        dataKey="count"
        nameKey="name"
        innerRadius="0%"
        outerRadius="80%"
        xLabel="Department"
        valueLabel="Employees"
        label="People by department"
        description="Share of active employees per department."
      />,
    );
    expect(screen.getByRole("img", { name: "People by department. Share of active employees per department." })).not.toBeNull();
    expect(screen.getByRole("columnheader", { name: "Department" })).not.toBeNull();
    expect(screen.getByRole("columnheader", { name: "Employees" })).not.toBeNull();
    expect(screen.getByRole("cell", { name: "Engineering" })).not.toBeNull();
    expect(screen.getByRole("cell", { name: "30" })).not.toBeNull();
  });
});

describe("DonutChart", () => {
  const slices = [
    { name: "Present", value: 42, color: "var(--chart-1)" },
    { name: "On leave", value: 6, color: "var(--chart-2)" },
    { name: "Absent", value: 2, color: "var(--chart-3)" },
  ];

  test("announces every slice name/value in its label and data table", () => {
    const { container } = render(<DonutChart data={slices} />);
    const img = screen.getByRole("img", {
      name: /Donut chart: Present 42, On leave 6, Absent 2; total 50\./,
    });
    expect(img).not.toBeNull();
    expect(container.querySelector(".sr-only table")).not.toBeNull();
    expect(screen.getByRole("cell", { name: "On leave" })).not.toBeNull();
    expect(screen.getByRole("cell", { name: "6" })).not.toBeNull();
  });

  test("optional legend renders a visible name/value key and still keeps the sr-only table", () => {
    const { container } = render(<DonutChart data={slices} legend valueLabel="Employees" />);
    const list = container.querySelector("ul");
    expect(list).not.toBeNull();
    expect(list?.textContent).toContain("Present");
    expect(list?.textContent).toContain("42");
    expect(list?.textContent).toContain("Absent");
    // Legend swatches are decorative; names are text, not colour-only.
    expect(list?.querySelectorAll('[aria-hidden="true"]').length).toBe(slices.length);
    expect(container.querySelector(".sr-only table")).not.toBeNull();
  });
});
