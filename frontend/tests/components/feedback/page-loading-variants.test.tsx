import { describe, expect, test } from "bun:test";
import { render, screen } from "@testing-library/react";

import { PageLoading, type PageLoadingVariant } from "@/components/shared/PageLoading";

const VARIANTS: PageLoadingVariant[] = ["dashboard", "table", "detail", "form"];

describe("PageLoading route variants", () => {
  for (const variant of VARIANTS) {
    test(`${variant} renders a labelled busy status with decorative placeholders`, () => {
      const { container } = render(<PageLoading variant={variant} />);
      const region = screen.getByRole("status", { name: "Loading page" });
      expect(region.getAttribute("aria-busy")).toBe("true");
      expect(region.getAttribute("data-variant")).toBe(variant);
      const placeholders = region.querySelectorAll(".animate-pulse");
      expect(placeholders.length).toBeGreaterThan(0);
      placeholders.forEach((p) => {
        expect((p as HTMLElement).className).toContain("motion-reduce:animate-none");
      });
      expect(container.querySelector("[aria-hidden='true']")).not.toBeNull();
    });
  }

  test("table variant sketches a table body (more rows than the dashboard)", () => {
    const table = render(<PageLoading variant="table" />);
    const tablePlaceholders = table.container.querySelectorAll(".animate-pulse").length;
    table.unmount();
    const dashboard = render(<PageLoading variant="dashboard" />);
    const dashboardPlaceholders = dashboard.container.querySelectorAll(".animate-pulse").length;
    expect(tablePlaceholders).toBeGreaterThan(dashboardPlaceholders);
  });
});
