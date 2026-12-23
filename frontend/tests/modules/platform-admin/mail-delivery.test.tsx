import { afterEach, describe, expect, spyOn, test } from "bun:test";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import type { ReactNode } from "react";
import { toast } from "sonner";

import { api } from "@/shared/middleware/client-api.client";
import { useSessionStore } from "@/modules/auth/services/session-store.client";
import type { MePayload } from "@/modules/auth/types";
import { MailDeliveryCard } from "@/modules/platform-admin/ui/MailDeliveryCard";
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

function mockPost(handler: (url: string, body?: unknown) => unknown) {
  const spy = spyOn(api, "post").mockImplementation((async (url: string, body?: unknown) =>
    handler(url, body)) as never);
  restores.push(() => spy.mockRestore());
  return spy;
}

function mockToast() {
  const success = spyOn(toast, "success").mockImplementation((() => "") as never);
  const error = spyOn(toast, "error").mockImplementation((() => "") as never);
  restores.push(() => success.mockRestore(), () => error.mockRestore());
  return { success, error };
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

const smtpStatus = {
  adapter: "SMTP",
  enabled: true,
  fromAddress: "no-reply@workzenhr.in",
  smtpHost: "smtp.workzenhr.in",
  smtpPort: 587,
  recentAttempts: [
    {
      at: "2026-12-22T10:00:00Z",
      status: "SENT",
      category: "MAIL_TEST",
      to: "ops@workzenhr.in",
      subject: "WorkZen HR mail delivery test",
      detail: "accepted by mail transport",
    },
  ],
};

const logOnlyStatus = {
  adapter: "LOG_ONLY",
  enabled: false,
  fromAddress: null,
  smtpHost: "smtp.workzenhr.in",
  smtpPort: 587,
  recentAttempts: [],
};

const settingsPayload = {
  platformName: "WorkZen HR",
  supportEmail: "support@workzenhr.in",
  baseDomain: "workzenhr.in",
  email: { driver: "console", from: "no-reply@workzenhr.in" },
  notifications: { leaveEmails: true, payrollEmails: true, weeklyDigest: false },
  features: { attendance: true, leave: true, payroll: true },
  maintenance: { enabled: false, message: "Down for maintenance" },
  demoRetention: { enabled: true, retentionDays: 180, mode: "ANONYMIZE" },
};

describe("mail delivery diagnostics card", () => {
  test("renders read-only deployment-managed status, attempts and SUPPORT gating", async () => {
    silenceConsoleError();
    setPlatformSession("SUPPORT");
    mockGet(() => smtpStatus);

    render(<MailDeliveryCard />, { wrapper: makeWrapper() });

    expect(await screen.findByText(/Outbound mail is configured via deployment environment variables/)).not.toBeNull();
    expect(screen.getByText(/workzenhr\.mail\.\*/)).not.toBeNull();
    expect(screen.getByText("SMTP")).not.toBeNull();
    expect(screen.getByText("no-reply@workzenhr.in")).not.toBeNull();
    expect(screen.getByText("smtp.workzenhr.in")).not.toBeNull();
    expect(screen.getByText("587")).not.toBeNull();
    expect(screen.getByText("ops@workzenhr.in")).not.toBeNull();
    expect(screen.getByText("SENT")).not.toBeNull();
    expect(screen.getByText("MAIL_TEST")).not.toBeNull();
    expect(screen.getByText(/accepted by mail transport/)).not.toBeNull();
    expect(screen.getByText(/Only OPERATIONS\+ operators can send a test email/)).not.toBeNull();
    expect((screen.getByLabelText("Test recipient") as HTMLInputElement).disabled).toBe(true);
    expect((screen.getByRole("button", { name: /Send test email/ }) as HTMLButtonElement).disabled).toBe(true);
  });

  test("OPERATIONS sends a test email, toasts, and refreshes the status", async () => {
    silenceConsoleError();
    setPlatformSession("OPERATIONS");
    let statusCalls = 0;
    mockGet((url) => {
      expect(url).toBe("/api/v1/platform/mail/status");
      statusCalls += 1;
      if (statusCalls === 1) return smtpStatus;
      return {
        ...smtpStatus,
        recentAttempts: [
          {
            at: "2026-12-22T11:00:00Z",
            status: "SENT",
            category: "MAIL_TEST",
            to: "fresh@workzenhr.in",
            subject: "WorkZen HR mail delivery test",
            detail: "accepted by mail transport",
          },
          ...smtpStatus.recentAttempts,
        ],
      };
    });
    const postSpy = mockPost(() => ({ status: "SENT", detail: "accepted by mail transport" }));
    const { success } = mockToast();

    render(<MailDeliveryCard />, { wrapper: makeWrapper() });

    const input = await screen.findByLabelText("Test recipient") as HTMLInputElement;
    expect(input.disabled).toBe(false);
    fireEvent.change(input, { target: { value: "ops@workzenhr.in" } });
    const button = screen.getByRole("button", { name: /Send test email/ }) as HTMLButtonElement;
    expect(button.disabled).toBe(false);
    fireEvent.click(button);

    await waitFor(() => expect(postSpy.mock.calls.length).toBe(1));
    expect(postSpy.mock.calls[0][0]).toBe("/api/v1/platform/mail/test-email");
    expect(postSpy.mock.calls[0][1]).toEqual({ to: "ops@workzenhr.in" });
    await waitFor(() => expect(success.mock.calls.length).toBe(1));
    expect(success.mock.calls[0][0]).toBe("Test email sent.");
    await waitFor(() => expect(statusCalls).toBe(2));
    expect(await screen.findByText("fresh@workzenhr.in")).not.toBeNull();
  });

  test("LOG_ONLY disables test-send with an honest deployment hint", async () => {
    silenceConsoleError();
    setPlatformSession("OPERATIONS");
    mockGet(() => logOnlyStatus);

    render(<MailDeliveryCard />, { wrapper: makeWrapper() });

    const button = await screen.findByRole("button", { name: /Send test email/ }) as HTMLButtonElement;
    expect(button.disabled).toBe(true);
    expect((screen.getByLabelText("Test recipient") as HTMLInputElement).disabled).toBe(true);
    expect(screen.getByText(/Log-only: configure deployment SMTP and workzenhr\.mail\.enabled=true/)).not.toBeNull();
    expect(screen.getByText(/No mail attempts recorded yet/)).not.toBeNull();
  });

  test("non-SENT result is surfaced truthfully instead of a success toast", async () => {
    silenceConsoleError();
    setPlatformSession("OPERATIONS");
    mockGet(() => smtpStatus);
    const postSpy = mockPost(() => ({ status: "NOT_CONFIGURED", detail: "mail is not configured" }));
    const { success, error } = mockToast();

    render(<MailDeliveryCard />, { wrapper: makeWrapper() });

    fireEvent.change(await screen.findByLabelText("Test recipient"), {
      target: { value: "person@workzenhr.in" },
    });
    fireEvent.click(screen.getByRole("button", { name: /Send test email/ }));

    await waitFor(() => expect(postSpy.mock.calls.length).toBe(1));
    await waitFor(() => expect(error.mock.calls.length).toBe(1));
    expect(success.mock.calls.length).toBe(0);
    expect(String(error.mock.calls[0][0])).toContain("NOT_CONFIGURED");
    expect(String(error.mock.calls[0][0])).toContain("mail is not configured");
  });

  test("invalid recipient is rejected client-side without posting", async () => {
    silenceConsoleError();
    setPlatformSession("OPERATIONS");
    mockGet(() => smtpStatus);
    const postSpy = mockPost(() => ({ status: "SENT", detail: "accepted by mail transport" }));

    render(<MailDeliveryCard />, { wrapper: makeWrapper() });

    fireEvent.change(await screen.findByLabelText("Test recipient"), {
      target: { value: "not-an-email" },
    });
    fireEvent.click(screen.getByRole("button", { name: /Send test email/ }));

    expect(await screen.findByText("Enter a valid email address.")).not.toBeNull();
    expect(postSpy.mock.calls.length).toBe(0);
  });

  test("query failure shows the inline error with retry", async () => {
    silenceConsoleError();
    setPlatformSession("SUPPORT");
    mockGet(() => {
      throw new Error("Mail status boom");
    });

    render(<MailDeliveryCard />, { wrapper: makeWrapper() });

    expect(await screen.findByText("Mail status boom")).not.toBeNull();
    expect(screen.getByRole("button", { name: "Try again" })).not.toBeNull();
  });

  test("settings email tab embeds the read-only mail card instead of editable email fields", async () => {
    silenceConsoleError();
    setPlatformSession("OPERATIONS");
    mockGet((url) => {
      if (url === "/api/v1/platform/settings") return { settings: settingsPayload };
      if (url === "/api/v1/platform/mail/status") return smtpStatus;
      if (url === "/api/v1/auth/mfa/status") return { enabled: false, pending: false };
      throw new Error(`unexpected GET ${url}`);
    });

    render(<PlatformSettingsPage />, { wrapper: makeWrapper() });

    expect(await screen.findByText("Platform settings")).not.toBeNull();
    const emailTab = await screen.findByRole("tab", { name: "Email" });
    fireEvent.mouseDown(emailTab, { button: 0 });
    fireEvent.click(emailTab);

    expect(await screen.findByText(/Outbound mail is configured via deployment environment variables/)).not.toBeNull();
    expect(screen.queryByLabelText("From address") === null).toBe(true);
    expect(screen.queryByRole("button", { name: "Save email settings" }) === null).toBe(true);
  });
});
