"use client";

// WorkZen HR — application root.
// Single Next.js route (/) hosting three interfaces switched by hash route:
//   #/         → marketing site
//   #/admin/*  → platform administration (own auth boundary)
//   #/app/*    → tenant HRMS workspace (own auth boundary)
import { Suspense, lazy, useEffect, useRef, useSyncExternalStore, type ReactNode } from "react";
import { toast } from "sonner";
import { QueryClientProvider } from "@tanstack/react-query";
import { queryClient } from "@/shared/utils/query-client.client";
import { ThemeProvider } from "next-themes";
import { AppearanceProvider } from "@/components/providers/AppearanceProvider";
import { Toaster } from "@/components/ui/sonner";
import { TooltipProvider } from "@/components/ui/tooltip";
import { useRoute, navigate } from "@/components/layout/router.client";
import { useSessionStore } from "@/modules/auth/services/session-store.client";
import { subscribeToSessionSync } from "@/modules/auth/services/session-sync.client";
import { TenantLocaleProvider } from "@/modules/auth/services/account-preferences.client";
import { Splash } from "@/components/layout/Splash";
import { BASE_DOMAIN } from "@/config/base-domain";
import { parseHostTopology } from "@/shared/tenant/host-topology";
import { AppErrorBoundary } from "@/components/shared/ErrorPages";
import { OfflineBanner } from "@/components/layout/OfflineBanner";
import { InstallPrompt } from "@/components/layout/InstallPrompt";
import { ServiceWorkerManager } from "@/components/layout/ServiceWorkerManager";
import { useNonce } from "@/shared/security/nonce-context.client";
import {
  loadForgotPassword,
  loadMarketingApp,
  loadPlatformApp,
  loadPlatformLogin,
  loadResetPassword,
  loadSignup,
  loadTenantApp,
  loadTenantLogin,
  loadVerifyEmail,
} from "@/components/layout/lazy-pages";

// Code-split per surface: a marketing visitor (or tenant login) must not
// download the entire tenant HRMS + platform console (~445KB gzip monolith
// before this change). Each surface loads only when its route renders;
// Splash is the Suspense fallback. The import specifiers live in
// lib/lazy-pages (single source) so router <Link> intent preloads warm
// the exact same memoized chunks these lazy() boundaries suspend on.
const MarketingApp = lazy(loadMarketingApp);
const LoginPage = lazy(loadTenantLogin);
const ForgotPasswordPage = lazy(loadForgotPassword);
const ResetPasswordPage = lazy(loadResetPassword);
const VerifyEmailPage = lazy(loadVerifyEmail);
const SignupPage = lazy(loadSignup);
const PlatformLoginPage = lazy(loadPlatformLogin);
const PlatformApp = lazy(loadPlatformApp);
const TenantApp = lazy(loadTenantApp);

export default function AppRoot() {
  // Shared singleton from lib/query-client so the session store can clear it
  // on logout / identity change (no previous-session data may survive).
  // ThemeProvider's pre-hydration inline script needs the per-request CSP
  // nonce (#23) or a strict script-src blocks it (flash of wrong theme).
  const nonce = useNonce();

  useEffect(() => subscribeToSessionSync(() => {
    void useSessionStore.getState().syncFromAnotherTab();
  }), []);

  return (
    <ThemeProvider attribute="class" defaultTheme="light" enableSystem disableTransitionOnChange nonce={nonce}>
      <AppearanceProvider>
      <QueryClientProvider client={queryClient}>
        <TooltipProvider delayDuration={300}>
          <OfflineBanner />
          <RouteErrorBoundary>
            <Router />
          </RouteErrorBoundary>
          <InstallPrompt />
          <ServiceWorkerManager />
          <Toaster richColors position="top-right" closeButton />
        </TooltipProvider>
      </QueryClientProvider>
      </AppearanceProvider>
    </ThemeProvider>
  );
}

function Redirect({ to }: { to: string }) {
  useEffect(() => {
    navigate(to, { replace: true });
  }, [to]);
  return <Splash />;
}

// Cross-host redirect (e.g. marketing/admin host -> platform subdomain).
function ExternalRedirect({ to }: { to: string }) {
  useEffect(() => {
    window.location.replace(to);
  }, [to]);
  return <Splash />;
}

/**
 * Resets a caught render error as soon as the user navigates to a different
 * route, so one broken surface never traps the whole SPA behind the 500 page.
 */
function RouteErrorBoundary({ children }: { children: ReactNode }) {
  const route = useRoute();
  return <AppErrorBoundary resetKeys={[route.path]}>{children}</AppErrorBoundary>;
}

function Router() {
  const route = useRoute();
  // Hydration gate: false on the server/first paint, true after hydration —
  // the canonical useSyncExternalStore pattern (no effect setState).
  const mounted = useSyncExternalStore(
    () => () => {},
    () => true,
    () => false
  );
  const bootstrap = useSessionStore((s) => s.bootstrap);
  const logout = useSessionStore((s) => s.logout);
  const status = useSessionStore((s) => s.status);
  const me = useSessionStore((s) => s.me);

  useEffect(() => {
    bootstrap();
  }, [bootstrap]);

  // Session-expiry resilience (ported from WorkZenHR web): any non-auth API
  // 401 transitions to the signed-out surface instead of leaving dead error
  // widgets across the workspace. Multiple parallel queries can 401 together,
  // so handle the burst once; keep the attempted route and explain the
  // redirect instead of silently bouncing to login.
  const expiryHandled = useRef(false);
  useEffect(() => {
    if (!me?.tenant && !me?.platform) expiryHandled.current = false;
  }, [me]);
  useEffect(() => {
    const onUnauthorized = () => {
      if (expiryHandled.current) return;
      const scope = me?.tenant ? "tenant" : me?.platform ? "platform" : null;
      if (!scope) return;
      expiryHandled.current = true;
      const path = window.location.pathname;
      const isLogin = path === "/login" || path === "/admin/login";
      const next = isLogin ? undefined : `${path}${window.location.search}`;
      toast.warning("Your session expired. Sign in again to continue.");
      void logout(scope, { next, reason: "expired" });
    };
    window.addEventListener("mhr:unauthorized", onUnauthorized);
    return () => window.removeEventListener("mhr:unauthorized", onUnauthorized);
  }, [me, logout]);

  const root = route.segments[0] ?? "";

  // Surface-first routing in subdomain deployments (WorkZenHR-style): the
  // hostname fixes the interface regardless of the hash. A tenant workspace
  // host never mounts the platform console or marketing, and the operator
  // host never mounts tenant/auth pages. Single-host/sandbox (no base domain)
  // keeps the classic hash dispatch untouched.
  const topology = parseHostTopology(
    typeof window !== "undefined" ? window.location.hostname : "",
    BASE_DOMAIN
  );

  if (!mounted) return <Splash />;
  // Perf: anonymous marketing visitors must not wait for the /auth/me
  // bootstrap round-trip before the hero paints. Marketing renders
  // immediately; bootstrap still runs in the background for later surfaces.
  const isMarketingRoute =
    (topology.surface === "marketing" || topology.surface === "local") &&
    root !== "admin" &&
    root !== "app" &&
    root !== "login" &&
    root !== "signup" &&
    // Auth utility routes render the auth surface, not the marketing app —
    // without these exclusions MarketingApp flashes while /auth/me loads.
    root !== "forgot-password" &&
    root !== "reset-password" &&
    root !== "verify-email";
  if (status === "loading" && !isMarketingRoute) return <Splash />;
  if (
    topology.surface === "tenant" &&
    root !== "login" &&
    root !== "forgot-password" &&
    root !== "reset-password" &&
    root !== "verify-email" &&
    root !== "app"
  ) {
    return <Redirect to={me?.tenant ? "/app" : "/login"} />;
  }
  if (topology.surface === "platform" && root !== "admin") {
    return <Redirect to={me?.platform ? "/admin/dashboard" : "/admin/login"} />;
  }
  // /admin/* lives on the platform subdomain: from any other host, go there
  // (platform.<base>/login — the only platform console host).
  if (topology.surface !== "platform" && root === "admin") {
    const base = topology.base || "localhost";
    const port = typeof window !== "undefined" && window.location.port ? `:${window.location.port}` : "";
    const scheme = typeof window !== "undefined" ? window.location.protocol : "http:";
    return <ExternalRedirect to={`${scheme}//platform.${base}${port}/login`} />;
  }
  // No generic tenant login: on the marketing apex (or a bare sandbox host)
  // /login sends you home. Tenants sign in from their own workspace subdomain.
  if ((topology.surface === "marketing" || topology.surface === "local") && root === "login") {
    return <Redirect to="/" />;
  }

  // ---- Platform administration (#/admin/*) ----
  if (root === "admin") {
    const sub = route.segments[1] ?? "";
    if (sub === "login") {
      if (me?.platform) return <Redirect to="/admin/dashboard" />;
      return (
        <Suspense fallback={<Splash />}>
          <PlatformLoginPage />
        </Suspense>
      );
    }
    if (sub === "forgot-password") {
      return (
        <Suspense fallback={<Splash />}>
          <ForgotPasswordPage surface="platform" />
        </Suspense>
      );
    }
    if (sub === "reset-password") {
      return (
        <Suspense fallback={<Splash />}>
          <ResetPasswordPage surface="platform" token={route.query.token ?? ""} />
        </Suspense>
      );
    }
    if (!me?.platform) return <Redirect to="/admin/login" />;
    return (
      <Suspense fallback={<Splash />}>
        <PlatformApp />
      </Suspense>
    );
  }

  // ---- Tenant workspace (#/app/*) ----
  if (root === "app") {
    if (!me?.tenant) return <Redirect to="/login" />;
    // Gate only when the verification mail was actually delivered: an
    // unverified user who never received it would be stuck on a page that
    // cannot help them. The workspace stays usable and shows a banner.
    if (me.tenant.user.emailVerified === false && me.tenant.user.emailVerificationDelivered === true) {
      return (
        <Suspense fallback={<Splash />}>
          <VerifyEmailPage token="" email={me.tenant.user.email} verified={false} />
        </Suspense>
      );
    }
    return (
      <Suspense fallback={<Splash />}>
        <TenantLocaleProvider>
          <TenantApp />
        </TenantLocaleProvider>
      </Suspense>
    );
  }

  // ---- Auth ----
  if (root === "login") {
    if (me?.tenant) return <Redirect to="/app" />;
    return (
      <Suspense fallback={<Splash />}>
        <LoginPage />
      </Suspense>
    );
  }
  if (root === "forgot-password") {
    return (
      <Suspense fallback={<Splash />}>
        <ForgotPasswordPage surface="tenant" />
      </Suspense>
    );
  }
  if (root === "reset-password") {
    return (
      <Suspense fallback={<Splash />}>
        <ResetPasswordPage surface="tenant" token={route.query.token ?? ""} />
      </Suspense>
    );
  }
  if (root === "verify-email") {
    return (
      <Suspense fallback={<Splash />}>
        <VerifyEmailPage
          token={route.query.token ?? ""}
          email={me?.tenant?.user.email}
          verified={me?.tenant?.user.emailVerified === true}
        />
      </Suspense>
    );
  }
  if (root === "signup") {
    if (me?.tenant) return <Redirect to="/app" />;
    return (
      <Suspense fallback={<Splash />}>
        <SignupPage route={route} />
      </Suspense>
    );
  }

  // ---- Marketing (default) ----
  return (
    <Suspense fallback={<Splash />}>
      <MarketingApp route={route} />
    </Suspense>
  );
}

