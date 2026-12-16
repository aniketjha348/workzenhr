// Communications module DTOs (split from `@/lib/types` per plan §6 — the
// `Announcement` (Workplace), `Ticket` (Helpdesk) and `Poll` sections move
// here verbatim; `@/lib/types` is not edited in this wave and its copies are
// deleted when the types split lands in W23).

export interface AnnouncementDTO {
  id: string;
  title: string;
  body: string;
  audience: string;
  departmentId: string | null;
  priority: string;
  pinned?: boolean;
  publishedBy: string;
  publishedByName?: string;
  publishedAt: string;
  expiresAt: string | null;
  ackCount?: number;
  ackedByMe?: boolean;
}

export interface TicketDTO {
  id: string;
  code: number;
  subject: string;
  body: string;
  category: string; // GENERAL | PAYROLL | LEAVE | IT | HR_POLICY | FACILITIES
  priority: string; // LOW | NORMAL | HIGH
  status: string; // OPEN | IN_PROGRESS | RESOLVED | CLOSED
  requesterEmployeeId: string;
  requesterName: string;
  requesterCode: string;
  assigneeEmail: string | null;
  resolution: string | null;
  resolvedAt: string | null;
  closedAt: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface PollOptionDTO {
  id: string;
  label: string;
  votes: number;
}

export interface PollDTO {
  id: string;
  question: string;
  description: string | null;
  status: string; // OPEN | CLOSED
  audience: string; // ALL | DEPARTMENT
  departmentId: string | null;
  departmentName: string | null;
  anonymous: boolean;
  createdByEmail: string;
  closesAt: string | null;
  createdAt: string;
  options: PollOptionDTO[];
  totalVotes: number;
  myVoteOptionId: string | null;
}
