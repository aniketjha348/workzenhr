"use client";

// WorkZen HR — Approvals: one queue for requests routed to me, plus the
// admin workflow builder (multi-level approval chains per module).
import { useState } from "react";
import { GitBranch, Inbox, Plus } from "lucide-react";
import {
  useApprovalsInbox,
  useApprovalWorkflows,
  useApproverOptions,
} from "@/modules/approvals/services/approval-queries";
import { WIRED_APPROVAL_MODULES } from "../services/approval-chain";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import { useUrlString } from "@/shared/utils/use-url-state.client";
import { KpiSkeleton } from "@/components/shared/KpiSkeleton";
import { PageHeader } from "@/components/shared/PageHeader";
import { StatCard } from "@/components/shared/StatCard";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { EmptyState } from "@/components/shared/EmptyState";
import { Button } from "@/components/ui/button";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs";
import { InboxList } from "./ApprovalsInbox";
import { ApprovalDelegationPanel } from "./ApprovalDelegationPanel";
import { WorkflowCard } from "./ApprovalWorkflowCard";
import { WorkflowDialog } from "./ApprovalWorkflowDialog";
import type { ApproverOptions, InboxRow, WorkflowRow } from "../types";

export default function ApprovalsPage() {
  const permissions = usePermissions();
  const canManage = hasPerm(permissions, "approvals:manage");
  const [tabParam, setTabParam] = useUrlString("tab", "inbox");
  const allowedTabs = canManage ? ["inbox", "delegation", "workflows"] : ["inbox", "delegation"];
  const activeTab = allowedTabs.includes(tabParam) ? tabParam : "inbox";
  const [dialogOpen, setDialogOpen] = useState(false);
  const [editing, setEditing] = useState<WorkflowRow | null>(null);

  const inboxQ = useApprovalsInbox();
  const workflowsQ = useApprovalWorkflows({ enabled: canManage });
  const optionsQ = useApproverOptions({ enabled: canManage && dialogOpen });

  const inbox = inboxQ.data?.rows ?? [];
  const workflows = workflowsQ.data?.rows ?? [];
  const activeWorkflows = workflows.filter((w) => w.isActive);

  const handleInboxRetry = () => void inboxQ.refetch();
  const handleWorkflowsRetry = () => void workflowsQ.refetch();
  const handleOptionsRetry = () => void optionsQ.refetch();

  return (
    <>
      <PageHeader icon={GitBranch} animate
        title="Approvals"
        description="Requests waiting on you, and the approval chains that route them."
        actions={
          canManage ? (
            <Button
              onClick={() => {
                setEditing(null);
                setDialogOpen(true);
              }}
            >
              <Plus className="mr-1.5 h-4 w-4" aria-hidden="true" /> New workflow
            </Button>
          ) : undefined
        }
      />

      {inboxQ.isLoading || (canManage && workflowsQ.isLoading) ? (
        <div className={canManage ? "mb-4 grid gap-4 sm:grid-cols-3" : "mb-4 grid gap-4 sm:max-w-xs"}>
          <KpiSkeleton />
          {canManage && (
            <>
              <KpiSkeleton />
              <KpiSkeleton />
            </>
          )}
        </div>
      ) : (
        <div className={canManage ? "mb-4 grid gap-4 sm:grid-cols-3" : "mb-4 grid gap-4 sm:max-w-xs"}>
          <StatCard label="Waiting on me" value={inbox.length} icon={Inbox} />
          {canManage ? (
            <>
              <StatCard label="Active workflows" value={activeWorkflows.length} icon={GitBranch} />
              <StatCard label="Configured chains" value={workflows.length} icon={GitBranch} />
            </>
          ) : null}
        </div>
      )}

      <Tabs value={activeTab} onValueChange={setTabParam}>
        <TabsList aria-label="Approvals views">
          <TabsTrigger value="inbox">My approvals</TabsTrigger>
          <TabsTrigger value="delegation">Delegation</TabsTrigger>
          {canManage && <TabsTrigger value="workflows">Workflows</TabsTrigger>}
        </TabsList>
        <TabsContent value="inbox" className="mt-4">
          {inboxQ.isLoading ? (
            <KpiSkeleton count={2} />
          ) : inboxQ.error ? (
            <InlineErrorMessage message={inboxQ.error.message} error={inboxQ.error} onRetry={handleInboxRetry} />
          ) : (
            <InboxList rows={inbox} />
          )}
        </TabsContent>
        <TabsContent value="delegation" className="mt-4">
          <ApprovalDelegationPanel />
        </TabsContent>
        {canManage && (
          <TabsContent value="workflows" className="mt-4 space-y-3">
            {workflowsQ.isLoading ? (
              <KpiSkeleton count={2} />
            ) : workflowsQ.error ? (
              <InlineErrorMessage message={workflowsQ.error.message} error={workflowsQ.error} onRetry={handleWorkflowsRetry} />
            ) : workflows.length === 0 ? (
              <EmptyState
                icon={GitBranch}
                title="No approval workflows yet"
                description="Create a chain to require one or more approvals before leave, expenses, corrections, letters or exits are finalised. Without an active workflow, each module keeps its default single-level rule."
                action={
                  <Button onClick={() => { setEditing(null); setDialogOpen(true); }}>
                    <Plus className="mr-1.5 h-4 w-4" aria-hidden="true" /> New workflow
                  </Button>
                }
              />
            ) : (
              workflows.map((workflow) => (
                <WorkflowCard
                  key={workflow.id}
                  workflow={workflow}
                  onEdit={() => {
                    setEditing(workflow);
                    setDialogOpen(true);
                  }}
                  onChanged={() => workflowsQ.refetch()}
                />
              ))
            )}
          </TabsContent>
        )}
      </Tabs>

      <WorkflowDialog
        open={dialogOpen}
        onOpenChange={setDialogOpen}
        workflow={editing}
        modules={(workflowsQ.data?.modules ?? []).filter((m) =>
          WIRED_APPROVAL_MODULES.includes(m.value as (typeof WIRED_APPROVAL_MODULES)[number])
        )}
        options={optionsQ.data}
        optionsLoading={optionsQ.isLoading}
        optionsError={optionsQ.error?.message ?? null}
        onRetryOptions={handleOptionsRetry}
        onSaved={() => workflowsQ.refetch()}
      />
    </>
  );
}
