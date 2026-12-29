import { describe, expect, test } from "bun:test";
import { fireEvent, render, screen } from "@testing-library/react";

import {
  SegmentedTabPanel,
  SegmentedTabs,
} from "@/components/shared/SegmentedTabs";

const TABS = [
  { key: "profile", label: "Profile" },
  { key: "security", label: "Security" },
];

describe("SegmentedTabs tabpanel contract", () => {
  test("all mode links every tab to a mounted, labelled panel", () => {
    render(
      <>
        <SegmentedTabs
          tabs={TABS}
          active="profile"
          onChange={() => {}}
          idPrefix="account"
          panelMode="all"
          aria-label="Account sections"
        />
        {TABS.map((tab) => (
          <SegmentedTabPanel
            key={tab.key}
            idPrefix="account"
            tabKey={tab.key}
            activeKey="profile"
            keepMounted
          >
            {tab.label} content
          </SegmentedTabPanel>
        ))}
      </>,
    );

    for (const tab of TABS) {
      const trigger = screen.getByRole("tab", { name: tab.label });
      const panelId = `account-panel-${tab.key}`;
      const panel = document.getElementById(panelId);
      expect(trigger.getAttribute("aria-controls")).toBe(panelId);
      expect(panel?.getAttribute("role")).toBe("tabpanel");
      expect(panel?.getAttribute("aria-labelledby")).toBe(trigger.id);
    }

    expect(document.getElementById("account-panel-profile")?.hasAttribute("hidden")).toBe(false);
    expect(document.getElementById("account-panel-security")?.hasAttribute("hidden")).toBe(true);
  });

  test("active mode points only to the mounted active panel and follows selection", () => {
    const viewFor = (active: string) => (
      <>
        <SegmentedTabs
          tabs={TABS}
          active={active}
          onChange={() => {}}
          idPrefix="employee"
          panelMode="active"
          aria-label="Employee sections"
        />
        {TABS.map((tab) => (
          <SegmentedTabPanel
            key={tab.key}
            idPrefix="employee"
            tabKey={tab.key}
            activeKey={active}
          >
            {tab.label} details
          </SegmentedTabPanel>
        ))}
      </>
    );
    const { rerender } = render(viewFor("profile"));

    const profileTab = screen.getByRole("tab", { name: "Profile" });
    const securityTab = screen.getByRole("tab", { name: "Security" });
    expect(profileTab.getAttribute("aria-controls")).toBe("employee-panel-profile");
    expect(securityTab.getAttribute("aria-controls")).toBeNull();
    expect(screen.getByRole("tabpanel", { name: "Profile" })).not.toBeNull();
    expect(document.getElementById("employee-panel-security")).toBeNull();

    rerender(viewFor("security"));
    expect(profileTab.getAttribute("aria-controls")).toBeNull();
    expect(securityTab.getAttribute("aria-controls")).toBe("employee-panel-security");
    expect(screen.getByRole("tabpanel", { name: "Security" })).not.toBeNull();
    expect(document.getElementById("employee-panel-profile")).toBeNull();
  });

  test("none mode does not emit aria-controls for navigation-only tabs", () => {
    render(
      <SegmentedTabs
        tabs={TABS}
        active="profile"
        onChange={() => {}}
        panelMode="none"
        aria-label="Account shortcuts"
      />,
    );

    for (const tab of TABS) {
      expect(screen.getByRole("tab", { name: tab.label }).getAttribute("aria-controls")).toBeNull();
    }
  });

  test("ArrowRight moves focus and requests automatic activation", () => {
    let selected = "";
    render(
      <SegmentedTabs
        tabs={TABS}
        active="profile"
        onChange={(key) => { selected = key; }}
        panelMode="none"
        aria-label="Account sections"
      />,
    );

    fireEvent.keyDown(screen.getByRole("tab", { name: "Profile" }), { key: "ArrowRight" });
    expect(selected).toBe("security");
    expect(document.activeElement?.id).toContain("-tab-security");
  });
});
