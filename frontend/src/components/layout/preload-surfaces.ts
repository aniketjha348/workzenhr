// WorkZen HR — intent-preload registry (leaf module).
//
// Split out of lazy-pages.ts so <Link> can warm a surface's chunk WITHOUT
// statically depending on every surface. lazy-pages.ts imports all surfaces
// (they are its loaders); every surface renders <Link> from the router. A
// direct RouterLink -> lazy-pages import therefore closed a cycle per surface
// (router.client -> RouterLink.client -> lazy-pages -> surface -> router.client),
// which madge reported as ~60 circular dependencies.
//
// This module holds only the surface -> loader map. lazy-pages.ts imports it
// to build the loaders, so there is still exactly one import() per surface and
// preload + React.lazy share the same memoized promise.

export type LazySurfaceKey =
  | "marketingApp"
  | "marketingDemo"
  | "marketingCareers"
  | "tenantLogin"
  | "forgotPassword"
  | "resetPassword"
  | "verifyEmail"
  | "signup"
  | "platformLogin"
  | "platformApp"
  | "tenantApp";

let registry: Record<LazySurfaceKey, (() => Promise<unknown>) | undefined> | null = null;

/**
 * Registered once by lazy-pages.ts (the only module that owns the dynamic
 * import() specifiers). Kept as a setter so this file stays free of any
 * import of a surface — that is what keeps the graph acyclic.
 */
export function registerSurfaceLoaders(loaders: Record<LazySurfaceKey, () => Promise<unknown>>): void {
  registry = loaders;
}

/**
 * Warm the chunk for a surface (hover/focus intent). Fire-and-forget: never
 * throws, never blocks, and repeated calls reuse the memoized loader promise —
 * the import itself happens once per session unless it failed, in which case
 * the next call (or the real navigation) retries. A no-op before the registry
 * is registered (e.g. intent fired before lazy-pages is evaluated).
 */
export function preloadSurface(key: LazySurfaceKey): void {
  void registry?.[key]?.().catch(() => undefined);
}
