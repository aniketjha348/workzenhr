import { afterEach, describe, expect, spyOn, test } from "bun:test";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import type { ReactNode } from "react";
import { toast } from "sonner";

import { api } from "@/shared/middleware/client-api.client";
import { useSessionStore } from "@/modules/auth/services/session-store.client";
import type { MePayload } from "@/modules/auth/types";
import AccessBundlesPage from "@/modules/platform-admin/ui/AccessBundlesPage";
import RoleTemplatesPage from "@/modules/platform-admin/ui/RoleTemplatesPage";
import GlobalHolidaysPage from "@/modules/platform-admin/ui/GlobalHolidaysPage";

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

function mockPut(handler: (url: string, body?: unknown) => unknown = () => ({})) {
  const spy = spyOn(api, "put").mockImplementation((async (url: string, body?: unknown) => handler(url, body)) as never);
  restores.push(() => spy.mockRestore());
  return spy;
}

function mockPost(handler: (url: string, body?: unknown) => unknown = () => ({})) {
  const spy = spyOn(api, "post").mockImplementation((async (url: string, body?: unknown) => handler(url, body)) as never);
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

const bundles = [
  {
    id: "b1",
    slug: "enterprise",
    name: "Enterprise",
    description: "Enterprise bundle",
    category: "core",
    modules: ["employees", "payroll"],
    isActive: true,
  },
];

const templates = [
  {
    id: "rt-sys",
    slug: "hr-admin",
    name: "HR Admin",
    description: "System HR blueprint",
    roleType: "ADMIN",
    permissions: ["employees:write", "leave:approve"],
    isSystem: true,
    isActive: true,
  },
  {
    id: "rt1",
    slug: "finance-reviewer",
    name: "Finance Reviewer",
    description: "Read-only finance",
    roleType: "CUSTOM",
    permissions: ["payroll:read", "reports:read"],
    isSystem: false,
    isActive: true,
  },
];

const holidays = [
  {
    id: "h1",
    holidayKey: "republic-day",
    name: "Republic Day",
    date: "2026-01-26",
    year: 2026,
    countryCode: "IN",
    type: "NATIONAL",
    description: "National holiday",
  },
];

describe("catalog edit dialogs", () => {
  test("OPERATIONS creates an access bundle with the create payload shape", async () => {
    silenceConsoleError();
    setPlatformSession("OPERATIONS");
    mockGet(() => bundles);
    const postSpy = mockPost((url) => (url.endsWith("/access-bundles") ? bundles[0] : {}));
    const toastSpies = mockToast();

    render(<AccessBundlesPage />, { wrapper: makeWrapper() });

    fireEvent.click(await screen.findByRole("button", { name: /New bundle/ }));
    fireEvent.change(await screen.findByLabelText("Name"), { target: { value: "Ops Pack" } });
    fireEvent.change(screen.getByLabelText("Category"), { target: { value: "ops" } });
    fireEvent.change(screen.getByLabelText("Modules (comma-separated)"), { target: { value: "attendance, leave" } });
    fireEvent.change(screen.getByLabelText("Description"), { target: { value: "Ops modules" } });
    fireEvent.click(screen.getByRole("button", { name: "Create" }));

    await waitFor(() => expect(postSpy.mock.calls.length).toBe(1));
    expect(postSpy.mock.calls[0][0]).toBe("/api/v1/platform/access-bundles");
    expect(postSpy.mock.calls[0][1]).toEqual({
      name: "Ops Pack",
      category: "ops",
      description: "Ops modules",
      modules: ["attendance", "leave"],
      isActive: true,
    });
    expect(toastSpies.success.mock.calls.some((c) => String(c[0]).includes("created"))).toBe(true);
  });

  test("OPERATIONS edits an access bundle with PUT and refreshes the list", async () => {
    silenceConsoleError();
    setPlatformSession("OPERATIONS");
    const getSpy = mockGet(() => bundles);
    const putSpy = mockPut(() => bundles[0]);
    const toastSpies = mockToast();

    render(<AccessBundlesPage />, { wrapper: makeWrapper() });

    fireEvent.click(await screen.findByRole("button", { name: "Edit bundle Enterprise" }));
    const nameInput = (await screen.findByLabelText("Name")) as HTMLInputElement;
    expect(nameInput.value).toBe("Enterprise");
    expect((screen.getByLabelText("Category") as HTMLInputElement).value).toBe("core");
    expect((screen.getByLabelText("Modules (comma-separated)") as HTMLInputElement).value).toBe("employees, payroll");
    expect((screen.getByLabelText("Description") as HTMLInputElement).value).toBe("Enterprise bundle");

    fireEvent.change(nameInput, { target: { value: "Enterprise Plus" } });
    fireEvent.change(screen.getByLabelText("Modules (comma-separated)"), { target: { value: "employees, leave" } });
    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));

    await waitFor(() => expect(putSpy.mock.calls.length).toBe(1));
    expect(putSpy.mock.calls[0][0]).toBe("/api/v1/platform/access-bundles/b1");
    expect(putSpy.mock.calls[0][1]).toEqual({
      name: "Enterprise Plus",
      category: "core",
      description: "Enterprise bundle",
      modules: ["employees", "leave"],
      isActive: true,
    });
    expect(toastSpies.success.mock.calls.some((c) => String(c[0]).includes("updated"))).toBe(true);
    await waitFor(() => expect(screen.queryByRole("dialog")).toBeNull());
    await waitFor(() => {
      const listCalls = getSpy.mock.calls.filter((c) => String(c[0]) === "/api/v1/platform/access-bundles");
      expect(listCalls.length).toBe(2);
    });
  });

  test("SUPPORT cannot see bundle edit, create or delete controls", async () => {
    silenceConsoleError();
    setPlatformSession("SUPPORT");
    mockGet(() => bundles);

    render(<AccessBundlesPage />, { wrapper: makeWrapper() });

    expect(await screen.findByText("Enterprise")).not.toBeNull();
    expect(screen.queryByRole("button", { name: "Edit bundle Enterprise" })).toBeNull();
    expect(screen.queryByRole("button", { name: /New bundle/ })).toBeNull();
    expect(screen.queryByRole("button", { name: "Delete bundle Enterprise" })).toBeNull();
  });

  test("OPERATIONS edits a role template with PUT", async () => {
    silenceConsoleError();
    setPlatformSession("OPERATIONS");
    mockGet(() => templates);
    const putSpy = mockPut((url) => templates.find((t) => url.endsWith(`/${t.id}`)) ?? templates[1]);
    const toastSpies = mockToast();

    render(<RoleTemplatesPage />, { wrapper: makeWrapper() });

    expect(await screen.findByText("Finance Reviewer")).not.toBeNull();
    expect(screen.queryByRole("button", { name: "Delete role template HR Admin" })).toBeNull();
    expect(screen.queryByRole("button", { name: "Delete role template Finance Reviewer" })).not.toBeNull();

    fireEvent.click(screen.getByRole("button", { name: "Edit role template Finance Reviewer" }));
    const nameInput = (await screen.findByLabelText("Name")) as HTMLInputElement;
    expect(nameInput.value).toBe("Finance Reviewer");
    expect((screen.getByLabelText("Role type") as HTMLSelectElement).value).toBe("CUSTOM");
    expect((screen.getByLabelText("Permissions (comma-separated)") as HTMLInputElement).value).toBe(
      "payroll:read, reports:read",
    );
    expect((screen.getByLabelText("Description") as HTMLInputElement).value).toBe("Read-only finance");

    fireEvent.change(nameInput, { target: { value: "Finance Approver" } });
    fireEvent.change(screen.getByLabelText("Role type"), { target: { value: "MANAGER" } });
    fireEvent.change(screen.getByLabelText("Permissions (comma-separated)"), {
      target: { value: "payroll:read,reports:approve" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));

    await waitFor(() => expect(putSpy.mock.calls.length).toBe(1));
    expect(putSpy.mock.calls[0][0]).toBe("/api/v1/platform/role-templates/rt1");
    expect(putSpy.mock.calls[0][1]).toEqual({
      name: "Finance Approver",
      roleType: "MANAGER",
      description: "Read-only finance",
      permissions: ["payroll:read", "reports:approve"],
      isActive: true,
    });
    expect(toastSpies.success.mock.calls.some((c) => String(c[0]).includes("updated"))).toBe(true);
    await waitFor(() => expect(screen.queryByRole("dialog")).toBeNull());
  });

  test("system role template can be edited via PUT but keeps its delete guard", async () => {
    silenceConsoleError();
    setPlatformSession("OPERATIONS");
    mockGet(() => templates);
    const putSpy = mockPut(() => templates[0]);

    render(<RoleTemplatesPage />, { wrapper: makeWrapper() });

    expect(await screen.findByText("HR Admin")).not.toBeNull();
    expect(screen.queryByRole("button", { name: "Delete role template HR Admin" })).toBeNull();

    fireEvent.click(screen.getByRole("button", { name: "Edit role template HR Admin" }));
    const descInput = (await screen.findByLabelText("Description")) as HTMLInputElement;
    expect(descInput.value).toBe("System HR blueprint");
    fireEvent.change(descInput, { target: { value: "Updated blueprint" } });
    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));

    await waitFor(() => expect(putSpy.mock.calls.length).toBe(1));
    expect(putSpy.mock.calls[0][0]).toBe("/api/v1/platform/role-templates/rt-sys");
    expect(putSpy.mock.calls[0][1]).toEqual({
      name: "HR Admin",
      roleType: "ADMIN",
      description: "Updated blueprint",
      permissions: ["employees:write", "leave:approve"],
      isActive: true,
    });
  });

  test("SUPPORT cannot see role template edit, create, duplicate or delete controls", async () => {
    silenceConsoleError();
    setPlatformSession("SUPPORT");
    mockGet(() => templates);

    render(<RoleTemplatesPage />, { wrapper: makeWrapper() });

    expect(await screen.findByText("Finance Reviewer")).not.toBeNull();
    expect(screen.queryByRole("button", { name: "Edit role template Finance Reviewer" })).toBeNull();
    expect(screen.queryByRole("button", { name: /New template/ })).toBeNull();
    expect(screen.queryAllByRole("button", { name: "Duplicate" }).length).toBe(0);
    expect(screen.queryByRole("button", { name: "Delete role template Finance Reviewer" })).toBeNull();
  });

  test("OPERATIONS edits a global holiday with PUT preserving its key", async () => {
    silenceConsoleError();
    setPlatformSession("OPERATIONS");
    mockGet(() => holidays);
    const putSpy = mockPut(() => holidays[0]);
    const toastSpies = mockToast();

    render(<GlobalHolidaysPage />, { wrapper: makeWrapper() });

    expect(await screen.findByText("Republic Day")).not.toBeNull();
    fireEvent.click(screen.getByRole("button", { name: "Edit holiday Republic Day" }));
    const nameInput = (await screen.findByLabelText("Name")) as HTMLInputElement;
    expect(nameInput.value).toBe("Republic Day");
    expect((screen.getByLabelText("Date") as HTMLInputElement).value).toBe("2026-01-26");
    expect((screen.getByLabelText("Country") as HTMLInputElement).value).toBe("IN");
    expect((screen.getByLabelText("Type") as HTMLSelectElement).value).toBe("NATIONAL");
    expect((screen.getByLabelText("Description") as HTMLInputElement).value).toBe("National holiday");

    fireEvent.change(nameInput, { target: { value: "Republic Day (India)" } });
    fireEvent.change(screen.getByLabelText("Date"), { target: { value: "2026-01-27" } });
    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));

    await waitFor(() => expect(putSpy.mock.calls.length).toBe(1));
    expect(putSpy.mock.calls[0][0]).toBe("/api/v1/platform/global-holidays/h1");
    expect(putSpy.mock.calls[0][1]).toEqual({
      name: "Republic Day (India)",
      date: "2026-01-27",
      type: "NATIONAL",
      countryCode: "IN",
      description: "National holiday",
      holidayKey: "republic-day",
    });
    expect(toastSpies.success.mock.calls.some((c) => String(c[0]).includes("updated"))).toBe(true);
    await waitFor(() => expect(screen.queryByRole("dialog")).toBeNull());
  });

  test("global holiday edit keeps create validation and does not submit invalid data", async () => {
    silenceConsoleError();
    setPlatformSession("OPERATIONS");
    mockGet(() => holidays);
    const putSpy = mockPut();

    render(<GlobalHolidaysPage />, { wrapper: makeWrapper() });

    fireEvent.click(await screen.findByRole("button", { name: "Edit holiday Republic Day" }));
    fireEvent.change(await screen.findByLabelText("Name"), { target: { value: "  " } });
    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));

    expect(await screen.findByRole("alert")).not.toBeNull();
    expect(screen.getByRole("alert").textContent).toContain("Holiday name is required.");
    expect(putSpy.mock.calls.length).toBe(0);
  });

  test("SUPPORT cannot see holiday edit, add or delete controls", async () => {
    silenceConsoleError();
    setPlatformSession("SUPPORT");
    mockGet(() => holidays);

    render(<GlobalHolidaysPage />, { wrapper: makeWrapper() });

    expect(await screen.findByText("Republic Day")).not.toBeNull();
    expect(screen.queryByRole("button", { name: /Add holiday/ })).toBeNull();
    expect(screen.queryByRole("button", { name: "Edit holiday Republic Day" })).toBeNull();
    expect(screen.queryByRole("button", { name: "Delete holiday Republic Day" })).toBeNull();
  });
});
