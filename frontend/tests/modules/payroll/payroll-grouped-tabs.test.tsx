import { afterEach, describe, expect, test, spyOn } from "bun:test";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import type { ReactNode } from "react";

import PayrollPage, {
  PAYROLL_GROUPS,
  PAYROLL_TAB_LABELS,
  PAYROLL_TABS,
  payrollGroupForTab,
} from "@/modules/payroll/ui/PayrollPage";
import { api } from "@/shared/middleware/client-api.client";
import { useSessionStore } from "@/modules/auth/services/session-store.client";
import type { MePayload } from "@/modules/auth/types";

// Issue #36 — payroll destinations grouped into at most 6 top-level areas
// with nested tabs; every legacy ?tab=<leaf> deep link keeps working.

const restores: Array<() => void> = [];
const originalPath = window.location.pathname + window.location.search;

afterEach(() => {
  while (restores.length) restores.pop()!();
  useSessionStore.setState({ me: null, status: "loading" });
  window.history.replaceState(null, "", originalPath);
});

function makeWrapper() {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return function Wrapper({ children }: { children: ReactNode }) {
    return <QueryClientProvider client={qc}>{children}</QueryClientProvider>;
  };
}

function setPayrollReader() {
  const me: MePayload = {
    userType: "tenant",
    platform: null,
    tenant: {
      userType: "tenant",
      user: {
        id: "u1",
        name: "Test User",
        email: "hr@example.com",
        role: "HR",
        status: "ACTIVE",
        employeeId: "e1",
        mustChangePassword: false,
      },
      tenant: {
        id: "tn1",
        name: "Acme",
        slug: "acme",
        logoText: null,
        brandColor: "#111111",
        status: "ACTIVE",
        planName: "Pro",
        planKey: "pro",
        trialEndsAt: null,
        features: { payroll: true },
        maintenance: null,
      },
      permissions: ["payroll:read_all"],
      planModules: ["payroll"],
    },
  };
  useSessionStore.setState({ me, status: "ready" });
}

function mockEmptyApi() {
  const spy = spyOn(api, "get").mockImplementation((async () => ({})) as never);
  restores.push(() => spy.mockRestore());
}

describe("PAYROLL_GROUPS structure", () => {
  test("at most 6 top-level areas, each with a unique id/label and at least one leaf", () => {
    expect(PAYROLL_GROUPS.length).toBeGreaterThan(0);
    expect(PAYROLL_GROUPS.length).toBeLessThanOrEqual(6);
    const ids = PAYROLL_GROUPS.map((g) => g.id);
    const labels = PAYROLL_GROUPS.map((g) => g.label);
    expect(new Set(ids).size).toBe(ids.length);
    expect(new Set(labels).size).toBe(labels.length);
    for (const group of PAYROLL_GROUPS) {
      expect(group.tabs.length).toBeGreaterThan(0);
    }
  });

  test("every leaf tab appears in exactly one area and has a label", () => {
    const grouped = PAYROLL_GROUPS.flatMap((g) => [...g.tabs]);
    expect(grouped.sort()).toEqual([...PAYROLL_TABS].sort());
    for (const tab of PAYROLL_TABS) {
      expect(PAYROLL_TAB_LABELS[tab]).toBeTruthy();
    }
  });

  test("payrollGroupForTab resolves every legacy deep link to its area and unknown values to Process", () => {
    for (const group of PAYROLL_GROUPS) {
      for (const tab of group.tabs) {
        expect(payrollGroupForTab(tab).id).toBe(group.id);
      }
    }
    expect(payrollGroupForTab(undefined).id).toBe("process");
    expect(payrollGroupForTab("not-a-tab").id).toBe("process");
  });
});

describe("PayrollPage grouped tabs + deep links", () => {
  test("?tab=tds opens Compliance & finance with TDS selected and keeps the URL", async () => {
    setPayrollReader();
    mockEmptyApi();
    window.history.replaceState(null, "", "/app/payroll?tab=tds");
    render(<PayrollPage />, { wrapper: makeWrapper() });

    const areas = await screen.findByRole("tablist", { name: "Payroll areas" });
    const areaTabs = areas.querySelectorAll('[role="tab"]');
    expect(areaTabs.length).toBe(PAYROLL_GROUPS.length);
    const compliance = screen.getByRole("tab", { name: "Compliance & finance" });
    expect(compliance.getAttribute("aria-selected")).toBe("true");

    const inner = await screen.findByRole("tablist", { name: "Compliance & finance payroll tabs" });
    const innerTabs = Array.from(inner.querySelectorAll('[role="tab"]')).map((el) => el.textContent?.trim());
    expect(innerTabs).toEqual(["TDS", "Tax profiles", "TDS certificates", "GL config"]);
    expect(screen.getByRole("tab", { name: "TDS" }).getAttribute("aria-selected")).toBe("true");
    expect(window.location.search).toBe("?tab=tds");
  });

  test("legacy leaf deep links inside other areas resolve without write-back", async () => {
    setPayrollReader();
    mockEmptyApi();
    window.history.replaceState(null, "", "/app/payroll?tab=loans");
    render(<PayrollPage />, { wrapper: makeWrapper() });
    expect((await screen.findByRole("tab", { name: "More" })).getAttribute("aria-selected")).toBe("true");
    expect((await screen.findByRole("tab", { name: "Loans" })).getAttribute("aria-selected")).toBe("true");
    expect(window.location.search).toBe("?tab=loans");
  });

  test("selecting another area lands on its first leaf and updates ?tab", async () => {
    setPayrollReader();
    mockEmptyApi();
    window.history.replaceState(null, "", "/app/payroll?tab=tds");
    render(<PayrollPage />, { wrapper: makeWrapper() });

    fireEvent.mouseDown(await screen.findByRole("tab", { name: "Setup" }), { button: 0 });
    fireEvent.click(screen.getByRole("tab", { name: "Setup" }));

    await waitFor(() => expect(window.location.search).toBe("?tab=structures"));
    expect((await screen.findByRole("tab", { name: "Structures" })).getAttribute("aria-selected")).toBe("true");
  });

  test("unknown ?tab value falls back to Runs in Process without rewriting the URL", async () => {
    setPayrollReader();
    mockEmptyApi();
    window.history.replaceState(null, "", "/app/payroll?tab=garbage");
    render(<PayrollPage />, { wrapper: makeWrapper() });
    expect((await screen.findByRole("tab", { name: "Process" })).getAttribute("aria-selected")).toBe("true");
    expect((await screen.findByRole("tab", { name: "Runs" })).getAttribute("aria-selected")).toBe("true");
    expect(window.location.search).toBe("?tab=garbage");
  });
});
