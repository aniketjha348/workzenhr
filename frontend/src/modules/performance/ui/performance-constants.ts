// Performance — shared constants extracted from PerformancePage.tsx:
// rating categories, goal/review status lists and the recent-quarters
// helper. Issue #113 adds the cycle stage vocabulary, 360 relations, PIP
// outcomes and the hike bands (mirrored by the backend service).
// Pure module (no hooks/browser deps).
export const RATING_CATEGORIES: { key: string; label: string }[] = [
  { key: "delivery", label: "Delivery" },
  { key: "quality", label: "Quality" },
  { key: "collaboration", label: "Collaboration" },
  { key: "ownership", label: "Ownership" },
  { key: "communication", label: "Communication" },
];
export const GOAL_STATUSES = ["ON_TRACK", "AT_RISK", "BEHIND", "COMPLETED"] as const;
export const REVIEW_STATUSES = ["DRAFT", "IN_PROGRESS", "SUBMITTED", "ACKNOWLEDGED"] as const;

// ---------- #113 cycle engine ----------

export const CYCLE_STAGES = ["SELF", "MANAGER", "CALIBRATION", "SHARE", "ACKNOWLEDGE", "CLOSED"] as const;

export const CYCLE_STAGE_LABELS: Record<string, string> = {
  SELF: "Self assessment",
  MANAGER: "Manager review",
  CALIBRATION: "Calibration",
  SHARE: "Share",
  ACKNOWLEDGE: "Acknowledge",
  CLOSED: "Closed",
  DONE: "Done",
  WAITING: "Waiting",
  WAITING_MANAGER: "Waiting for manager",
  FEEDBACK: "360 feedback",
};

export const ALIGNMENT_LEVELS = ["COMPANY", "DEPARTMENT", "INDIVIDUAL"] as const;
export const ALIGNMENT_LEVEL_LABELS: Record<string, string> = {
  COMPANY: "Company",
  DEPARTMENT: "Department",
  INDIVIDUAL: "Individual",
};

export const FEEDBACK_RELATIONS = ["PEER", "REPORTEE", "MANAGER", "SELF"] as const;
export const FEEDBACK_RELATION_LABELS: Record<string, string> = {
  PEER: "Peer",
  REPORTEE: "Reportee",
  MANAGER: "Manager",
  SELF: "Self",
};

export const PIP_OUTCOMES = ["ACTIVE", "COMPLETED", "EXTENDED", "TERMINATED"] as const;
export const PIP_OBJECTIVE_STATUSES = ["OPEN", "MET", "NOT_MET"] as const;
export const PIP_CHECKIN_STATUSES = ["PENDING", "DONE", "MISSED"] as const;

/** Responses needed before 360 results are shown (backend mirror). */
export const ANONYMITY_THRESHOLD = 3;

/** Default forced-distribution mix used by the calibration helper. */
export const DEFAULT_FORCED_DISTRIBUTION: { rating: number; percent: number }[] = [
  { rating: 5, percent: 10 },
  { rating: 4, percent: 20 },
  { rating: 3, percent: 40 },
  { rating: 2, percent: 20 },
  { rating: 1, percent: 10 },
];

export function stageIndex(stage: string | null | undefined): number {
  return stage ? CYCLE_STAGES.indexOf(stage as (typeof CYCLE_STAGES)[number]) : -1;
}

/** 1 (low) – 3 (high) performance box for the 9-box, or 0 when unrated. */
export function performanceBox(rating: number | null | undefined): 0 | 1 | 2 | 3 {
  if (rating == null) return 0;
  return rating < 3 ? 1 : rating < 4 ? 2 : 3;
}

/** Hike band for a final rating (mirrors ReviewCycleServiceImpl.hikeBand). */
export function hikeBand(rating: number): { pct: number; label: string } {
  if (rating >= 4.5) return { pct: 15, label: "Exceptional" };
  if (rating >= 4) return { pct: 10, label: "Exceeds expectations" };
  if (rating >= 3.5) return { pct: 7, label: "Strong" };
  if (rating >= 3) return { pct: 4, label: "Meets expectations" };
  return { pct: 0, label: "Below expectations" };
}

export function recentQuarters(count = 4): string[] {
  const now = new Date();
  const out: string[] = [];
  let y = now.getFullYear();
  let q = Math.floor(now.getMonth() / 3) + 1;
  for (let i = 0; i < count; i++) {
    out.push(`Q${q} ${y}`);
    q -= 1;
    if (q === 0) {
      q = 4;
      y -= 1;
    }
  }
  return out;
}
