"use client";

// Persistent mobile bottom navigation (#61/#62/#63): Home, Attendance,
// Inbox (with unread badge) and Me — so the workday status, Inbox and the
// Me/Profile hub are reachable without opening the drawer. Desktop keeps the
// sidebar; this bar only shows below md.

import { Bell, Clock, House, LayoutDashboard, UserRound, type LucideIcon } from "lucide-react";
import { Link } from "@/components/layout/router.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions, useTenantSession } from "@/modules/auth/services/session-store.client";
import { useNotificationBell } from "@/modules/notifications/services/notification-queries";
import { cn } from "@/shared/utils/cn";

interface BottomItem {
  to: string;
  label: string;
  icon: LucideIcon;
  badge?: number;
  exact?: boolean;
}

export function MobileBottomNav({ path }: { path: string }) {
  const session = useTenantSession();
  const permissions = usePermissions();
  const features = session?.tenant.features ?? {};
  const planModules = session?.planModules ?? [];
  const { data } = useNotificationBell(12);
  const unread = data?.unread ?? 0;

  const attendanceOn =
    features.attendance !== false && (planModules.length === 0 || planModules.includes("attendance"));

  const home: BottomItem = hasPerm(permissions, "employees:read")
    ? { to: "/app/dashboard", label: "Home", icon: LayoutDashboard, exact: true }
    : { to: "/app/ess", label: "Home", icon: House, exact: true };

  const items: BottomItem[] = [
    home,
    ...(attendanceOn ? [{ to: "/app/attendance", label: "Attendance", icon: Clock }] : []),
    { to: "/app/inbox", label: "Inbox", icon: Bell, badge: unread },
    { to: "/app/account", label: "Me", icon: UserRound },
  ];

  return (
    <nav
      aria-label="Mobile navigation"
      className="fixed inset-x-0 bottom-0 z-40 flex border-t bg-background/95 pb-[env(safe-area-inset-bottom)] shadow-[0_-1px_3px_rgb(0_0_0/0.06)] backdrop-blur supports-[backdrop-filter]:bg-background/85 md:hidden"
    >
      {items.map((item) => {
        const active = item.exact
          ? path === item.to
          : path === item.to || path.startsWith(`${item.to}/`);
        return (
          <Link
            key={item.to}
            to={item.to}
            aria-current={active ? "page" : undefined}
            className={cn(
              "flex min-h-14 flex-1 flex-col items-center justify-center gap-0.5 px-1 py-2 text-2xs font-medium outline-none transition-colors focus-visible:ring-2 focus-visible:ring-inset focus-visible:ring-ring",
              active ? "text-primary" : "text-muted-foreground"
            )}
          >
            <span className="relative">
              <item.icon className="h-5 w-5" aria-hidden="true" />
              {item.badge ? (
                <span
                  aria-label={`${item.badge} unread`}
                  className="absolute -right-2 -top-1.5 flex h-4 min-w-4 items-center justify-center rounded-full bg-danger px-1 text-2xs font-bold text-danger-foreground"
                >
                  <span aria-hidden="true">{item.badge > 9 ? "9+" : item.badge}</span>
                </span>
              ) : null}
            </span>
            <span>{item.label}</span>
          </Link>
        );
      })}
    </nav>
  );
}
