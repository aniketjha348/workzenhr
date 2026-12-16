"use client";

// WorkZen HR — URL-backed state for list filters/tabs/pages (Phase 1).
//
// Design (Agent-5 plan): values are DERIVED during render from
// useRoute().query — popstate sync is automatic, no mirror-effect needed.
// Writes merge a patch into the LIVE query parsed from
// window.location.search at call time (unknown params preserved, defaults
// stripped) and navigate() once. Merging into the live query — not the
// render-time route.query snapshot — makes stacked setters in one handler
// safe (e.g. setStatus(v); setPage(1)): navigate() pushStates synchronously
// before dispatching popstate, so the second setter already sees the first
// patch in location.search even though React has not re-rendered yet.
// navigate() dedups identical pathname+search, which is the loop-guard.
// Use push for tab/page/filter changes (back button steps through them)
// and replace for debounced search text. Free-text search intentionally
// stays local state until the PII decision in the plan is revisited — this
// helper is for filters, tabs, pages and dates only.

import { useCallback, useEffect, useRef } from "react";
import { navigate, useRoute, type RouteInfo } from "@/components/layout/router.client";

/** Parse a bool param: "1"/"true" → true, "0"/"false" → false, else fallback. */
export function parseUrlBool(raw: string | undefined, fallback: boolean): boolean {
  if (raw === "1" || raw === "true") return true;
  if (raw === "0" || raw === "false") return false;
  return fallback;
}

/** Parse an int param: strict integer text only, else fallback. */
export function parseUrlInt(raw: string | undefined, fallback: number): number {
  if (raw === undefined || !/^-?\d+$/.test(raw)) return fallback;
  const n = Number(raw);
  return Number.isSafeInteger(n) ? n : fallback;
}

/**
 * Merge a patch into the current query (pure, unit-tested): `undefined`
 * deletes the key; the serialized string omits `?` when empty.
 */
export function buildQueryString(
  current: Record<string, string>,
  patch: Record<string, string | undefined>
): string {
  const next = new URLSearchParams(current);
  for (const [k, v] of Object.entries(patch)) {
    if (v === undefined) next.delete(k);
    else next.set(k, v);
  }
  const s = next.toString();
  return s ? `?${s}` : "";
}

interface WriteOpts {
  replace?: boolean;
}

function useWriteParams(route: RouteInfo) {
  // Latest-ref for the internal path, synced after commit in an effect
  // (render-time ref writes are rejected by react-hooks/refs in this repo).
  // Safe for the writer's uses: event handlers only run post-commit, after
  // passive effects have flushed, and mount is covered by the useRef
  // initial value. Residual window: a child passive effect invoking a
  // setter in the same commit that changed route.path runs before this
  // parent effect syncs (child effects flush first) — query-only filter
  // navigations never change the path, so no current callsite hits it.
  // The path must stay the router's internal form (route.path), not
  // window.location.pathname, because subdomain hosts hide the
  // /app|/admin prefix from the URL bar.
  const routeRef = useRef(route);
  useEffect(() => {
    routeRef.current = route;
  }, [route]);
  return useCallback((patch: Record<string, string | undefined>, opts?: WriteOpts) => {
    // Setters only run client-side (handlers/effects); the guard mirrors
    // navigate()'s own SSR no-op so a stray server-side call is harmless.
    if (typeof window === "undefined") return;
    // Parse the LIVE query fresh at call time (same last-wins duplicate
    // handling as the router's parsePath) instead of merging into the
    // render-time route.query snapshot — see the header note on stacked
    // setters.
    const liveQuery: Record<string, string> = {};
    for (const [k, v] of new URLSearchParams(window.location.search).entries()) liveQuery[k] = v;
    navigate(`${routeRef.current.path}${buildQueryString(liveQuery, patch)}`, { replace: opts?.replace });
  }, []);
}

/**
 * Atomic multi-key writer: applies a whole patch in one navigate(), so
 * callsites that change several params together (e.g. status + page reset)
 * use this instead of hand-rolled writeParams helpers. Reads are unchanged
 * — pair with useUrlBool/useUrlInt/useUrlString for values. `undefined`
 * patch values delete the key; how defaults are stripped stays the caller's
 * job here (the per-key setters above do it for single-key writes).
 */
export function useWriteUrlParams(): (patch: Record<string, string | undefined>, opts?: WriteOpts) => void {
  const route = useRoute();
  return useWriteParams(route);
}

/** Bool filter param. Setter strips the value when it equals the default. */
export function useUrlBool(key: string, fallback = false): [boolean, (value: boolean, opts?: WriteOpts) => void] {
  const route = useRoute();
  const write = useWriteParams(route);
  const value = parseUrlBool(route.query[key], fallback);
  const set = useCallback(
    (v: boolean, opts?: WriteOpts) => write({ [key]: v === fallback ? undefined : v ? "1" : "0" }, opts),
    [write, key, fallback]
  );
  return [value, set];
}

/** Small-int param (page numbers). Setter strips the default. */
export function useUrlInt(key: string, fallback: number): [number, (value: number, opts?: WriteOpts) => void] {
  const route = useRoute();
  const write = useWriteParams(route);
  const value = parseUrlInt(route.query[key], fallback);
  const set = useCallback(
    (v: number, opts?: WriteOpts) => write({ [key]: v === fallback ? undefined : String(v) }, opts),
    [write, key, fallback]
  );
  return [value, set];
}

/** String param (enum-ish filters, dates). Setter strips the default. */
export function useUrlString(
  key: string,
  fallback = ""
): [string, (value: string, opts?: WriteOpts) => void] {
  const route = useRoute();
  const write = useWriteParams(route);
  const value = route.query[key] ?? fallback;
  const set = useCallback(
    (v: string, opts?: WriteOpts) => write({ [key]: v === fallback ? undefined : v }, opts),
    [write, key, fallback]
  );
  return [value, set];
}
