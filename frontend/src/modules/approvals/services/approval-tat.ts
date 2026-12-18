// WorkZen HR — approval turnaround (TAT) state, pure and client-safe.
//
// Competitor parity (GreytHR/Zoho/Keka) surfaces SLA pressure in the inbox.
// This build computes the due state from the step's createdAt; an actual SLA
// policy with breach actions/escalation lives in the backend workflow engine
// (issue #80). Thresholds are deliberately simple and documented:
//   ON_TRACK  < 24h   green
//   DUE_SOON  24-48h  amber
//   OVERDUE   >= 48h  red

export type TatState = "ON_TRACK" | "DUE_SOON" | "OVERDUE";

export const TAT_DUE_SOON_HOURS = 24;
export const TAT_OVERDUE_HOURS = 48;

export interface TatInfo {
  state: TatState;
  /** Whole hours since the request reached the approver (never negative). */
  hours: number;
  /** Compact human label: "3h", "2d 4h". */
  label: string;
}

/** Age + due state for one inbox row; null when createdAt is missing/invalid. */
export function tatFor(
  createdAt: string | Date | null | undefined,
  now: Date = new Date()
): TatInfo | null {
  if (!createdAt) return null;
  const created = createdAt instanceof Date ? createdAt : new Date(createdAt);
  if (Number.isNaN(created.getTime())) return null;
  const hours = Math.max(0, Math.floor((now.getTime() - created.getTime()) / 3_600_000));
  const state: TatState =
    hours >= TAT_OVERDUE_HOURS ? "OVERDUE" : hours >= TAT_DUE_SOON_HOURS ? "DUE_SOON" : "ON_TRACK";
  return { state, hours, label: ageLabel(hours) };
}

function ageLabel(hours: number): string {
  if (hours < 1) return "just now";
  if (hours < 24) return `${hours}h`;
  const days = Math.floor(hours / 24);
  const rest = hours % 24;
  return rest === 0 ? `${days}d` : `${days}d ${rest}h`;
}

/** Human explanation for the badge tooltip. */
export function tatTitle(info: TatInfo): string {
  switch (info.state) {
    case "OVERDUE":
      return `Overdue: waiting ${info.label} (target ${TAT_OVERDUE_HOURS}h)`;
    case "DUE_SOON":
      return `Due soon: waiting ${info.label} (target ${TAT_OVERDUE_HOURS}h)`;
    default:
      return `On track: waiting ${info.label}`;
  }
}
