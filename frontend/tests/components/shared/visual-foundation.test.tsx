import { describe, expect, test } from "bun:test";
import { fireEvent, render, screen } from "@testing-library/react";
import { Users } from "lucide-react";

import { PageHeader } from "@/components/shared/PageHeader";
import { MetricCard } from "@/components/shared/MetricCard";
import { Card, CardTitle } from "@/components/ui/card";

describe("shared visual foundation", () => {
  test("PageHeader exposes one clear page heading, supporting copy and actions", () => {
    const { container } = render(
      <PageHeader
        title="People"
        description="Manage your employee directory."
        icon={Users}
        animate={false}
        actions={<button type="button">Add employee</button>}
      />,
    );

    expect(screen.getByRole("heading", { level: 1, name: "People" })).not.toBeNull();
    expect(screen.getByText("Manage your employee directory.")).not.toBeNull();
    expect(screen.getByRole("button", { name: "Add employee" })).not.toBeNull();
    expect(container.querySelector("header [aria-hidden='true'] svg")).not.toBeNull();
  });

  test("Card primitives keep the shared rounded surface and heading hierarchy", () => {
    const { container } = render(
      <Card>
        <CardTitle>Team overview</CardTitle>
      </Card>,
    );

    const card = container.querySelector('[data-slot="card"]');
    expect(card?.className).toContain("rounded-xl");
    expect(screen.getByRole("heading", { level: 2, name: "Team overview" })).not.toBeNull();
  });

  test("clickable MetricCard remains a labelled keyboard-operable button", () => {
    let activated = 0;
    render(
      <MetricCard
        label="Active employees"
        value={248}
        icon={Users}
        description="Current headcount"
        trend="up"
        trendValue="4.2%"
        onClick={() => { activated += 1; }}
      />,
    );

    const tile = screen.getByRole("button", { name: /Active employees.*248.*4.2%/ });
    fireEvent.click(tile);
    expect(activated).toBe(1);
    expect(screen.getByText("Current headcount")).not.toBeNull();
  });
});
