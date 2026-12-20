"use client";

// WorkZen HR — platform administration shell (#/admin/*).
// Distinct authorization domain from tenant workspaces.
import { Suspense, lazy, useEffect, useMemo, useRef, useState } from "react";
import {
  LogOut, Menu, PanelLeftClose, PanelLeftOpen, Sun, Moon, Globe, ChevronDown,
} from "lucide-react";
import { PLATFORM_NAV } from "@/modules/platform-admin/services/navigation";
import { PlatformCommandPalette, PlatformCommandPaletteTrigger } from "@/modules/platform-admin/ui/PlatformCommandPalette";
import { Link, useRoute } from "@/components/layout/router.client";
import { Container } from "@/components/layout/Container";
import { Breadcrumbs } from "@/components/shared/Breadcrumbs";
import { LogoMark } from "@/components/shared/Logo";
import { NotFoundPage } from "@/components/shared/ErrorPages";
import { RouteFade } from "@/components/shared/Motion";
import { useSessionStore, usePlatformSession } from "@/modules/auth/services/session-store.client";
import { ChangePasswordScreen } from "@/modules/auth/ui/ChangePasswordScreen";
import { Sheet, SheetContent, SheetDescription, SheetTitle, SheetTrigger } from "@/components/ui/sheet";
import { DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuLabel, DropdownMenuSeparator, DropdownMenuTrigger } from "@/components/ui/dropdown-menu";
import { Badge } from "@/components/ui/badge";
import { ThemeSwitcher } from "@/components/shared/ThemeSwitcher";
import { PageLoading } from "@/components/shared/PageLoading";
import { RestrictedState } from "@/components/shared/RestrictedState";
import { hasPlatformRank } from "@/shared/permissions/permissions";
import { APP_NAME } from "@/config/app";
import { cn } from "@/shared/utils/cn";
import { initials, statusLabel } from "@/shared/utils/format";

// Per-view lazy loading (ported from WorkZenHR web).
const PlatformDashboard = lazy(() => import("@/modules/platform-admin/ui/DashboardPage"));
const TenantsPage = lazy(() => import("@/modules/platform-admin/ui/TenantsPage"));
const TenantDetailPage = lazy(() => import("@/modules/platform-admin/ui/TenantDetailPage"));
const SubscriptionsPage = lazy(() => import("@/modules/billing/ui/SubscriptionsPage"));
const BillingPage = lazy(() => import("@/modules/billing/ui/BillingPage"));
const PlansPage = lazy(() => import("@/modules/billing/ui/PlansPage"));
const PlatformUsersPage = lazy(() => import("@/modules/platform-admin/ui/PlatformUsersPage"));
const AuditLogsPage = lazy(() => import("@/modules/platform-admin/ui/AuditLogsPage"));
const MonitoringPage = lazy(() => import("@/modules/platform-admin/ui/MonitoringPage"));
const PlatformSettingsPage = lazy(() => import("@/modules/platform-admin/ui/PlatformSettingsPage"));

export default function PlatformApp() {
  const route = useRoute();
  const collapsed = useSessionStore((s) => s.sidebarCollapsed);
  const toggleSidebar = useSessionStore((s) => s.toggleSidebar);
  const logout = useSessionStore((s) => s.logout);
  const session = usePlatformSession();
  const role = session?.user.role;
  // UI rank filter only — mirrors backend read minima; server remains authoritative.
  const visibleNav = useMemo(
    () =>
      PLATFORM_NAV.map((g) => ({ ...g, items: g.items.filter((i) => hasPlatformRank(role, i.minRole)) })).filter(
        (g) => g.items.length > 0,
      ),
    [role],
  );
  const [mobileOpen, setMobileOpen] = useState(false);
  const mainRef = useRef<HTMLElement>(null);

  const path = route.path === "/admin" || route.path === "/admin/" ? "/admin/dashboard" : route.path;

  useEffect(() => {
    const main = mainRef.current;
    if (!main) return;
    main.focus({ preventScroll: true });
    window.scrollTo({ top: 0, left: 0, behavior: "auto" });
  }, [path]);

  // Topbar context: group + destination for the current route.
  const currentNav = useMemo(() => {
    const flat = visibleNav.flatMap((g) => g.items.map((item) => ({ ...item, group: g.group })));
    return (
      flat
        .filter((item) => path === item.to || path.startsWith(`${item.to}/`))
        .sort((a, b) => b.to.length - a.to.length)[0] ?? null
    );
  }, [path, visibleNav]);

  // A temporary password blocks the console until it is replaced.
  if (session?.user.mustChangePassword) {
    return <ChangePasswordScreen userType="platform" email={session.user.email} />;
  }

  const segments = path.replace(/^\//, "").split("/").filter(Boolean); // ['admin', ...]
  const section = segments[1] ?? "dashboard";
  const param = segments[2];

  let content;
  switch (section) {
    case "dashboard": content = <PlatformDashboard />; break;
    case "tenants": content = param ? <TenantDetailPage tenantId={param} /> : <TenantsPage />; break;
    case "subscriptions": content = <SubscriptionsPage />; break;
    case "billing": content = <BillingPage />; break;
    case "plans": content = <PlansPage />; break;
    case "users": content = hasPlatformRank(role, "SUPER_ADMIN") ? <PlatformUsersPage /> : <RestrictedState what="manage platform users" />; break;
    case "audit-logs": content = <AuditLogsPage />; break;
    case "monitoring": content = <MonitoringPage />; break;
    case "settings": content = <PlatformSettingsPage />; break;
    default: content = <NotFoundPage fullScreen={false} homeTo="/admin/dashboard" homeLabel="Back to dashboard" />;
  }

  return (
    <div className="flex min-h-screen bg-canvas">
      <a
        href="#main-content"
        className="sr-only focus:not-sr-only focus:absolute focus:left-4 focus:top-4 focus:z-[100] focus:rounded-md focus:bg-background focus:px-4 focus:py-2 focus:text-sm focus:font-medium focus:shadow-md focus:outline-none focus:ring-2 focus:ring-ring"
      >
        Skip to content
      </a>
      <aside
        data-sidebar=""
        className={cn(
          "sticky top-0 hidden h-screen shrink-0 flex-col border-r border-sidebar-border bg-sidebar text-sidebar-foreground transition-[width] duration-200 lg:flex",
          collapsed ? "w-16" : "w-[232px]"
        )}
      >
        <PlatformSidebar nav={visibleNav} collapsed={collapsed} onToggle={toggleSidebar} path={path} />
      </aside>

      <Sheet open={mobileOpen} onOpenChange={setMobileOpen}>
        <div className="flex min-w-0 flex-1 flex-col">
          <header data-topbar="" className="sticky top-0 z-(--layer-sticky) flex min-h-[60px] items-center gap-2 border-b bg-background/85 px-4 py-2 backdrop-blur supports-[backdrop-filter]:bg-background/75 lg:px-6">
            <SheetTrigger asChild>
              <button
                type="button"
                className="flex h-9 w-9 items-center justify-center rounded-md text-muted-foreground outline-none transition-colors hover:bg-accent hover:text-foreground focus-visible:ring-[3px] focus-visible:ring-ring/50 max-sm:h-11 max-sm:w-11 lg:hidden"
                aria-label="Open navigation"
              >
                <Menu className="h-5 w-5" aria-hidden="true" />
              </button>
            </SheetTrigger>

            <Badge
              variant="outline"
              className="hidden h-5 rounded-md border-border bg-muted/60 px-1.5 text-2xs font-semibold uppercase tracking-wider text-muted-foreground sm:inline-flex"
            >
              Platform
            </Badge>

            {/* Issue #59: below md the breadcrumb is hidden, so the current
                page title takes its place — the sticky topbar keeps context. */}
            {currentNav && (
              <p
                className="min-w-0 truncate text-compact font-medium text-foreground md:hidden"
                title={currentNav.label}
                aria-hidden="true"
              >
                {currentNav.label}
              </p>
            )}
            <div className="hidden min-w-0 items-center gap-2 md:flex">
              {currentNav && (
                <Breadcrumbs
                  homeTo="/admin/dashboard"
                  items={[{ label: currentNav.group }, { label: currentNav.label }]}
                  className="truncate"
                />
              )}
            </div>

            <div className="ml-auto flex items-center gap-1 sm:gap-1.5">
              <PlatformCommandPaletteTrigger />
              <div className="mx-1 hidden h-5 w-px bg-border sm:block" aria-hidden="true" />
              <a
                href={process.env.NEXT_PUBLIC_MARKETING_URL ?? (process.env.NEXT_PUBLIC_BASE_DOMAIN ? `https://${process.env.NEXT_PUBLIC_BASE_DOMAIN}` : "/")}
                target="_blank"
                rel="noopener noreferrer"
                className="hidden h-9 items-center gap-1.5 rounded-md px-2.5 text-compact font-medium text-muted-foreground outline-none transition-colors hover:bg-accent hover:text-foreground focus-visible:ring-[3px] focus-visible:ring-ring/50 sm:flex"
              >
                <Globe className="h-4 w-4" aria-hidden="true" /> View website
              </a>
              <div className="mx-1 hidden h-5 w-px bg-border sm:block" aria-hidden="true" />
              <ThemeSwitcher />
              <div className="mx-1 hidden h-5 w-px bg-border sm:block" aria-hidden="true" />
              <DropdownMenu>
                <DropdownMenuTrigger asChild>
                  <button
                    type="button"
                    className="flex h-9 items-center gap-2 rounded-md p-1 pr-1.5 text-left outline-none transition-colors hover:bg-accent focus-visible:ring-[3px] focus-visible:ring-ring/50 max-sm:h-11 max-sm:w-11 max-sm:justify-center max-sm:p-0"
                    aria-label="Account menu"
                  >
                    <span className="flex h-7 w-7 shrink-0 items-center justify-center rounded-full bg-muted text-xs font-semibold text-foreground">
                      {initials(session?.user.name ?? "Admin")}
                    </span>
                    <span className="hidden min-w-0 flex-col leading-tight md:flex">
                      <span className="max-w-36 truncate text-compact font-medium">{session?.user.name}</span>
                      <span className="max-w-36 truncate text-2xs text-muted-foreground">
                        {statusLabel(session?.user.role)}
                      </span>
                    </span>
                    <ChevronDown className="hidden h-3.5 w-3.5 shrink-0 text-muted-foreground md:block" aria-hidden="true" />
                  </button>
                </DropdownMenuTrigger>
                <DropdownMenuContent align="end" className="w-56">
                  <DropdownMenuLabel>
                    <p className="text-sm font-medium">{session?.user.name}</p>
                    <p className="truncate text-xs font-normal text-muted-foreground">{session?.user.email}</p>
                    <Badge variant="outline" className="mt-1.5">{statusLabel(session?.user.role)}</Badge>
                  </DropdownMenuLabel>
                  <DropdownMenuSeparator />
                  <DropdownMenuItem onClick={() => logout("platform")} className="text-danger focus:text-danger dark:text-danger">
                    <LogOut className="mr-2 h-4 w-4" aria-hidden="true" /> Sign out
                  </DropdownMenuItem>
                </DropdownMenuContent>
              </DropdownMenu>
            </div>
          </header>
          <main id="main-content" ref={mainRef} tabIndex={-1} className="flex-1 outline-none">
            <div className="sr-only" aria-live="polite" aria-atomic="true">
              {currentNav ? `${currentNav.group}: ${currentNav.label}` : "Platform Console"}
            </div>
            {/* RouteFade re-keys per route: same shared page entrance as the
                tenant workspace (reduced-motion safe). */}
            <RouteFade dep={path}>
              <Container className="space-y-[var(--content-gap)] py-[var(--page-padding)]">
                <Suspense fallback={<PageLoading />}>{content}</Suspense>
              </Container>
            </RouteFade>
          </main>
          <footer className="mt-auto flex flex-wrap items-center justify-between gap-2 border-t bg-background px-4 py-2.5 text-2xs text-muted-foreground sm:px-6">
            <span>{APP_NAME} Platform · Internal use only</span>
            <span>© {new Date().getFullYear()} {APP_NAME}</span>
          </footer>
        </div>
        <SheetContent side="left" className="w-[280px] border-sidebar-border bg-sidebar p-0 text-sidebar-foreground sm:w-[300px]">
          <SheetTitle className="sr-only">Navigation</SheetTitle>
          <SheetDescription className="sr-only">Platform administration navigation menu</SheetDescription>
          <PlatformSidebar nav={visibleNav} collapsed={false} onToggle={() => setMobileOpen(false)} path={path} onNavigate={() => setMobileOpen(false)} isMobileDrawer />
        </SheetContent>
      </Sheet>
      <PlatformCommandPalette />
    </div>
  );
}

function PlatformSidebar({
  nav,
  collapsed,
  onToggle,
  path,
  onNavigate,
  isMobileDrawer,
}: {
  nav: typeof PLATFORM_NAV;
  collapsed: boolean;
  onToggle: () => void;
  path: string;
  onNavigate?: () => void;
  isMobileDrawer?: boolean;
}) {
  return (
    <div className="flex h-full flex-col">
      {/* pr-8 keeps the name clear of the mobile drawer's close button. */}
      <div className={cn("flex h-[60px] items-center gap-3 border-b border-border pl-4 pr-10", collapsed && "justify-center px-0")}>
        <LogoMark className="h-9 w-9" />
        {!collapsed && (
          <div className="min-w-0 flex-1">
            <p className="truncate text-compact font-semibold leading-tight">WorkZen</p>
            <p className="mt-0.5 truncate text-2xs text-muted-foreground">Platform Console</p>
          </div>
        )}
      </div>
      <nav className="flex-1 space-y-3 overflow-y-auto px-2.5 py-3" aria-label="Platform navigation">
        {nav.map((group) => (
          <div key={group.group}>
            {!collapsed && (
              <p className="px-2.5 pb-1.5 text-2xs font-semibold uppercase tracking-wider text-muted-foreground/80">
                {group.group}
              </p>
            )}
            <div className="space-y-0.5">
              {group.items.map((item) => {
                const active = path === item.to || path.startsWith(`${item.to}/`);
                return (
                  <Link
                    key={item.to}
                    to={item.to}
                    onClick={() => onNavigate?.()}
                    title={collapsed ? item.label : undefined}
                    aria-current={active ? "page" : undefined}
                    className={cn(
                      "relative flex w-full items-center gap-2.5 rounded-md px-2.5 py-2 text-compact font-medium outline-none transition-colors duration-(--motion-duration-fast) focus-visible:ring-2 focus-visible:ring-ring max-sm:min-h-11",
                      active
                        ? "bg-sidebar-primary/10 font-semibold text-foreground shadow-2xs"
                        : "text-muted-foreground hover:bg-sidebar-accent hover:text-sidebar-accent-foreground",
                      collapsed && "justify-center px-0"
                    )}
                  >
                    {active && !collapsed && (
                      <span
                        className="absolute left-0 top-1/2 h-4 w-0.5 -translate-y-1/2 rounded-full bg-sidebar-primary"
                        aria-hidden="true"
                      />
                    )}
                    <item.icon aria-hidden="true" className={cn("h-4 w-4 shrink-0", active && "text-sidebar-primary")} />
                    {!collapsed ? <span className="truncate">{item.label}</span> : <span className="sr-only">{item.label}</span>}
                  </Link>
                );
              })}
            </div>
          </div>
        ))}
      </nav>
      <div className="border-t border-border p-2">
        <button
          type="button"
          onClick={onToggle}
          className={cn(
            "flex w-full items-center gap-2.5 rounded-md px-2.5 py-1.5 text-compact font-medium text-muted-foreground outline-none transition-colors hover:bg-sidebar-accent hover:text-sidebar-accent-foreground focus-visible:ring-2 focus-visible:ring-ring max-sm:min-h-11 lg:flex",
            collapsed && "justify-center px-0"
          )}
          aria-label={isMobileDrawer ? "Close navigation" : collapsed ? "Expand sidebar" : "Collapse sidebar"}
        >
          {collapsed ? <PanelLeftOpen className="h-4 w-4" aria-hidden="true" /> : <PanelLeftClose className="h-4 w-4" aria-hidden="true" />}
          {!collapsed && (isMobileDrawer ? "Close menu" : "Collapse")}
        </button>
      </div>
    </div>
  );
}

export { Sun, Moon };
