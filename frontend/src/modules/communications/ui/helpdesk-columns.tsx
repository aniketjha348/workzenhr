"use client";

// Helpdesk ticket table columns — moved verbatim from HelpdeskPage.tsx
// (behaviour-preserving UI refactor) as a buildHelpdeskColumns() factory.
import type { Dispatch, SetStateAction } from "react";
import type { UseMutationResult } from "@tanstack/react-query";
import { CheckCircle2, Play, RotateCcw, UserPlus, XCircle } from "lucide-react";
import { fmtDate } from "@/shared/utils/format";
import type { TicketDTO } from "@/modules/communications/types";
import type { Column } from "@/components/shared/DataTable";
import { MutButton } from "@/components/shared/MutButton";
import { UserAvatar } from "@/components/shared/UserAvatar";
import { Button } from "@/components/ui/button";
import { categoryLabel } from "./helpdesk-constants";
import { PriorityBadge } from "./PriorityBadge";
import { TicketStatusBadge } from "./TicketStatusBadge";

type TicketActionVariables = {
  id: string;
  action: "assign" | "start" | "resolve" | "close" | "reopen";
  assigneeEmail?: string;
  resolution?: string;
};

export function buildHelpdeskColumns({
  scope,
  isMine,
  isAssignee,
  canManage,
  act,
  setAssigning,
  setResolving,
  setClosing,
  setReopening,
}: {
  scope: "mine" | "all";
  isMine: (t: TicketDTO) => boolean;
  isAssignee: (t: TicketDTO) => boolean;
  canManage: boolean;
  act: UseMutationResult<{ ticket: TicketDTO }, Error, TicketActionVariables>;
  setAssigning: Dispatch<SetStateAction<TicketDTO | null>>;
  setResolving: Dispatch<SetStateAction<TicketDTO | null>>;
  setClosing: Dispatch<SetStateAction<TicketDTO | null>>;
  setReopening: Dispatch<SetStateAction<TicketDTO | null>>;
}): Column<TicketDTO>[] {
  const codeColumn: Column<TicketDTO> = {
    key: "code",
    header: "#",
    render: (t) => (
      <span className="font-mono text-xs font-medium text-muted-foreground">#{t.code}</span>
    ),
  };

  const requesterColumn: Column<TicketDTO> = {
    key: "requester",
    header: "Requester",
    render: (t) => (
      <div className="flex items-center gap-2.5">
        <UserAvatar name={t.requesterName} className="h-7 w-7" />
        <div className="min-w-0">
          <p className="truncate font-medium">{t.requesterName}</p>
          <p className="text-xs text-muted-foreground">{t.requesterCode}</p>
        </div>
      </div>
    ),
  };

  const ticketColumn: Column<TicketDTO> = {
    key: "ticket",
    header: "Ticket",
    render: (t) => (
      <div className="min-w-0 max-w-64">
        <p className="truncate font-medium">{t.subject}</p>
        <p className="mt-0.5 text-xs text-muted-foreground">
          {categoryLabel(t.category)} · {t.requesterName}
        </p>
      </div>
    ),
  };

  const columns: Column<TicketDTO>[] = [
    codeColumn,
    ...(scope === "all" ? [requesterColumn] : []),
    ticketColumn,
    { key: "priority", header: "Priority", render: (t) => <PriorityBadge value={t.priority} /> },
    { key: "status", header: "Status", render: (t) => <TicketStatusBadge value={t.status} /> },
    { key: "createdAt", header: "Created", render: (t) => fmtDate(t.createdAt) },
    {
      key: "assignee",
      header: "Assignee",
      render: (t) =>
        t.assigneeEmail ? (
          <span className="truncate text-muted-foreground">{t.assigneeEmail}</span>
        ) : (
          <span className="text-muted-foreground">Unassigned</span>
        ),
    },
    // "My tickets": Reopen on RESOLVED, Close on open tickets, nothing on CLOSED.
    scope === "mine"
      ? {
          key: "actions",
          header: "",
          className: "text-right",
          render: (t: TicketDTO) => {
            if (t.status === "CLOSED") return null;
            if (!isMine(t)) return null;
            return (
              <div className="flex justify-end gap-2" onClick={(e) => e.stopPropagation()}>
                {t.status === "RESOLVED" ? (
                  <Button variant="outline" size="sm" onClick={() => setReopening(t)}>
                    <RotateCcw className="mr-1 h-3.5 w-3.5" /> Reopen
                  </Button>
                ) : (
                  <Button variant="outline" size="sm" onClick={() => setClosing(t)}>
                    <XCircle className="mr-1 h-3.5 w-3.5" /> Close
                  </Button>
                )}
              </div>
            );
          },
        }
      : {
          key: "actions",
          header: "",
          className: "text-right",
          render: (t: TicketDTO) => {
            const busy = act.isPending && act.variables?.id === t.id;
            const mine = isMine(t);
            const assigneeOrManage = canManage || isAssignee(t);
            return (
              <div className="flex flex-wrap justify-end gap-2" onClick={(e) => e.stopPropagation()}>
                {canManage && (t.status === "OPEN" || t.status === "IN_PROGRESS") && (
                  <Button variant="outline" size="sm" onClick={() => setAssigning(t)}>
                    <UserPlus className="mr-1 h-3.5 w-3.5" /> {t.assigneeEmail ? "Reassign" : "Assign"}
                  </Button>
                )}
                {assigneeOrManage && t.status === "OPEN" && (
                  <MutButton variant="outline" size="sm" loading={busy} onClick={() => act.mutate({ id: t.id, action: "start" })}>
                    <Play className="mr-1 h-3.5 w-3.5" /> Start
                  </MutButton>
                )}
                {assigneeOrManage && (t.status === "OPEN" || t.status === "IN_PROGRESS") && (
                  <Button size="sm" onClick={() => setResolving(t)}>
                    <CheckCircle2 className="mr-1 h-3.5 w-3.5" /> Resolve
                  </Button>
                )}
                {(canManage || mine) && t.status !== "CLOSED" && (
                  <Button variant="outline" size="sm" onClick={() => setClosing(t)}>
                    <XCircle className="mr-1 h-3.5 w-3.5" /> Close
                  </Button>
                )}
                {mine && (t.status === "RESOLVED" || t.status === "CLOSED") && (
                  <Button variant="outline" size="sm" onClick={() => setReopening(t)}>
                    <RotateCcw className="mr-1 h-3.5 w-3.5" /> Reopen
                  </Button>
                )}
              </div>
            );
          },
        },
  ];
  return columns;
}
