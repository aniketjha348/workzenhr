import { describe, expect, test } from "bun:test";
import { fireEvent, render, screen } from "@testing-library/react";

import { Pricing } from "@/modules/marketing/ui/sections/Pricing";
import { FALLBACK_PLANS } from "@/modules/marketing/ui/sections/pricing-plan-data";

describe("marketing pricing billing-cycle toggle", () => {
  test("exposes the cycle as pressed buttons, not tabs without panel content", () => {
    render(<Pricing initialPlans={FALLBACK_PLANS} />);
    expect(screen.queryByRole("tab")).toBeNull();
    const group = screen.getByRole("group", { name: "Billing cycle" });
    expect(group).toBeTruthy();
    const monthly = screen.getByRole("button", { name: "Monthly" });
    const annual = screen.getByRole("button", { name: "Annual" });
    expect(monthly.getAttribute("aria-pressed")).toBe("true");
    expect(annual.getAttribute("aria-pressed")).toBe("false");

    fireEvent.click(annual);
    expect(monthly.getAttribute("aria-pressed")).toBe("false");
    expect(annual.getAttribute("aria-pressed")).toBe("true");
  });
});
