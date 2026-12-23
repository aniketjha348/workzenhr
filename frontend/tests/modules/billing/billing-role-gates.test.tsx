import { afterEach, describe, expect, spyOn, test } from "bun:test";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import type { ReactNode } from "react";

import { api } from "@/shared/middleware/client-api.client";
import { useSessionStore } from "@/modules/auth/services/session-store.client";
import type { MePayload } from "@/modules/auth/types";
import type { PlanDTO, SubscriptionDTO } from "@/modules/billing/types";
import SubscriptionsPage from "@/modules/billing/ui/SubscriptionsPage";
import PlansPage from "@/modules/billing/ui/PlansPage";
import { ManageSubscriptionDialog } from "@/modules/billing/ui/ManageSubscriptionDialog";
import { PlanEditorDialog } from "@/modules/billing/ui/PlanEditorDialog";

type Restore = () => void;
const restores: Restore[] = [];

afterEach(() => {
  while (restores.length) restores.pop()!();
  useSessionStore.setState({ me: null, status: "loading" });
  window.history.replaceState(null, "", "/");
});

function makeWrapper() {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return function Wrapper({ children }: { children: ReactNode }) {
    return <QueryClientProvider client={qc}>{children}</QueryClientProvider>;
  };
}

function mockGet(handler: (url: string) => unknown) {
  const spy = spyOn(api, "get").mockImplementation((async (url: string) => handler(url)) as never);
  restores.push(() => spy.mockRestore());
  return spy;
}

function silenceConsoleError() {
  const spy = spyOn(console, "error").mockImplementation(() => {});
  restores.push(() => spy.mockRestore());
}

function setPlatformSession(role: string) {
  const me: MePayload = {
    userType: "platform",
    tenant: null,
    platform: {
      userType: "platform",
      user: { id: "me1", name: "Operator", email: "op@example.com", role, mustChangePassword: false },
    },
  };
  useSessionStore.setState({ me, status: "ready" });
}

const plan: PlanDTO = {
  id: "plan-pro",
  key: "professional",
  name: "Professional",
  description: "For growing teams",
  priceMonthly: 149,
  priceYearly: 1490,
  maxEmployees: 100,
  features: ["Payroll", "Leave"],
  isActive: true,
  isPopular: true,
  sortOrder: 1,
  pricingModel: "FIXED_PER_SEAT",
  perSeatMonthlyPaise: 14900,
  perSeatYearlyPaise: 149000,
  includedSeats: 0,
  maxSeats: 100,
  annualPolicy: "TWELVE_MONTHS",
  tiers: [],
  modules: ["attendance"],
  modulesInitialized: true,
  version: 1,
};

const subscription: SubscriptionDTO = {
  id: "sub-1",
  tenantId: "t1",
  tenantName: "Acme",
  tenantSlug: "acme",
  planId: "plan-pro",
  planName: "Professional",
  planKey: "professional",
  status: "ACTIVE",
  billingCycle: "MONTHLY",
  seats: 25,
  startedAt: "2026-01-01T00:00:00Z",
  trialEndsAt: null,
  currentPeriodEnd: "2026-12-31T00:00:00Z",
  cancelledAt: null,
};

const planOptions = [
  { value: "professional", label: "Professional" },
  { value: "starter", label: "Starter" },
];

function mockSubscriptionsGet() {
  return mockGet((url) => {
    if (url.includes("/platform/subscriptions/sub-1/snapshots")) return { rows: [] };
    if (url.includes("/platform/subscriptions")) return { rows: [subscription], total: 1 };
    if (url.includes("/platform/plans")) return { rows: [plan] };
    throw new Error(`unexpected GET ${url}`);
  });
}

function mockPlansGet(rows: PlanDTO[]) {
  return mockGet((url) => {
    if (url.includes("/platform/plans")) return { rows };
    throw new Error(`unexpected GET ${url}`);
  });
}

describe("billing console role gates", () => {
  test("SUPPORT sees no subscription mutation actions", async () => {
    silenceConsoleError();
    setPlatformSession("SUPPORT");
    mockSubscriptionsGet();

    render(<SubscriptionsPage />, { wrapper: makeWrapper() });

    expect(await screen.findByText("Acme")).not.toBeNull();
    expect(screen.queryByRole("button", { name: "Manage" }) === null).toBe(true);
    expect(screen.queryByRole("button", { name: "Renew" }) === null).toBe(true);
    expect(screen.queryByRole("button", { name: "Reprice" }) === null).toBe(true);
  });

  test("OPERATIONS sees enabled Manage/Renew/Reprice and renewal confirmation posts a order", async () => {
    silenceConsoleError();
    setPlatformSession("OPERATIONS");
    mockSubscriptionsGet();
    const postSpy = spyOn(api, "post").mockImplementation((async (url: string) => {
      if (String(url).endsWith("/renew/order")) {
        return {
          orderId: "order_1",
          amountPaise: 372500,
          currency: "INR",
          keyId: "rzp_test_key",
          paymentId: "pay_2",
          invoiceNumber: "INV-2026-002",
        };
      }
      return { snapshot: { planVersion: 2 } };
    }) as never);
    restores.push(() => postSpy.mockRestore());

    render(<SubscriptionsPage />, { wrapper: makeWrapper() });

    const manage = await screen.findByRole("button", { name: "Manage" });
    const renew = screen.getByRole("button", { name: "Renew" });
    const reprice = screen.getByRole("button", { name: "Reprice" });
    expect((manage as HTMLButtonElement).disabled).toBe(false);
    expect((renew as HTMLButtonElement).disabled).toBe(false);
    expect((reprice as HTMLButtonElement).disabled).toBe(false);

    fireEvent.click(renew);
    expect(await screen.findByText("Create a renewal payment order?")).not.toBeNull();
    const confirm = screen.getByRole("button", { name: "Create order" }) as HTMLButtonElement;
    expect(confirm.disabled).toBe(false);
    fireEvent.click(confirm);
    await waitFor(() =>
      expect(postSpy.mock.calls.some((call) => String(call[0]).endsWith("/subscriptions/sub-1/renew/order"))).toBe(true),
    );
  });

  test("ManageSubscriptionDialog labels manual plan assignment and disables changes without canManage", async () => {
    silenceConsoleError();
    mockSubscriptionsGet();

    render(
      <ManageSubscriptionDialog
        subscription={subscription}
        planOptions={planOptions}
        canManage={false}
        onClose={() => {}}
        onSaved={() => {}}
      />,
      { wrapper: makeWrapper() },
    );

    expect(await screen.findByText(/Manual\/comped assignment/i)).not.toBeNull();
    expect(screen.getByText(/not a paid invoice/i)).not.toBeNull();
    expect((screen.getByRole("button", { name: "Save changes" }) as HTMLButtonElement).disabled).toBe(true);
    expect((screen.getByLabelText("Seats") as HTMLInputElement).disabled).toBe(true);
    expect((screen.getByRole("combobox", { name: "Plan" }) as HTMLButtonElement).disabled).toBe(true);
    expect((screen.getByRole("combobox", { name: "Status" }) as HTMLButtonElement).disabled).toBe(true);
  });

  test("ManageSubscriptionDialog saves PATCH for OPERATIONS", async () => {
    silenceConsoleError();
    mockSubscriptionsGet();
    const patchSpy = spyOn(api, "patch").mockResolvedValue({ subscription } as never);
    restores.push(() => patchSpy.mockRestore());

    render(
      <ManageSubscriptionDialog
        subscription={subscription}
        planOptions={planOptions}
        canManage
        onClose={() => {}}
        onSaved={() => {}}
      />,
      { wrapper: makeWrapper() },
    );

    const save = await screen.findByRole("button", { name: "Save changes" }) as HTMLButtonElement;
    expect(save.disabled).toBe(false);
    fireEvent.click(save);
    await waitFor(() => expect(patchSpy.mock.calls.length).toBe(1));
    expect(patchSpy.mock.calls[0][0]).toBe("/api/v1/platform/subscriptions/sub-1");
    expect(patchSpy.mock.calls[0][1]).toEqual({
      planKey: "professional",
      status: "ACTIVE",
      billingCycle: "MONTHLY",
      seats: 25,
    });
  });

  for (const role of ["SUPPORT", "OPERATIONS"] as const) {
    test(`${role} cannot create, edit or toggle plans`, async () => {
      silenceConsoleError();
      setPlatformSession(role);
      mockPlansGet([plan]);

      render(<PlansPage />, { wrapper: makeWrapper() });

      expect(await screen.findByText("Professional")).not.toBeNull();
      expect(screen.queryAllByRole("button", { name: /New plan/ }).length).toBe(0);
      expect(screen.queryByRole("button", { name: "Edit" }) === null).toBe(true);
      expect((screen.getByRole("switch", { name: "Deactivate plan" }) as HTMLButtonElement).disabled).toBe(true);
    });
  }

  test("OPERATIONS sees no New plan action in the empty state", async () => {
    silenceConsoleError();
    setPlatformSession("OPERATIONS");
    mockPlansGet([]);

    render(<PlansPage />, { wrapper: makeWrapper() });

    expect(await screen.findByText("No plans yet")).not.toBeNull();
    expect(screen.queryAllByRole("button", { name: /New plan/ }).length).toBe(0);
  });

  test("SUPER_ADMIN sees enabled New plan, Edit and toggle controls", async () => {
    silenceConsoleError();
    setPlatformSession("SUPER_ADMIN");
    mockPlansGet([plan]);

    render(<PlansPage />, { wrapper: makeWrapper() });

    expect(await screen.findByText("Professional")).not.toBeNull();
    expect(screen.getAllByRole("button", { name: /New plan/ }).length).toBe(1);
    expect((screen.getByRole("button", { name: /New plan/ }) as HTMLButtonElement).disabled).toBe(false);
    expect((screen.getByRole("button", { name: "Edit" }) as HTMLButtonElement).disabled).toBe(false);
    expect((screen.getByRole("switch", { name: "Deactivate plan" }) as HTMLButtonElement).disabled).toBe(false);
  });

  test("SUPER_ADMIN sees the empty-state New plan action", async () => {
    silenceConsoleError();
    setPlatformSession("SUPER_ADMIN");
    mockPlansGet([]);

    render(<PlansPage />, { wrapper: makeWrapper() });

    expect(await screen.findByText("No plans yet")).not.toBeNull();
    const newPlanButtons = screen.getAllByRole("button", { name: /New plan/ }) as HTMLButtonElement[];
    expect(newPlanButtons.length).toBe(2);
    expect(newPlanButtons.every((button) => !button.disabled)).toBe(true);
  });

  test("PlanEditorDialog disables inputs and save without canEdit", () => {
    silenceConsoleError();

    render(
      <PlanEditorDialog plan={plan} canEdit={false} onClose={() => {}} onSaved={() => {}} />,
      { wrapper: makeWrapper() },
    );

    expect(screen.getByRole("dialog")).not.toBeNull();
    expect((screen.getByLabelText("Name") as HTMLInputElement).disabled).toBe(true);
    expect((screen.getByLabelText("Features (one per line)") as HTMLTextAreaElement).disabled).toBe(true);
    expect((screen.getByRole("switch", { name: "Most popular" }) as HTMLButtonElement).disabled).toBe(true);
    expect((screen.getByRole("button", { name: "Save changes" }) as HTMLButtonElement).disabled).toBe(true);
  });

  test("PlanEditorDialog saves PATCH when canEdit", async () => {
    silenceConsoleError();
    const patchSpy = spyOn(api, "patch").mockResolvedValue({ plan } as never);
    restores.push(() => patchSpy.mockRestore());

    render(
      <PlanEditorDialog plan={plan} canEdit onClose={() => {}} onSaved={() => {}} />,
      { wrapper: makeWrapper() },
    );

    const save = screen.getByRole("button", { name: "Save changes" }) as HTMLButtonElement;
    expect(save.disabled).toBe(false);
    fireEvent.click(save);
    await waitFor(() => expect(patchSpy.mock.calls.length).toBe(1));
    expect(patchSpy.mock.calls[0][0]).toBe("/api/v1/platform/plans/plan-pro");
  });
});
