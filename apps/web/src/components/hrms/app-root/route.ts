"use client"
// Hash & pathname router for the virtual-host model.
import { useCallback, useSyncExternalStore } from "react"
import { usePathname } from "next/navigation"
import { classifyHost, ADMIN_HOST, WWW_HOST, ROOT_DOMAIN } from "@/lib/host"

const NAV_EVENT = "workzen:navigate"

function readRoute(): string {
  if (typeof window === "undefined") return "/"

  const browserHk = classifyHost(window.location.hostname)
  const pathname = window.location.pathname || "/"
  let hash = (window.location.hash || "").replace(/^#/, "")

  // Legacy hashes are ignored for routing. Do not rewrite history here:
  // readRoute() runs during render/state sync, and replaceState can retrigger the
  // pathname effect into an infinite reload/render loop.
  // On a real subdomain the pathname is authoritative; any host-like hash is
  // a stale virtual-host artifact from the legacy hash-router and must be ignored.
  const hostLikeHash = hash.includes(".localhost") || hash.includes(".workzenhr.in") || hash.startsWith("www.")
  if (hash && (hostLikeHash || hash.startsWith("/"))) {
    hash = ""
  }

  // 1. If on a real tenant subdomain (e.g. acme.localhost:3000 or acme.workzenhr.in)
  if (browserHk.kind === "tenant") {
    const sub = hash || pathname
    const normSub = sub ? (sub.startsWith("/") ? sub : `/${sub}`) : "/"
    return `${browserHk.slug}.${ROOT_DOMAIN}${normSub === "/" ? "" : normSub}`
  }

  // 2. If on a real admin subdomain (e.g. admin.localhost:3000 or admin.workzenhr.in)
  if (browserHk.kind === "admin") {
    const sub = hash || pathname
    const normSub = sub ? (sub.startsWith("/") ? sub : `/${sub}`) : "/"
    return `${ADMIN_HOST}${normSub === "/" ? "" : normSub}`
  }

  // 3. Apex / www host (e.g. localhost:3000 or www.workzenhr.in)
  if (hash) {
    if (hash.startsWith(WWW_HOST)) {
      const sub = hash.slice(WWW_HOST.length)
      return sub ? (sub.startsWith("/") ? sub : `/${sub}`) : "/"
    }
    return hash
  }
  if (pathname && pathname !== "/") {
    return pathname
  }
  return "/"
}

function subscribeRoute(onStoreChange: () => void) {
  if (typeof window === "undefined") return () => {}
  const onExternalChange = () => {
    onStoreChange()
    window.scrollTo(0, 0)
  }
  window.addEventListener("hashchange", onExternalChange)
  window.addEventListener("popstate", onExternalChange)
  window.addEventListener(NAV_EVENT, onStoreChange)
  return () => {
    window.removeEventListener("hashchange", onExternalChange)
    window.removeEventListener("popstate", onExternalChange)
    window.removeEventListener(NAV_EVENT, onStoreChange)
  }
}

export function useHashRoute(serverHost?: string): [string, (to: string) => void] {
  const nextPathname = usePathname()
  const route = useSyncExternalStore(
    subscribeRoute,
    readRoute,
    () => {
      const path = nextPathname || "/"
      if (!serverHost) return path
      const hk = classifyHost(serverHost)
      if (hk.kind === "tenant") return `${hk.slug}.${ROOT_DOMAIN}${path === "/" ? "" : path}`
      if (hk.kind === "admin") return `${ADMIN_HOST}${path === "/" ? "" : path}`
      return path
    },
  )

  const navigate = useCallback((to: string) => {
    if (to.startsWith("#")) to = to.slice(1)

    // Handle cross-subdomain transitions and clean URL updates
    if (typeof window !== "undefined") {
      const isLocal = window.location.hostname.endsWith("localhost") || window.location.hostname === "localhost"
      const port = window.location.port ? `:${window.location.port}` : ""
      const browserHk = classifyHost(window.location.hostname)

      // Normalize www.workzenhr.in prefix
      let normalizedTo = to
      if (normalizedTo.startsWith(`${WWW_HOST}/`)) {
        normalizedTo = normalizedTo.slice(WWW_HOST.length)
      } else if (normalizedTo === WWW_HOST) {
        normalizedTo = "/"
      }

      const targetHostSegment = normalizedTo.split("/")[0]
      const targetHk = classifyHost(targetHostSegment)

      // Cross-subdomain transitions on localhost:
      if (isLocal && targetHk.kind !== "invalid" && targetHk.kind !== browserHk.kind) {
        const rest = normalizedTo.includes("/") ? normalizedTo.slice(normalizedTo.indexOf("/")) : ""
        if (targetHk.kind === "tenant") {
          window.location.href = `${window.location.protocol}//${targetHk.slug}.localhost${port}${rest || "/"}`
          return
        }
        if (targetHk.kind === "admin") {
          window.location.href = `${window.location.protocol}//admin.localhost${port}${rest || "/"}`
          return
        }
        if (targetHk.kind === "www") {
          window.location.href = `${window.location.protocol}//localhost${port}${rest || "/"}`
          return
        }
      }

      // If user is on tenant or admin subdomain and wants to go to www/apex (e.g. Back to home or Find workspace)
      if (targetHk.kind === "www" && browserHk.kind !== "www") {
        const rest = normalizedTo.includes("/") ? normalizedTo.slice(normalizedTo.indexOf("/")) : "/"
        if (isLocal) {
          window.location.href = `${window.location.protocol}//localhost${port}${rest}`
        } else {
          window.location.href = `${window.location.protocol}//${WWW_HOST}${rest}`
        }
        return
      }

      // Same-host navigation: use clean HTML5 history (pushState)
      if (normalizedTo.startsWith("/") || (!normalizedTo.includes(".") && !normalizedTo.includes(":"))) {
        const cleanTarget = normalizedTo.startsWith("/") ? normalizedTo : `/${normalizedTo}`
        const [cleanPath, cleanSearch = ""] = cleanTarget.split("?")
        const nextUrl = cleanSearch ? `${cleanPath}?${cleanSearch}` : cleanPath
        if (window.location.pathname !== cleanPath || window.location.search !== (cleanSearch ? `?${cleanSearch}` : "") || window.location.hash) {
          window.history.pushState(null, "", nextUrl)
          window.dispatchEvent(new Event(NAV_EVENT))
          window.scrollTo(0, 0)
        }
        return
      }

      // If to refers to the current host (e.g. acme.workzenhr.in/login while on acme.localhost)
      if (browserHk.kind === "tenant" && targetHk.kind === "tenant" && browserHk.slug === targetHk.slug) {
        const rest = normalizedTo.includes("/") ? normalizedTo.slice(normalizedTo.indexOf("/")) : "/"
        if (window.location.pathname !== rest || window.location.hash) {
          window.history.pushState(null, "", rest)
          window.dispatchEvent(new Event(NAV_EVENT))
          window.scrollTo(0, 0)
        }
        return
      }
      if (browserHk.kind === "admin" && targetHk.kind === "admin") {
        const rest = normalizedTo.includes("/") ? normalizedTo.slice(normalizedTo.indexOf("/")) : "/"
        if (window.location.pathname !== rest || window.location.hash) {
          window.history.pushState(null, "", rest)
          window.dispatchEvent(new Event(NAV_EVENT))
          window.scrollTo(0, 0)
        }
        return
      }
    }

    if (readRoute() === to) return
    window.location.hash = to
    window.scrollTo(0, 0)
  }, [])

  return [route, navigate]
}
