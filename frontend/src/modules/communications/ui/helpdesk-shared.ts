// Helpdesk page shared constants and types — split from HelpdeskPage.tsx
// (behaviour-preserving UI refactor); used by the page and the tickets tab.
import type { TicketDTO } from "@/modules/communications/types";
import type { ListResponse } from "@/shared/types/common.types";

export const HELPDESK_URL = "/api/v1/tenant/helpdesk";

export const STATUS_OPTIONS = [
  { value: "OPEN", label: "Open" },
  { value: "IN_PROGRESS", label: "In progress" },
  { value: "RESOLVED", label: "Resolved" },
  { value: "CLOSED", label: "Closed" },
];

interface TicketStats {
  open: number;
  inProgress: number;
  resolvedThisMonth: number;
  unassigned: number;
}

export type TicketListResponse = ListResponse<TicketDTO> & { stats: TicketStats };

export const EMPTY_TICKET_ROWS: TicketDTO[] = [];
export const ticketRowKey = (t: TicketDTO) => t.id;

export function ticketsUrl(scope: "mine" | "all", opts: { status?: string; page?: number; pageSize?: number } = {}) {
  const q = new URLSearchParams({ scope, page: String(opts.page ?? 1), pageSize: String(opts.pageSize ?? 15) });
  if (opts.status) q.set("status", opts.status);
  return `${HELPDESK_URL}?${q.toString()}`;
}
