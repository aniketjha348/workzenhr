// Performance — shared constants extracted from PerformancePage.tsx:
// rating categories, goal/review status lists and the recent-quarters
// helper. Pure module (no hooks/browser deps).
export const RATING_CATEGORIES: { key: string; label: string }[] = [
  { key: "delivery", label: "Delivery" },
  { key: "quality", label: "Quality" },
  { key: "collaboration", label: "Collaboration" },
  { key: "ownership", label: "Ownership" },
  { key: "communication", label: "Communication" },
];
export const GOAL_STATUSES = ["ON_TRACK", "AT_RISK", "BEHIND", "COMPLETED"] as const;
export const REVIEW_STATUSES = ["DRAFT", "IN_PROGRESS", "SUBMITTED", "ACKNOWLEDGED"] as const;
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
