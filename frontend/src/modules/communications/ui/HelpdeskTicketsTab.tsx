"use client";

// Helpdesk tickets tab (one per scope) — moved verbatim from
// HelpdeskPage.tsx (behaviour-preserving UI refactor).
import { useCallback, useMemo, useState } from "react";
import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { CheckCircle2, CircleDot, LifeBuoy, Plus, Timer } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import type { TicketDTO } from "@/modules/communications/types";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions, useTenantSession } from "@/modules/auth/services/session-store.client";
import { navigate, useRoute } from "@/components/layout/router.client";
import { buildQueryString, useUrlInt, useUrlString } from "@/shared/utils/use-url-state.client";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { DataTable } from "@/components/shared/DataTable";
import { EmptyState } from "@/components/shared/EmptyState";
import { FilterSelect } from "@/components/shared/FilterSelect";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { KpiSkeleton } from "@/components/shared/KpiSkeleton";
import { StatCard } from "@/components/shared/StatCard";
import { Button } from "@/components/ui/button";
import { AssignTicketDialog } from "./AssignTicketDialog";
import { buildHelpdeskColumns } from "./helpdesk-columns";
import {
  EMPTY_TICKET_ROWS,
  HELPDESK_URL,
  STATUS_OPTIONS,
  ticketRowKey,
  ticketsUrl,
  type TicketListResponse,
} from "./helpdesk-shared";
import { ResolveTicketDialog } from "./ResolveTicketDialog";
import { TicketDetailDialog } from "./TicketDetailDialog";

export function TicketsTab({ scope, onRaise }: { scope: "mine" | "all"; onRaise?: () => void }) {
  const permissions = usePermissions();
  const session = useTenantSession();
  const canManage = hasPerm(permissions, "helpdesk:manage");
  const myEmail = (session?.user.email ?? "").toLowerCase();
  const myEmployeeId = session?.user.employeeId ?? null;
  const isMine = (t: TicketDTO) => t.requesterEmployeeId === myEmployeeId;
  const isAssignee = (t: TicketDTO) => Boolean(t.assigneeEmail && t.assigneeEmail.toLowerCase() === myEmail);

  const qc = useQueryClient();
  // URL-backed (URL Batch 2): status/page use the SAME param names in both
  // tabs, so the filter carries across the mine/all switch. One merged push
  // for filter + page reset (see employees.tsx writeParams rationale).
  const route = useRoute();
  const writeParams = useCallback(
    (patch: Record<string, string | undefined>) => {
      navigate(`${route.path}${buildQueryString(route.query, patch)}`);
    },
    [route.path, route.query]
  );
  const [rawPage, setPage] = useUrlInt("page", 1);
  const page = Math.max(1, rawPage);
  const [status] = useUrlString("status", "ALL");

  const [viewing, setViewing] = useState<TicketDTO | null>(null);
  const [assigning, setAssigning] = useState<TicketDTO | null>(null);
  const [resolving, setResolving] = useState<TicketDTO | null>(null);
  const [closing, setClosing] = useState<TicketDTO | null>(null);
  const [reopening, setReopening] = useState<TicketDTO | null>(null);

  const list = useQuery({
    queryKey: ["helpdesk", "list", scope, status, page],
    queryFn: () =>
      api.get<TicketListResponse>(ticketsUrl(scope, { status: status === "ALL" ? undefined : status, page })),
    placeholderData: keepPreviousData,
  });
  const rows = useMemo(() => list.data?.rows ?? EMPTY_TICKET_ROWS, [list.data]);
  const refetchList = list.refetch;
  const handleRetry = useCallback(() => {
    void refetchList();
  }, [refetchList]);
  const handleRowClick = useCallback((t: TicketDTO) => setViewing(t), [setViewing]);

  // PATCH — assign / start / resolve / close / reopen per the state machine.
  const act = useMutation({
    mutationFn: (vars: {
      id: string;
      action: "assign" | "start" | "resolve" | "close" | "reopen";
      assigneeEmail?: string;
      resolution?: string;
    }) =>
      api.patch<{ ticket: TicketDTO }>(`${HELPDESK_URL}/${vars.id}`, {
        action: vars.action,
        ...(vars.assigneeEmail ? { assigneeEmail: vars.assigneeEmail } : {}),
        ...(vars.resolution ? { resolution: vars.resolution } : {}),
      }),
    onSuccess: (d, vars) => {
      toast.success(
        vars.action === "assign"
          ? `Ticket #${d.ticket.code} assigned to ${d.ticket.assigneeEmail}.`
          : vars.action === "start"
            ? `Work started on ticket #${d.ticket.code}.`
            : vars.action === "resolve"
              ? `Ticket #${d.ticket.code} resolved.`
              : vars.action === "close"
                ? `Ticket #${d.ticket.code} closed.`
                : `Ticket #${d.ticket.code} reopened.`
      );
      setAssigning(null);
      setResolving(null);
      setClosing(null);
      setReopening(null);
      void qc.invalidateQueries({ queryKey: ["helpdesk"] });
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const columns = buildHelpdeskColumns({
    scope,
    isMine,
    isAssignee,
    canManage,
    act,
    setAssigning,
    setResolving,
    setClosing,
    setReopening,
  });

  const stats = list.data?.stats;
  const hasFilters = status !== "ALL";

  return (
    <div className="space-y-6">
      {list.isError ? (
        <InlineErrorMessage message={list.error.message} onRetry={handleRetry} />
      ) : !stats ? (
        <KpiSkeleton count={3} />
      ) : (
        <div className="grid gap-4 sm:grid-cols-3">
          <StatCard
            label="Open"
            value={stats.open}
            hint={scope === "all" ? `${stats.unassigned} unassigned in the queue` : stats.unassigned ? "Awaiting assignment" : "With the helpdesk team"}
            icon={CircleDot}
            iconClassName="text-success dark:text-success"
          />
          <StatCard
            label="In progress"
            value={stats.inProgress}
            hint="Being worked on"
            icon={Timer}
            iconClassName="text-warning dark:text-warning"
          />
          <StatCard
            label="Resolved this month"
            value={stats.resolvedThisMonth}
            hint={scope === "all" ? "Across the workspace" : "Your tickets, resolved"}
            icon={CheckCircle2}
            iconClassName="text-info dark:text-info"
          />
        </div>
      )}

      <FilterSelect
        label="Status"
        value={status}
        onChange={(v) => writeParams({ status: v === "ALL" ? undefined : v, page: undefined })}
        options={STATUS_OPTIONS}
        placeholder="All statuses"
      />

      {list.isError ? (
        <InlineErrorMessage message={list.error.message} onRetry={handleRetry} />
      ) : (
        <DataTable
          columns={columns}
          rows={rows}
          loading={list.isLoading}
          rowKey={ticketRowKey}
          onRowClick={handleRowClick}
          page={page}
          total={list.data?.total}
          pageSize={15}
          onPageChange={setPage}
          compact
          emptyState={
            <EmptyState
              icon={LifeBuoy}
              title={hasFilters ? "No tickets match these filters" : "No tickets — enjoy the calm"}
              description={
                hasFilters
                  ? "Try clearing the status filter."
                  : scope === "all"
                    ? "Support requests raised across the workspace appear here."
                    : "Raise a ticket and follow its progress from this page."
              }
              action={
                scope === "mine" && !hasFilters && onRaise ? (
                  <Button onClick={onRaise}>
                    <Plus className="mr-1.5 h-4 w-4" /> Raise a ticket
                  </Button>
                ) : undefined
              }
            />
          }
        />
      )}

      <TicketDetailDialog ticket={viewing} open={Boolean(viewing)} onOpenChange={(o) => !o && setViewing(null)} />

      <AssignTicketDialog
        ticket={assigning}
        loading={act.isPending}
        onClose={() => setAssigning(null)}
        onConfirm={(email) => assigning && act.mutate({ id: assigning.id, action: "assign", assigneeEmail: email })}
      />

      <ResolveTicketDialog
        ticket={resolving}
        loading={act.isPending}
        onClose={() => setResolving(null)}
        onConfirm={(resolution) => resolving && act.mutate({ id: resolving.id, action: "resolve", resolution })}
      />

      <ConfirmDialog
        open={Boolean(closing)}
        onOpenChange={(o) => !o && setClosing(null)}
        title={`Close ticket #${closing?.code ?? ""}?`}
        description={`"${closing?.subject ?? ""}" will be marked closed.`}
        confirmLabel="Close ticket"
        onConfirm={async () => {
          if (closing) await act.mutateAsync({ id: closing.id, action: "close" });
        }}
      />

      <ConfirmDialog
        open={Boolean(reopening)}
        onOpenChange={(o) => !o && setReopening(null)}
        title={`Reopen ticket #${reopening?.code ?? ""}?`}
        description="The current resolution is cleared and the ticket returns to the helpdesk queue as Open."
        confirmLabel="Reopen ticket"
        onConfirm={async () => {
          if (reopening) await act.mutateAsync({ id: reopening.id, action: "reopen" });
        }}
      />
    </div>
  );
}
