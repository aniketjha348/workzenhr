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
// The key type and the preload registry live in preload-surfaces.ts so that
// <Link> can import them without importing this module (which imports every
// surface). See that file for the circular-dependency rationale.
import { registerSurfaceLoaders, type LazySurfaceKey } from "./preload-surfaces";
import { loadMarketingCareers, loadMarketingDemo } from "./marketing-subpages";

export type { LazySurfaceKey };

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
export { loadMarketingCareers, loadMarketingDemo } from "./marketing-subpages";
export const loadTenantLogin = memoized(() => import("@/modules/auth/ui/LoginPage"));
export const loadForgotPassword = memoized(() => import("@/modules/auth/ui/ForgotPasswordPage"));
export const loadResetPassword = memoized(() => import("@/modules/auth/ui/ResetPasswordPage"));
export const loadVerifyEmail = memoized(() => import("@/modules/auth/ui/VerifyEmailPage"));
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
  verifyEmail: loadVerifyEmail,
  signup: loadSignup,
  platformLogin: loadPlatformLogin,
  platformApp: loadPlatformApp,
  tenantApp: loadTenantApp,
};

// Hand the loaders to the leaf registry <Link> reads from. Evaluation of this
// module happens on first AppRoot/lazy-pages import, so by the time any <Link>
// can fire intent the registry is populated.
registerSurfaceLoaders(surfaceLoaders);

export { preloadSurface } from "./preload-surfaces";
