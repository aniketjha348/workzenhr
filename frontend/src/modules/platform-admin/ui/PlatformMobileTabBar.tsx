"use client";

// Persistent mobile navigation for the platform console (mirrors the tenant
// MobileTabBar). Four destination tabs + "More" (opens the full drawer sheet).
// Every tab is SUPPORT-level, so all platform roles can reach them.
import { Activity, Building2, LayoutDashboard, MoreHorizontal, Receipt, type LucideIcon } from "lucide-react";
import { Link } from "@/components/layout/router.client";
import { cn } from "@/shared/utils/cn";

interface PlatformTabDef {
  key: string;
  label: string;
  to: string;
  icon: LucideIcon;
  match: (path: string) => boolean;
}

const TABS: PlatformTabDef[] = [
  {
    key: "dashboard",
    label: "Dashboard",
    to: "/admin/dashboard",
    icon: LayoutDashboard,
    match: (p) => p === "/admin" || p === "/admin/" || p.startsWith("/admin/dashboard"),
  },
  {
    key: "tenants",
    label: "Tenants",
    to: "/admin/tenants",
    icon: Building2,
    match: (p) => p.startsWith("/admin/tenants"),
  },
  {
    key: "billing",
    label: "Billing",
    to: "/admin/billing",
    icon: Receipt,
    match: (p) =>
      p.startsWith("/admin/billing") ||
      p.startsWith("/admin/subscriptions") ||
      p.startsWith("/admin/plans"),
  },
  {
    key: "monitoring",
    label: "Monitoring",
    to: "/admin/monitoring",
    icon: Activity,
    match: (p) => p.startsWith("/admin/monitoring"),
  },
];

export function PlatformMobileTabBar({
  path,
  onOpenMore,
  moreOpen,
}: {
  path: string;
  onOpenMore: () => void;
  moreOpen: boolean;
}) {
  return (
    <nav
      aria-label="Platform mobile navigation"
      className="no-print fixed inset-x-0 bottom-0 z-(--layer-navigation) border-t bg-background/95 pb-[env(safe-area-inset-bottom)] backdrop-blur supports-[backdrop-filter]:bg-background/85 lg:hidden"
    >
      <ul className="mx-auto grid max-w-lg grid-cols-5">
        {TABS.map((tab) => {
          const active = tab.match(path);
          const Icon = tab.icon;
          return (
            <li key={tab.key} className="min-w-0">
              <Link
                to={tab.to}
                aria-current={active ? "page" : undefined}
                className={cn(
                  "relative flex min-h-[56px] flex-col items-center justify-center gap-0.5 px-1 text-2xs font-medium leading-tight tracking-tight outline-none transition-colors focus-visible:ring-2 focus-visible:ring-inset focus-visible:ring-ring/60",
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
                </span>
                <span className="max-w-full truncate">{tab.label}</span>
              </Link>
            </li>
          );
        })}
        <li className="min-w-0">
          <button
            type="button"
            onClick={onOpenMore}
            aria-expanded={moreOpen}
            aria-haspopup="dialog"
            className={cn(
              "flex min-h-[56px] w-full flex-col items-center justify-center gap-0.5 px-1 text-2xs font-medium leading-tight tracking-tight outline-none transition-colors focus-visible:ring-2 focus-visible:ring-inset focus-visible:ring-ring/60",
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
