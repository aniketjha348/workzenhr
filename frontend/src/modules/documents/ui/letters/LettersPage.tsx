"use client";

// WorkZen HR — letter requests & templates page.
// "My requests" (letters:request): self-service requests + issued letter viewer.
// "All requests" + "Templates" (letters:manage): HR queue for approve/reject/issue
// and template management. Issued letters render server-side (immutable
// snapshot + serial number) and print through the payslip-style print portal.

import { hasPerm } from "@/shared/permissions/permissions";
import { Mail } from "lucide-react";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import { useUrlString } from "@/shared/utils/use-url-state.client";
import { PageHeader } from "@/components/shared/PageHeader";
import { RestrictedState } from "@/components/shared/RestrictedState";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs";
import { AllRequestsTab } from "./AllRequestsTab";
import { LetterTemplatesTab } from "./LetterTemplatesTab";
import { MyRequestsTab } from "./MyRequestsTab";

export default function LettersPage() {
  const permissions = usePermissions();
  const canRequest = hasPerm(permissions, "letters:request");
  const canManage = hasPerm(permissions, "letters:manage");

  // URL-backed tab (URL Batch 2): ?tab=templates|all stripped to the
  // perm-aware default (mine when the user can request, else all). A seeded
  // tab the user cannot see clamps to that default WITHOUT write-back.
  // ("tab", not "scope": templates is a tab but not an API scope.)
  const [tabParam, setTabParam] = useUrlString("tab", canRequest ? "mine" : "all");
  const tab: "mine" | "all" | "templates" =
    tabParam === "templates" && canManage
      ? "templates"
      : tabParam === "all" && canManage
        ? "all"
        : canRequest
          ? "mine"
          : "all";

  if (!canRequest && !canManage) {
    return (
      <>
        <PageHeader icon={Mail} animate title="Letters" description="Request official letters and manage issued documents." />
        <RestrictedState what="use the letters module" />
      </>
    );
  }

  return (
    <>
      <PageHeader
        title="Letters"
        description={
          canRequest
            ? "Request official letters — HR reviews, issues and stamps them with a serial number."
            : "The workspace letter queue: approvals, issuing and templates."
        }
      />
      <Tabs value={tab} onValueChange={(v) => setTabParam(v)}>
        <TabsList aria-label="Letters views" className="h-auto flex-wrap">
          {canRequest && <TabsTrigger value="mine">My requests</TabsTrigger>}
          {canManage && <TabsTrigger value="all">All requests</TabsTrigger>}
          {canManage && <TabsTrigger value="templates">Templates</TabsTrigger>}
        </TabsList>
        {canRequest && (
          <TabsContent value="mine" className="mt-4">
            <MyRequestsTab />
          </TabsContent>
        )}
        {canManage && (
          <TabsContent value="all" className="mt-4">
            <AllRequestsTab />
          </TabsContent>
        )}
        {canManage && (
          <TabsContent value="templates" className="mt-4">
            <LetterTemplatesTab />
          </TabsContent>
        )}
      </Tabs>
    </>
  );
}
