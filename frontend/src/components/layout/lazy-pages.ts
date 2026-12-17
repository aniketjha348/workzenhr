// WorkZen HR — lazy surface registry (intent preload).
//
// Single source of truth for the dynamic import() specifiers of every
// code-split surface. app-root.tsx wraps these loaders with React.lazy, and
// the router's <Link> calls preloadSurface() on hover/focus so the chunk
// starts downloading BEFORE the click — the click itself is unchanged.
//
// Each loader is memoized: the underlying import() fires at most once per
// surface per session, and preload + React.lazy share the exact same
// promise (chunk identity cannot drift between the two paths). A rejected
// load clears the memo, so the next intent — or the real navigation, whose
// React.lazy factory has not run yet — retries the import instead of
// reusing a cached failure. Preload errors are always swallowed: intent
// is speculative, and a failed preload must never surface anywhere.
//
// Specifiers are literal strings so webpack keeps chunking them statically.
// This module is imported only from client files ("use client" router /
// app-root / marketing-app); it must stay free of server-only deps and of
// any top-level window access so module evaluation stays SSR-safe.
export type LazySurfaceKey =
  | "marketingApp"
  | "marketingDemo"
  | "marketingCareers"
  | "tenantLogin"
  | "forgotPassword"
  | "resetPassword"
  | "signup"
  | "platformLogin"
  | "platformApp"
  | "tenantApp";

function memoized<T>(factory: () => Promise<T>): () => Promise<T> {
  let pending: Promise<T> | null = null;
  return () => {
    if (!pending) {
      pending = factory().catch((error: unknown) => {
        pending = null;
        throw error;
      });
    }
    return pending;
  };
}

export const loadMarketingApp = memoized(() => import("@/modules/marketing/ui/MarketingApp"));
export const loadMarketingDemo = memoized(() =>
  import("@/modules/marketing/ui/DemoRequestPage").then((m) => ({ default: m.DemoRequestPage })),
);
export const loadMarketingCareers = memoized(() =>
  import("@/modules/marketing/ui/CareersPage").then((m) => ({ default: m.CareersPage })),
);
export const loadTenantLogin = memoized(() => import("@/modules/auth/ui/LoginPage"));
export const loadForgotPassword = memoized(() => import("@/modules/auth/ui/ForgotPasswordPage"));
export const loadResetPassword = memoized(() => import("@/modules/auth/ui/ResetPasswordPage"));
export const loadSignup = memoized(() => import("@/modules/auth/ui/SignupPage"));
export const loadPlatformLogin = memoized(() => import("@/modules/auth/ui/PlatformLoginPage"));
export const loadPlatformApp = memoized(() => import("@/modules/platform-admin/ui/PlatformApp"));
export const loadTenantApp = memoized(() => import("@/modules/tenant-workspace/ui/TenantApp"));

const surfaceLoaders: Record<LazySurfaceKey, () => Promise<unknown>> = {
  marketingApp: loadMarketingApp,
  marketingDemo: loadMarketingDemo,
  marketingCareers: loadMarketingCareers,
  tenantLogin: loadTenantLogin,
  forgotPassword: loadForgotPassword,
  resetPassword: loadResetPassword,
  signup: loadSignup,
  platformLogin: loadPlatformLogin,
  platformApp: loadPlatformApp,
  tenantApp: loadTenantApp,
};

/**
 * Warm the chunk for a surface (hover/focus intent). Fire-and-forget:
 * never throws, never blocks, and repeated calls reuse the memoized
 * loader promise — the import itself happens once per session unless it
 * failed, in which case the next call (or the real navigation) retries.
 */
export function preloadSurface(key: LazySurfaceKey): void {
  void surfaceLoaders[key]().catch(() => undefined);
}
