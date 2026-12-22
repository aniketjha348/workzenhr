"use client";

// QuickActionCard (erp-ui-kit pattern, rebuilt on WorkZen tokens): a compact
// vertical action tile: tinted icon chip that tilts on hover, label beneath,
// lift + shadow on hover. Used by QuickActionsWidget so the dashboard's
// action grid reads like the erp kit instead of a row of outline buttons.
//
// Rendered as a real <button> (or <a> via `href`) with the app's focus ring,
// 44px touch targets on coarse pointers and the global press transform
// (data-no-press suppresses it here because the tile has its own hover lift).

import type { ReactNode } from "react";
import type { LucideIcon } from "lucide-react";
import { Link } from "@/components/layout/router.client";
import { cn } from "@/shared/utils/cn";

export interface QuickActionCardProps {
  label: string;
  icon?: LucideIcon;
  onClick?: () => void;
  href?: string;
  disabled?: boolean;
  loading?: boolean;
  /** Icon chip tint; default brand primary. */
  iconClassName?: string;
  className?: string;
  children?: ReactNode;
}

export function QuickActionCard({
  label,
  icon: Icon,
  onClick,
  href,
  disabled,
  loading,
  iconClassName,
  className,
  children,
}: QuickActionCardProps) {
  const tile = (
    <span
      className={cn(
        "group/qac flex h-full w-full flex-col items-center gap-3 rounded-lg border bg-card p-4 text-center",
        "transition-[transform,box-shadow,border-color] duration-(--motion-duration-fast) ease-(--motion-ease-standard)",
        !disabled &&
          !loading &&
          "hover:-translate-y-0.5 hover:border-primary/35 hover:shadow-pop",

        (disabled || loading) && "cursor-not-allowed opacity-50",
        className,
      )}
    >
      <span
        aria-hidden="true"
        className={cn(
          "flex h-11 w-11 items-center justify-center rounded-lg bg-primary/10 text-primary-strong ring-1 ring-inset ring-black/[0.04] transition-transform duration-200 dark:ring-white/[0.06]",
          !disabled && !loading && "group-hover/qac:rotate-6 group-hover/qac:scale-105",
          iconClassName,
        )}
      >
        {loading ? (
          <span className="h-5 w-5 animate-spin rounded-full border-2 border-current border-t-transparent" />
        ) : Icon ? (
          <Icon className="h-5 w-5" />
        ) : null}
      </span>
      <span className="text-sm font-medium leading-snug transition-colors group-hover/qac:text-primary-strong">
        {label}
      </span>
      {children}
    </span>
  );

  if (href && !disabled && !loading) {
    return href.startsWith("/") ? (
      <Link to={href} onClick={onClick} data-no-press="" className="block h-full w-full rounded-lg focus-visible:outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50">
        {tile}
      </Link>
    ) : (
      <a href={href} target="_blank" rel="noopener noreferrer" onClick={onClick} data-no-press="" className="block h-full w-full rounded-lg focus-visible:outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50">
        {tile}
      </a>
    );
  }
  return (
    <button
      type="button"
      data-no-press=""
      disabled={disabled || loading}
      onClick={onClick}
      className="block h-full w-full rounded-lg text-left focus-visible:outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
    >
      {tile}
    </button>
  );
}