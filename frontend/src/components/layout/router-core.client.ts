"use client";

import { BASE_DOMAIN } from "@/config/base-domain";
import { parseHostTopology } from "@/shared/tenant/host-topology";
import { preferredScrollBehavior } from "@/shared/utils/scroll";

export interface RouteInfo {
  /** Path without query, always starts with '/', e.g. /app/employees */
  path: string;
  /** Path split into non-empty segments: ['app', 'employees'] */
  segments: string[];
  /** Parsed query params, e.g. ?tenant=acme */
  query: Record<string, string>;
}

// Subdomain surfaces hide their internal route prefix from the address bar:
//   tenant:   acme.example.com/dashboard   <-> internal /app/dashboard
//   platform: platform.example.com/login   <-> internal /admin/login
// Every component keeps using the internal form; only the URL is mapped.
export function hostSurface(): "tenant" | "platform" | null {
  if (typeof window === "undefined") return null;
  const surface = parseHostTopology(window.location.hostname, BASE_DOMAIN).surface;
  return surface === "tenant" || surface === "platform" ? surface : null;
}

export function toInternalPath(path: string): string {
  const surface = hostSurface();
  if (!surface) return path;
  const prefix = surface === "tenant" ? "/app" : "/admin";
  if (hasSegmentPrefix(path, prefix)) return path;
  if (surface === "tenant") {
    // Auth screens are served at the workspace root (acme.example.com/login,
    // /forgot-password, /reset-password) rather than under the hidden /app
    // prefix the signed-in workspace uses.
    if (
      path.startsWith("/login") ||
      path.startsWith("/forgot-password") ||
      path.startsWith("/reset-password") ||
      path.startsWith("/verify-email")
    ) {
      return path;
    }
    return path === "/" ? "/login" : `${prefix}${path}`;
  }
  // platform: /login and / are the console login
  if (path === "/" || path.startsWith("/login")) return `${prefix}${path === "/" ? "/login" : path}`;
  return `${prefix}${path}`;
}

export function toExternalPath(path: string): string {
  const surface = hostSurface();
  if (!surface) return path;
  const prefix = surface === "tenant" ? "/app" : "/admin";
  if (!hasSegmentPrefix(path, prefix)) return path;
  const rest = path.slice(prefix.length);
  if (surface === "tenant") return rest || "/dashboard";
  return rest || "/login";
}

/**
 * True only when {@code prefix} matches whole path segments: "/app" matches
 * "/app" and "/app/employees" but NOT "/approvals" (whose first segment is
 * "approvals", not "app"). A plain startsWith would strip "app" from
 * "/approvals" and produce "/rovals".
 */
function hasSegmentPrefix(path: string, prefix: string): boolean {
  return path === prefix || path.startsWith(`${prefix}/`);
}

export function parsePath(raw: string): RouteInfo {
  const queryIndex = raw.indexOf("?");
  const pathPart = queryIndex === -1 ? raw : raw.slice(0, queryIndex);
  const queryPart = queryIndex === -1 ? undefined : raw.slice(queryIndex + 1);
  const path = pathPart.startsWith("/") ? pathPart : `/${pathPart || ""}`;
  const query: Record<string, string> = {};
  if (queryPart) {
    for (const [k, v] of new URLSearchParams(queryPart).entries()) query[k] = v;
  }
  return {
    path,
    segments: path.split("/").filter(Boolean),
    query,
  };
}

/** Parse a legacy hash route (`#/app/employees`) into the same shape. */
export function parseHash(hash: string): RouteInfo {
  return parsePath(hash.replace(/^#/, "") || "/");
}

export function currentRoute(): RouteInfo {
  if (typeof window === "undefined") return { path: "/", segments: [], query: {} };
  const parsed = parsePath(window.location.pathname + window.location.search);
  const path = toInternalPath(parsed.path);
  if (path === parsed.path) return parsed;
  return { ...parsed, path, segments: path.split("/").filter(Boolean) };
}

export function navigate(to: string, opts?: { replace?: boolean }) {
  if (typeof window === "undefined") return;
  const target = toExternalPath(to.startsWith("/") ? to : `/${to}`);
  if (window.location.pathname + window.location.search === target) return;
  if (opts?.replace) window.history.replaceState(null, "", target);
  else window.history.pushState(null, "", target);
  // pushState/replaceState do not emit popstate; notify the router ourselves.
  window.dispatchEvent(new PopStateEvent("popstate"));
}

let pendingScrollId: string | null = null;

/** Return (and clear) a section scroll queued before navigating home. */
export function consumePendingScroll(): string | null {
  const id = pendingScrollId;
  pendingScrollId = null;
  return id;
}

/** Scroll to a marketing section anchor (features, pricing, ...) on the home page. */
export function scrollToSection(id: string) {
  if (typeof window === "undefined") return;
  if (window.location.pathname !== "/") {
    pendingScrollId = id;
    navigate("/");
  } else {
    document.getElementById(id)?.scrollIntoView({ behavior: preferredScrollBehavior() });
  }
}
