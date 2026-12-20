"use client";

// Payroll page — feature-gated module. Payroll readers (payroll:read_all)
// get runs, structures, rules and the org-wide payslip view; everyone else
// sees only their own payslips.
//
// The 14 payroll destinations are grouped into four top-level areas
// (Process / Setup / Compliance & finance / More) with a secondary tab row
// inside each area. URLs remain ?tab=<leaf> so every legacy deep link
// resolves to the same content; the active area is derived from the leaf.

import { Banknote } from "lucide-react";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions, useTenantSession } from "@/modules/auth/services/session-store.client";
import { PageHeader } from "@/components/shared/PageHeader";
import { RestrictedState } from "@/components/shared/RestrictedState";
import { useUrlString } from "@/shared/utils/use-url-state.client";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs";
import { RunsTab } from "./PayrollRuns";
import { PayslipsTab } from "./PayslipHistory";
import { StructuresTab } from "./SalaryStructures";
import { TemplatesTab } from "./SalaryTemplatesTab";
import { ComponentsTab } from "./SalaryComponentsTab";
import { RulesTab } from "./PayrollRules";
import { TdsTab } from "./PayrollTds";
import { TaxProfilesTab } from "./EmployeeTaxProfiles";
import { LoansTab } from "./LoansTab";
import { TaxCertificatesTab } from "./TaxCertificatesTab";
import { PayGroupsTab } from "./PayGroupsTab";
import { ContractorsTab } from "./ContractorsTab";
import { FbpTab } from "./FbpTab";
import { GlConfigTab } from "./GlConfigTab";

export const PAYROLL_TABS = [
  "runs",
  "mine",
  "all",
  "structures",
  "templates",
  "components",
  "rules",
  "tds",
  "tax",
  "certificates",
  "loans",
  "groups",
  "contractors",
  "fbp",
  "gl-config",
] as const;
export type PayrollTab = (typeof PAYROLL_TABS)[number];

export const PAYROLL_TAB_LABELS: Record<PayrollTab, string> = {
  runs: "Runs",
  mine: "My payslips",
  all: "All payslips",
  structures: "Structures",
  templates: "Salary templates",
  components: "Components",
  rules: "Rules",
  tds: "TDS",
  tax: "Tax profiles",
  certificates: "TDS certificates",
  loans: "Loans",
  groups: "Pay groups",
  contractors: "Contractors",
  fbp: "FBP plans",
  "gl-config": "GL config",
};

export const PAYROLL_GROUPS = [
  { id: "process", label: "Process", tabs: ["runs", "mine", "all"] },
  { id: "setup", label: "Setup", tabs: ["structures", "templates", "components", "rules", "groups", "fbp"] },
  { id: "compliance", label: "Compliance & finance", tabs: ["tds", "tax", "certificates", "gl-config"] },
  { id: "more", label: "More", tabs: ["loans", "contractors"] },
] as const satisfies readonly {
  id: string;
  label: string;
  tabs: readonly PayrollTab[];
}[];

export type PayrollGroupId = (typeof PAYROLL_GROUPS)[number]["id"];

/** Resolve any ?tab value (including legacy/deep links) to its area. */
export function payrollGroupForTab(value: string | undefined): (typeof PAYROLL_GROUPS)[number] {
  const tab = (PAYROLL_TABS as readonly string[]).includes(value ?? "") ? (value as PayrollTab) : "runs";
  return PAYROLL_GROUPS.find((group) => (group.tabs as readonly string[]).includes(tab)) ?? PAYROLL_GROUPS[0];
}

function payrollTabPanel(tab: PayrollTab) {
  switch (tab) {
    case "runs":
      // Keep the runs tab mounted so in-progress payroll actions survive tab
      // hops, matching the previous single-tablist behavior.
      return (
        <TabsContent key={tab} value={tab} forceMount className="mt-4 data-[state=inactive]:hidden">
          <RunsTab />
        </TabsContent>
      );
    case "mine":
      return (
        <TabsContent key={tab} value={tab} className="mt-4">
          <PayslipsTab scope="mine" />
        </TabsContent>
      );
    case "all":
      return (
        <TabsContent key={tab} value={tab} className="mt-4">
          <PayslipsTab scope="all" />
        </TabsContent>
      );
    case "structures":
      return (
        <TabsContent key={tab} value={tab} className="mt-4">
          <StructuresTab />
        </TabsContent>
      );
    case "templates":
      return (
        <TabsContent key={tab} value={tab} className="mt-4">
          <TemplatesTab />
        </TabsContent>
      );
    case "components":
      return (
        <TabsContent key={tab} value={tab} className="mt-4">
          <ComponentsTab />
        </TabsContent>
      );
    case "rules":
      return (
        <TabsContent key={tab} value={tab} className="mt-4">
          <RulesTab />
        </TabsContent>
      );
    case "tds":
      return (
        <TabsContent key={tab} value={tab} className="mt-4">
          <TdsTab />
        </TabsContent>
      );
    case "tax":
      return (
        <TabsContent key={tab} value={tab} className="mt-4">
          <TaxProfilesTab />
        </TabsContent>
      );
    case "certificates":
      return (
        <TabsContent key={tab} value={tab} className="mt-4">
          <TaxCertificatesTab />
        </TabsContent>
      );
    case "loans":
      return (
        <TabsContent key={tab} value={tab} className="mt-4">
          <LoansTab />
        </TabsContent>
      );
    case "groups":
      return (
        <TabsContent key={tab} value={tab} className="mt-4">
          <PayGroupsTab />
        </TabsContent>
      );
    case "contractors":
      return (
        <TabsContent key={tab} value={tab} className="mt-4">
          <ContractorsTab />
        </TabsContent>
      );
    case "fbp":
      return (
        <TabsContent key={tab} value={tab} className="mt-4">
          <FbpTab />
        </TabsContent>
      );
    case "gl-config":
      return (
        <TabsContent key={tab} value={tab} className="mt-4">
          <GlConfigTab />
        </TabsContent>
      );
  }
}

export default function PayrollPage() {
  const permissions = usePermissions();
  const session = useTenantSession();
  // URL Batch 3: main Radix tabs now controlled via ?tab= ("runs" stripped,
  // garbage narrowed to "runs" WITHOUT write-back). Readers without
  // payroll:read_all never see the Tabs — a seeded param is retained
  // harmlessly. Hook before the early returns keeps hook order stable.
  const [tabParam, setTabParam] = useUrlString("tab", "runs");
  const tab: PayrollTab = (PAYROLL_TABS as readonly string[]).includes(tabParam)
    ? (tabParam as PayrollTab)
    : "runs";
  const activeGroup = payrollGroupForTab(tab);

  const planModules = session?.planModules ?? [];
  const featureDisabled = session?.tenant.features.payroll === false;
  const planDisabled = Boolean(session) && !planModules.includes("payroll");
  if (featureDisabled || planDisabled) {
    return (
      <>
        <PageHeader icon={Banknote} animate title="Payroll" description="Runs, payslips, structures and statutory rules." />
        <RestrictedState
          what={
            featureDisabled
              ? "the payroll module (disabled for this workspace)"
              : "the payroll module (not included in your current plan)"
          }
        />
      </>
    );
  }

  const readAll = hasPerm(permissions, "payroll:read_all");

  if (!readAll) {
    return (
      <>
        <PageHeader
          icon={Banknote}
          animate
          title="Payroll"
          description="Your payslips for every processed period."
        />
        <PayslipsTab scope="mine" />
      </>
    );
  }

  return (
    <>
      <PageHeader
        icon={Banknote}
        animate
        title="Payroll"
        description="Runs, payslips, salary structures and statutory rule versions."
      />
      <Tabs
        value={activeGroup.id}
        onValueChange={(nextGroupId) => {
          const group = PAYROLL_GROUPS.find((g) => g.id === nextGroupId);
          if (!group) return;
          // Switching areas lands on the first tab of the new area; selecting
          // the already-active area is a no-op that keeps the current leaf.
          if (!(group.tabs as readonly string[]).includes(tab)) setTabParam(group.tabs[0]);
        }}
      >
        <TabsList
          aria-label="Payroll areas"
          className="grid h-auto w-full grid-cols-2 gap-1 sm:inline-flex sm:w-auto sm:flex-nowrap"
        >
          {PAYROLL_GROUPS.map((group) => (
            <TabsTrigger key={group.id} value={group.id} className="w-full sm:w-auto">
              {group.label}
            </TabsTrigger>
          ))}
        </TabsList>
        {PAYROLL_GROUPS.map((group) => (
          <TabsContent key={group.id} value={group.id} className="mt-4">
            <Tabs value={tab} onValueChange={(value) => setTabParam(value)}>
              <TabsList
                aria-label={`${group.label} payroll tabs`}
                className="h-auto w-full flex-nowrap justify-start gap-1 overflow-x-auto"
              >
                {group.tabs.map((groupTab) => (
                  <TabsTrigger key={groupTab} value={groupTab} className="shrink-0">
                    {PAYROLL_TAB_LABELS[groupTab]}
                  </TabsTrigger>
                ))}
              </TabsList>
              {group.tabs.map((groupTab) => payrollTabPanel(groupTab))}
            </Tabs>
          </TabsContent>
        ))}
      </Tabs>
    </>
  );
}
