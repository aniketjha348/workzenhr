import { describe, expect, test } from "bun:test";
import { fireEvent, render, screen } from "@testing-library/react";

import { PlatformMobileTabBar } from "@/modules/platform-admin/ui/PlatformMobileTabBar";

describe("PlatformMobileTabBar", () => {
  test("shows four destinations plus More and marks nested organization routes active", () => {
    render(
      <PlatformMobileTabBar path="/admin/tenants/t1" onOpenMore={() => {}} moreOpen={false} />,
    );

    const nav = screen.getByRole("navigation", { name: "Platform mobile navigation" });
    expect(nav).toBeTruthy();
    expect(screen.getByRole("link", { name: /Dashboard/ }).getAttribute("href")).toBe("/admin/dashboard");
    expect(screen.getByRole("link", { name: /Tenants/ }).getAttribute("aria-current")).toBe("page");
    expect(screen.getByRole("link", { name: /Billing/ })).toBeTruthy();
    expect(screen.getByRole("link", { name: /Monitoring/ })).toBeTruthy();
    expect(screen.getByRole("button", { name: /More/ }).getAttribute("aria-expanded")).toBe("false");
  });

  test("More reports the drawer state and fires the open callback", () => {
    let opened = 0;
    render(
      <PlatformMobileTabBar
        path="/admin/dashboard"
        onOpenMore={() => {
          opened += 1;
        }}
        moreOpen
      />,
    );
    const more = screen.getByRole("button", { name: /More/ });
    expect(more.getAttribute("aria-expanded")).toBe("true");
    expect(screen.getByRole("link", { name: /Dashboard/ }).getAttribute("aria-current")).toBe("page");
    fireEvent.click(more);
    expect(opened).toBe(1);
  });
});
