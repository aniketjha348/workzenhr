import { afterEach, describe, expect, spyOn, test } from "bun:test";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import type { ReactNode } from "react";

import { api } from "@/shared/middleware/client-api.client";
import { useSessionStore } from "@/modules/auth/services/session-store.client";
import type { MePayload } from "@/modules/auth/types";
import type {
  PaymentDTO,
  PlanDTO,
  TenantBillingPlanDTO,
  TenantBillingQuoteDTO,
  TenantBillingSummaryDTO,
} from "@/modules/billing/types";
import TenantBillingPage from "@/modules/billing/ui/TenantBillingPage";
import { checkout, isFreePlanEntry, planPriceLabel, sessionSync } from "@/modules/billing/ui/tenant-billing";
import { RoleGate } from "@/modules/tenant-workspace/ui/RoleGate";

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

function mockPost(handler: (url: string, body?: unknown) => unknown) {
  const spy = spyOn(api, "post").mockImplementation((async (url: string, body?: unknown) =>
    handler(url, body)) as never);
  restores.push(() => spy.mockRestore());
  return spy;
}

function silenceConsoleError() {
  const spy = spyOn(console, "error").mockImplementation(() => {});
  restores.push(() => spy.mockRestore());
}

function setTenantSession(role = "OWNER", permissions = ["*"]) {
  const me: MePayload = {
    userType: "tenant",
    tenant: {
      userType: "tenant",
      user: {
        id: "u1",
        name: "Owner",
        email: "owner@acme.test",
        role,
        status: "ACTIVE",
        employeeId: "e1",
        mustChangePassword: false,
      },
      tenant: {
        id: "t1",
        name: "Acme",
        slug: "acme",
        logoText: "AC",
        brandColor: "#2563EB",
        status: "ACTIVE",
        planName: "Professional",
        planKey: "professional",
        trialEndsAt: null,
        features: {},
        maintenance: null,
      },
      permissions,
      planModules: [],
    },
    platform: null,
  };
  useSessionStore.setState({ me, status: "ready" });
}

function plan(id: string, key: string, name: string, maxSeats: number, maxEmployees: number): PlanDTO {
  return {
    id,
    key,
    name,
    description: `${name} plan`,
    priceMonthly: 0,
    priceYearly: 0,
    maxEmployees,
    features: [],
    isActive: true,
    isPopular: key === "business",
    sortOrder: 1,
    pricingModel: "FIXED_PER_SEAT",
    perSeatMonthlyPaise: key === "starter" ? 0 : 20000,
    perSeatYearlyPaise: key === "starter" ? 0 : 200000,
    includedSeats: 0,
    maxSeats,
    annualPolicy: "TWELVE_MONTHS",
    tiers: [],
    modules: null,
    modulesInitialized: false,
    version: 1,
  };
}

const summary: TenantBillingSummaryDTO = {
  subscriptionId: "sub-1",
  planId: "plan-pro",
  planKey: "professional",
  planName: "Professional",
  status: "ACTIVE",
  billingCycle: "MONTHLY",
  seats: 12,
  startedAt: "2026-01-01T00:00:00Z",
  trialEndsAt: null,
  currentPeriodEnd: "2027-01-20T00:00:00Z",
  cancelledAt: null,
  cancelAtPeriodEnd: false,
  scheduledPlanKey: null,
  scheduledSeats: null,
  scheduledBillingCycle: null,
  graceEndsAt: null,
  activeEmployees: 12,
  seatLimit: 25,
  remainingSeats: 13,
  gatewayConfigured: true,
  assignmentSource: null,
};

function quote(overrides: Partial<TenantBillingQuoteDTO> = {}): TenantBillingQuoteDTO {
  return {
    planKey: "business",
    planName: "Business",
    billingCycle: "MONTHLY",
    seats: 12,
    listAmountPaise: 240000,
    creditPaise: 190000,
    duePaise: 50000,
    currency: "INR",
    downgrade: false,
    blockedReason: null,
    ...overrides,
  };
}

const plans: TenantBillingPlanDTO[] = [
  { plan: plan("plan-starter", "starter", "Starter", 10, 10), quote: quote({
    planKey: "starter", planName: "Starter", listAmountPaise: 0, creditPaise: 190000,
    duePaise: 0, downgrade: true,
  }) },
  { plan: plan("plan-biz", "business", "Business", 500, 500), quote: quote() },
];

const payment: PaymentDTO = {
  id: "pay-1",
  tenantId: "t1",
  tenantName: "Acme",
  tenantSlug: "acme",
  invoiceNumber: "INV-2026-1",
  amount: 1200,
  currency: "INR",
  status: "PAID",
  method: "RAZORPAY",
  provider: "razorpay",
  providerRef: null,
  periodMonth: 12,
  periodYear: 2026,
  failureReason: null,
  paidAt: "2026-12-01T00:00:00Z",
  createdAt: "2026-12-01T00:00:00Z",
  seats: 12,
  planName: "Professional",
};

function mockBillingReads() {
  return mockGet((url) => {
    if (url.includes("/summary")) return summary;
    if (url.includes("/plans")) return plans;
    if (url.includes("/invoices")) return { rows: [payment], total: 1, page: 1, pageSize: 10 };
    throw new Error(`unexpected GET ${url}`);
  });
}

describe("TenantBillingPage", () => {
  test("renders the current plan, usage and invoices", async () => {
    setTenantSession();
    mockBillingReads();

    render(<TenantBillingPage />, { wrapper: makeWrapper() });

    expect(await screen.findByText("12 of 25 seats used")).toBeTruthy();
    expect(screen.getByText("INV-2026-1")).toBeTruthy();
    expect(screen.getByRole("button", { name: "Upgrade to Business" })).toBeTruthy();
    expect(screen.getByRole("button", { name: "Switch to Starter" })).toBeTruthy();
  });

  test("upgrade posts the server-priced change and starts the hosted checkout", async () => {
    setTenantSession();
    silenceConsoleError();
    mockBillingReads();
    const start = spyOn(checkout, "start").mockImplementation(() => {});
    restores.push(() => start.mockRestore());
    const post = mockPost((url, body) => {
      if (url === "/api/v1/tenant/billing/quote") return quote();
      if (url === "/api/v1/tenant/billing/change") {
        expect(body).toEqual({ planKey: "business", seats: 12, billingCycle: "MONTHLY" });
        return {
          mode: "PAYMENT_REQUIRED", summary, orderId: "plink_1",
          checkoutUrl: "https://rzp.io/i/abc", paymentId: "pay-row-1",
          invoiceNumber: "INV-2", amountPaise: 50000, message: "Complete the payment.",
        };
      }
      throw new Error(`unexpected POST ${url}`);
    });

    render(<TenantBillingPage />, { wrapper: makeWrapper() });

    fireEvent.click(await screen.findByRole("button", { name: "Upgrade to Business" }));
    fireEvent.click(await screen.findByRole("button", { name: "Continue to payment" }));

    await waitFor(() => expect(start).toHaveBeenCalledWith("https://rzp.io/i/abc"));
    expect(post.mock.calls.some(([url]) => url === "/api/v1/tenant/billing/change")).toBe(true);
  });

  test("cancel is confirmed before posting", async () => {
    setTenantSession();
    silenceConsoleError();
    mockBillingReads();
    const refresh = spyOn(sessionSync, "refresh").mockImplementation(() => {});
    restores.push(() => refresh.mockRestore());
    const post = mockPost((url) => {
      if (url === "/api/v1/tenant/billing/cancel") return summary;
      throw new Error(`unexpected POST ${url}`);
    });

    render(<TenantBillingPage />, { wrapper: makeWrapper() });

    fireEvent.click(await screen.findByRole("button", { name: "Cancel plan" }));
    fireEvent.click(await screen.findByRole("button", { name: "Confirm cancellation" }));

    await waitFor(() =>
      expect(post).toHaveBeenCalledWith("/api/v1/tenant/billing/cancel"));
    // Plan modules in the shell must not stay stale after a billing change.
    await waitFor(() => expect(refresh).toHaveBeenCalled());
  });

  test("a gateway return shows the confirm panel and settles through the API", async () => {
    setTenantSession();
    silenceConsoleError();
    window.history.replaceState(null, "",
      "/app/billing?razorpay_payment_link_id=plink_1"
      + "&razorpay_payment_link_reference_id=upgrade_1"
      + "&razorpay_payment_link_status=paid"
      + "&razorpay_payment_id=pay_1&razorpay_signature=sig");
    mockBillingReads();
    const post = mockPost((url) => {
      if (url === "/api/v1/tenant/billing/confirm") return summary;
      throw new Error(`unexpected POST ${url}`);
    });

    render(<TenantBillingPage />, { wrapper: makeWrapper() });

    fireEvent.click(await screen.findByRole("button", { name: "Confirm payment" }));

    await waitFor(() => expect(post).toHaveBeenCalledWith(
      "/api/v1/tenant/billing/confirm",
      {
        paymentLinkId: "plink_1",
        paymentLinkReferenceId: "upgrade_1",
        paymentLinkStatus: "paid",
        paymentId: "pay_1",
        signature: "sig",
      }));
  });

  test("plan helpers are honest about free vs blocked vs yearly pricing", () => {
    const yearlyOnly = plan("plan-y", "yearly", "Yearly", 50, 50);
    yearlyOnly.priceMonthly = 0;
    yearlyOnly.perSeatMonthlyPaise = 0;
    yearlyOnly.perSeatYearlyPaise = 12000;
    expect(isFreePlanEntry({ plan: yearlyOnly, quote: quote() })).toBe(false);

    const free = plan("plan-f", "free", "Free", 10, 10);
    free.priceMonthly = 0;
    free.priceYearly = 0;
    free.perSeatMonthlyPaise = 0;
    free.perSeatYearlyPaise = 0;
    expect(isFreePlanEntry({ plan: free, quote: quote() })).toBe(true);

    expect(planPriceLabel(quote({ blockedReason: "Too many employees", listAmountPaise: 0 })))
      .toBe("Unavailable");
    expect(planPriceLabel(quote({ planKey: "starter", listAmountPaise: 0, blockedReason: null })))
      .toBe("Free");
    expect(planPriceLabel(quote())).toContain("/mo");
  });

  test("RoleGate hides billing from a role without billing:manage", async () => {
    setTenantSession("HR_ADMIN", ["employees:read"]);
    const get = mockGet(() => {
      throw new Error("must not fetch");
    });

    render(
      <RoleGate perm="billing:manage"><TenantBillingPage /></RoleGate>,
      { wrapper: makeWrapper() },
    );

    expect(await screen.findByText("You do not have access")).toBeTruthy();
    expect(get).not.toHaveBeenCalled();
  });

  test("downgrade is scheduled from the quote dialog", async () => {
    setTenantSession();
    silenceConsoleError();
    mockBillingReads();
    const post = mockPost((url) => {
      if (url === "/api/v1/tenant/billing/quote") {
        return quote({
          planKey: "starter", planName: "Starter", listAmountPaise: 0,
          creditPaise: 190000, duePaise: 0, downgrade: true,
        });
      }
      if (url === "/api/v1/tenant/billing/change") {
        return {
          mode: "SCHEDULED", summary, orderId: null, checkoutUrl: null, paymentId: null,
          invoiceNumber: null, amountPaise: 0, message: "Scheduled.",
        };
      }
      throw new Error(`unexpected POST ${url}`);
    });

    render(<TenantBillingPage />, { wrapper: makeWrapper() });

    fireEvent.click(await screen.findByRole("button", { name: "Switch to Starter" }));
    fireEvent.click(await screen.findByRole("button", { name: "Schedule change" }));

    await waitFor(() =>
      expect(post.mock.calls.some(([url]) => url === "/api/v1/tenant/billing/change")).toBe(true));
  });
});
