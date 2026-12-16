"use client";

// Ticket detail dialog (full lifecycle view). Split from `helpdesk-bits.tsx`
// per plan section 6 (Wave 4).
import type { TicketDTO } from "@/modules/communications/types";
import { fmtDateTime } from "@/shared/utils/format";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { PriorityBadge } from "./PriorityBadge";
import { TicketStatusBadge } from "./TicketStatusBadge";
import { categoryLabel } from "./helpdesk-constants";

// ---------- Detail (full lifecycle) ----------

export function TicketDetailDialog({
  ticket,
  open,
  onOpenChange,
}: {
  ticket: TicketDTO | null;
  open: boolean;
  onOpenChange: (open: boolean) => void;
}) {
  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-h-[85vh] overflow-y-auto sm:max-w-lg">
        <DialogHeader>
          <DialogTitle className="flex items-baseline gap-2">
            <span className="font-mono text-sm text-muted-foreground">#{ticket?.code}</span>
            <span className="truncate">{ticket?.subject}</span>
          </DialogTitle>
          <DialogDescription>
            {ticket
              ? `${ticket.requesterName} (${ticket.requesterCode}) · ${categoryLabel(ticket.category)} · ${fmtDateTime(ticket.createdAt)}`
              : ""}
          </DialogDescription>
        </DialogHeader>
        {ticket && (
          <div className="space-y-4">
            <div className="flex flex-wrap items-center gap-2">
              <TicketStatusBadge value={ticket.status} />
              <PriorityBadge value={ticket.priority} />
              <Badge variant="outline" className="font-medium">
                {categoryLabel(ticket.category)}
              </Badge>
            </div>
            <div className="whitespace-pre-wrap rounded-lg border bg-muted/30 p-3 text-sm">{ticket.body}</div>
            {ticket.resolution && (
              <div className="space-y-1.5">
                <p className="text-xs font-medium uppercase tracking-wide text-muted-foreground">Resolution</p>
                <p className="whitespace-pre-wrap rounded-lg border border-success/25 bg-success-subtle p-3 text-sm dark:border-success/25 dark:bg-success-subtle">
                  {ticket.resolution}
                </p>
              </div>
            )}
            <div className="divide-y rounded-lg border text-sm">
              <DetailRow label="Requester" value={`${ticket.requesterName} · ${ticket.requesterCode}`} />
              <DetailRow label="Assignee" value={ticket.assigneeEmail ?? "Unassigned"} />
              <DetailRow label="Created" value={fmtDateTime(ticket.createdAt)} />
              <DetailRow label="Resolved" value={ticket.resolvedAt ? fmtDateTime(ticket.resolvedAt) : "—"} />
              <DetailRow label="Closed" value={ticket.closedAt ? fmtDateTime(ticket.closedAt) : "—"} />
              <DetailRow label="Last updated" value={fmtDateTime(ticket.updatedAt)} />
            </div>
          </div>
        )}
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)}>
            Close
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}

function DetailRow({ label, value }: { label: string; value: string }) {
  return (
    <div className="flex items-start justify-between gap-4 px-3 py-2">
      <dt className="text-muted-foreground">{label}</dt>
      <dd className="break-words text-right font-medium">{value}</dd>
    </div>
  );
}
