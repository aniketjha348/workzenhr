"use client";

// Payroll page — feature-gated module. Payroll readers (payroll:read_all)
// get runs, structures, rules and the org-wide payslip view; everyone else
// sees only their own payslips.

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
import { RulesTab } from "./PayrollRules";
import { TdsTab } from "./PayrollTds";
import { TaxProfilesTab } from "./EmployeeTaxProfiles";
import { LoansTab } from "./LoansTab";
import { TaxCertificatesTab } from "./TaxCertificatesTab";
import { PayGroupsTab } from "./PayGroupsTab";
import { ContractorsTab } from "./ContractorsTab";
import { FbpTab } from "./FbpTab";
import { GlConfigTab } from "./GlConfigTab";

const PAYROLL_TABS = ["runs", "mine", "all", "structures", "templates", "rules", "tds", "tax", "certificates", "loans", "groups", "contractors", "fbp", "gl-config"] as const;

export default function PayrollPage() {
  const permissions = usePermissions();
  const session = useTenantSession();
  // URL Batch 3: main Radix tabs now controlled via ?tab= ("runs" stripped,
  // garbage narrowed to "runs" WITHOUT write-back). Readers without
  // payroll:read_all never see the Tabs — a seeded param is retained
  // harmlessly. Hook before the early returns keeps hook order stable.
  const [tabParam, setTabParam] = useUrlString("tab", "runs");
  const tab = (PAYROLL_TABS as readonly string[]).includes(tabParam) ? tabParam : "runs";

  if (session?.tenant.features.payroll === false) {
    return (
      <>
        <PageHeader title="Payroll" description="Runs, payslips, structures and statutory rules." />
        <RestrictedState what="the payroll module (disabled for this workspace)" />
      </>
    );
  }

  const readAll = hasPerm(permissions, "payroll:read_all");

  if (!readAll) {
    return (
      <>
        <PageHeader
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
        title="Payroll"
        description="Runs, payslips, salary structures and statutory rule versions."
      />
      <Tabs value={tab} onValueChange={(v) => setTabParam(v)}>
        <TabsList className="h-auto flex-wrap">
          <TabsTrigger value="runs">Runs</TabsTrigger>
          <TabsTrigger value="mine">My payslips</TabsTrigger>
          <TabsTrigger value="all">All payslips</TabsTrigger>
          <TabsTrigger value="structures">Structures</TabsTrigger>
          <TabsTrigger value="templates">Salary templates</TabsTrigger>
          <TabsTrigger value="rules">Rules</TabsTrigger>
          <TabsTrigger value="tds">TDS</TabsTrigger>
          <TabsTrigger value="tax">Tax profiles</TabsTrigger>
          <TabsTrigger value="certificates">TDS certificates</TabsTrigger>
          <TabsTrigger value="loans">Loans</TabsTrigger>
          <TabsTrigger value="groups">Pay groups</TabsTrigger>
          <TabsTrigger value="fbp">FBP plans</TabsTrigger>
          <TabsTrigger value="contractors">Contractors</TabsTrigger>
          <TabsTrigger value="gl-config">GL config</TabsTrigger>
        </TabsList>
        <TabsContent value="runs" forceMount className="mt-4 data-[state=inactive]:hidden">
          <RunsTab />
        </TabsContent>
        <TabsContent value="mine" className="mt-4">
          <PayslipsTab scope="mine" />
        </TabsContent>
        <TabsContent value="all" className="mt-4">
          <PayslipsTab scope="all" />
        </TabsContent>
        <TabsContent value="structures" className="mt-4">
          <StructuresTab />
        </TabsContent>
        <TabsContent value="templates" className="mt-4">
          <TemplatesTab />
        </TabsContent>
        <TabsContent value="rules" className="mt-4">
          <RulesTab />
        </TabsContent>
        <TabsContent value="tds" className="mt-4">
          <TdsTab />
        </TabsContent>
        <TabsContent value="tax" className="mt-4">
          <TaxProfilesTab />
        </TabsContent>
        <TabsContent value="certificates" className="mt-4">
          <TaxCertificatesTab />
        </TabsContent>
        <TabsContent value="loans" className="mt-4">
          <LoansTab />
        </TabsContent>
        <TabsContent value="groups" className="mt-4">
          <PayGroupsTab />
        </TabsContent>
        <TabsContent value="fbp" className="mt-4">
          <FbpTab />
        </TabsContent>
        <TabsContent value="contractors" className="mt-4">
          <ContractorsTab />
        </TabsContent>
        <TabsContent value="gl-config" className="mt-4">
          <GlConfigTab />
        </TabsContent>
      </Tabs>
    </>
  );
}
