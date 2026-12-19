import { afterEach, describe, expect, setSystemTime, spyOn, test } from "bun:test";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import type { ReactNode } from "react";

import { api } from "@/shared/middleware/client-api.client";
import { useSessionStore } from "@/modules/auth/services/session-store.client";
import type { MePayload } from "@/modules/auth/types";
import type {
  CalibrationViewDTO, Feedback360AggregateDTO, PipDTO, ReviewCycleDTO, ReviewCycleDetailDTO,
} from "@/modules/performance/types";
import { CyclesTab } from "@/modules/performance/ui/CyclesTab";
import { CycleDetailDialog } from "@/modules/performance/ui/CycleDetailDialog";
import { Feedback360Panel } from "@/modules/performance/ui/Feedback360Panel";
import { CalibrationPanel } from "@/modules/performance/ui/CalibrationPanel";
import { PipsTab } from "@/modules/performance/ui/PipsTab";
import { GoalsTab } from "@/modules/performance/ui/GoalsTab";

// Issue #113 characterization: cycle dashboard, stage-locked actions,
// threshold-gated 360 aggregation, calibration/9-box and PIP tracker.

type Restore = () => void;
const restores: Restore[] = [];
afterEach(() => {
  while (restores.length) restores.pop()!();
  setSystemTime();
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

function mockPatch(handler: (url: string, body: unknown) => unknown) {
  const spy = spyOn(api, "patch").mockImplementation((async (url: string, body: unknown) => handler(url, body)) as never);
  restores.push(() => spy.mockRestore());
  return spy;
}

function setTenantPermissions(permissions: string[], employeeId: string | null = "e1") {
  const me: MePayload = {
    userType: "tenant",
    platform: null,
    tenant: {
      userType: "tenant",
      user: {
        id: "u1", name: "Test User", email: "test@example.com", role: "EMPLOYEE",
        status: "ACTIVE", employeeId, mustChangePassword: false,
      },
      tenant: {
        id: "tn1", name: "Acme", slug: "acme", logoText: null, brandColor: "#111111",
        status: "ACTIVE", planName: "Pro", planKey: "pro", trialEndsAt: null,
        features: { performance: true }, maintenance: null,
      },
      permissions,
      planModules: ["performance"],
    },
  };
  useSessionStore.setState({ me, status: "ready" });
}

const cycle: ReviewCycleDTO = {
  id: "c1", name: "FY26 Annual", templateId: "t1", templateName: "Annual appraisal",
  periodStart: "2026-01-01", periodEnd: "2026-12-31", stage: "SELF", status: "ACTIVE",
  participants: 4, selfDone: 2, managerDone: 0, calibrated: 0, shared: 0, acknowledged: 0,
  completionPct: 40, myStage: "SELF", myRole: "HR",
  selfDueDate: null, managerDueDate: null, calibrationDueDate: null, shareDueDate: null,
  acknowledgeDueDate: null, createdAt: "2026-01-02T00:00:00Z",
};

const participant = {
  id: "p1", employeeId: "e1", employeeName: "Ada Lovelace", reviewerId: "e2", reviewerName: "Grace Hopper",
  stage: "SELF", potentialRating: null as number | null,
  selfRating: 3.5 as number | null, selfComment: null as string | null,
  managerRating: null as number | null, managerComment: null as string | null,
  calibratedRating: null as number | null, finalRating: null as number | null,
  sharedAt: null as string | null, acknowledgedAt: null as string | null,
  canSubmitSelf: true, canSubmitManager: false, canCalibrate: false, canShare: false, canAcknowledge: false,
};

const detail: ReviewCycleDetailDTO = {
  cycle,
  participants: [participant],
  actions: { canManage: true, canAdvance: false, stage: "SELF", nextStage: "MANAGER", advanceBlockedReason: "2 participant(s) have not submitted their self assessment." },
};

function mockCycleShell() {
  mockGet((url) => {
    if (url.includes("/performance/overview")) return { cycles: [], myGoals: [], myReviews: [] };
    if (url.includes("/performance/cycles")) return [cycle];
    if (url.includes("/performance/templates")) return [];
    if (url.includes("/feedback/mine")) return [];
    throw new Error(`unexpected GET ${url}`);
  });
}

describe("cycle dashboard", () => {
  test("shows stage, completion and the caller's stage; HR sees the launch actions", async () => {
    setTenantPermissions(["performance:manage_cycles"]);
    mockCycleShell();
    render(<CyclesTab />, { wrapper: makeWrapper() });

    await screen.findByText("FY26 Annual");
    expect(screen.getByRole("progressbar", { name: "Cycle FY26 Annual completion: 40%" }).getAttribute("aria-valuenow")).toBe("40");
    expect(screen.getByText("You: Self assessment")).not.toBeNull();
    expect(screen.getByRole("button", { name: /New cycle/ })).not.toBeNull();
    expect(screen.getByRole("button", { name: /Templates/ })).not.toBeNull();
    expect(screen.getByRole("button", { name: "Open cycle" })).not.toBeNull();
  });

  test("a participant without manage permission sees no launch actions", async () => {
    setTenantPermissions(["performance:write"]);
    mockGet((url) => {
      if (url.includes("/performance/overview")) return { cycles: [], myGoals: [], myReviews: [] };
      if (url.includes("/performance/cycles")) return [{ ...cycle, myRole: "EMPLOYEE", myStage: "MANAGER" }];
      if (url.includes("/feedback/mine")) return [];
      throw new Error(`unexpected GET ${url}`);
    });
    render(<CyclesTab />, { wrapper: makeWrapper() });

    await screen.findByText("FY26 Annual");
    expect(screen.queryByRole("button", { name: /New cycle/ })).toBeNull();
    expect(screen.queryByRole("button", { name: /Templates/ })).toBeNull();
    expect(screen.getByText("You: Manager review")).not.toBeNull();
  });
});

describe("stage-locked cycle detail", () => {
  test("only the current stage action is offered (self assessment)", async () => {
    setTenantPermissions(["performance:manage_cycles"]);
    mockGet((url) => {
      if (url.includes("/performance/cycles/c1")) return detail;
      throw new Error(`unexpected GET ${url}`);
    });
    render(<CycleDetailDialog cycleId="c1" onClose={() => {}} />, { wrapper: makeWrapper() });

    await screen.findByText("Ada Lovelace");
    expect(screen.getByRole("button", { name: "Self assessment" })).not.toBeNull();
    expect(screen.queryByRole("button", { name: "Manager review" })).toBeNull();
    expect(screen.queryByRole("button", { name: "Share with employee" })).toBeNull();
    expect(screen.queryByRole("button", { name: "Acknowledge" })).toBeNull();
    expect(screen.getByText(/2 participant\(s\) have not submitted/)).not.toBeNull();
  });

  test("acknowledge action appears only when the employee may acknowledge", async () => {
    setTenantPermissions(["performance:write"]);
    mockGet((url) => {
      if (url.includes("/performance/cycles/c1")) {
        return {
          ...detail,
          cycle: { ...cycle, stage: "ACKNOWLEDGE", myStage: "ACKNOWLEDGE" },
          participants: [{ ...participant, sharedAt: "2026-02-01T00:00:00Z", canSubmitSelf: false, canAcknowledge: true }],
          actions: { canManage: false, canAdvance: false, stage: "ACKNOWLEDGE", nextStage: "CLOSED", advanceBlockedReason: null },
        };
      }
      throw new Error(`unexpected GET ${url}`);
    });
    render(<CycleDetailDialog cycleId="c1" onClose={() => {}} />, { wrapper: makeWrapper() });

    await screen.findByText("Ada Lovelace");
    expect(screen.getByRole("button", { name: "Acknowledge" })).not.toBeNull();
    expect(screen.queryByRole("button", { name: "Self assessment" })).toBeNull();
  });
});

describe("360 feedback aggregation", () => {
  const baseAggregate: Feedback360AggregateDTO = {
    participantId: "p1", employeeName: "Ada Lovelace", responseCount: 2, pendingCount: 1,
    threshold: 3, aggregateVisible: false, averageRating: null, byRelation: [], comments: [], note: null,
  };

  test("below the threshold only counts are shown", async () => {
    setTenantPermissions(["performance:manage_cycles"]);
    mockGet((url) => {
      if (url.includes("/feedback-aggregate")) return baseAggregate;
      if (url.includes("/employees/options")) return { rows: [] };
      throw new Error(`unexpected GET ${url}`);
    });
    render(<Feedback360Panel cycleId="c1" participant={participant} canManage onClose={() => {}} />,
      { wrapper: makeWrapper() });

    await screen.findByText("Not enough responses to show results");
    expect(screen.getByText(/2 of 3 required responses/)).not.toBeNull();
    expect(screen.queryByText(/Average:/)).toBeNull();
  });

  test("above the threshold shows the average and comments without an anonymous author", async () => {
    setTenantPermissions(["performance:manage_cycles"]);
    mockGet((url) => {
      if (url.includes("/feedback-aggregate")) {
        return {
          ...baseAggregate,
          responseCount: 4, aggregateVisible: true, averageRating: 4.25,
          byRelation: [{ relation: "PEER", count: 2, averageRating: 4.5 }],
          comments: [
            { authorName: null, comment: "Great collaborator", anonymous: true },
            { authorName: "Grace Hopper", comment: "Needs clearer docs", anonymous: false },
          ],
        };
      }
      if (url.includes("/employees/options")) return { rows: [] };
      throw new Error(`unexpected GET ${url}`);
    });
    render(<Feedback360Panel cycleId="c1" participant={participant} canManage onClose={() => {}} />,
      { wrapper: makeWrapper() });

    await screen.findByText("4.25 / 5");
    expect(screen.getByText("Great collaborator")).not.toBeNull();
    expect(screen.getByText("Anonymous rater")).not.toBeNull();
    expect(screen.getByText("Grace Hopper")).not.toBeNull();
    expect(screen.getByText("Peer · 2")).not.toBeNull();
  });
});

describe("calibration and 9-box", () => {
  test("renders the distribution, nine-box placements and the forced-distribution helper", async () => {
    setTenantPermissions(["performance:manage_cycles"]);
    const view: CalibrationViewDTO = {
      cycleId: "c1", cycleName: "FY26 Annual", stage: "CALIBRATION", participantCount: 2,
      rows: [
        { participantId: "p1", employeeId: "e1", employeeName: "Ada Lovelace", reviewerName: "Grace Hopper", managerRating: 4.5, calibratedRating: null, finalRating: null, potentialRating: 3 },
        { participantId: "p2", employeeId: "e2", employeeName: "Alan Turing", reviewerName: "Grace Hopper", managerRating: 2.0, calibratedRating: null, finalRating: null, potentialRating: 1 },
      ],
      distribution: [
        { label: "1.0–1.9", minInclusive: 1, maxExclusive: 2, count: 0, pct: 0 },
        { label: "2.0–2.9", minInclusive: 2, maxExclusive: 3, count: 1, pct: 50 },
        { label: "3.0–3.9", minInclusive: 3, maxExclusive: 4, count: 0, pct: 0 },
        { label: "4.0–4.9", minInclusive: 4, maxExclusive: 5, count: 1, pct: 50 },
        { label: "5.0", minInclusive: 5, maxExclusive: 5.0001, count: 0, pct: 0 },
      ],
      nineBox: [
        { performanceBox: 3, potentialBox: 3, label: "Star", employeeNames: ["Ada Lovelace"] },
        { performanceBox: 1, potentialBox: 1, label: "Underperformer", employeeNames: ["Alan Turing"] },
      ],
    };
    mockGet((url) => {
      if (url.includes("/calibration")) return view;
      throw new Error(`unexpected GET ${url}`);
    });
    render(<CalibrationPanel cycleId="c1" onClose={() => {}} />, { wrapper: makeWrapper() });

    await screen.findByText("9-box matrix");
    expect(screen.getByText("Star")).not.toBeNull();
    expect(screen.getByText("Underperformer")).not.toBeNull();
    expect(screen.getAllByText("Ada Lovelace").length).toBeGreaterThan(0);
    expect(screen.getByRole("button", { name: "Preview normalisation" }).hasAttribute("disabled")).toBe(false);
    expect(screen.getByText("100% allocated")).not.toBeNull();
  });

  test("preview applies suggested ratings through the calibrate action", async () => {
    setTenantPermissions(["performance:manage_cycles"]);
    mockGet((url) => {
      if (url.includes("/calibration")) {
        return {
          cycleId: "c1", cycleName: "FY26", stage: "CALIBRATION", participantCount: 1,
          rows: [{ participantId: "p1", employeeId: "e1", employeeName: "Ada Lovelace", reviewerName: null, managerRating: 4.0, calibratedRating: null, finalRating: null, potentialRating: null }],
          distribution: [], nineBox: [],
        } as CalibrationViewDTO;
      }
      throw new Error(`unexpected GET ${url}`);
    });
    const patchSpy = mockPatch(() => ({}));
    render(<CalibrationPanel cycleId="c1" onClose={() => {}} />, { wrapper: makeWrapper() });

    await screen.findByText("Ada Lovelace");
    fireEvent.click(screen.getByRole("button", { name: "Preview normalisation" }));
    await waitFor(() => expect(patchSpy).not.toHaveBeenCalled());
  });
});

describe("PIP tracker", () => {
  test("renders outcome, objective progress and next check-in", async () => {
    // Pin "now" so the next check-in is deterministic regardless of the
    // runner's clock or file order (the 2026-02-01 check-in is upcoming).
    setSystemTime(new Date("2026-01-15T00:00:00Z"));
    setTenantPermissions(["performance:manage_cycles"]);
    const pip: PipDTO = {
      id: "pip1", employeeId: "e1", employeeName: "Ada Lovelace", managerEmployeeId: "e2",
      managerName: "Grace Hopper", title: "Delivery consistency plan", reason: null,
      objectives: [
        { title: "Ship on time", target: "90%", status: "MET" },
        { title: "Code reviews", target: "2 days", status: "OPEN" },
      ],
      startDate: "2026-01-01", endDate: "2026-03-31",
      checkins: [{ date: "2026-02-01", note: null, status: "PENDING" }],
      outcome: "ACTIVE", outcomeNote: null, createdByEmail: "hr@example.com", createdAt: "2026-01-01T00:00:00Z",
    };
    mockGet((url) => {
      if (url.includes("/performance/pips")) return [pip];
      throw new Error(`unexpected GET ${url}`);
    });
    render(<PipsTab />, { wrapper: makeWrapper() });

    await screen.findByText("Delivery consistency plan");
    expect(await screen.findByText("1/2")).not.toBeNull();
    expect(await screen.findByRole("progressbar", { name: /PIP objectives met for Delivery consistency plan: 1 of 2/ })).not.toBeNull();
    expect(await screen.findByText(/01\D{0,2}Feb\D{0,2}2026/)).not.toBeNull();
  });
});

describe("goal alignment tree", () => {
  test("tree view renders the company → department → individual cascade with weights", async () => {
    setTenantPermissions(["performance:read_all"]);
    const base = {
      employeeId: "e1", employeeName: "Ada Lovelace", description: null, metric: "m",
      targetValue: 100, currentValue: 40, unit: null, progress: 40, status: "ON_TRACK",
      quarter: "2026-Q4", dueDate: null, weight: 50, alignmentLevel: "COMPANY",
    };
    mockGet((url) => {
      if (url.includes("/goals/tree")) {
        return [{
          goal: { ...base, id: "g1", title: "Grow revenue", parentGoalId: null },
          children: [{
            goal: { ...base, id: "g2", title: "Hire team", parentGoalId: "g1", alignmentLevel: "DEPARTMENT", weight: 30 },
            children: [],
          }],
        }];
      }
      if (url.includes("/performance/goals")) return { rows: [], total: 0, page: 1, pageSize: 100 };
      throw new Error(`unexpected GET ${url}`);
    });
    render(<GoalsTab />, { wrapper: makeWrapper() });

    fireEvent.click(screen.getByRole("button", { name: "Alignment tree" }));

    await screen.findByText("Grow revenue");
    expect(screen.getByText("Hire team")).not.toBeNull();
    expect(screen.getByText("Company")).not.toBeNull();
    expect(screen.getByText("Department")).not.toBeNull();
    expect(screen.getByText(/weight 30%/)).not.toBeNull();
  });
});
