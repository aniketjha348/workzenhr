"use client";

// WorkZen HR — tenant workspace shell (#/app/*).
// Collapsible sidebar (permission + feature-flag filtered), topbar with page
// context, search, notification center, profile menu. Content is switched by
// route segments.
import { Suspense, lazy, useCallback, useEffect, useMemo, useRef, useState } from "react";
import { useQueryClient } from "@tanstack/react-query";
import { ChevronRight, LogOut, Maximize, Menu, Minimize, HelpCircle, Shield } from "lucide-react";
import { Dialog, DialogContent, DialogHeader, DialogTitle, DialogDescription } from "@/components/ui/dialog";
import { Link, useRoute } from "@/components/layout/router.client";
import { Container } from "@/components/layout/Container";
import { NotFoundPage } from "@/components/shared/ErrorPages";
import { PageLoading, type PageLoadingVariant } from "@/components/shared/PageLoading";
import { RouteFade } from "@/components/shared/Motion";
import { PullToRefresh } from "@/components/shared/PullToRefresh";
import { ThemeSwitcher } from "@/components/shared/ThemeSwitcher";
import { ROLE_LABELS } from "@/shared/constants/app-constants";
import { hasPerm } from "@/shared/permissions/permissions";
import { useSessionStore, useTenantSession } from "@/modules/auth/services/session-store.client";
import { RoleGate } from "@/modules/tenant-workspace/ui/RoleGate";
import { ChangePasswordScreen } from "@/modules/auth/ui/ChangePasswordScreen";
import { AccountPreferencesSync } from "@/modules/auth/services/account-preferences.client";
import { CommandPalette, CommandPaletteTrigger } from "@/modules/tenant-workspace/ui/CommandPalette";
import { NotificationBell } from "@/modules/notifications/ui/NotificationBell";
import { ProfileMenu } from "@/modules/tenant-workspace/ui/ProfileMenu";
import { QuickCreateMenu } from "@/modules/tenant-workspace/ui/QuickCreateMenu";
import { BrandTheme } from "@/modules/tenant-workspace/ui/BrandTheme";
import { NAV, visibleNavGroups } from "@/modules/tenant-workspace/services/navigation";
import type { NavGroup } from "@/modules/tenant-workspace/services/navigation";
import { Sheet, SheetContent, SheetDescription, SheetTitle, SheetTrigger } from "@/components/ui/sheet";
import { Tooltip, TooltipContent, TooltipProvider, TooltipTrigger } from "@/components/ui/tooltip";
import { cn } from "@/shared/utils/cn";
import { statusLabel } from "@/shared/utils/format";
import { PAGE_LOADERS, preloadPage } from "@/modules/tenant-workspace/ui/page-loaders";
import { MobileTabBar } from "@/modules/tenant-workspace/ui/MobileTabBar";
import { EmailVerificationBanner } from "@/modules/tenant-workspace/ui/EmailVerificationBanner";

// Per-view lazy loading (ported from WorkZenHR web): the shell stays eager
// (sidebar/topbar/bell) but each workspace page loads on first navigation,
// so the initial tenant bundle is the shell, not all ~20 pages. The loaders
// live in page-loaders.ts so sidebar hover/focus can warm the same memoized
// promise before the click.
const DashboardPage = lazy(PAGE_LOADERS.dashboard);
const EssPage = lazy(PAGE_LOADERS.ess);
const EmployeesPage = lazy(PAGE_LOADERS.employees);
const IdCardsPage = lazy(PAGE_LOADERS.idCards);
const EmployeeDetailPage = lazy(PAGE_LOADERS.employeeDetail);
const OrganizationPage = lazy(PAGE_LOADERS.organization);
const AttendancePage = lazy(PAGE_LOADERS.attendance);
const LeavePage = lazy(PAGE_LOADERS.leave);
const PayrollPage = lazy(PAGE_LOADERS.payroll);
const RecruitmentPage = lazy(PAGE_LOADERS.recruitment);
const PerformancePage = lazy(PAGE_LOADERS.performance);
const FeedPage = lazy(PAGE_LOADERS.feed);
const AnnouncementsPage = lazy(PAGE_LOADERS.announcements);
const DocumentsPage = lazy(PAGE_LOADERS.documents);
const ReportsPage = lazy(PAGE_LOADERS.reports);
const SettingsPage = lazy(PAGE_LOADERS.settings);
const BillingPage = lazy(PAGE_LOADERS.billing);
const AccountPage = lazy(PAGE_LOADERS.account);
const IntegrationsPage = lazy(PAGE_LOADERS.integrations);
const LifecyclePage = lazy(PAGE_LOADERS.lifecycle);
const AssetsPage = lazy(PAGE_LOADERS.assets);
const ExpensesPage = lazy(PAGE_LOADERS.expenses);
const LettersPage = lazy(PAGE_LOADERS.letters);
const HelpdeskPage = lazy(PAGE_LOADERS.helpdesk);
const PollsPage = lazy(PAGE_LOADERS.polls);
const SurveysPage = lazy(PAGE_LOADERS.surveys);
const NotificationsPage = lazy(PAGE_LOADERS.notifications);
const InboxPage = lazy(PAGE_LOADERS.inbox);
const ApprovalsPage = lazy(PAGE_LOADERS.approvals);
const UiKitPage = lazy(PAGE_LOADERS.uiKit);

const EMPTY_PERMISSIONS: string[] = [];
const EMPTY_FEATURES: Record<string, boolean> = {};
const EMPTY_MODULES: string[] = [];

export default function TenantApp() {
  const route = useRoute();
  const session = useTenantSession();
  const collapsed = useSessionStore((s) => s.sidebarCollapsed);
  const toggleSidebar = useSessionStore((s) => s.toggleSidebar);
  const logout = useSessionStore((s) => s.logout);
  const [mobileOpen, setMobileOpen] = useState(false);
  const [helpOpen, setHelpOpen] = useState(false);
  const [isFullscreen, setIsFullscreen] = useState(false);
  const mainRef = useRef<HTMLElement>(null);
  const queryClient = useQueryClient();
  const refreshActive = useCallback(async () => {
    await queryClient.refetchQueries({ type: "active" });
  }, [queryClient]);

  useEffect(() => {
    const onFullscreenChange = () => setIsFullscreen(Boolean(document.fullscreenElement));
    document.addEventListener("fullscreenchange", onFullscreenChange);
    return () => document.removeEventListener("fullscreenchange", onFullscreenChange);
  }, []);

  const toggleFullscreen = useCallback(() => {
    if (document.fullscreenElement) {
      void document.exitFullscreen?.();
    } else {
      void document.documentElement.requestFullscreen?.();
    }
  }, []);

  const permissions = session?.permissions ?? EMPTY_PERMISSIONS;
  const features = session?.tenant.features ?? EMPTY_FEATURES;
  const planModules = session?.planModules ?? EMPTY_MODULES;
  const canOpenSettings = ["settings:manage", "roles:manage", "audit:read"].some((perm) =>
    hasPerm(permissions, perm)
  );
  const canOpenEss = hasPerm(permissions, "ess:access");

  // Default landing route by role
  const effectivePath = route.path === "/app" || route.path === "/app/" ? defaultRouteFor(permissions) : route.path;

  // Accessibility: on route change, move focus to the main region and scroll
  // to top so keyboard/screen-reader users land on the new page instead of
  // staying on the nav link that triggered the navigation. The first run is
  // skipped: focusing main on mount would place focus past the skip link and
  // header controls, making them reachable only with Shift+Tab.
  const didMount = useRef(false);
  useEffect(() => {
    if (!didMount.current) {
      didMount.current = true;
      return;
    }
    const main = mainRef.current;
    if (!main) return;
    main.focus({ preventScroll: true });
    window.scrollTo({ top: 0, left: 0, behavior: "auto" });
  }, [effectivePath]);

  const nav = useMemo(
    () => visibleNavGroups(NAV, { permissions, features, planModules }),
    [permissions, features, planModules]
  );

  // Topbar context: group + destination for the current route (longest match,
  // so /app/employees/:id resolves to Employees, not Dashboard).
  const currentNav = useMemo(() => {
    // Use the permission-filtered nav so a manually typed, forbidden route
    // never names a module the user cannot open.
    // Include child destinations (e.g. /app/account under "My Workspace") so
    // the topbar context is not empty on pages that only exist as children.
    const flat = nav.flatMap((g) =>
      g.items.flatMap((item) => [
        { ...item, group: g.group },
        ...(item.children ?? []).map((child) => ({ ...child, group: g.group })),
      ])
    );
    return (
      flat
        .filter(
          (item) =>
            effectivePath === item.to ||
            (item.to !== "/app/dashboard" && effectivePath.startsWith(`${item.to}/`))
        )
        .sort((a, b) => b.to.length - a.to.length)[0] ?? null
    );
  }, [effectivePath, nav]);

  // A temporary password blocks the whole workspace until it is replaced.
  if (session?.user.mustChangePassword) {
    return <ChangePasswordScreen userType="tenant" email={session.user.email} />;
  }

  const CurrentNavIcon = currentNav?.icon;

  const content = (
    <Suspense fallback={<PageLoading variant={skeletonVariantFor(effectivePath)} />}>
      <TenantRoutes path={effectivePath} permissions={permissions} />
    </Suspense>
  );

  return (
    <div className="flex min-h-screen bg-canvas">
      <a
        href="#main-content"
        className="sr-only focus:not-sr-only focus:absolute focus:left-4 focus:top-4 focus:z-(--layer-system) focus:rounded-md focus:bg-background focus:px-4 focus:py-2 focus:text-sm focus:font-medium focus:shadow-pop focus:outline-none focus:ring-2 focus:ring-ring"
      >
        Skip to content
      </a>
      <BrandTheme color={session?.tenant.brandColor} />
      {/* Applies the account's saved theme once per load (issue #49). */}
      <AccountPreferencesSync />
      {/* Desktop sidebar */}
      <aside
        data-sidebar=""
        className={cn(
          "no-print sticky top-0 hidden h-screen shrink-0 flex-col border-r border-sidebar-border/80 bg-sidebar text-sidebar-foreground shadow-pop transition-[width] duration-(--motion-duration-standard) lg:flex",
          collapsed ? "w-[64px]" : "w-[244px]"
        )}
      >
        <SidebarContent
          nav={nav}
          collapsed={collapsed}
          path={effectivePath}
          query={route.query}
          onToggle={toggleSidebar}
          onLogout={() => logout("tenant")}
        />
      </aside>

      {/* Mobile sidebar */}
      <Sheet open={mobileOpen} onOpenChange={setMobileOpen}>
        <div className="flex min-w-0 flex-1 flex-col">
          {/* Sticky app bar: h-14 stays the layout box; the top safe-area
              inset (status bar / notch in an installed PWA) is added via the
              calc so content is never hidden under it. In a normal browser
              tab the inset is 0 and nothing changes. */}
          <header
            data-topbar=""
            className="no-print sticky top-0 z-(--layer-sticky) flex h-[calc(3.75rem+env(safe-area-inset-top))] items-center gap-1.5 border-b border-border/70 bg-card/95 px-4 pt-[env(safe-area-inset-top)] shadow-xs backdrop-blur-xl sm:gap-2.5 sm:px-5 lg:px-6"
          >
            <SheetTrigger asChild>
              <button
                type="button"
                className="flex h-8 w-8 shrink-0 items-center justify-center rounded-lg text-muted-foreground outline-none transition-colors hover:bg-muted hover:text-foreground focus-visible:ring-[3px] focus-visible:ring-ring/50 max-sm:h-11 max-sm:w-11 lg:hidden"
                aria-label="Open navigation"
              >
                <Menu className="h-5 w-5" aria-hidden="true" />
              </button>
            </SheetTrigger>

            {/* Issue #59: keep current page title visible across breakpoints. */}
            {CurrentNavIcon && effectivePath !== "/app/dashboard" ? (
              <span
                className="hidden shrink-0 items-center justify-center rounded-lg bg-primary/10 p-1 text-primary-strong sm:flex"
                aria-hidden="true"
              >
                <CurrentNavIcon className="h-4 w-4" />
              </span>
            ) : null}
            {currentNav && effectivePath !== "/app/dashboard" ? (
              <p className="min-w-0 truncate text-sm font-semibold text-foreground" title={currentNav.label}>
                {currentNav.label}
              </p>
            ) : null}

            <div className="ml-auto flex shrink-0 items-center justify-end gap-1 sm:gap-1.5">
              <CommandPaletteTrigger />
              <QuickCreateMenu permissions={permissions} features={features} planModules={planModules} />
              <div className="mx-0.5 hidden h-4 w-px bg-border sm:block" aria-hidden="true" />
              <NotificationBell />
              <ThemeSwitcher className="hidden sm:flex" />
              <button
                type="button"
                onClick={toggleFullscreen}
                aria-label={isFullscreen ? "Exit fullscreen" : "Enter fullscreen"}
                title={isFullscreen ? "Exit fullscreen" : "Enter fullscreen"}
                className="hidden h-9 w-9 items-center justify-center rounded-lg text-muted-foreground outline-none transition-colors hover:bg-muted hover:text-foreground focus-visible:ring-[3px] focus-visible:ring-ring/50 sm:flex"
              >
                {isFullscreen ? <Minimize className="h-[18px] w-[18px]" aria-hidden="true" /> : <Maximize className="h-[18px] w-[18px]" aria-hidden="true" />}
              </button>
              <button
                type="button"
                onClick={() => setHelpOpen(true)}
                aria-label="Help and keyboard shortcuts"
                className="hidden h-9 w-9 items-center justify-center rounded-lg text-muted-foreground outline-none transition-colors hover:bg-muted hover:text-foreground focus-visible:ring-[3px] focus-visible:ring-ring/50 sm:flex"
              >
                <HelpCircle className="h-5 w-5" aria-hidden="true" />
              </button>
              <div className="mx-1 hidden h-5 w-px bg-border sm:block" aria-hidden="true" />
              <ProfileMenu
                onLogout={() => logout("tenant")}
                onOpenHelp={() => setHelpOpen(true)}
                name={session?.user.name}
                email={session?.user.email}
                role={session?.user.role}
                canOpenSettings={canOpenSettings}
                canOpenEss={canOpenEss}
              />
            </div>
          </header>
          {/* Unverified but usable (no verification mail delivered): inform
              instead of gating, so the workspace never dead-ends. */}
          {session?.user.emailVerified === false && <EmailVerificationBanner />}
          {session?.tenant.maintenance?.enabled && (
            <div
              role="status"
              className="border-b border-warning/30 bg-warning-subtle px-4 py-2 text-center text-xs font-medium text-warning-foreground dark:text-warning"
            >
              {session.tenant.maintenance.message}
            </div>
          )}
          <main id="main-content" ref={mainRef} tabIndex={-1} className="flex-1 outline-none">
            <div className="sr-only" aria-live="polite" aria-atomic="true">
              {currentNav ? `${currentNav.group}: ${currentNav.label}` : "Workspace"}
            </div>
            {/* pb below lg leaves room for the fixed mobile tab bar (#60). */}
            <PullToRefresh onRefresh={refreshActive}>
              {/* RouteFade re-keys per route: one shared page entrance across
                  every tenant module (reduced-motion safe). */}
              <RouteFade dep={effectivePath}>
                <Container padded={false} className="space-y-4 p-4 pb-24 sm:p-5 sm:pb-24 lg:p-6">{content}</Container>
              </RouteFade>
            </PullToRefresh>
          </main>
        </div>
        {/* Bottom sheet on phones (thumb reach + safe area), side drawer on
            tablets/desktop. Same SidebarContent either way. */}
        <SheetContent
          side="left"
          className="w-[240px] border-sidebar-border bg-sidebar p-0 text-sidebar-foreground sm:w-[256px] max-sm:inset-x-0 max-sm:top-auto max-sm:bottom-0 max-sm:h-[85dvh] max-sm:w-full max-sm:rounded-t-xl max-sm:border-t max-sm:border-r-0 max-sm:pb-[env(safe-area-inset-bottom)]"
        >
          <SheetTitle className="sr-only">Navigation</SheetTitle>
          <SheetDescription className="sr-only">Workspace navigation menu</SheetDescription>
          <SidebarContent
            nav={nav}
            collapsed={false}
            path={effectivePath}
            query={route.query}
            onLogout={() => logout("tenant")}
            onNavigate={() => setMobileOpen(false)}
          />
        </SheetContent>
      </Sheet>
      <MobileTabBar
        path={effectivePath}
        permissions={permissions}
        features={features}
        planModules={planModules}
        onOpenMore={() => setMobileOpen(true)}
        moreOpen={mobileOpen}
      />
      <CommandPalette />
      <Dialog open={helpOpen} onOpenChange={setHelpOpen}>
        <DialogContent className="sm:max-w-md">
          <DialogHeader>
            <DialogTitle>Help & keyboard shortcuts</DialogTitle>
            <DialogDescription>Quick ways to move around the workspace.</DialogDescription>
          </DialogHeader>
          <ul className="divide-y divide-border/60 text-sm">
            <li className="flex items-center justify-between gap-3 py-2">
              <span>Open search / command palette</span>
              <span className="flex items-center gap-1">
                <kbd className="rounded border bg-muted/70 px-1.5 py-0.5 font-mono text-2xs text-foreground shadow-2xs">Ctrl / ⌘</kbd>
                <span className="text-xs text-muted-foreground">+</span>
                <kbd className="rounded border bg-muted/70 px-1.5 py-0.5 font-mono text-2xs text-foreground shadow-2xs">K</kbd>
              </span>
            </li>
            <li className="flex items-center justify-between gap-3 py-2">
              <span>Navigate sidebar items</span>
              <span className="flex items-center gap-1">
                <kbd className="rounded border bg-muted/70 px-1.5 py-0.5 font-mono text-2xs text-foreground shadow-2xs">Tab</kbd>
                <span className="text-xs text-muted-foreground">/</span>
                <kbd className="rounded border bg-muted/70 px-1.5 py-0.5 font-mono text-2xs text-foreground shadow-2xs">Shift + Tab</kbd>
              </span>
            </li>
            <li className="flex items-center justify-between gap-3 py-2">
              <span>Open a row / activate a button</span>
              <span className="flex items-center gap-1">
                <kbd className="rounded border bg-muted/70 px-1.5 py-0.5 font-mono text-2xs text-foreground shadow-2xs">Enter</kbd>
                <span className="text-xs text-muted-foreground">/</span>
                <kbd className="rounded border bg-muted/70 px-1.5 py-0.5 font-mono text-2xs text-foreground shadow-2xs">Space</kbd>
              </span>
            </li>
            <li className="flex items-center justify-between gap-3 py-2">
              <span>Close dialogs and drawers</span>
              <kbd className="rounded border bg-muted/70 px-1.5 py-0.5 font-mono text-2xs text-foreground shadow-2xs">Esc</kbd>
            </li>
            <li className="flex items-center justify-between gap-3 py-2">
              <span>Skip to main content</span>
              <span className="flex items-center gap-1.5 text-xs text-muted-foreground">
                <kbd className="rounded border bg-muted/70 px-1.5 py-0.5 font-mono text-2xs text-foreground shadow-2xs">Tab</kbd>
                <span>from top</span>
              </span>
            </li>
          </ul>
          <p className="text-xs text-muted-foreground">
            Use the search box to jump to people, payroll, leave and more. Each page also has contextual empty states and inline validation to guide you.
          </p>
        </DialogContent>
      </Dialog>
    </div>
  );
}

function defaultRouteFor(permissions: string[]): string {
  return hasPerm(permissions, "employees:read") ? "/app/dashboard" : "/app/ess";
}

/** Pick the skeleton whose layout matches the page that is about to render. */
function skeletonVariantFor(path: string): PageLoadingVariant {
  const segments = path.replace(/^\//, "").split("/").filter(Boolean);
  const section = segments[1] ?? "";
  if (section === "dashboard" || section === "ess") return "dashboard";
  if (section === "employees" && segments[2]) return "detail";
  if (
    section === "settings" ||
    section === "account" ||
    section === "integrations" ||
    section === "organization"
  ) {
    return "form";
  }
  return "table";
}

function TenantRoutes({ path, permissions }: { path: string; permissions: string[] }) {
  const segments = path.replace(/^\//, "").split("/").filter(Boolean); // ['app', ...]
  const section = segments[1] ?? "";
  const param = segments[2];
  const defaultHome = defaultRouteFor(permissions);

  switch (section) {
    case "dashboard":
      return <DashboardPage />;
    case "ess":
      return <EssPage />;
    case "employees":
      return param ? <EmployeeDetailPage employeeId={param} /> : <EmployeesPage />;
    case "id-cards":
      return <RoleGate perm="employees:read"><IdCardsPage /></RoleGate>;
    case "organization":
      return <RoleGate perm="org:read"><OrganizationPage /></RoleGate>;
    case "lifecycle":
      return <RoleGate perm="lifecycle:manage"><LifecyclePage /></RoleGate>;
    case "attendance":
      return <AttendancePage />;
    case "leave":
      return <LeavePage />;
    case "payroll":
      return <PayrollPage />;
    case "expenses":
      return <ExpensesPage />;
    case "recruitment":
      return <RoleGate perm="recruitment:read"><RecruitmentPage /></RoleGate>;
    case "performance":
      return <PerformancePage />;
    case "feed":
      return <FeedPage />;
    case "announcements":
      return <AnnouncementsPage />;
    case "documents":
      return <DocumentsPage />;
    case "assets":
      return <RoleGate perm="assets:read"><AssetsPage /></RoleGate>;
    case "letters":
      return <LettersPage />;
    case "helpdesk":
      return <HelpdeskPage />;
    case "polls":
      return <PollsPage />;
    case "surveys":
      return <SurveysPage />;
    case "notifications":
      return <NotificationsPage />;
    case "inbox":
      return <InboxPage />;
    case "approvals":
      return <ApprovalsPage />;
    case "reports":
      return <RoleGate perm="reports:read"><ReportsPage /></RoleGate>;
    case "settings":
      return <SettingsPage />;
    case "billing":
      return <RoleGate perm="billing:manage"><BillingPage /></RoleGate>;
    case "account":
      return <AccountPage />;
    case "integrations":
      return <IntegrationsPage />;
    case "ui-kit":
      return <UiKitPage />;
    default:
      return (
        <NotFoundPage
          fullScreen={false}
          homeTo={defaultHome}
          homeLabel={defaultHome === "/app/dashboard" ? "Back to dashboard" : "Back to my workspace"}
        />
      );
  }
}

function isTargetActive(to: string, effectivePath: string, query: Record<string, string>): boolean {
  const [targetPath, targetSearch] = to.split("?");
  const pathMatches =
    effectivePath === targetPath ||
    (targetPath !== "/app/dashboard" && targetPath !== "/app/ess" && effectivePath.startsWith(`${targetPath}/`));
  if (!pathMatches) return false;
  if (!targetSearch) return true;
  const targetParams = new URLSearchParams(targetSearch);
  for (const [k, v] of targetParams.entries()) {
    if ((query[k] ?? "") !== v) return false;
  }
  return true;
}

function SidebarContent({
  nav,
  collapsed,
  path,
  query,
  onNavigate,
  onToggle,
  onLogout,
}: {
  nav: NavGroup[];
  collapsed: boolean;
  path: string;
  query: Record<string, string>;
  onNavigate?: () => void;
  /** Desktop collapse/expand toggle, shown at the sidebar header's top-right. */
  onToggle?: () => void;
  onLogout: () => void;
}) {
  const session = useTenantSession();
  const tenant = session?.tenant;
  const effectivePath = path === "/app" || path === "/app/" ? defaultRouteFor(session?.permissions ?? EMPTY_PERMISSIONS) : path;
  const isTrial = tenant?.status === "TRIAL" || Boolean(tenant?.trialEndsAt);
  const role = session?.user.role;
  const roleLabel = role ? (ROLE_LABELS[role] ?? statusLabel(role)) : "Member";

  // Auto-expand whichever parent item owns the active route or child tab.
  const [openGroups, setOpenGroups] = useState<Record<string, boolean>>(() => {
    const initial: Record<string, boolean> = {};
    for (const g of nav) {
      for (const item of g.items) {
        if (item.children?.length) {
          const hasActive =
            isTargetActive(item.to, effectivePath, query) ||
            item.children.some((c) => isTargetActive(c.to, effectivePath, query));
          if (hasActive) initial[item.to] = true;
        }
      }
    }
    return initial;
  });

  const activeParentTo = useMemo(() => {
    for (const g of nav) {
      for (const item of g.items) {
        if (item.children?.length) {
          if (
            effectivePath === item.to ||
            item.children.some((c) => isTargetActive(c.to, effectivePath, query))
          ) {
            return item.to;
          }
        }
      }
    }
    return null;
  }, [nav, effectivePath, query]);

  const toggleGroup = (to: string) => {
    setOpenGroups((prev) => ({ ...prev, [to]: !prev[to] }));
  };

  return (
    <div className="flex h-full flex-col">
      {/* Compact ERP portal header */}
      <div
        className={cn(
          "flex border-b border-sidebar-border/80 bg-gradient-to-r from-sidebar via-sidebar to-sidebar-accent/25",
          collapsed
              ? "h-16 flex-col items-center justify-center gap-0.5 px-0 py-0"
              : cn("h-16 items-center gap-3 px-3.5", onToggle ? "justify-between" : "pr-12"),
        )}
      >
        <div className="flex min-w-0 items-center gap-2">
          <div
            className={cn(
              "flex shrink-0 items-center justify-center rounded-xl bg-gradient-to-br from-primary to-primary-strong text-xs font-bold tracking-tight text-primary-foreground shadow-pop ring-1 ring-inset ring-white/15",
              collapsed ? "h-7 w-7" : "h-9 w-9",
            )}
          >
            {(tenant?.logoText || tenant?.name?.[0] || "W").slice(0, 2)}
          </div>
          {!collapsed && (
            <div className="min-w-0 overflow-hidden">
              <p className="truncate text-sm font-semibold leading-tight tracking-tight text-sidebar-foreground">
                {tenant?.name ?? "Workspace"}
              </p>
              <p className="mt-0.5 flex items-center gap-1.5 truncate text-2xs text-sidebar-foreground/70">
                <span
                  className={cn("inline-block h-1.5 w-1.5 shrink-0 rounded-full", isTrial ? "bg-warning" : "bg-success")}
                  aria-hidden="true"
                />
                {tenant?.planName ? `${tenant.planName} plan` : "Workspace"}
                {isTrial ? " · Trial" : ""}
              </p>
            </div>
          )}
        </div>
        {onToggle && (
          <button
            type="button"
            onClick={onToggle}
            aria-label={collapsed ? "Expand sidebar" : "Collapse sidebar"}
            aria-expanded={!collapsed}
            title={collapsed ? "Expand sidebar" : "Collapse sidebar"}
            data-collapsed={collapsed}
            className="flex h-8 w-8 shrink-0 items-center justify-center rounded-lg text-sidebar-foreground/55 outline-none transition-[background-color,color,box-shadow] duration-(--motion-duration-fast) hover:bg-sidebar-accent hover:text-sidebar-accent-foreground focus-visible:ring-[3px] focus-visible:ring-ring/50 data-[collapsed=true]:h-7 data-[collapsed=true]:w-7"
          >
            <ChevronRight
              className={cn("h-3.5 w-3.5 transition-transform duration-200", !collapsed && "rotate-180")}
              aria-hidden="true"
            />
          </button>
        )}
      </div>

      <TooltipProvider delayDuration={150}>
        {!collapsed && (
          <div className="border-b border-sidebar-border/80 px-3 py-3">
            <div className="flex items-center gap-2.5 rounded-xl border border-sidebar-border/80 bg-sidebar-accent/55 px-2.5 py-2">
              <div className="flex h-8 w-8 shrink-0 items-center justify-center rounded-lg bg-primary/10 text-primary-strong ring-1 ring-inset ring-primary/10">
                <Shield className="h-3.5 w-3.5" aria-hidden="true" />
              </div>
              <div className="min-w-0 flex-1">
                <p className="text-[10px] font-semibold uppercase leading-none tracking-[0.14em] text-sidebar-foreground/55">Workspace role</p>
                <p className="mt-1 truncate text-[13px] font-semibold leading-tight text-sidebar-foreground">{roleLabel}</p>
              </div>
            </div>
          </div>
        )}
        <nav className="min-h-0 flex-1 space-y-4 overflow-y-auto px-2.5 py-3" aria-label="Workspace navigation">
          {nav.map((group, groupIndex) => (
            <div key={group.group}>
              {!collapsed ? (
                <p className="px-2.5 pb-2 text-[10px] font-semibold uppercase tracking-[0.16em] text-sidebar-foreground/55">
                  {group.group}
                </p>
              ) : groupIndex > 0 ? (
                <div className="mx-2 mb-2 h-px bg-sidebar-border/80" aria-hidden="true" />
              ) : null}
              <div className="space-y-1">
                {group.items.map((item) => {
                  const Icon = item.icon;
                  const hasChildren = Boolean(item.children && item.children.length > 0);
                  const active =
                    effectivePath === item.to ||
                    (item.to !== "/app/dashboard" && effectivePath.startsWith(`${item.to}/`));
                  const childActive = hasChildren && item.children!.some((c) => isTargetActive(c.to, effectivePath, query));
                  const isOpen = hasChildren && !collapsed && (openGroups[item.to] ?? (activeParentTo === item.to));

                  const mainClass = cn(
                    "relative flex min-h-10 w-full items-center gap-3 rounded-xl px-3 py-2.5 text-compact font-medium outline-none transition-[background-color,color,box-shadow,transform] duration-(--motion-duration-fast) focus-visible:ring-2 focus-visible:ring-ring max-sm:min-h-11",
                    active || childActive
                      ? hasChildren && !collapsed
                        ? "bg-primary/[0.07] font-semibold text-sidebar-foreground ring-1 ring-inset ring-primary/10"
                        : cn(
                            "bg-primary/10 font-semibold text-primary-strong shadow-xs ring-1 ring-inset ring-primary/20",
                            !collapsed && "before:absolute before:left-0 before:top-2 before:bottom-2 before:w-[3px] before:rounded-r-full before:bg-primary",
                          )
                      : "text-sidebar-foreground/70 hover:bg-sidebar-accent/75 hover:text-sidebar-foreground",
                    collapsed && "justify-center px-0"
                  );

                  if (hasChildren && !collapsed) {
                    return (
                      <div key={item.to} className="space-y-0.5">
                        <button
                          type="button"
                          onClick={() => toggleGroup(item.to)}
                          onMouseEnter={() => preloadPage(item.to)}
                          onFocus={() => preloadPage(item.to)}
                          aria-expanded={isOpen}
                          className={mainClass}
                        >
                          {Icon && (
                            <Icon
                              aria-hidden="true"
                              className={cn(
                                "h-[18px] w-[18px] shrink-0 transition-colors",
                                active || childActive ? "text-primary-strong" : "text-sidebar-foreground/55",
                              )}
                            />
                          )}
                          <span className="min-w-0 flex-1 truncate text-left">{item.label}</span>
                          <ChevronRight
                            aria-hidden="true"
                            className={cn("h-3 w-3 shrink-0 opacity-60 transition-transform duration-150", isOpen && "rotate-90")}
                          />
                        </button>
                        {isOpen && (
                          <div className="ml-4 space-y-1 border-l border-sidebar-border/80 pl-2.5">
                            {item.children!.map((child) => {
                              const cActive = isTargetActive(child.to, effectivePath, query);
                              return (
                                <Link
                                  key={child.to}
                                  to={child.to}
                                  onClick={() => onNavigate?.()}
                                  onMouseEnter={() => preloadPage(child.to.split("?")[0])}
                                  onFocus={() => preloadPage(child.to.split("?")[0])}
                                  aria-current={cActive ? "page" : undefined}
                                  className={cn(
                                    "flex min-h-9 w-full items-center gap-2.5 rounded-lg px-3 py-2 text-[12px] font-medium outline-none transition-[background-color,color] duration-(--motion-duration-fast) focus-visible:ring-2 focus-visible:ring-ring max-sm:min-h-11",
                                    cActive
                                      ? "bg-primary/10 font-semibold text-primary-strong"
                                      : "text-sidebar-foreground/65 hover:bg-sidebar-accent/70 hover:text-sidebar-foreground"
                                  )}
                                >
                                  <span className="truncate">{child.label}</span>
                                </Link>
                              );
                            })}
                          </div>
                        )}
                      </div>
                    );
                  }

                  const link = (
                    <Link
                      key={item.to}
                      to={item.to}
                      onClick={() => onNavigate?.()}
                      onMouseEnter={() => preloadPage(item.to)}
                      onFocus={() => preloadPage(item.to)}
                      aria-current={active ? "page" : undefined}
                      className={mainClass}
                    >
                      {Icon && (
                        <Icon
                          aria-hidden="true"
                          className={cn(
                            "h-[18px] w-[18px] shrink-0 transition-colors",
                            active ? "text-primary-strong" : "text-sidebar-foreground/55",
                          )}
                        />
                      )}
                      {!collapsed ? <span className="truncate">{item.label}</span> : <span className="sr-only">{item.label}</span>}
                    </Link>
                  );
                  if (!collapsed) return link;
                  return (
                    <Tooltip key={item.to}>
                      <TooltipTrigger asChild>{link}</TooltipTrigger>
                      <TooltipContent side="right" sideOffset={8} className="text-xs">
                        {item.label}
                      </TooltipContent>
                    </Tooltip>
                  );
                })}
              </div>
            </div>
          ))}
        </nav>
        <div className="mt-auto shrink-0 border-t border-sidebar-border/80 bg-sidebar/80 p-2.5">
          <button
            type="button"
            onClick={onLogout}
            title={collapsed ? "Logout" : undefined}
            className={cn(
              "flex min-h-10 w-full items-center gap-2.5 rounded-xl px-3 py-2.5 text-xs font-semibold text-danger/85 outline-none transition-colors hover:bg-danger-subtle hover:text-danger focus-visible:ring-2 focus-visible:ring-ring max-sm:min-h-11",
              collapsed && "justify-center px-0"
            )}
          >
            <LogOut className="h-3.5 w-3.5 shrink-0" aria-hidden="true" />
            {collapsed ? <span className="sr-only">Logout</span> : <span>Logout</span>}
          </button>
        </div>
      </TooltipProvider>
    </div>
  );
}
