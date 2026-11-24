/** Human-readable status labels and consistent tonal classes. */

const LABELS: Record<string, string> = {
  ACTIVE: "Active",
  INACTIVE: "Inactive",
  SUSPENDED: "Suspended",
  DELETED: "Deleted",
  PENDING: "Pending",
  APPROVED: "Approved",
  REJECTED: "Rejected",
  CANCELLED: "Cancelled",
  DRAFT: "Draft",
  PAID: "Paid",
  OPEN: "Open",
  CLOSED: "Closed",
  PRESENT: "Present",
  ABSENT: "Absent",
  LATE: "Late",
  ON_LEAVE: "On leave",
  COMPLETED: "Completed",
  SCHEDULED: "Scheduled",
  INTERVIEW: "Interview",
  OFFERED: "Offered",
  HIRED: "Hired",
};

const TONES: Record<string, string> = {
  ACTIVE: "bg-emerald-50 text-emerald-700 ring-emerald-600/20",
  APPROVED: "bg-emerald-50 text-emerald-700 ring-emerald-600/20",
  PAID: "bg-emerald-50 text-emerald-700 ring-emerald-600/20",
  PRESENT: "bg-emerald-50 text-emerald-700 ring-emerald-600/20",
  COMPLETED: "bg-emerald-50 text-emerald-700 ring-emerald-600/20",
  HIRED: "bg-emerald-50 text-emerald-700 ring-emerald-600/20",
  PENDING: "bg-amber-50 text-amber-700 ring-amber-600/20",
  DRAFT: "bg-amber-50 text-amber-700 ring-amber-600/20",
  LATE: "bg-amber-50 text-amber-700 ring-amber-600/20",
  SCHEDULED: "bg-amber-50 text-amber-700 ring-amber-600/20",
  INTERVIEW: "bg-amber-50 text-amber-700 ring-amber-600/20",
  REJECTED: "bg-rose-50 text-rose-700 ring-rose-600/20",
  CANCELLED: "bg-rose-50 text-rose-700 ring-rose-600/20",
  ABSENT: "bg-rose-50 text-rose-700 ring-rose-600/20",
  SUSPENDED: "bg-rose-50 text-rose-700 ring-rose-600/20",
  DELETED: "bg-rose-50 text-rose-700 ring-rose-600/20",
  INACTIVE: "bg-stone-100 text-stone-600 ring-stone-300",
  OPEN: "bg-stone-100 text-stone-600 ring-stone-300",
  CLOSED: "bg-stone-100 text-stone-600 ring-stone-300",
  ON_LEAVE: "bg-stone-100 text-stone-600 ring-stone-300",
  OFFERED: "bg-stone-100 text-stone-600 ring-stone-300",
};

export function statusLabel(status: string): string {
  return LABELS[status] || status.replace(/_/g, " ");
}

export function statusClass(status: string): string {
  return TONES[status] || "bg-stone-100 text-stone-600 ring-stone-300";
}
