import { afterEach, describe, expect, spyOn, test } from "bun:test";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import type { ReactNode } from "react";

import { api } from "@/shared/middleware/client-api.client";
import { LoginBrandPanel } from "@/modules/auth/ui/LoginBrandPanel";
import { ChangePasswordScreen } from "@/modules/auth/ui/ChangePasswordScreen";
import { MembersSection } from "@/modules/settings/ui/sections/MembersSection";
import { ChangeRoleDialog } from "@/modules/settings/ui/sections/ChangeRoleDialog";
import { BrandingSection } from "@/modules/settings/ui/sections/BrandingSection";
import { TaxDeclarationsSection } from "@/modules/settings/ui/sections/TaxDeclarationsSection";
import { OrganizationProfileSection } from "@/modules/settings/ui/sections/OrganizationProfileSection";
import { OrganizationTab } from "@/modules/settings/ui/sections/OrganizationTab";
import { RolesTab } from "@/modules/settings/ui/sections/RolesTab";
import { AuditTab } from "@/modules/settings/ui/sections/AuditTab";
import { RoleDialog } from "@/modules/settings/ui/sections/RoleDialog";
import { CommandPaletteBody } from "@/modules/tenant-workspace/ui/CommandPaletteBody";
import { useCommandPaletteStore } from "@/modules/tenant-workspace/services/command-palette-store.client";
import { useSessionStore } from "@/modules/auth/services/session-store.client";
import type { MePayload } from "@/modules/auth/types";
import type { TenantUserDTO } from "@/modules/platform-admin/types";

// Task F (Settings/Platform) characterization — P14 audit-and-fix.
// Absence assertions use boolean form (happy-dom dumps React fiber trees on
// failing toBeNull — F-Leave lesson). happy-dom cannot compute contrast;
// G-01 ratios are manual checks recorded in the task report.

type Restore = () => void;
const restores: Restore[] = [];
afterEach(() => {
  while (restores.length) restores.pop()!();
  useSessionStore.setState({ me: null, status: "loading" });
  useCommandPaletteStore.setState({ open: false });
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

function setTenantSession(opts: { permissions: string[]; planModules: string[]; features?: Record<string, boolean> }) {
  const me: MePayload = {
    userType: "tenant",
    platform: null,
    tenant: {
      userType: "tenant",
      user: {
        id: "u1",
        name: "Test User",
        email: "test@example.com",
        role: "HR_ADMIN",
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
        features: opts.features ?? {},
        maintenance: null,
      },
      permissions: opts.permissions,
      planModules: opts.planModules,
    },
  };
  useSessionStore.setState({ me, status: "ready" });
}

const member = (over: Partial<TenantUserDTO>): TenantUserDTO => ({
  id: "m1",
  email: "member@example.com",
  role: "HR_ADMIN",
  customRoleId: null,
  status: "ACTIVE",
  lastLoginAt: null,
  employeeId: "e1",
  employeeName: "Member One",
  createdAt: "2026-01-01T00:00:00Z",
  ...over,
});

describe("G-01 — login brand panel uses constant-dark brand-panel tokens", () => {
  test("root uses bg-brand-panel (not bg-neutral-subtle/text-white); list + footer use panel foreground", async () => {
    const { container } = render(<LoginBrandPanel />);
    const root = container.firstElementChild as HTMLElement;
    const rootTokens = root.className.split(/\s+/);
    expect(rootTokens).toContain("bg-brand-panel");
    expect(rootTokens).not.toContain("bg-neutral-subtle");
    expect(rootTokens).not.toContain("text-white");
    expect(rootTokens).toContain("text-brand-panel-foreground");
    const point = await screen.findByText("Multi-tenant isolation");
    expect(point.closest("li")?.className).toContain("text-brand-panel-foreground");
    const footer = screen.getByText(/Role-based access/);
    expect(footer.parentElement?.className).toContain("text-brand-panel-foreground");
  });
});

describe("G-02 — OWNER rows lock change-role; dialog never seeds/patches OWNER", () => {
  test("MembersSection: OWNER row has no Change role, HR_ADMIN row does", () => {
    render(
      <MembersSection
        members={[
          member({ id: "owner1", role: "OWNER", email: "owner@example.com", employeeName: "Olivia Owner" }),
          member({ id: "hr1", role: "HR_ADMIN", email: "hr@example.com", employeeName: "Hana Hr" }),
        ]}
        onChangeRole={() => {}}
      />,
      { wrapper: makeWrapper() },
    );
    expect(screen.queryAllByRole("button", { name: /Change role/ }).length).toBe(1);
    expect(screen.queryByText("Owner") === null).toBe(false);
  });

  test("ChangeRoleDialog for OWNER seeds a checked assignable radio; Assign PATCHes it, never OWNER", async () => {
    const patchSpy = spyOn(api, "patch").mockImplementation((async () => ({})) as never);
    restores.push(() => patchSpy.mockRestore());
    render(
      <ChangeRoleDialog
        member={member({ id: "owner1", role: "OWNER", email: "owner@example.com", employeeName: "Olivia Owner" })}
        defaults={[
          { role: "OWNER", label: "Owner", permissions: ["*"] },
          { role: "HR_ADMIN", label: "HR Admin", permissions: ["settings:manage"] },
          { role: "EMPLOYEE", label: "Employee", permissions: ["ess:access"] },
        ]}
        custom={[]}
        onClose={() => {}}
      />,
      { wrapper: makeWrapper() },
    );
    const radios = await screen.findAllByRole("radio");
    expect(radios.some((r) => r.getAttribute("aria-checked") === "true")).toBe(true);
    const assign = screen.getByRole("button", { name: "Assign role" }) as HTMLButtonElement;
    expect(assign.disabled).toBe(false);
    fireEvent.click(assign);
    await waitFor(() => expect(patchSpy.mock.calls.length).toBe(1));
    const body = (patchSpy.mock.calls[0][1] ?? {}) as Record<string, unknown>;
    expect(body.role).not.toBe("OWNER");
    expect(String(body.role ?? "")).not.toBe("");
  });
});

describe("G-06 — form hints + aria association (hex, name, MM-DD)", () => {
  const baseForm = {
    name: "Acme",
    industry: "",
    companySize: "",
    about: "",
    logoText: "",
    brandColor: "#059669",
    timezone: "Asia/Kolkata",
    leaveYearType: "CALENDAR",
    leaveYearStartMonth: 1,
    allowCrossYearLeave: true,
    taxDeclarationLockDayMonth: "",
  };

  test("custom hex: invalid sets aria-invalid + describedby hint; valid does not", () => {
    const first = render(
      <BrandingSection
        form={baseForm}
        setForm={() => {}}
        customColor="red"
        setCustomColor={() => {}}
        effectiveColor="red"
        orgName="Acme"
      />,
    );
    const input = screen.getByLabelText("Custom brand color");
    expect(input.getAttribute("aria-invalid")).toBe("true");
    const hintId = input.getAttribute("aria-describedby");
    expect(hintId !== null && hintId !== "").toBe(true);
    const hint = document.getElementById(hintId ?? "");
    expect(hint?.textContent ?? "").toContain("#0ea5e9");
    first.unmount();

    render(
      <BrandingSection
        form={baseForm}
        setForm={() => {}}
        customColor="#0ea5e9"
        setCustomColor={() => {}}
        effectiveColor="#0ea5e9"
        orgName="Acme"
      />,
    );
    expect(screen.getByLabelText("Custom brand color").getAttribute("aria-invalid") === "true").toBe(false);
  });

  test("org name input is describedby a >=2-characters hint", () => {
    render(<OrganizationProfileSection form={{ ...baseForm, name: "A" }} setForm={() => {}} />);
    const nameInput = screen.getByLabelText("Organization name");
    const hintId = nameInput.getAttribute("aria-describedby");
    expect(hintId !== null && hintId !== "").toBe(true);
    const hint = document.getElementById(hintId ?? "");
    expect(/at least 2 characters/i.test(hint?.textContent ?? "")).toBe(true);
  });

  test("MM-DD: invalid pattern sets aria-invalid + describedby; valid does not", () => {
    const first = render(
      <TaxDeclarationsSection form={{ ...baseForm, taxDeclarationLockDayMonth: "13-99" }} setForm={() => {}} />,
    );
    const bad = screen.getByLabelText(/Declaration lock date/);
    expect(bad.getAttribute("aria-invalid")).toBe("true");
    const hintId = bad.getAttribute("aria-describedby");
    expect(hintId !== null && hintId !== "").toBe(true);
    first.unmount();

    render(<TaxDeclarationsSection form={{ ...baseForm, taxDeclarationLockDayMonth: "01-31" }} setForm={() => {}} />);
    expect(screen.getByLabelText(/Declaration lock date/).getAttribute("aria-invalid") === "true").toBe(false);
  });
});

describe("G-07 — RoleDialog validity hint; ChangePassword alert association", () => {
  test("RoleDialog hint is visible when invalid and linked from the name input", async () => {
    render(<RoleDialog open role={null} heldPermissions={["*"]} onOpenChange={() => {}} />, { wrapper: makeWrapper() });
    const hint = await screen.findByText(/Name needs 2\+ characters/);
    expect(hint.id !== "").toBe(true);
    const nameInput = screen.getByLabelText("Role name");
    expect(nameInput.getAttribute("aria-describedby")).toContain(hint.id);
    const create = screen.getByRole("button", { name: "Create role" }) as HTMLButtonElement;
    expect(create.disabled).toBe(true);
  });

  test("ChangePassword mismatch error has role=alert and is describedby new/confirm inputs", async () => {
    const postSpy = spyOn(api, "post").mockImplementation((async () => ({})) as never);
    restores.push(() => postSpy.mockRestore());
    render(<ChangePasswordScreen userType="tenant" email="user@example.com" />);
    fireEvent.change(screen.getByLabelText("Temporary password"), { target: { value: "old-password" } });
    fireEvent.change(screen.getByLabelText("New password"), { target: { value: "new-password-1" } });
    fireEvent.change(screen.getByLabelText("Confirm new password"), { target: { value: "different-1" } });
    fireEvent.click(screen.getByRole("button", { name: "Update password" }));
    const alert = await screen.findByRole("alert");
    expect(alert.textContent).toContain("do not match");
    expect(alert.id !== "").toBe(true);
    expect(screen.getByLabelText("New password").getAttribute("aria-describedby")).toContain(alert.id);
    expect(screen.getByLabelText("Confirm new password").getAttribute("aria-describedby")).toContain(alert.id);
    expect(postSpy.mock.calls.length).toBe(0);
  });
});

describe("G-08 — settings tabs error states offer Retry (refetch)", () => {
  test("OrganizationTab error -> Try again refetches", async () => {
    silenceConsoleError();
    let calls = 0;
    mockGet(() => {
      calls += 1;
      throw new Error("Settings boom");
    });
    render(<OrganizationTab />, { wrapper: makeWrapper() });
    expect(await screen.findByText("Settings boom")).not.toBeNull();
    const retry = screen.getByRole("button", { name: "Try again" });
    const before = calls;
    fireEvent.click(retry);
    await waitFor(() => expect(calls).toBeGreaterThan(before));
  });

  test("RolesTab error -> Try again refetches", async () => {
    silenceConsoleError();
    let calls = 0;
    mockGet(() => {
      calls += 1;
      throw new Error("Roles boom");
    });
    render(<RolesTab />, { wrapper: makeWrapper() });
    expect(await screen.findByText("Roles boom")).not.toBeNull();
    const before = calls;
    fireEvent.click(screen.getByRole("button", { name: "Try again" }));
    await waitFor(() => expect(calls).toBeGreaterThan(before));
  });

  test("AuditTab error -> Try again refetches", async () => {
    silenceConsoleError();
    let calls = 0;
    mockGet(() => {
      calls += 1;
      throw new Error("Audit boom");
    });
    render(<AuditTab />, { wrapper: makeWrapper() });
    expect(await screen.findByText("Audit boom")).not.toBeNull();
    const before = calls;
    fireEvent.click(screen.getByRole("button", { name: "Try again" }));
    await waitFor(() => expect(calls).toBeGreaterThan(before));
  });
});

describe("G-03 — command palette planModules parity with sidebar + shared quick actions", () => {
  test("plan-less payroll hidden everywhere; 'Request leave' quick action present when permitted", async () => {
    // Issue #65: Request leave is gated on the leave module too, so the plan
    // must include it for the quick action to appear.
    setTenantSession({
      permissions: ["*"],
      planModules: ["leave"],
      features: { payroll: true, recruitment: true, leave: true },
    });
    mockGet(() => {
      throw new Error("no search expected");
    });
    useCommandPaletteStore.setState({ open: true });
    render(<CommandPaletteBody />, { wrapper: makeWrapper() });
    expect(await screen.findByText("Request leave")).not.toBeNull();
    expect(screen.queryByText("Run payroll") === null).toBe(true);
    // Nav parity: Payroll destination (feature=payroll, not in plan) hidden.
    expect(screen.queryAllByText("Payroll").length).toBe(0);
  });
});
