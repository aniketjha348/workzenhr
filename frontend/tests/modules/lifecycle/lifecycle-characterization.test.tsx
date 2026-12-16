import { afterEach, describe, expect, spyOn, test } from "bun:test";
import { render, screen, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import type { ReactNode } from "react";

import { api } from "@/shared/middleware/client-api.client";
import { useSessionStore } from "@/modules/auth/services/session-store.client";
import type { MePayload } from "@/modules/auth/types";
import { SetupChecklist } from "@/modules/lifecycle/ui/SetupChecklist";
import { ExitCard } from "@/modules/lifecycle/ui/ExitCard";
import { TemplateFormDialog } from "@/modules/lifecycle/ui/TemplateFormDialog";
import { ExitFlowFormDialog } from "@/modules/lifecycle/ui/ExitFlowFormDialog";
import { AddTaskDialog } from "@/modules/lifecycle/ui/AddTaskDialog";
import { InitiateExitDialog } from "@/modules/lifecycle/ui/InitiateExitDialog";
import { OnboardingTab } from "@/modules/lifecycle/ui/OnboardingTab";
import { SettlementPreviewDialog } from "@/modules/lifecycle/ui/SettlementPreviewDialog";
import { ExitsTab } from "@/modules/lifecycle/ui/ExitsTab";
import { ProbationTab } from "@/modules/lifecycle/ui/ProbationTab";
import { TemplatesTab } from "@/modules/lifecycle/ui/TemplatesTab";
import { PreboardingSubmitDialog } from "@/modules/lifecycle/ui/PreboardingSubmitDialog";
import { PreboardingDetailDialog } from "@/modules/lifecycle/ui/PreboardingDetailDialog";
import DashboardPage from "@/modules/reports/ui/DashboardPage";
import type { ExitRecordDTO, ProbationDTO } from "@/modules/lifecycle/types";
import type { FieldReviewDto, PreboardingDto } from "@/modules/lifecycle/ui/lifecycle-v14-types";

// Task F (Lifecycle) characterization — P14 audit-and-fix. Written RED first.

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

function setTenantSession({ role = "OWNER", permissions }: { role?: string; permissions: string[] }) {
  const me: MePayload = {
    userType: "tenant",
    platform: null,
    tenant: {
      userType: "tenant",
      user: {
        id: "u1",
        name: "Olivia Owner",
        email: "owner@example.com",
        role,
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
        features: {},
        maintenance: null,
      },
      permissions,
      planModules: [],
    },
  };
  useSessionStore.setState({ me, status: "ready" });
}

const exitRecord: ExitRecordDTO = {
  id: "x1",
  employeeId: "e9",
  employeeName: "Erin Exit",
  employeeCode: "E009",
  designationTitle: null,
  departmentName: null,
  joiningDate: "2024-01-01",
  type: "RESIGNATION",
  reason: "New opportunity",
  noticeDate: "2026-11-01",
  lastWorkingDate: "2026-12-01",
  status: "IN_PROGRESS",
  settlement: null,
  initiatedBy: "hr@example.com",
  initiatedAt: "2026-11-01T00:00:00Z",
  settledAt: null,
  settledBy: null,
  notes: null,
  taskCounts: { total: 4, done: 1 },
};

const probationRow: ProbationDTO = {
  employeeId: "e2",
  employeeName: "Paul Probation",
  employeeCode: "E002",
  designationTitle: "Engineer",
  departmentName: "Engineering",
  joiningDate: "2026-10-01",
  probationMonths: 6,
  probationEndDate: "2027-04-01",
  daysRemaining: 120,
  confirmed: false,
};

const fieldReview: FieldReviewDto = {
  id: "fr1",
  preboardingId: "pb1",
  fieldName: "email",
  comment: "Wrong domain",
  status: "OPEN",
  candidateResponse: null,
  resolutionNote: null,
  raisedBy: "hr@example.com",
  raisedAt: "2026-11-20T00:00:00Z",
  resolvedBy: null,
  resolvedAt: null,
  createdAt: "2026-11-20T00:00:00Z",
  updatedAt: null,
};

const submittedRecord: PreboardingDto = {
  id: "pb1",
  candidateRef: null,
  firstName: "Sam",
  lastName: "Candidate",
  email: "sam@example.com",
  phone: null,
  dateOfBirth: null,
  gender: null,
  address: null,
  city: null,
  state: null,
  country: null,
  pincode: null,
  emergencyContactName: null,
  emergencyContactPhone: null,
  departmentId: null,
  designationId: null,
  locationId: null,
  employmentType: null,
  joiningDate: "2027-01-04",
  salaryMonthly: null,
  bankName: null,
  bankAccountLast4: null,
  ifscCode: null,
  panLast4: null,
  bgvStatus: null,
  status: "SUBMITTED",
  hrPartner: null,
  linkedEmployeeId: null,
  inviteExpiresAt: "2026-12-20T00:00:00Z",
  submittedAt: "2026-11-15T00:00:00Z",
  verifiedAt: null,
  verifiedBy: null,
  convertedAt: null,
  openReviewCount: 0,
  createdAt: "2026-11-10T00:00:00Z",
  updatedAt: null,
};

describe("L-03 (Medium) — Switch accessible names", () => {
  test("TemplateFormDialog switches carry explicit aria-labels", () => {
    render(<TemplateFormDialog open onOpenChange={() => {}} template={null} loading={false} onSave={() => {}} />);
    const active = screen.getByRole("switch", { name: "Active" });
    expect(active.getAttribute("aria-label")).toBe("Active");
    const mandatory = screen.getByRole("switch", { name: "Mandatory" });
    expect(mandatory.getAttribute("aria-label")).toBe("Mandatory");
  });

  test("ExitFlowFormDialog Active switch carries an explicit aria-label", () => {
    render(<ExitFlowFormDialog flow={null} open onOpenChange={() => {}} loading={false} onSubmit={() => {}} />);
    const active = screen.getByRole("switch", { name: "Active" });
    expect(active.getAttribute("aria-label")).toBe("Active");
  });
});

describe("L-01/L-02/L-04 — progress bars named, checklist Go buttons named", () => {
  test("SetupChecklist bar exposes values and label; Go buttons name their destination", () => {
    render(
      <SetupChecklist
        items={[
          { key: "profile", label: "Complete your profile", done: true, hint: "" },
          { key: "employees", label: "Add your first employee", done: false, hint: "Invite your team" },
        ]}
        onDismiss={() => {}}
      />,
    );
    const bar = screen.getByRole("progressbar");
    expect(bar.getAttribute("aria-valuenow")).toBe("50");
    expect(bar.getAttribute("aria-valuemin")).toBe("0");
    expect(bar.getAttribute("aria-valuemax")).toBe("100");
    expect(bar.getAttribute("aria-label")).toMatch(/setup/i);
    expect(screen.getByRole("button", { name: "Go to Add your first employee" })).not.toBeNull();
  });

  test("ExitCard checklist bar exposes values and label", () => {
    render(<ExitCard exit={exitRecord} onPreview={() => {}} onSettle={() => {}} onCancel={() => {}} />);
    const bar = screen.getByRole("progressbar");
    expect(bar.getAttribute("aria-valuenow")).toBe("25");
    expect(bar.getAttribute("aria-valuemin")).toBe("0");
    expect(bar.getAttribute("aria-valuemax")).toBe("100");
    expect(bar.getAttribute("aria-label")).toMatch(/checklist/i);
  });
});

describe("L-05 — employee-options errors get InlineErrorMessage with retry", () => {
  test("AddTaskDialog: directory error shows alert + Try again", async () => {
    silenceConsoleError();
    mockGet(() => {
      throw new Error("Directory boom");
    });
    render(<AddTaskDialog open onOpenChange={() => {}} loading={false} onSubmit={() => {}} />, { wrapper: makeWrapper() });
    expect(await screen.findByText("Directory boom")).not.toBeNull();
    expect(screen.getByRole("alert")).not.toBeNull();
    expect(screen.getByRole("button", { name: "Try again" })).not.toBeNull();
  });

  test("InitiateExitDialog: directory error shows alert + Try again", async () => {
    silenceConsoleError();
    mockGet(() => {
      throw new Error("Directory boom");
    });
    render(<InitiateExitDialog open onOpenChange={() => {}} loading={false} onSubmit={() => {}} />, { wrapper: makeWrapper() });
    expect(await screen.findByText("Directory boom")).not.toBeNull();
    expect(screen.getByRole("button", { name: "Try again" })).not.toBeNull();
  });
});

describe("L-06 — OnboardingTab employee filter loading/error states", () => {
  function mockTasks() {
    return (url: string) => {
      if (url.includes("/lifecycle/tasks")) return { rows: [], total: 0 };
      throw new Error(`unexpected GET ${url}`);
    };
  }

  test("loading: employee filter shows 'Loading employees…' placeholder hint", async () => {
    const tasks = mockTasks();
    mockGet((url) => {
      if (url.includes("/employees/options")) return new Promise(() => {});
      return tasks(url);
    });
    render(<OnboardingTab />, { wrapper: makeWrapper() });
    expect(await screen.findByText(/Loading employees…/)).not.toBeNull();
  });

  test("error: employee-options failure surfaces an alert with retry instead of silent empty options", async () => {
    silenceConsoleError();
    const tasks = mockTasks();
    mockGet((url) => {
      if (url.includes("/employees/options")) throw new Error("Directory boom");
      return tasks(url);
    });
    render(<OnboardingTab />, { wrapper: makeWrapper() });
    expect(await screen.findByText("Directory boom")).not.toBeNull();
    expect(screen.getByRole("alert")).not.toBeNull();
  });
});

describe("L-07 — Dashboard host surfaces onboarding-query loading/error", () => {
  test("onboarding query error renders an error surface; dashboard itself still renders", async () => {
    silenceConsoleError();
    setTenantSession({ role: "OWNER", permissions: ["employees:read"] });
    mockGet((url) => {
      if (url.includes("/tenant/onboarding")) throw new Error("Onboarding boom");
      if (url.includes("/tenant/overview")) return new Promise(() => {});
      throw new Error(`unexpected GET ${url}`);
    });
    render(<DashboardPage />, { wrapper: makeWrapper() });
    expect(await screen.findByText("Onboarding boom")).not.toBeNull();
    expect(screen.getByRole("alert")).not.toBeNull();
    expect(screen.getByText(/Hello, Olivia/)).not.toBeNull();
  });
});

describe("L-08 — SettlementPreviewDialog says when there are no checklist tasks", () => {
  test("empty task list renders 'No checklist tasks' copy", async () => {
    mockGet((url) => {
      if (url.includes("/lifecycle/exits/"))
        return {
          exit: exitRecord,
          tasks: [],
          preview: {
            salaryBase: 100,
            earnedTillLwd: 100,
            encashedDays: 0,
            unreturnedAssetCount: 0,
            otherCredits: 0,
            recoveries: 0,
            statutoryDeductions: 0,
            netPayable: 100,
          },
        };
      throw new Error(`unexpected GET ${url}`);
    });
    render(<SettlementPreviewDialog exit={exitRecord} open onOpenChange={() => {}} onSettle={() => {}} />, { wrapper: makeWrapper() });
    expect(await screen.findByText(/No checklist tasks/)).not.toBeNull();
  });
});

describe("L-09 — error states are scoped to the failing view", () => {
  test("ExitsTab: exits query error still renders ExitFlowsSection", async () => {
    silenceConsoleError();
    mockGet((url) => {
      if (url.includes("exit-flows")) return { rows: [] };
      if (url.includes("/lifecycle/exits")) throw new Error("Exits boom");
      throw new Error(`unexpected GET ${url}`);
    });
    render(<ExitsTab />, { wrapper: makeWrapper() });
    expect(await screen.findByText("Exits boom")).not.toBeNull();
    expect(await screen.findByRole("heading", { name: "Exit flow configs" })).not.toBeNull();
  });

  test("TemplatesTab: error still shows intro and Add template action", async () => {
    silenceConsoleError();
    mockGet(() => {
      throw new Error("Templates boom");
    });
    render(<TemplatesTab />, { wrapper: makeWrapper() });
    expect(await screen.findByText("Templates boom")).not.toBeNull();
    expect(screen.getByRole("button", { name: /Add template/ })).not.toBeNull();
    expect(screen.getByText(/Templates generate checklist tasks/)).not.toBeNull();
  });

  test("ProbationTab: error still shows the intro copy", async () => {
    silenceConsoleError();
    mockGet(() => {
      throw new Error("Probation boom");
    });
    render(<ProbationTab />, { wrapper: makeWrapper() });
    expect(await screen.findByText("Probation boom")).not.toBeNull();
    expect(screen.getByText(/Employees yet to be confirmed/)).not.toBeNull();
  });
});

describe("L-10 + L-13 — corrected-field checkbox chip target and focus ring", () => {
  test("chip label is min-h-11 and carries a has-[:focus-visible] ring", () => {
    render(
      <PreboardingSubmitDialog record={null} openReviews={[fieldReview]} open onOpenChange={() => {}} loading={false} onSubmit={() => {}} />,
    );
    const box = screen.getByRole("checkbox");
    const chip = box.closest("label");
    expect(chip?.className).toContain("min-h-11");
    expect(chip?.className).toContain("has-[:focus-visible]:ring");
  });
});

describe("L-11 — ExitFlowFormDialog step rows stack below sm", () => {
  test("step grid is grid-cols-1 below sm, keeping the sm multi-column layout", () => {
    const { container } = render(<ExitFlowFormDialog flow={null} open onOpenChange={() => {}} loading={false} onSubmit={() => {}} />);
    // Radix Dialog portals content to document.body, outside `container`.
    const title = container.ownerDocument.querySelector("#step-title-0");
    const grid = title?.closest(".grid");
    expect(grid?.className).toContain("grid-cols-1");
    expect(grid?.className).toContain("sm:grid-cols-[1fr_130px_100px_90px_auto]");
  });
});

describe("L-15 — preboarding timeline is a list with aria-current on the current step", () => {
  test("submitted record: <ol> present and 'Submitted' carries aria-current=step", async () => {
    mockGet((url) => {
      if (url.includes("/lifecycle/preboarding/")) return { record: submittedRecord, reviews: [] };
      throw new Error(`unexpected GET ${url}`);
    });
    const { container } = render(
      <PreboardingDetailDialog record={submittedRecord} open onOpenChange={() => {}} onIssuedInvite={() => {}} />,
      { wrapper: makeWrapper() },
    );
    // Radix Dialog portals content to document.body, outside `container`.
    await waitFor(() =>
      expect(container.ownerDocument.querySelector('[aria-current="step"]')?.textContent).toContain("Submitted"),
    );
    expect(screen.getByRole("list")).not.toBeNull();
  });
});

describe("L-14 — client-loaded tables expose E12 export (ProbationTab probe)", () => {
  test("ProbationTab renders an Export button over its complete client rows", async () => {
    mockGet((url) => {
      if (url.includes("/lifecycle/probation")) return { rows: [probationRow] };
      throw new Error(`unexpected GET ${url}`);
    });
    render(<ProbationTab />, { wrapper: makeWrapper() });
    await screen.findByText("Paul Probation");
    expect(screen.getByRole("button", { name: /Export/ })).not.toBeNull();
  });
});
