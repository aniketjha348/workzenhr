"use client";

// Issue #60: persistent mobile navigation for the tenant workspace.
//
// Below lg the desktop sidebar is hidden and navigation was a drawer-only
// affair. This bar keeps at most five permission/feature/plan-aware
// destinations one tap away; "More" opens the existing drawer with every
// remaining module. Desktop (lg+) is unchanged — the bar never renders there.

import { useQuery } from "@tanstack/react-query";
import {
  CalendarDays,
  Clock,
  Home,
  Inbox,
  LayoutDashboard,
  ListChecks,
  MoreHorizontal,
  UserRound,
  type LucideIcon,
} from "lucide-react";
import { Link } from "@/components/layout/router.client";
import { api } from "@/shared/middleware/client-api.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { canApproveAny } from "@/modules/approvals/services/approval-queries";
import { useNotificationBell } from "@/modules/notifications/services/notification-queries";
import { cn } from "@/shared/utils/cn";

interface TabDef {
  key: string;
  label: string;
  to: string;
  icon: LucideIcon;
  /** Matches nested routes (/app/leave/new counts as Leave). */
  match: (path: string) => boolean;
  perm?: string;
  feature?: string;
  badge?: "notifications" | "approvals";
}

const TABS: TabDef[] = [
  {
    key: "dashboard",
    label: "Dashboard",
    to: "/app/dashboard",
    icon: LayoutDashboard,
    match: (p) => p.startsWith("/app/dashboard"),
    perm: "employees:read",
  },
  {
    key: "home",
    label: "Home",
    to: "/app/ess",
    icon: Home,
    match: (p) => p.startsWith("/app/ess"),
    perm: "ess:access",
  },
  {
    key: "attendance",
    label: "Attendance",
    to: "/app/attendance",
    icon: Clock,
    match: (p) => p.startsWith("/app/attendance"),
    feature: "attendance",
  },
  {
    key: "leave",
    label: "Leave",
    to: "/app/leave",
    icon: CalendarDays,
    match: (p) => p.startsWith("/app/leave"),
    feature: "leave",
  },
  {
    key: "approvals",
    label: "Approvals",
    to: "/app/approvals",
    icon: ListChecks,
    match: (p) => p.startsWith("/app/approvals"),
    badge: "approvals",
  },
  {
    key: "notifications",
    label: "Inbox",
    to: "/app/inbox",
    icon: Inbox,
    match: (p) => p.startsWith("/app/inbox"),
    badge: "notifications",
  },
  {
    key: "account",
    label: "Me",
    to: "/app/account",
    icon: UserRound,
    match: (p) => p.startsWith("/app/account"),
  },
];

/** Max row/waiting destinations between the two endpoints. */
const MAX_MIDDLE = 3;
/** Hard cap on visible destinations, excluding the More button. */
const MAX_TABS = 5;

/** Static Tailwind grid-cols lookup so rendered columns match tabs + More. */
const GRID_COLS_CLASS: Record<number, string> = {
  2: "grid-cols-2",
  3: "grid-cols-3",
  4: "grid-cols-4",
  5: "grid-cols-5",
  6: "grid-cols-6",
};

export function mobileTabsFor(
  permissions: string[],
  features: Record<string, boolean>,
  planModules: string[],
): TabDef[] {
  const canSeeApprovals =
    hasPerm(permissions, "approvals:manage") || canApproveAny(permissions);
  const allowed = TABS.filter(
    (t) =>
      (!t.perm || hasPerm(permissions, t.perm)) &&
      (!t.feature || (features[t.feature] !== false && planModules.includes(t.feature))) &&
      (t.key !== "approvals" || canSeeApprovals),
  );
  // Keep the first allowed destination (the user's home). Keep the
  // unified Inbox (#63) and Me/Profile hub (#62) at the trailing edge unless
  // one is itself the first permitted destination (a minimal-role edge case).
  const first = allowed[0];
  if (!first) return [];
  const trailing = allowed.filter(
    (t) => t !== first && (t.key === "notifications" || t.key === "account"),
  );
  const middleCandidates = allowed.filter(
    (t) => t !== first && !trailing.includes(t),
  );
  // Dashboard and Home/ESS are both "first" destinations; when the dashboard
  // is available on mobile, ESS is reachable from the drawer so the row keeps
  // room for a module tab (Leave / Attendance) instead.
  const withoutHome = first.key === "dashboard"
    ? middleCandidates.filter((t) => t.key !== "home")
    : middleCandidates;
  const slots = Math.max(0, MAX_TABS - 1 - trailing.length);
  // Approvals (a badge destination) outranks a plain module when the row is
  // full — an approver must reach their queue in one tap (#60).
  const middle = withoutHome
    .sort((a, b) => Number(Boolean(b.badge)) - Number(Boolean(a.badge)))
    .slice(0, Math.min(MAX_MIDDLE, slots));
  return [first, ...middle, ...trailing];
}

function badgeCount(
  tab: TabDef,
  unread: number,
  waiting: number,
): number {
  if (tab.badge === "notifications") return unread;
  if (tab.badge === "approvals") return waiting;
  return 0;
}

function tabLabel(tab: TabDef, count: number): string {
  return count > 0 ? `${tab.label}, ${count} ${tab.badge === "approvals" ? "waiting" : "unread"}` : tab.label;
}

export function MobileTabBar({
  path,
  permissions,
  features,
  planModules,
  onOpenMore,
  moreOpen,
}: {
  path: string;
  permissions: string[];
  features: Record<string, boolean>;
  planModules: string[];
  onOpenMore: () => void;
  moreOpen: boolean;
}) {
  const tabs = mobileTabsFor(permissions, features, planModules);

  // Same query key AND fetcher as the topbar bell: one request, one cache
  // entry, and root invalidation refreshes both.
  const { data: bell } = useNotificationBell(12);
  const unread = bell?.unread ?? 0;
  // Privacy: only callers who can act on approvals (or configure them) may
  // read the approvals inbox; plain employees never hit the endpoint.
  const canSeeApprovals =
    hasPerm(permissions, "approvals:manage") || canApproveAny(permissions);
  const waiting = useQuery({
    queryKey: ["approvals-inbox"],
    queryFn: () => api.get<{ rows: unknown[] }>("/api/v1/tenant/approvals/inbox"),
    select: (d) => (Array.isArray(d?.rows) ? d.rows.length : 0),
    staleTime: 60_000,
    enabled: canSeeApprovals,
  });

  if (tabs.length === 0) return null;

  return (
    <nav
      aria-label="Mobile navigation"
      className="no-print fixed inset-x-0 bottom-0 z-(--layer-navigation) border-t bg-background/95 pb-[env(safe-area-inset-bottom)] backdrop-blur supports-[backdrop-filter]:bg-background/85 lg:hidden"
    >
      <ul className={cn("mx-auto grid max-w-lg", GRID_COLS_CLASS[tabs.length + 1] ?? "grid-cols-6")}>
        {tabs.map((tab) => {
          const active = tab.match(path);
          const count = badgeCount(tab, unread, waiting.data ?? 0);
          const Icon = tab.icon;
          return (
            <li key={tab.key} className="min-w-0">
              <Link
                to={tab.to}
                aria-current={active ? "page" : undefined}
                aria-label={tabLabel(tab, count)}
                className={cn(
                  "relative flex min-h-[56px] flex-col items-center justify-center gap-0.5 px-0.5 text-2xs font-medium leading-tight tracking-tight outline-none transition-colors focus-visible:ring-2 focus-visible:ring-inset focus-visible:ring-ring/60",
                  active ? "text-primary-strong" : "text-muted-foreground hover:text-foreground",
                )}
              >
                <span
                  className={cn(
                    "relative flex items-center justify-center rounded-full px-3 py-1 transition-colors duration-(--motion-duration-fast)",
                    active && "bg-primary/10",
                  )}
                >
                  <Icon className="h-[18px] w-[18px]" aria-hidden="true" />
                  {count > 0 && (
                    <span
                      aria-hidden="true"
                      className="absolute right-0.5 top-0 flex h-4 min-w-4 items-center justify-center rounded-full bg-danger px-1 text-2xs font-semibold leading-none text-danger-foreground"
                    >
                      {count > 99 ? "99+" : count}
                    </span>
                  )}
                </span>
                <span className="max-w-full truncate">{tab.label}</span>
              </Link>
            </li>
          );
        })}
        <li>
          <button
            type="button"
            onClick={onOpenMore}
            aria-expanded={moreOpen}
            aria-haspopup="dialog"
            className={cn(
              "flex min-h-[56px] w-full flex-col items-center justify-center gap-0.5 px-0.5 text-2xs font-medium leading-tight tracking-tight outline-none transition-colors focus-visible:ring-2 focus-visible:ring-inset focus-visible:ring-ring/60",
              moreOpen ? "text-primary-strong" : "text-muted-foreground hover:text-foreground",
            )}
          >
            <MoreHorizontal className="h-5 w-5" aria-hidden="true" />
            <span>More</span>
          </button>
        </li>
      </ul>
    </nav>
  );
}
