"use client";

// WorkZen HR — Approvals: one queue for requests routed to me, plus the
// admin workflow builder (multi-level approval chains per module).
import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { GitBranch, Inbox, Plus } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { WIRED_APPROVAL_MODULES } from "../services/approval-chain";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import { KpiSkeleton } from "@/components/shared/KpiSkeleton";
import { PageHeader } from "@/components/shared/PageHeader";
import { StatCard } from "@/components/shared/StatCard";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { EmptyState } from "@/components/shared/EmptyState";
import { Button } from "@/components/ui/button";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs";
import { InboxList } from "./ApprovalsInbox";
import { WorkflowCard } from "./ApprovalWorkflowCard";
import { WorkflowDialog } from "./ApprovalWorkflowDialog";
import type { ApproverOptions, InboxRow, WorkflowRow } from "../types";

export default function ApprovalsPage() {
  const permissions = usePermissions();
  const canManage = hasPerm(permissions, "approvals:manage");
  const [dialogOpen, setDialogOpen] = useState(false);
  const [editing, setEditing] = useState<WorkflowRow | null>(null);

  const inboxQ = useQuery({
    queryKey: ["approvals-inbox"],
    queryFn: ({ signal }) => api.get<{ rows: InboxRow[] }>("/api/v1/tenant/approvals/inbox", signal),
  });
  const workflowsQ = useQuery({
    queryKey: ["approval-workflows"],
    queryFn: ({ signal }) =>
      api.get<{ rows: WorkflowRow[]; modules: { value: string; label: string }[] }>(
        "/api/v1/tenant/approvals/workflows",
        signal
      ),
    enabled: canManage,
  });
  const optionsQ = useQuery({
    queryKey: ["approval-approvers"],
    queryFn: ({ signal }) => api.get<ApproverOptions>("/api/v1/tenant/approvals/approvers", signal),
    enabled: canManage && dialogOpen,
  });

  const inbox = inboxQ.data?.rows ?? [];
  const workflows = workflowsQ.data?.rows ?? [];
  const activeWorkflows = workflows.filter((w) => w.isActive);

  const handleInboxRetry = () => void inboxQ.refetch();
  const handleWorkflowsRetry = () => void workflowsQ.refetch();
  const handleOptionsRetry = () => void optionsQ.refetch();

  return (
    <>
      <PageHeader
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
              <Plus className="mr-1.5 h-4 w-4" /> New workflow
            </Button>
          ) : undefined
        }
      />

      {inboxQ.isLoading || workflowsQ.isLoading ? (
        <div className="mb-4 grid gap-4 sm:grid-cols-3">
          <KpiSkeleton />
          {canManage ? (
            <>
              <KpiSkeleton />
              <KpiSkeleton />
            </>
          ) : (
            <>
              <StatCard label="Active workflows" value={activeWorkflows.length} icon={GitBranch} />
              <StatCard label="Configured chains" value={workflows.length} icon={GitBranch} />
            </>
          )}
        </div>
      ) : (
        <div className="mb-4 grid gap-4 sm:grid-cols-3">
          <StatCard label="Waiting on me" value={inbox.length} icon={Inbox} />
          {canManage ? (
            <>
              <StatCard label="Active workflows" value={activeWorkflows.length} icon={GitBranch} />
              <StatCard label="Configured chains" value={workflows.length} icon={GitBranch} />
            </>
          ) : null}
        </div>
      )}

      <Tabs defaultValue="inbox">
        <TabsList>
          <TabsTrigger value="inbox">My approvals</TabsTrigger>
          {canManage && <TabsTrigger value="workflows">Workflows</TabsTrigger>}
        </TabsList>
        <TabsContent value="inbox" className="mt-4">
          {inboxQ.isLoading ? (
            <KpiSkeleton count={2} />
          ) : inboxQ.error ? (
            <InlineErrorMessage message={inboxQ.error.message} onRetry={handleInboxRetry} />
          ) : (
            <InboxList rows={inbox} />
          )}
        </TabsContent>
        {canManage && (
          <TabsContent value="workflows" className="mt-4 space-y-3">
            {workflowsQ.isLoading ? (
              <KpiSkeleton count={2} />
            ) : workflowsQ.error ? (
              <InlineErrorMessage message={workflowsQ.error.message} onRetry={handleWorkflowsRetry} />
            ) : workflows.length === 0 ? (
              <EmptyState
                icon={GitBranch}
                title="No approval workflows yet"
                description="Create a chain to require one or more approvals before leave, expenses, corrections, letters or exits are finalised. Without an active workflow, each module keeps its default single-level rule."
                action={
                  <Button onClick={() => { setEditing(null); setDialogOpen(true); }}>
                    <Plus className="mr-1.5 h-4 w-4" /> New workflow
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
