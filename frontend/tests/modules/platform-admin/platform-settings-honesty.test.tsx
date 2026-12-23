import { afterEach, describe, expect, spyOn, test } from "bun:test";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import type { ReactNode } from "react";

import { api } from "@/shared/middleware/client-api.client";
import { useSessionStore } from "@/modules/auth/services/session-store.client";
import type { MePayload } from "@/modules/auth/types";
import PlatformSettingsPage from "@/modules/platform-admin/ui/PlatformSettingsPage";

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

function mockPatch(handler: (url: string, body?: unknown) => unknown) {
  const spy = spyOn(api, "patch").mockImplementation((async (url: string, body?: unknown) =>
    handler(url, body)) as never);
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

const settingsPayload = {
  platformName: "WorkZen HR",
  supportEmail: "support@workzenhr.in",
  baseDomain: "workzenhr.in",
  features: { attendance: true, leave: true, payroll: true },
  maintenance: { enabled: false, message: "Down for maintenance" },
  demoRetention: { enabled: true, retentionDays: 180, mode: "ANONYMIZE" },
};

const mailStatus = {
  adapter: "LOG_ONLY",
  enabled: false,
  fromAddress: null,
  smtpHost: null,
  smtpPort: null,
  recentAttempts: [],
};

async function openTab(name: string) {
  const tab = await screen.findByRole("tab", { name });
  fireEvent.mouseDown(tab, { button: 0 });
  fireEvent.click(tab);
}

describe("platform settings honesty — inert email and notification settings are gone", () => {
  test("no Notifications tab, no save buttons, no editable email fields", async () => {
    silenceConsoleError();
    setPlatformSession("SUPER_ADMIN");
    mockGet((url) => {
      if (url === "/api/v1/platform/settings") return { settings: settingsPayload };
      if (url === "/api/v1/platform/mail/status") return mailStatus;
      if (url === "/api/v1/auth/mfa/status") return { enabled: false, pending: false };
      throw new Error(`unexpected GET ${url}`);
    });

    render(<PlatformSettingsPage />, { wrapper: makeWrapper() });

    await screen.findByRole("heading", { name: "Platform settings" });
    const tabs = (await screen.findAllByRole("tab")).map((tab) => tab.textContent);
    expect(tabs).toEqual([
      "Branding & general",
      "Email",
      "Modules",
      "Data retention",
      "Maintenance",
    ]);
    expect(screen.queryByRole("tab", { name: "Notifications" }) === null).toBe(true);

    await openTab("Email");
    expect(await screen.findByText(/Outbound mail is configured via deployment environment/)).not.toBeNull();
    expect(screen.queryByLabelText("Driver") === null).toBe(true);
    expect(screen.queryByLabelText("From address") === null).toBe(true);
    expect(screen.queryByLabelText("SMTP host") === null).toBe(true);
    expect(screen.queryByLabelText("Port") === null).toBe(true);
    expect(screen.queryByRole("button", { name: "Save email settings" }) === null).toBe(true);
    expect(screen.queryByRole("button", { name: "Save notifications" }) === null).toBe(true);
    expect(screen.queryByText("Leave request emails") === null).toBe(true);
    expect(screen.queryByText("Payroll emails") === null).toBe(true);
    expect(screen.queryByText("Weekly digest") === null).toBe(true);
  });

  test("branding save PATCHes only live settings slices", async () => {
    silenceConsoleError();
    setPlatformSession("SUPER_ADMIN");
    mockGet((url) => {
      if (url === "/api/v1/platform/settings") return { settings: settingsPayload };
      if (url === "/api/v1/platform/mail/status") return mailStatus;
      if (url === "/api/v1/auth/mfa/status") return { enabled: false, pending: false };
      throw new Error(`unexpected GET ${url}`);
    });
    const patchSpy = mockPatch(() => ({
      settings: { ...settingsPayload, platformName: "Acme Platform" },
    }));

    render(<PlatformSettingsPage />, { wrapper: makeWrapper() });

    const nameInput = await screen.findByLabelText("Platform name");
    fireEvent.change(nameInput, { target: { value: "Acme Platform" } });
    fireEvent.click(screen.getByRole("button", { name: "Save branding" }));

    await waitFor(() => expect(patchSpy.mock.calls.length).toBe(1));
    expect(patchSpy.mock.calls[0][0]).toBe("/api/v1/platform/settings");
    expect(patchSpy.mock.calls[0][1]).toEqual({
      settings: {
        platformName: "Acme Platform",
        supportEmail: "support@workzenhr.in",
        baseDomain: "workzenhr.in",
      },
    });
  });
});
