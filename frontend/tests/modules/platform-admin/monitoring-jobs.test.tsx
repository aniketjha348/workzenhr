import { afterEach, describe, expect, spyOn, test } from "bun:test";
import { render, screen, within } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import type { ReactNode } from "react";

import { api } from "@/shared/middleware/client-api.client";
import { useSessionStore } from "@/modules/auth/services/session-store.client";
import type { MePayload } from "@/modules/auth/types";
import MonitoringPage from "@/modules/platform-admin/ui/MonitoringPage";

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

function setPlatformSession(role = "SUPER_ADMIN") {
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

const basePayload = {
  health: {
    uptimeSeconds: 7200,
    dbSizeBytes: 1024,
    activeSessions: 5,
    tenantCount: 0,
    employeeCount: 0,
  },
  tenantUsage: [],
  recentErrors: [],
  demoRequests: [],
};

function renderMonitoring(payload: unknown) {
  setPlatformSession();
  mockGet((url) => {
    if (url.includes("/platform/monitoring")) return payload;
    if (url.includes("/platform/settings")) return { settings: { baseDomain: "workzenhr.example" } };
    throw new Error(`unexpected GET ${url}`);
  });
  render(<MonitoringPage />, { wrapper: makeWrapper() });
}

describe("monitoring background jobs card", () => {
  test("renders queue depths, dead letters and last worker/queued runs", async () => {
    silenceConsoleError();
    renderMonitoring({
      ...basePayload,
      queue: {
        available: true,
        pending: 14,
        processing: 3,
        dead: 7,
        deadLetters: [
          {
            id: "dead-1",
            jobName: "nightly-sweep",
            trigger: "scheduled",
            tenantId: "t1",
            attempts: 3,
            enqueuedAt: "2026-12-20T01:00:00Z",
          },
        ],
      },
      lastWorkerRun: {
        jobName: "daily-ops",
        success: false,
        message: "1 handler failed",
        finishedAt: "2026-12-21T02:00:00Z",
        startedAt: "2026-12-21T01:59:59Z",
        trigger: "scheduled",
      },
      lastQueuedRun: {
        jobName: "accrual-job",
        trigger: "manual",
        tenantId: "t1",
        success: true,
        message: "accrued 3 employees",
        finishedAt: "2026-12-21T03:00:00Z",
      },
    });

    expect(await screen.findByText("Background jobs")).not.toBeNull();
    expect(await screen.findByText("Pending")).not.toBeNull();
    expect(screen.getByText("14")).not.toBeNull();
    expect(screen.getByText("Processing")).not.toBeNull();
    expect(screen.getByText("3")).not.toBeNull();
    expect(screen.getByText("Dead")).not.toBeNull();
    expect(screen.getByText("7")).not.toBeNull();

    const deadLetters = screen.getByRole("list", { name: "Dead-lettered jobs" });
    expect(within(deadLetters).getByText("nightly-sweep")).not.toBeNull();
    expect(within(deadLetters).getByText("scheduled")).not.toBeNull();
    expect(within(deadLetters).getByText(/tenant t1/)).not.toBeNull();
    expect(within(deadLetters).getByText(/3 attempts/)).not.toBeNull();
    expect(within(deadLetters).getByText(/Enqueued/)).not.toBeNull();

    const workerRun = screen.getByRole("region", { name: "Last worker run" });
    expect(within(workerRun).getByText("daily-ops")).not.toBeNull();
    expect(within(workerRun).getByText("Failed")).not.toBeNull();
    expect(within(workerRun).getByText("scheduled")).not.toBeNull();
    expect(within(workerRun).getByText("1 handler failed")).not.toBeNull();

    const queuedRun = screen.getByRole("region", { name: "Last queued run" });
    expect(within(queuedRun).getByText("accrual-job")).not.toBeNull();
    expect(within(queuedRun).getByText("Success")).not.toBeNull();
    expect(within(queuedRun).getByText("manual")).not.toBeNull();
    expect(within(queuedRun).getByText(/tenant t1/)).not.toBeNull();
    expect(within(queuedRun).getByText("accrued 3 employees")).not.toBeNull();
  });

  test("absent telemetry shows honest fallbacks without failing the page", async () => {
    silenceConsoleError();
    renderMonitoring(basePayload);

    expect(await screen.findByText("Background jobs")).not.toBeNull();
    expect(await screen.findByText("Queue telemetry unavailable.")).not.toBeNull();
    expect(screen.getByText("No worker run recorded yet.")).not.toBeNull();
    expect(screen.getByText("No queued job has run yet.")).not.toBeNull();
  });

  test("available empty queue and no runs show zeros and empty-state copy", async () => {
    silenceConsoleError();
    renderMonitoring({
      ...basePayload,
      queue: { available: true, pending: 0, processing: 0, dead: 0, deadLetters: [] },
      lastWorkerRun: null,
      lastQueuedRun: null,
    });

    expect(await screen.findByText("Background jobs")).not.toBeNull();
    expect(await screen.findByText("Pending")).not.toBeNull();
    expect(screen.getByText("Processing")).not.toBeNull();
    expect(screen.getByText("Dead")).not.toBeNull();
    expect(screen.getByText("No dead letters.")).not.toBeNull();
    expect(screen.queryByText("Queue telemetry unavailable.") === null).toBe(true);
    expect(screen.getByText("No worker run recorded yet.")).not.toBeNull();
    expect(screen.getByText("No queued job has run yet.")).not.toBeNull();
  });
});
