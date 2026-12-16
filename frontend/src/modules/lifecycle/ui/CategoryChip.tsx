"use client";

// WorkZen HR — task category chip + options. Split from lifecycle-bits.tsx
// (Wave 10, plan §6).

const TASK_CATEGORY_LABELS: Record<string, string> = {
  HR: "HR",
  IT: "IT",
  ADMIN: "Admin",
  FINANCE: "Finance",
  MANAGER: "Manager",
};

export const TASK_CATEGORY_OPTIONS = Object.entries(TASK_CATEGORY_LABELS).map(([value, label]) => ({ value, label }));

/** Compact chip for the HR / IT / Admin / Finance / Manager task category. */
export function CategoryChip({ category }: { category: string }) {
  return (
    <span className="inline-flex items-center rounded-md border bg-muted/40 px-1.5 py-0.5 text-xs font-medium text-muted-foreground">
      {TASK_CATEGORY_LABELS[category] ?? category}
    </span>
  );
}
