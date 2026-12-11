"use client";

// WorkZen HR — 1-5 star rating input (interactive with onChange, read-only without).
// Used for candidate ratings, interview feedback and review category ratings.
import { Star } from "lucide-react";
import { cn } from "@/shared/utils/cn";

export function StarRating({
  value,
  onChange,
  size = "sm",
  className,
}: {
  value: number | null | undefined;
  onChange?: (value: number) => void;
  size?: "sm" | "md";
  className?: string;
}) {
  const dims = size === "sm" ? "h-3.5 w-3.5" : "h-5 w-5";
  return (
    <div className={cn("flex items-center gap-0.5", className)}>
      {[1, 2, 3, 4, 5].map((n) => {
        const filled = (value ?? 0) >= n;
        const star = (
          <Star
            className={cn(
              dims,
              filled ? "fill-warning text-warning" : "fill-transparent text-neutral-foreground dark:text-muted-foreground"
            )}
          />
        );
        if (!onChange) return <span key={n}>{star}</span>;
        return (
          <button
            key={n}
            type="button"
            aria-label={`Rate ${n} of 5`}
            onClick={(e) => {
              e.stopPropagation();
              onChange(n);
            }}
            className="rounded p-0.5 transition-transform hover:scale-110 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
          >
            {star}
          </button>
        );
      })}
    </div>
  );
}
