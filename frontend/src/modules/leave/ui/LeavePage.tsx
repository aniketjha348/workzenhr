"use client";

// Leave page — everyone lands on "My leave"; approvers get the queue, HR
// gets the team calendar and type configuration.

import { hasPerm } from "@/shared/permissions/permissions";
import { CalendarDays } from "lucide-react";
import { usePermissions, useTenantSession } from "@/modules/auth/services/session-store.client";
import { PageHeader } from "@/components/shared/PageHeader";
import { RestrictedState } from "@/components/shared/RestrictedState";
import { useUrlString } from "@/shared/utils/use-url-state.client";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs";
import { MyLeaveTab } from "./MyLeaveRequests";
import { LeaveApprovalsTab } from "./LeaveApprovals";
import { LeaveCalendarTab } from "./LeaveCalendar";
import { LeaveTypesTab } from "./LeaveTypes";

export default function LeavePage() {
  const permissions = usePermissions();
  const session = useTenantSession();

  const canRequest = hasPerm(permissions, "leave:request");
  const canApprove = hasPerm(permissions, "leave:approve");
  const readAll = hasPerm(permissions, "leave:read_all");
  const manageTypes = hasPerm(permissions, "leave:manage_types");

  // URL Batch 3: page-level tabs use `tab` (not `scope` — approvals/
  // calendar/types are tabs, not API scopes; Batch-2 `scope` convention
  // stays reserved for mine/all API-scope switches like expenses).
  // "my" stripped; a seeded tab the user lacks permission for (or garbage)
  // clamps to "my" WITHOUT write-back.
  const [tabParam, setTabParam] = useUrlString("tab", "my");
  const tabAllowed =
    tabParam === "my" ||
    (tabParam === "approvals" && canApprove) ||
    (tabParam === "calendar" && readAll) ||
    (tabParam === "types" && manageTypes);
  const tab = tabAllowed ? tabParam : "my";

  if (session && (session.tenant.features.leave === false || !session.planModules.includes("leave"))) {
    return (
      <>
        <PageHeader icon={CalendarDays} animate title="Leave" description="Balances, requests and approvals." />
        <RestrictedState what="the leave module (disabled for this workspace)" />
      </>
    );
  }

  return (
    <>
      <PageHeader
        title="Leave"
        description={canApprove ? "Your balance and requests, the approval queue and the team calendar." : "Your leave balance, requests and approvals."}
      />
      <Tabs value={tab} onValueChange={(v) => setTabParam(v)}>
        <TabsList aria-label="Leave views" className="h-auto flex-wrap">
          <TabsTrigger value="my">My leave</TabsTrigger>
          {canApprove && <TabsTrigger value="approvals">Approvals</TabsTrigger>}
          {readAll && <TabsTrigger value="calendar">Team calendar</TabsTrigger>}
          {manageTypes && <TabsTrigger value="types">Types</TabsTrigger>}
        </TabsList>
        <TabsContent value="my" className="mt-4">
          <MyLeaveTab canRequest={canRequest} />
        </TabsContent>
        {canApprove && (
          <TabsContent value="approvals" className="mt-4">
            <LeaveApprovalsTab />
          </TabsContent>
        )}
        {readAll && (
          <TabsContent value="calendar" className="mt-4">
            <LeaveCalendarTab />
          </TabsContent>
        )}
        {manageTypes && (
          <TabsContent value="types" className="mt-4">
            <LeaveTypesTab />
          </TabsContent>
        )}
      </Tabs>
    </>
  );
}
