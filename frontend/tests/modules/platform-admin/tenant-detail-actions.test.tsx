import { afterEach, describe, expect, spyOn, test } from "bun:test";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import type { ReactNode } from "react";

import { api } from "@/shared/middleware/client-api.client";
import { useSessionStore } from "@/modules/auth/services/session-store.client";
import type { MePayload } from "@/modules/auth/types";
import TenantDetailPage from "@/modules/platform-admin/ui/TenantDetailPage";
import type { TenantDTO, TenantUserDTO } from "@/modules/platform-admin/types";
import type { PaymentDTO, SubscriptionDTO } from "@/modules/billing/types";

type Restore = () => void;
const restores: Restore[] = [];

afterEach(() => {
  while (restores.length) restores.pop()!();
  useSessionStore.setState({ me: null, status: "loading" });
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

function setPlatformSession(role: string, userId = "me1") {
  const me: MePayload = {
    userType: "platform",
    tenant: null,
    platform: {
      userType: "platform",
      user: { id: userId, name: "Operator", email: "op@example.com", role, mustChangePassword: false },
    },
  };
  useSessionStore.setState({ me, status: "ready" });
}

const tenant: TenantDTO = {
  id: "t1",
  name: "Acme",
  slug: "acme",
  status: "ACTIVE",
  ownerName: "Owner One",
  ownerEmail: "owner@example.com",
  industry: "Software",
  companySize: "51-200",
  logoText: null,
  brandColor: "#111111",
  customDomain: "hr.acme.com",
  about: "About Acme",
  domainVerified: false,
  createdAt: "2026-01-01T00:00:00Z",
  suspendedAt: null,
  deletedAt: null,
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

const failedPayment: PaymentDTO = {
  id: "pay-1",
  tenantId: "t1",
  tenantName: "Acme",
  tenantSlug: "acme",
  invoiceNumber: "INV-2026-001",
  amount: 999,
  currency: "INR",
  status: "FAILED",
  method: "UPI",
  provider: "razorpay",
  providerRef: null,
  periodMonth: 12,
  periodYear: 2026,
  failureReason: "gateway declined",
  paidAt: null,
  createdAt: "2026-12-01T00:00:00Z",
};

const workspaceUsers: TenantUserDTO[] = [
  {
    id: "u-owner",
    email: "owner@example.com",
    role: "OWNER",
    customRoleId: null,
    status: "ACTIVE",
    lastLoginAt: null,
    employeeId: null,
    createdAt: "2026-01-01T00:00:00Z",
  },
  {
    id: "u-admin",
    email: "admin@example.com",
    role: "ADMIN",
    customRoleId: null,
    status: "ACTIVE",
    lastLoginAt: null,
    employeeId: null,
    createdAt: "2026-01-01T00:00:00Z",
  },
];

const detail = {
  tenant,
  subscription,
  stats: { employees: 12, users: 2, attendanceRecords: 100, storageBytes: 1024, lastActivityAt: null },
  payments: [failedPayment],
  users: { rows: workspaceUsers },
  auditLogs: [],
};

function mockTenantGet() {
  mockGet((url) => {
    if (url.includes("/platform/settings")) return { settings: { baseDomain: "workzenhr.example" } };
    if (url.includes("/platform/tenants/t1/feature-overrides")) return { features: {} };
    if (url.includes("/platform/tenants/t1")) return detail;
    throw new Error(`unexpected GET ${url}`);
  });
}

describe("tenant detail operator actions", () => {
  test("OPERATIONS edits the tenant profile via PATCH without touching customDomain", async () => {
    silenceConsoleError();
    setPlatformSession("OPERATIONS");
    mockTenantGet();
    const patchSpy = spyOn(api, "patch").mockImplementation((async () => ({ tenant })) as never);
    restores.push(() => patchSpy.mockRestore());

    render(<TenantDetailPage tenantId="t1" />, { wrapper: makeWrapper() });

    fireEvent.click(await screen.findByRole("button", { name: /Edit profile/ }));
    const nameInput = await screen.findByLabelText("Organization name") as HTMLInputElement;
    expect(nameInput.value).toBe("Acme");
    expect((screen.getByLabelText("About") as HTMLTextAreaElement).value).toBe("About Acme");

    fireEvent.change(nameInput, { target: { value: "Acme Labs" } });
    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));

    await waitFor(() => expect(patchSpy.mock.calls.length).toBe(1));
    expect(patchSpy.mock.calls[0][0]).toBe("/api/v1/platform/tenants/t1");
    const body = patchSpy.mock.calls[0][1] as Record<string, unknown>;
    expect(body.name).toBe("Acme Labs");
    expect(body.ownerName).toBe("Owner One");
    expect(body.ownerEmail).toBe("owner@example.com");
    expect(body.about).toBe("About Acme");
    expect(body.customDomain).toBeUndefined();
  });

  test("custom domain dialog PATCHes the domain and verifies via verify-domain", async () => {
    silenceConsoleError();
    setPlatformSession("OPERATIONS");
    mockTenantGet();
    const patchSpy = spyOn(api, "patch").mockImplementation((async () => ({ tenant })) as never);
    const postSpy = spyOn(api, "post").mockImplementation((async () => ({
      tenant: { ...tenant, domainVerified: true },
    })) as never);
    restores.push(() => patchSpy.mockRestore(), () => postSpy.mockRestore());

    render(<TenantDetailPage tenantId="t1" />, { wrapper: makeWrapper() });

    fireEvent.click(await screen.findByRole("button", { name: /Custom domain/ }));
    const domainInput = await screen.findByRole("textbox", { name: "Custom domain" }) as HTMLInputElement;
    expect(domainInput.value).toBe("hr.acme.com");

    fireEvent.change(domainInput, { target: { value: "hr2.acme.com" } });
    fireEvent.click(screen.getByRole("button", { name: "Save domain" }));
    await waitFor(() => expect(patchSpy.mock.calls.length).toBe(1));
    expect(patchSpy.mock.calls[0][0]).toBe("/api/v1/platform/tenants/t1");
    expect(patchSpy.mock.calls[0][1]).toEqual({ customDomain: "hr2.acme.com" });
    await waitFor(() => expect(screen.queryByRole("dialog")).toBeNull());

    // Reopen and verify the saved domain.
    fireEvent.click(await screen.findByRole("button", { name: /Custom domain/ }));
    await screen.findByRole("dialog");
    fireEvent.click(await screen.findByRole("button", { name: "Verify domain" }));
    await waitFor(() => expect(postSpy.mock.calls.length).toBe(1));
    expect(postSpy.mock.calls[0][0]).toBe("/api/v1/platform/tenants/t1/verify-domain");
  });

  test("reset admin shows the returned temporary password once and blocks OWNER for non-super-admins", async () => {
    silenceConsoleError();
    setPlatformSession("OPERATIONS");
    mockTenantGet();
    const postSpy = spyOn(api, "post").mockImplementation((async () => ({
      tempPassword: "Tmp-AbC123",
    })) as never);
    restores.push(() => postSpy.mockRestore());

    render(<TenantDetailPage tenantId="t1" />, { wrapper: makeWrapper() });

    fireEvent.click(await screen.findByRole("button", { name: /Reset admin/ }));
    const trigger = await screen.findByRole("combobox", { name: "Workspace user" });
    fireEvent.click(trigger);

    const ownerOption = await screen.findByRole("option", { name: /owner@example.com/ });
    expect(ownerOption.getAttribute("aria-disabled")).toBe("true");

    const adminOption = await screen.findByRole("option", { name: /admin@example.com/ });
    fireEvent.pointerUp(adminOption);
    fireEvent.click(adminOption);

    const submit = screen.getByRole("button", { name: "Reset password" }) as HTMLButtonElement;
    expect(submit.disabled).toBe(false);
    fireEvent.click(submit);

    await waitFor(() => expect(postSpy.mock.calls.length).toBe(1));
    expect(postSpy.mock.calls[0][0]).toBe("/api/v1/platform/tenants/t1/reset-admin");
    expect(postSpy.mock.calls[0][1]).toEqual({ userId: "u-admin" });
    expect(await screen.findByText("Tmp-AbC123")).not.toBeNull();
  });

  test("feature access opens the tenant module overrides modal", async () => {
    silenceConsoleError();
    setPlatformSession("OPERATIONS");
    mockTenantGet();

    render(<TenantDetailPage tenantId="t1" />, { wrapper: makeWrapper() });

    fireEvent.click(await screen.findByRole("button", { name: /Feature access/ }));
    expect(await screen.findByText(/Modules — Acme/)).not.toBeNull();
    expect(await screen.findByText("Following plan & global defaults")).not.toBeNull();
  });

  test("failed payment Retry creates a renewal order on the subscription (never /payments/{id}/retry)", async () => {
    silenceConsoleError();
    setPlatformSession("OPERATIONS");
    mockTenantGet();
    const postSpy = spyOn(api, "post").mockImplementation((async () => ({
      orderId: "order_1",
      amountPaise: 99900,
      currency: "INR",
      keyId: "rzp_test_key",
      paymentId: "pay_2",
      invoiceNumber: "INV-2026-002",
    })) as never);
    restores.push(() => postSpy.mockRestore());

    render(<TenantDetailPage tenantId="t1" />, { wrapper: makeWrapper() });

    fireEvent.mouseDown(await screen.findByRole("tab", { name: "Payments" }), { button: 0 });
    fireEvent.click(screen.getByRole("tab", { name: "Payments" }));
    fireEvent.click(await screen.findByRole("button", { name: "Retry" }));

    await waitFor(() => expect(postSpy.mock.calls.length).toBe(1));
    const url = String(postSpy.mock.calls[0][0]);
    expect(url).toBe("/api/v1/platform/subscriptions/sub-1/renew/order");
    expect(postSpy.mock.calls.some((call) => String(call[0]).includes("/payments/"))).toBe(false);
  });

  test("SUPPORT sees no tenant operator controls or payment retry", async () => {
    silenceConsoleError();
    setPlatformSession("SUPPORT");
    mockTenantGet();

    render(<TenantDetailPage tenantId="t1" />, { wrapper: makeWrapper() });

    expect(await screen.findByText("Acme")).not.toBeNull();
    expect(screen.queryByRole("button", { name: /Edit profile/ })).toBeNull();
    expect(screen.queryByRole("button", { name: /Custom domain/ })).toBeNull();
    expect(screen.queryByRole("button", { name: /Reset admin/ })).toBeNull();
    expect(screen.queryByRole("button", { name: /Feature access/ })).toBeNull();

    const paymentsTab = screen.getByRole("tab", { name: "Payments" });
    fireEvent.mouseDown(paymentsTab, { button: 0 });
    fireEvent.click(paymentsTab);
    await screen.findByText("INV-2026-001");
    expect(screen.queryByRole("button", { name: "Retry" })).toBeNull();
  });
});
