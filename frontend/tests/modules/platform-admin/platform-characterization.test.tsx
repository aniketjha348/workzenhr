import { afterEach, describe, expect, spyOn, test } from "bun:test";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import type { ReactNode } from "react";

import { api } from "@/shared/middleware/client-api.client";
import { hasPlatformRank, platformRank } from "@/shared/permissions/permissions";
import PlatformApp from "@/modules/platform-admin/ui/PlatformApp";
import PlatformUsersPage from "@/modules/platform-admin/ui/PlatformUsersPage";
import { ChangeRoleDialog } from "@/modules/platform-admin/ui/PlatformUserDialogs";
import {
  MaintenanceSettingsSection,
  ModulesSettingsSection,
  RetentionSettingsSection,
} from "@/modules/platform-admin/ui/PlatformSettingsAdvancedSections";
import { BrandingSettingsSection } from "@/modules/platform-admin/ui/PlatformSettingsGeneralSections";
import type { PlatformSettingsShape } from "@/modules/platform-admin/ui/PlatformSettingsGeneralSections";
import MonitoringPage from "@/modules/platform-admin/ui/MonitoringPage";
import TenantsPage from "@/modules/platform-admin/ui/TenantsPage";
import { Tabs } from "@/components/ui/tabs";
import { tenantAddress } from "@/modules/platform-admin/ui/tenant-address";
import { TenantLogoChip, tenantLogoChipBackground } from "@/modules/platform-admin/ui/TenantLogoChip";
import { contrastRatio, parseHex } from "@/shared/utils/brand-color";
import { useSessionStore } from "@/modules/auth/services/session-store.client";
import type { MePayload } from "@/modules/auth/types";
import type { PlatformUserDTO, TenantDTO } from "@/modules/platform-admin/types";

// Task F (Settings/Platform) characterization — P14 audit-and-fix.
// Absence assertions use boolean form (happy-dom fiber-dump lesson).
// P1 is a UI rank filter only; the server remains authoritative.

type Restore = () => void;
const restores: Restore[] = [];
afterEach(() => {
  while (restores.length) restores.pop()!();
  useSessionStore.setState({ me: null, status: "loading" });
  window.history.pushState(null, "", "/");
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

const platformUser = (over: Partial<PlatformUserDTO>): PlatformUserDTO => ({
  id: "u2",
  name: "Ada Operator",
  email: "ada@example.com",
  role: "SUPPORT",
  status: "ACTIVE",
  lastLoginAt: null,
  createdAt: "2026-01-01T00:00:00Z",
  ...over,
});

async function openRowMenu(name: string) {
  const trigger = await screen.findByRole("button", { name: `Actions for ${name}` });
  fireEvent.pointerDown(trigger);
  return trigger;
}

const settingsShape = (over: Partial<PlatformSettingsShape> = {}): PlatformSettingsShape => ({
  platformName: "WorkZen HR",
  supportEmail: "support@workzenhr.example",
  baseDomain: "workzenhr.example",
  email: { driver: "console", from: "no-reply@workzenhr.example" },
  notifications: { leaveEmails: true, payrollEmails: true, weeklyDigest: false },
  features: {
    attendance: true,
    leave: true,
    payroll: true,
    recruitment: true,
    performance: true,
    documents: true,
    reports: true,
  },
  maintenance: { enabled: true, message: "Down for maintenance" },
  demoRetention: { enabled: true, retentionDays: 90, mode: "ANONYMIZE" },
  ...over,
});

describe("P1 — hasPlatformRank truth table (fail-closed, mirrors server roleSatisfies)", () => {
  test("ranks order SUPER_ADMIN > OPERATIONS > SUPPORT; unknown/null fail closed", () => {
    expect(platformRank("SUPER_ADMIN")).toBe(3);
    expect(platformRank("OPERATIONS")).toBe(2);
    expect(platformRank("SUPPORT")).toBe(1);
    expect(platformRank("NOPE")).toBe(0);
    expect(platformRank(null)).toBe(0);
    expect(platformRank(undefined)).toBe(0);
    expect(hasPlatformRank("SUPER_ADMIN", "SUPPORT")).toBe(true);
    expect(hasPlatformRank("SUPPORT", "SUPPORT")).toBe(true);
    expect(hasPlatformRank("OPERATIONS", "SUPPORT")).toBe(true);
    expect(hasPlatformRank("SUPPORT", "SUPER_ADMIN")).toBe(false);
    expect(hasPlatformRank("OPERATIONS", "SUPER_ADMIN")).toBe(false);
    expect(hasPlatformRank("SUPER_ADMIN", "SUPER_ADMIN")).toBe(true);
    expect(hasPlatformRank("NOPE", "SUPPORT")).toBe(false);
    expect(hasPlatformRank(null, "SUPPORT")).toBe(false);
    expect(hasPlatformRank(undefined, "SUPPORT")).toBe(false);
    expect(hasPlatformRank("", "SUPPORT")).toBe(false);
  });
});

describe("P1 — PlatformApp NAV + users-section guard (tier 1 UI filter only)", () => {
  test("SUPPORT session: no Users nav, #/admin/users shows RestrictedState", async () => {
    silenceConsoleError();
    setPlatformSession("SUPPORT");
    mockGet(() => ({ rows: [] }));
    window.history.pushState(null, "", "/admin/users");
    render(<PlatformApp />, { wrapper: makeWrapper() });
    expect(await screen.findByText(/You do not have access/)).not.toBeNull();
    expect(screen.queryByRole("link", { name: "Users" }) === null).toBe(true);
    // SUPPORT-readable pages stay visible (mirrors server read minima).
    // The mobile tab bar also renders a Dashboard link in the DOM (CSS-hidden
    // on desktop), so assert presence rather than a single match.
    expect(screen.queryAllByRole("link", { name: "Dashboard" }).length > 0).toBe(true);
  });

  test("SUPER_ADMIN session: Users nav present", async () => {
    setPlatformSession("SUPER_ADMIN");
    mockGet((url) => {
      if (url.includes("/platform/users")) return { rows: [] };
      if (url.includes("/platform/settings")) return { settings: settingsShape() };
      throw new Error(`unexpected GET ${url}`);
    });
    window.history.pushState(null, "", "/admin/users");
    render(<PlatformApp />, { wrapper: makeWrapper() });
    expect(await screen.findByRole("link", { name: "Users" })).not.toBeNull();
  });
});

describe("P2+P3 — password reset confirm; self-row actions hidden", () => {
  test("Reset password: confirm dialog first (no POST), confirm POSTs once + reveals temp password", async () => {
    setPlatformSession("SUPER_ADMIN", "me1");
    mockGet((url) => {
      if (url.includes("/platform/users")) return { rows: [platformUser({})] };
      throw new Error(`unexpected GET ${url}`);
    });
    const postSpy = spyOn(api, "post").mockImplementation((async () => ({ tempPassword: "Tmp12345" })) as never);
    restores.push(() => postSpy.mockRestore());
    render(<PlatformUsersPage />, { wrapper: makeWrapper() });
    await openRowMenu("Ada Operator");
    const item = await screen.findByRole("menuitem", { name: /Reset password/ });
    fireEvent.click(item);
    expect(await screen.findByText("Reset password?")).not.toBeNull();
    expect(postSpy.mock.calls.length).toBe(0);
    fireEvent.click(screen.getByRole("button", { name: "Reset password" }));
    await waitFor(() => expect(postSpy.mock.calls.length).toBe(1));
    expect(String(postSpy.mock.calls[0][0])).toContain("/platform/users/u2/reset-password");
    expect(await screen.findByText("Tmp12345")).not.toBeNull();
  });

  test("Reset password cancel: POST never called", async () => {
    setPlatformSession("SUPER_ADMIN", "me1");
    mockGet((url) => {
      if (url.includes("/platform/users")) return { rows: [platformUser({})] };
      throw new Error(`unexpected GET ${url}`);
    });
    const postSpy = spyOn(api, "post").mockImplementation((async () => ({ tempPassword: "Tmp12345" })) as never);
    restores.push(() => postSpy.mockRestore());
    render(<PlatformUsersPage />, { wrapper: makeWrapper() });
    await openRowMenu("Ada Operator");
    fireEvent.click(await screen.findByRole("menuitem", { name: /Reset password/ }));
    expect(await screen.findByText("Reset password?")).not.toBeNull();
    fireEvent.click(screen.getByRole("button", { name: "Cancel" }));
    expect(postSpy.mock.calls.length).toBe(0);
  });

  test("self row gets no Actions menu; other row does", async () => {
    setPlatformSession("SUPER_ADMIN", "me1");
    mockGet((url) => {
      if (url.includes("/platform/users"))
        return {
          rows: [
            platformUser({ id: "me1", name: "Me Myself", email: "me@example.com" }),
            platformUser({}),
          ],
        };
      throw new Error(`unexpected GET ${url}`);
    });
    render(<PlatformUsersPage />, { wrapper: makeWrapper() });
    expect(await screen.findByRole("button", { name: "Actions for Ada Operator" })).not.toBeNull();
    expect(screen.queryByRole("button", { name: "Actions for Me Myself" }) === null).toBe(true);
  });
});

describe("P3 — platform ChangeRoleDialog confirm + SUPER_ADMIN option gating", () => {
  test("roleOptionsForActor hides SUPER_ADMIN for non-SUPER_ADMIN actors", async () => {
    const mod = (await import("@/modules/platform-admin/ui/PlatformUserDialogs")) as unknown as Record<string, unknown>;
    const fn = mod.roleOptionsForActor as ((actorRole?: string | null) => { value: string }[]) | undefined;
    expect(typeof fn).toBe("function");
    expect(fn!("OPERATIONS").map((r) => r.value)).not.toContain("SUPER_ADMIN");
    expect(fn!(null).map((r) => r.value)).not.toContain("SUPER_ADMIN");
    expect(fn!("SUPER_ADMIN").map((r) => r.value)).toContain("SUPER_ADMIN");
  });

  test("changing role requires confirm naming user + target; no PATCH before confirm", async () => {
    const patchSpy = spyOn(api, "patch").mockImplementation((async () => ({
      user: platformUser({ role: "OPERATIONS" }),
    })) as never);
    restores.push(() => patchSpy.mockRestore());
    const user = platformUser({});
    render(<ChangeRoleDialog user={user} actorRole="SUPER_ADMIN" onClose={() => {}} onSaved={() => {}} />, {
      wrapper: makeWrapper(),
    });
    const trigger = await screen.findByRole("combobox");
    fireEvent.pointerDown(trigger);
    fireEvent.click(trigger);
    const option = await screen.findByRole("option", { name: "Operations" });
    fireEvent.pointerUp(option);
    fireEvent.click(option);
    const save = await screen.findByRole("button", { name: "Save role" });
    await waitFor(() => expect((save as HTMLButtonElement).disabled).toBe(false));
    fireEvent.click(save);
    expect(await screen.findByText(/Ada Operator will become Operations/)).not.toBeNull();
    expect(patchSpy.mock.calls.length).toBe(0);
    // Confirm button (AlertDialog action) — label names the action.
    const confirm = screen.getByRole("button", { name: /Change role/ });
    fireEvent.click(confirm);
    await waitFor(() => expect(patchSpy.mock.calls.length).toBe(1));
  });
});

describe("P4+P5 — platform settings confirms (maintenance / modules-off / retention DELETE)", () => {
  test("P4: enabled maintenance draft -> confirm first, onSave only after confirm", async () => {
    const saved: unknown[][] = [];
    const onSave = (tab: string, s: Record<string, unknown>) => saved.push([tab, s]);
    render(
      <Tabs value="maintenance">
        <MaintenanceSettingsSection settings={settingsShape()} update={() => {}} pendingTab={undefined} onSave={onSave} canEdit />
      </Tabs>,
      { wrapper: makeWrapper() },
    );
    fireEvent.click(await screen.findByRole("button", { name: "Enable & save" }));
    expect(await screen.findByText("Enable maintenance mode?")).not.toBeNull();
    expect(saved.length).toBe(0);
    fireEvent.click(screen.getByRole("button", { name: "Enable maintenance mode" }));
    await waitFor(() => expect(saved.length).toBe(1));
    expect(saved[0][0]).toBe("maintenance");
  });

  test("P4: disabled maintenance draft saves directly, no dialog", async () => {
    const saved: unknown[][] = [];
    const onSave = (tab: string, s: Record<string, unknown>) => saved.push([tab, s]);
    render(
      <Tabs value="maintenance">
        <MaintenanceSettingsSection
          settings={settingsShape({ maintenance: { enabled: false, message: "x" } })}
          update={() => {}}
          pendingTab={undefined}
          onSave={onSave}
          canEdit
        />
      </Tabs>,
      { wrapper: makeWrapper() },
    );
    fireEvent.click(await screen.findByRole("button", { name: "Save maintenance settings" }));
    expect(saved.length).toBe(1);
    expect(screen.queryByText("Enable maintenance mode?") === null).toBe(true);
  });

  test("P5: disabling a module -> confirm first; all-enabled saves directly", async () => {
    const saved: unknown[][] = [];
    const onSave = (tab: string, s: Record<string, unknown>) => saved.push([tab, s]);
    const first = render(
      <Tabs value="modules">
        <ModulesSettingsSection
          settings={settingsShape({ features: { ...settingsShape().features, attendance: false } })}
          update={() => {}}
          pendingTab={undefined}
          onSave={onSave}
          canEdit
        />
      </Tabs>,
      { wrapper: makeWrapper() },
    );
    fireEvent.click(await screen.findByRole("button", { name: "Save modules" }));
    expect(await screen.findByText(/Disable modules for all tenants/)).not.toBeNull();
    expect(saved.length).toBe(0);
    fireEvent.click(screen.getByRole("button", { name: /Disable modules/ }));
    await waitFor(() => expect(saved.length).toBe(1));
    first.unmount();

    render(
      <Tabs value="modules">
        <ModulesSettingsSection settings={settingsShape()} update={() => {}} pendingTab={undefined} onSave={onSave} canEdit />
      </Tabs>,
      { wrapper: makeWrapper() },
    );
    fireEvent.click(await screen.findByRole("button", { name: "Save modules" }));
    expect(saved.length).toBe(2);
  });

  test("P5: retention DELETE -> confirm first; ANONYMIZE saves directly", async () => {
    const saved: unknown[][] = [];
    const onSave = (tab: string, s: Record<string, unknown>) => saved.push([tab, s]);
    const first = render(
      <Tabs value="retention">
        <RetentionSettingsSection
          settings={settingsShape({ demoRetention: { enabled: true, retentionDays: 90, mode: "DELETE" } })}
          update={() => {}}
          pendingTab={undefined}
          onSave={onSave}
          canEdit
        />
      </Tabs>,
      { wrapper: makeWrapper() },
    );
    fireEvent.click(await screen.findByRole("button", { name: "Save retention policy" }));
    expect(await screen.findByText(/Delete demo requests/)).not.toBeNull();
    expect(saved.length).toBe(0);
    fireEvent.click(screen.getByRole("button", { name: "Save retention policy" }));
    await waitFor(() => expect(saved.length).toBe(1));
    first.unmount();

    render(
      <Tabs value="retention">
        <RetentionSettingsSection settings={settingsShape()} update={() => {}} pendingTab={undefined} onSave={onSave} canEdit />
      </Tabs>,
      { wrapper: makeWrapper() },
    );
    fireEvent.click(await screen.findByRole("button", { name: "Save retention policy" }));
    expect(saved.length).toBe(2);
  });
});

describe("P1b — settings sections consume canEdit (read-only gate is real, not banner-only)", () => {
  test("canEdit=false: maintenance switch, message and save are disabled", async () => {
    const saved: unknown[][] = [];
    const onSave = (tab: string, s: Record<string, unknown>) => saved.push([tab, s]);
    render(
      <Tabs value="maintenance">
        <MaintenanceSettingsSection settings={settingsShape()} update={() => {}} pendingTab={undefined} onSave={onSave} canEdit={false} />
      </Tabs>,
      { wrapper: makeWrapper() },
    );
    const toggle = await screen.findByRole("switch", { name: "Enable maintenance mode" });
    expect((toggle as HTMLButtonElement).disabled).toBe(true);
    const message = document.getElementById("set-maintenance-message") as HTMLTextAreaElement;
    expect(message.disabled).toBe(true);
    const save = await screen.findByRole("button", { name: "Enable & save" });
    expect((save as HTMLButtonElement).disabled).toBe(true);
    expect(saved.length).toBe(0);
  });

  test("canEdit=false: module switches + save disabled; branding inputs disabled", async () => {
    const onSave = () => {};
    const first = render(
      <Tabs value="modules">
        <ModulesSettingsSection settings={settingsShape()} update={() => {}} pendingTab={undefined} onSave={onSave} canEdit={false} />
      </Tabs>,
      { wrapper: makeWrapper() },
    );
    const attendance = await screen.findByRole("switch", { name: "Attendance" });
    expect((attendance as HTMLButtonElement).disabled).toBe(true);
    const saveModules = await screen.findByRole("button", { name: "Save modules" });
    expect((saveModules as HTMLButtonElement).disabled).toBe(true);
    first.unmount();

    render(
      <Tabs value="branding">
        <BrandingSettingsSection settings={settingsShape()} update={() => {}} pendingTab={undefined} onSave={onSave} canEdit={false} />
      </Tabs>,
      { wrapper: makeWrapper() },
    );
    const name = await screen.findByLabelText("Platform name");
    expect((name as HTMLInputElement).disabled).toBe(true);
    const saveBranding = await screen.findByRole("button", { name: "Save branding" });
    expect((saveBranding as HTMLButtonElement).disabled).toBe(true);
  });
});

describe("P10 — MonitoringPage error does not render false-empty states", () => {
  test("rejected query -> InlineErrorMessage only, no 'No tenants/No recent errors/No demo requests yet'", async () => {
    silenceConsoleError();
    mockGet((url) => {
      if (url.includes("/platform/settings")) return { settings: settingsShape() };
      throw new Error("Monitoring boom");
    });
    render(<MonitoringPage />, { wrapper: makeWrapper() });
    expect(await screen.findByText("Monitoring boom")).not.toBeNull();
    expect(screen.queryByText("No tenants") === null).toBe(true);
    expect(screen.queryByText("No recent errors") === null).toBe(true);
    expect(screen.queryByText("No demo requests yet") === null).toBe(true);
  });
});

describe("P7 — TenantLogoChip contrast (bg darkened to >=4.5:1 with white ink)", () => {
  test("chip background for pale colours reaches AA vs white", () => {
    for (const brand of ["#ca8a04", "#059669", "#ffffff", "#facc15"]) {
      const bg = tenantLogoChipBackground(brand);
      const ratio = contrastRatio(parseHex(bg)!, parseHex("#ffffff")!);
      expect(ratio >= 4.5).toBe(true);
    }
  });

  test("chip renders initials", () => {
    render(<TenantLogoChip logoText={null} name="Acme Corp" brandColor="#ca8a04" />);
    expect(screen.getByText("AC") === null).toBe(false);
  });
});

describe("P6 — tenantAddress helper + rendered address from settings base domain", () => {
  const tenant: TenantDTO = {
    id: "t1",
    name: "Acme",
    slug: "acme",
    status: "ACTIVE",
    ownerName: "Owner",
    ownerEmail: "owner@acme.example",
    industry: "",
    companySize: "",
    logoText: null,
    brandColor: "#111111",
    customDomain: null,
    about: null,
    domainVerified: false,
    createdAt: "2026-01-01T00:00:00Z",
    suspendedAt: null,
    deletedAt: null,
  };

  test("pure helper: custom domain honoured, fallback only when absent", () => {
    expect(tenantAddress("acme", "custom.example")).toBe("acme.custom.example");
    expect(tenantAddress("acme")).toBe("acme.workzenhr.in");
    expect(tenantAddress("acme", null)).toBe("acme.workzenhr.in");
    expect(tenantAddress("acme", "")).toBe("acme.workzenhr.in");
    expect(tenantAddress("acme", "  custom.example  ")).toBe("acme.custom.example");
  });

  test("TenantsPage renders slug.custom.example from cached platform settings", async () => {
    silenceConsoleError();
    mockGet((url) => {
      if (url.includes("/platform/settings")) return { settings: settingsShape({ baseDomain: "custom.example" }) };
      if (url.includes("/platform/tenants"))
        return { rows: [tenant], page: 1, pageSize: 15, total: 1 };
      if (url.includes("/platform/plans")) return { rows: [] };
      throw new Error(`unexpected GET ${url}`);
    });
    render(<TenantsPage />, { wrapper: makeWrapper() });
    expect(await screen.findByText("acme.custom.example")).not.toBeNull();
    expect(screen.queryByText("acme.workzenhr.in") === null).toBe(true);
  });
});
