"use client";

import { useCallback, type ReactNode, type MouseEvent, type FocusEvent } from "react";
// Import from the leaf registry, never from lazy-pages: lazy-pages imports
// every surface, and surfaces render <Link>, so that edge is a cycle.
import { preloadSurface, type LazySurfaceKey } from "@/components/layout/preload-surfaces";
import { hostSurface, navigate, parsePath, toExternalPath, toInternalPath } from "./router-core.client";

/**
 * Which lazy surface an intent (hover/focus) on a <Link> should warm.
 *
 * Resolution mirrors a real navigation: `to` goes through the same
 * toExternalPath -> toInternalPath round trip that navigate()/currentRoute()
 * perform, so host-forced prefixes are already applied (tenant host:
 * /demo -> /app/demo; platform host: /login -> /admin/login). The first
 * segments of that internal path then select the surface exactly the way
 * app-root dispatches them:
 *   app/*    -> tenantApp        admin/login -> platformLogin
 *   admin/*  -> platformApp      login (tenant host) -> tenantLogin
 *   signup   -> signup           demo/careers -> marketing sub-pages
 *   anything else -> marketingApp (incl. apex /login, which app-root
 *   redirects home, and unknown anchors, which MarketingApp 404s/scrolls)
 *
 * Two deliberate guards:
 *  - Cross-host admin: on marketing/local hosts app-root full-page
 *    redirects /admin/* to the platform subdomain, where the chunk loads
 *    anyway — preloading it here would download then discard it (null).
 *  - External/hash targets are not ours to warm (null).
 *
 * Auth-dependent redirects inside app-root (e.g. unauthed /app -> /login)
 * are intentionally NOT reproduced: the router has no session access
 * (session-store imports this module), so intent follows the path-named
 * surface. A mismatch only wastes one speculative download — navigation
 * behavior is untouched either way.
 */
function surfaceForLinkTarget(to: string): LazySurfaceKey | null {
  if (to.includes("://") || to.startsWith("mailto:") || to.startsWith("#")) return null;
  const normalized = to.startsWith("/") ? to : `/${to}`;
  const internal = toInternalPath(toExternalPath(normalized));
  const [root, sub] = parsePath(internal).segments;
  const surface = hostSurface();
  if (root === "admin" && surface !== "platform") return null;
  if (root === "app") return "tenantApp";
  if (root === "admin") return sub === "login" ? "platformLogin" : "platformApp";
  if (root === "login") {
    return surface === "tenant" ? "tenantLogin" : surface === "platform" ? "platformLogin" : "marketingApp";
  }
  if (root === "forgot-password") return "forgotPassword";
  if (root === "reset-password") return "resetPassword";
  if (root === "signup") return "signup";
  if (root === "demo") return "marketingDemo";
  if (root === "careers") return "marketingCareers";
  return "marketingApp";
}

interface LinkProps {
  to: string;
  children: ReactNode;
  className?: string;
  onClick?: (e: MouseEvent<HTMLAnchorElement>) => void;
  onMouseEnter?: (e: MouseEvent<HTMLAnchorElement>) => void;
  onFocus?: (e: FocusEvent<HTMLAnchorElement>) => void;
  title?: string;
  "aria-label"?: string;
}

export function Link({ to, children, className, onClick, onMouseEnter, onFocus, ...rest }: LinkProps) {
  const target = toExternalPath(to.startsWith("/") ? to : `/${to}`);
  const handle = useCallback(
    (e: MouseEvent<HTMLAnchorElement>) => {
      onClick?.(e);
      // Keep native behavior for modified clicks / new tabs.
      if (e.defaultPrevented || e.button !== 0 || e.metaKey || e.ctrlKey || e.shiftKey || e.altKey) return;
      e.preventDefault();
      navigate(to);
    },
    [onClick, to]
  );
  // Intent preload: hover/focus starts the target surface's chunk now so
  // the click (above, unchanged) usually finds it already loaded. This
  // never blocks, prevents default, or alters the consumer's own
  // handlers — it only fires the memoized, error-swallowing registry.
  const handleIntent = useCallback(() => {
    const key = surfaceForLinkTarget(to);
    if (key) preloadSurface(key);
  }, [to]);
  const handleMouseEnter = useCallback(
    (e: MouseEvent<HTMLAnchorElement>) => {
      handleIntent();
      onMouseEnter?.(e);
    },
    [handleIntent, onMouseEnter]
  );
  const handleFocus = useCallback(
    (e: FocusEvent<HTMLAnchorElement>) => {
      handleIntent();
      onFocus?.(e);
    },
    [handleIntent, onFocus]
  );
  return (
    <a href={target} className={className} onClick={handle} onMouseEnter={handleMouseEnter} onFocus={handleFocus} {...rest}>
      {children}
    </a>
  );
}
