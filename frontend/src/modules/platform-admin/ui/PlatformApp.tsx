"use client";

// WorkZen HR — platform administration shell (#/admin/*).
// Replicated from the ERP Platform Admin RootLayout pattern: full-width sticky
// header with collapse chevron + brand mark + Root badge + profile dropdown,
// grouped left sidebar below the header (250px / 80px), muted main surface,
// and centered uppercase footer. Distinct authorization domain from tenants.
import { Suspense, lazy, useEffect, useMemo, useRef, useState } from "react";
import {
  ChevronLeft, ChevronRight, Globe, LogOut, Menu, Moon, Settings, Sun,
} from "lucide-react";
import { PLATFORM_NAV } from "@/modules/platform-admin/services/navigation";
import { PlatformCommandPalette, PlatformCommandPaletteTrigger } from "@/modules/platform-admin/ui/PlatformCommandPalette";
import { PlatformMobileTabBar } from "@/modules/platform-admin/ui/PlatformMobileTabBar";
import { Link, navigate, useRoute } from "@/components/layout/router.client";
import { Container } from "@/components/layout/Container";
import { LogoMark } from "@/components/shared/Logo";
import { NotFoundPage } from "@/components/shared/ErrorPages";
import { RouteFade } from "@/components/shared/Motion";
import { useSessionStore, usePlatformSession } from "@/modules/auth/services/session-store.client";
import { ChangePasswordScreen } from "@/modules/auth/ui/ChangePasswordScreen";
import { Sheet, SheetContent, SheetDescription, SheetTitle, SheetTrigger } from "@/components/ui/sheet";
import { DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuSeparator, DropdownMenuTrigger } from "@/components/ui/dropdown-menu";
import { Badge } from "@/components/ui/badge";
import { ThemeSwitcher } from "@/components/shared/ThemeSwitcher";
import { PageLoading } from "@/components/shared/PageLoading";
import { RestrictedState } from "@/components/shared/RestrictedState";
import { hasPlatformRank } from "@/shared/permissions/permissions";
import { BASE_DOMAIN } from "@/config/base-domain";
import { resolveMarketingUrl } from "@/shared/tenant/host-topology";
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
const AccessBundlesPage = lazy(() => import("@/modules/platform-admin/ui/AccessBundlesPage"));
const RoleTemplatesPage = lazy(() => import("@/modules/platform-admin/ui/RoleTemplatesPage"));
const GlobalHolidaysPage = lazy(() => import("@/modules/platform-admin/ui/GlobalHolidaysPage"));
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
  const isSuperAdmin = role === "SUPER_ADMIN";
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

  // Topbar/SR context: group + destination for the current route.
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
    case "access-bundles": content = <AccessBundlesPage />; break;
    case "role-templates": content = <RoleTemplatesPage />; break;
    case "global-holidays": content = <GlobalHolidaysPage />; break;
    case "users": content = hasPlatformRank(role, "SUPER_ADMIN") ? <PlatformUsersPage /> : <RestrictedState what="manage platform users" />; break;
    case "audit-logs": content = <AuditLogsPage />; break;
    case "monitoring": content = <MonitoringPage />; break;
    case "settings": content = <PlatformSettingsPage />; break;
    default: content = <NotFoundPage fullScreen={false} homeTo="/admin/dashboard" homeLabel="Back to dashboard" />;
  }

  const userName = session?.user.name ?? "Admin";
  const userEmail = session?.user.email ?? "";

  return (
    <div className="flex min-h-screen flex-col bg-background font-sans selection:bg-primary/20 selection:text-primary-strong">
      <a
        href="#main-content"
        className="sr-only focus:not-sr-only focus:absolute focus:left-4 focus:top-4 focus:z-(--layer-system) focus:rounded-md focus:bg-background focus:px-4 focus:py-2 focus:text-sm focus:font-medium focus:shadow-pop focus:outline-none focus:ring-2 focus:ring-ring"
      >
        Skip to content
      </a>

      <Sheet open={mobileOpen} onOpenChange={setMobileOpen}>
        {/* ERP RootLayout full-width sticky top header */}
        <header
          data-topbar=""
          className="no-print sticky top-0 z-(--layer-sticky) flex h-[calc(3.5rem+env(safe-area-inset-top))] shrink-0 items-center justify-between gap-2 border-b border-border/60 bg-card px-4 py-2 pt-[calc(0.5rem+env(safe-area-inset-top))] sm:gap-2.5 sm:px-5 lg:px-6"
        >
          <div className="flex min-w-0 items-center gap-3">
            <SheetTrigger asChild>
              <button
                type="button"
                className="flex h-9 w-9 shrink-0 items-center justify-center rounded-lg text-muted-foreground outline-none transition-colors hover:bg-muted hover:text-foreground focus-visible:ring-[3px] focus-visible:ring-ring/50 max-sm:h-11 max-sm:w-11 lg:hidden"
                aria-label="Open navigation"
              >
                <Menu className="h-5 w-5" aria-hidden="true" />
              </button>
            </SheetTrigger>

            <button
              type="button"
              onClick={toggleSidebar}
              aria-label={collapsed ? "Expand sidebar" : "Collapse sidebar"}
              aria-expanded={!collapsed}
              title={collapsed ? "Expand sidebar" : "Collapse sidebar"}
              className="hidden h-9 w-9 shrink-0 items-center justify-center rounded-lg text-muted-foreground outline-none transition-[color,background-color,border-color,box-shadow,transform,opacity] hover:bg-muted hover:text-primary-strong focus-visible:ring-[3px] focus-visible:ring-ring/50 active:scale-95 lg:flex"
            >
              <ChevronLeft
                className={cn("h-5 w-5 transition-transform duration-200", collapsed && "rotate-180")}
                aria-hidden="true"
              />
            </button>

            <Link to="/admin/dashboard" className="group flex min-w-0 items-center gap-3 transition-[color,background-color,border-color,box-shadow,transform,opacity]">
              <LogoMark className="h-8 w-8 shrink-0 rounded-lg shadow-xs shadow-primary/20 transition-transform group-hover:scale-105" />
              <span className="flex min-w-0 flex-col">
                <span className="truncate text-[15px] font-bold leading-none tracking-tight text-foreground">
                  Platform Admin
                </span>
                <span className="mt-0.5 hidden truncate text-2xs leading-none text-muted-foreground sm:block">
                  Organizations · Plans · Access
                </span>
              </span>
              {isSuperAdmin && (
                <Badge
                  variant="outline"
                  className="hidden h-4 border-warning/30 bg-warning-subtle px-1.5 py-0 text-2xs font-semibold uppercase tracking-widest text-warning-foreground sm:inline-flex dark:text-warning"
                >
                  Root
                </Badge>
              )}
            </Link>
          </div>

          <div className="flex shrink-0 items-center gap-1.5 sm:gap-3">
            <PlatformCommandPaletteTrigger />
            <a
              href={resolveMarketingUrl(process.env.NEXT_PUBLIC_MARKETING_URL, BASE_DOMAIN)}
              target="_blank"
              rel="noopener noreferrer"
              className="hidden h-9 items-center gap-1.5 rounded-lg px-2.5 text-xs font-medium text-muted-foreground outline-none transition-colors hover:bg-muted hover:text-foreground focus-visible:ring-[3px] focus-visible:ring-ring/50 xl:flex"
            >
              <Globe className="h-4 w-4" aria-hidden="true" /> View website
            </a>
            <ThemeSwitcher className="h-9 w-9 rounded-lg border border-border/40 bg-muted/40" />
            <div className="mx-0.5 hidden h-7 w-px bg-border/60 sm:block" aria-hidden="true" />
            <DropdownMenu>
              <DropdownMenuTrigger asChild>
                <button
                  type="button"
                  className="group flex items-center gap-3 rounded-lg py-1 pl-1 pr-1 text-left outline-none transition-[color,background-color,border-color,box-shadow,transform,opacity] hover:bg-muted/60 focus-visible:ring-[3px] focus-visible:ring-ring/50 max-sm:h-11 max-sm:w-11 max-sm:justify-center max-sm:p-0 sm:pl-2"
                  aria-label="Account menu"
                >
                  <span className="hidden flex-col items-end md:flex">
                    <span className="mb-0.5 max-w-36 truncate text-xs font-bold leading-none text-foreground">
                      {userName}
                    </span>
                    <span className="max-w-36 truncate text-2xs font-medium leading-none text-muted-foreground">
                      {userEmail || statusLabel(role)}
                    </span>
                  </span>
                  <span className="flex h-7 w-7 shrink-0 items-center justify-center rounded-full bg-primary/10 text-2xs font-bold text-primary-strong transition-transform group-hover:scale-105">
                    {initials(userName)}
                  </span>
                </button>
              </DropdownMenuTrigger>
              <DropdownMenuContent align="end" className="w-60 rounded-lg border-border p-2 shadow-modal">
                <div className="mb-2 flex items-center gap-3 rounded-lg bg-muted/50 px-3 py-3">
                  <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-full border border-border/50 bg-background text-sm font-bold text-primary-strong shadow-xs">
                    {initials(userName)}
                  </div>
                  <div className="min-w-0 flex-1">
                    <p className="mb-1 truncate text-xs font-semibold leading-none text-foreground">{userName}</p>
                    <p className="truncate text-2xs font-medium leading-none text-muted-foreground">{userEmail}</p>
                    <Badge variant="outline" className="mt-1.5 h-4 px-1.5 text-2xs">{statusLabel(role)}</Badge>
                  </div>
                </div>
                <div className="space-y-0.5">
                  <DropdownMenuItem
                    onClick={() => navigate("/admin/settings")}
                    className="gap-3 rounded-lg px-3 py-2 text-xs font-medium max-sm:min-h-11"
                  >
                    <Settings className="h-4 w-4 text-muted-foreground" aria-hidden="true" /> Account Settings
                  </DropdownMenuItem>
                  <DropdownMenuItem asChild className="gap-3 rounded-lg px-3 py-2 text-xs font-medium max-sm:min-h-11 xl:hidden">
                    <a
                      href={resolveMarketingUrl(process.env.NEXT_PUBLIC_MARKETING_URL, BASE_DOMAIN)}
                      target="_blank"
                      rel="noopener noreferrer"
                    >
                      <Globe className="h-4 w-4 text-muted-foreground" aria-hidden="true" /> View website
                    </a>
                  </DropdownMenuItem>
                  <DropdownMenuSeparator className="my-1" />
                  <DropdownMenuItem
                    onClick={() => logout("platform")}
                    className="gap-3 rounded-lg px-3 py-2 text-xs font-semibold text-danger focus:bg-danger/10 focus:text-danger max-sm:min-h-11"
                  >
                    <LogOut className="h-4 w-4" aria-hidden="true" /> Sign Out
                  </DropdownMenuItem>
                </div>
              </DropdownMenuContent>
            </DropdownMenu>
          </div>
        </header>

        {/* ERP RootLayout body wrapper: grouped sidebar below header + main */}
        <div className="relative flex flex-1">
          <aside
            data-sidebar=""
            className={cn(
              "sticky top-14 hidden h-[calc(100vh-3.5rem)] shrink-0 overflow-y-auto border-r border-border/40 bg-sidebar/70 px-3 py-4 backdrop-blur-xs transition-[width] duration-200 lg:block",
              collapsed ? "w-[64px] px-2" : "w-[236px]",
            )}
          >
            <PlatformSidebarNav nav={visibleNav} collapsed={collapsed} path={path} />
          </aside>

          <main id="main-content" ref={mainRef} tabIndex={-1} className="flex min-w-0 flex-1 flex-col bg-muted/20 pb-24 outline-none lg:pb-0">
            <div className="sr-only" aria-live="polite" aria-atomic="true">
              {currentNav ? `${currentNav.group}: ${currentNav.label}` : "Platform Console"}
            </div>
            <div className="flex flex-1 flex-col">
              <RouteFade dep={path} className="flex-1">
                <Container padded={false} className="space-y-4 px-4 py-4 sm:px-5 sm:py-5 lg:px-6 lg:py-6">
                  <Suspense fallback={<PageLoading />}>{content}</Suspense>
                </Container>
              </RouteFade>
              <footer className="mt-auto border-t border-border/30 px-4 py-3 text-center sm:px-5 lg:px-6">
                <p className="text-2xs font-medium uppercase tracking-[0.16em] text-muted-foreground/70">
                  © {new Date().getFullYear()} {APP_NAME} Platform Admin · Internal use only
                </p>
              </footer>
            </div>
          </main>
        </div>

        {/* Bottom sheet on phones, side drawer from sm up: same nav content. */}
        <SheetContent
          side="left"
          className="w-72 overflow-y-auto border-sidebar-border bg-card p-5 text-sidebar-foreground shadow-modal max-sm:inset-x-0 max-sm:top-auto max-sm:bottom-0 max-sm:h-[85dvh] max-sm:w-full max-sm:rounded-t-xl max-sm:border-t max-sm:border-r-0 max-sm:pb-[env(safe-area-inset-bottom)]"
        >
          <SheetTitle className="sr-only">Navigation</SheetTitle>
          <SheetDescription className="sr-only">Platform administration navigation menu</SheetDescription>
          <div className="mb-6 flex items-center gap-2.5">
            <LogoMark className="h-8 w-8 shrink-0 shadow-xs" />
            <span className="text-sm font-bold tracking-tight text-foreground">Platform Admin</span>
          </div>
          <PlatformSidebarNav
            nav={visibleNav}
            collapsed={false}
            path={path}
            onNavigate={() => setMobileOpen(false)}
          />
        </SheetContent>
      </Sheet>
      <PlatformMobileTabBar
        path={path}
        onOpenMore={() => setMobileOpen(true)}
        moreOpen={mobileOpen}
      />
      <PlatformCommandPalette />
    </div>
  );
}

function PlatformSidebarNav({
  nav,
  collapsed,
  path,
  onNavigate,
}: {
  nav: typeof PLATFORM_NAV;
  collapsed: boolean;
  path: string;
  onNavigate?: () => void;
}) {
  return (
    <nav className="space-y-3" aria-label="Platform navigation">
      {nav.map((group) => (
        <div key={group.group}>
          {!collapsed && (
            <p className="mb-1 px-2 text-2xs font-semibold uppercase tracking-[0.16em] text-muted-foreground/70">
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
                    "relative flex items-center rounded-lg text-compact font-medium outline-none transition-colors duration-(--motion-duration-fast) focus-visible:ring-2 focus-visible:ring-ring max-sm:min-h-11",
                    collapsed ? "justify-center p-2.5" : "gap-2.5 px-2.5 py-2",
                    active
                      ? cn(
                          "bg-primary/10 font-semibold text-primary-strong ring-1 ring-inset ring-primary/15",
                          !collapsed && "before:absolute before:left-0 before:top-2 before:bottom-2 before:w-[3px] before:rounded-r-full before:bg-primary",
                        )
                      : "text-muted-foreground hover:bg-muted/70 hover:text-foreground",
                  )}
                >
                  <item.icon
                    aria-hidden="true"
                    className={cn("h-4 w-4 shrink-0", active ? "text-primary-strong" : "text-muted-foreground")}
                  />
                  {!collapsed ? <span className="truncate">{item.label}</span> : <span className="sr-only">{item.label}</span>}
                </Link>
              );
            })}
          </div>
        </div>
      ))}
    </nav>
  );
}

export { Sun, Moon };
