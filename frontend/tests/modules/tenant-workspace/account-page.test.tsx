import { afterEach, describe, expect, spyOn, test } from "bun:test";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { ThemeProvider } from "next-themes";
import type { ReactNode } from "react";

import AccountPage from "@/modules/tenant-workspace/ui/account/AccountPage";
import { AccountPreferencesSync } from "@/modules/auth/services/account-preferences.client";
import { api } from "@/shared/middleware/client-api.client";
import { useSessionStore } from "@/modules/auth/services/session-store.client";
import type { MePayload } from "@/modules/auth/types";

// Issue #49: My account is a dedicated destination with profile (HR-managed
// fields clearly marked), real security controls, per-user preferences saved
// server-side, and notification preferences that separate optional alerts
// from mandatory messages.

type Restore = () => void;
const restores: Restore[] = [];
afterEach(() => {
  while (restores.length) restores.pop()!();
  useSessionStore.setState({ me: null, status: "loading" });
  window.history.pushState(null, "", "/");
  document.documentElement.className = "";
  localStorage.clear();
});

function wrapper() {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return function Wrapper({ children }: { children: ReactNode }) {
    return (
      <ThemeProvider attribute="class" defaultTheme="light" enableSystem={false}>
        <QueryClientProvider client={qc}>{children}</QueryClientProvider>
      </ThemeProvider>
    );
  };
}

function setTenantSession() {
  const me: MePayload = {
    userType: "tenant",
    platform: null,
    tenant: {
      userType: "tenant",
      user: {
        id: "u1",
        name: "Aarav Sharma",
        email: "aarav@acme.test",
        role: "EMPLOYEE",
        status: "ACTIVE",
        employeeId: "e1",
        mustChangePassword: false,
      },
      tenant: {
        id: "t1",
        name: "Acme Corp",
        slug: "acme",
        logoText: null,
        brandColor: "#059669",
        status: "ACTIVE",
        planName: "Growth",
        planKey: "growth",
        trialEndsAt: null,
        features: {},
        maintenance: null,
      },
      permissions: ["ess:access"],
      planModules: [],
    },
  };
  useSessionStore.setState({ me, status: "ready" });
}

function mockApi(overrides: Record<string, unknown> = {}) {
  const getSpy = spyOn(api, "get").mockImplementation((async (url: string) => {
    if (url in overrides) return overrides[url];
    if (url === "/api/v1/auth/preferences") return { preferences: { theme: "dark" } };
    if (url === "/api/v1/tenant/notifications/preferences") {
      return { prefs: { LEAVE: true }, kinds: ["LEAVE"] };
    }
    if (url === "/api/v1/auth/mfa/status") return { enabled: false, pending: false };
    if (url === "/api/v1/auth/sessions?scope=TENANT") {
      return {
        rows: [
          {
            id: "s-current", userType: "TENANT", role: "EMPLOYEE", ip: "198.51.100.4",
            userAgent: "Mozilla/5.0 (Windows NT 10.0) Chrome/120",
            createdAt: "2026-12-20T10:00:00", lastUsedAt: "2026-12-23T09:00:00",
            expiresAt: "2027-01-01T00:00:00", current: true,
          },
          {
            id: "s-mobile", userType: "TENANT", role: "EMPLOYEE", ip: "203.0.113.7",
            userAgent: "Mozilla/5.0 (iPhone) Safari/605",
            createdAt: "2026-12-19T10:00:00", lastUsedAt: "2026-12-22T09:00:00",
            expiresAt: "2027-01-01T00:00:00", current: false,
          },
        ],
        total: 2,
      };
    }
    if (url === "/api/v1/tenant/ess") {
      return {
        profile: {
          employeeId: "e1",
          name: "Aarav Sharma",
          employeeCode: "ACME-0042",
          designation: "Software Engineer",
          department: "Engineering",
          joiningDate: "2024-04-01",
        },
      };
    }
    throw new Error(`unexpected GET ${url}`);
  }) as never);
  const putSpy = spyOn(api, "put").mockImplementation((async (url: string, body: unknown) => {
    if (url === "/api/v1/auth/preferences") {
      const patch = (body as { preferences: Record<string, string> }).preferences;
      return { preferences: patch };
    }
    if (url === "/api/v1/tenant/notifications/preferences") {
      return { prefs: (body as { prefs: Record<string, boolean> }).prefs, kinds: ["LEAVE"] };
    }
    throw new Error(`unexpected PUT ${url}`);
  }) as never);
  restores.push(() => getSpy.mockRestore());
  restores.push(() => putSpy.mockRestore());
  const postSpy = spyOn(api, "post").mockImplementation((async (url: string) => {
    if (url === "/api/v1/auth/sessions/revoke-others?scope=TENANT") {
      return { revoked: 1, currentRevoked: false };
    }
    throw new Error(`unexpected POST ${url}`);
  }) as never);
  const delSpy = spyOn(api, "del").mockImplementation((async (url: string) => {
    if (url === "/api/v1/auth/sessions/s-mobile?scope=TENANT") {
      return { revoked: 1, currentRevoked: false };
    }
    throw new Error(`unexpected DELETE ${url}`);
  }) as never);
  restores.push(() => postSpy.mockRestore());
  restores.push(() => delSpy.mockRestore());
  return { getSpy, putSpy, postSpy, delSpy };
}

describe("My Account page", () => {
  test("profile tab shows identity and marks HR-managed employment details", async () => {
    setTenantSession();
    mockApi();
    window.history.pushState(null, "", "/app/account");
    render(<AccountPage />, { wrapper: wrapper() });

    expect(screen.getByRole("heading", { name: "My account" })).not.toBeNull();
    expect(await screen.findByText("Aarav Sharma")).not.toBeNull();
    expect(screen.getAllByText("aarav@acme.test").length).toBeGreaterThan(0);
    expect(screen.getByText(/managed by your workspace HR team/i)).not.toBeNull();
    expect(await screen.findByText("Software Engineer")).not.toBeNull();
    expect(screen.getByText("ACME-0042")).not.toBeNull();
  });

  test("preferences tab saves the chosen theme to the account", async () => {
    setTenantSession();
    const { putSpy } = mockApi();
    window.history.pushState(null, "", "/app/account?tab=preferences");
    render(<AccountPage />, { wrapper: wrapper() });

    const group = await screen.findByRole("group", { name: "Theme" });
    fireEvent.click(screen.getByRole("button", { name: "Light" }));

    await waitFor(() =>
      expect(putSpy).toHaveBeenCalledWith("/api/v1/auth/preferences", {
        preferences: { theme: "light" },
      })
    );
    expect(group).not.toBeNull();
  });

  test("notifications tab separates optional kinds from mandatory messages", async () => {
    setTenantSession();
    mockApi();
    window.history.pushState(null, "", "/app/account?tab=notifications");
    render(<AccountPage />, { wrapper: wrapper() });

    expect(await screen.findByRole("switch", { name: "Leave" })).not.toBeNull();
    expect(screen.getByText(/always delivered and cannot be turned off/i)).not.toBeNull();
  });

  test("security tab lists real sessions and signs out devices", async () => {
    setTenantSession();
    const { postSpy, delSpy } = mockApi();
    window.history.pushState(null, "", "/app/account?tab=security");
    render(<AccountPage />, { wrapper: wrapper() });

    expect(await screen.findByText("Two-factor authentication")).not.toBeNull();
    expect(await screen.findByText("This device")).not.toBeNull();
    expect(await screen.findByText("Mobile browser")).not.toBeNull();

    fireEvent.click(screen.getByRole("button", { name: "Sign out" }));
    await waitFor(() => expect(delSpy).toHaveBeenCalledWith(
      "/api/v1/auth/sessions/s-mobile?scope=TENANT"));

    fireEvent.click(screen.getByRole("button", { name: "Sign out other devices" }));
    await waitFor(() => expect(postSpy).toHaveBeenCalledWith(
      "/api/v1/auth/sessions/revoke-others?scope=TENANT"));
  });
});

describe("AccountPreferencesSync", () => {
  test("applies the stored theme on load without writing it back", async () => {
    setTenantSession();
    const { getSpy, putSpy } = mockApi({ "/api/v1/auth/preferences": { preferences: { theme: "dark" } } });
    render(<AccountPreferencesSync />, { wrapper: wrapper() });

    await waitFor(() => expect(document.documentElement.classList.contains("dark")).toBe(true));
    expect(getSpy).toHaveBeenCalledWith("/api/v1/auth/preferences");
    expect(putSpy).not.toHaveBeenCalled();
  });
});
