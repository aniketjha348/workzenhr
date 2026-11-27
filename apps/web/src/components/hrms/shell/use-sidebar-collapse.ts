"use client"
// Sidebar collapse preference, shared by tenant and platform shells.
// The shells are client-only (ssr: false), so reading localStorage in the
// lazy initializer is safe and avoids a post-mount setState cascade.
import { useCallback, useState } from "react"

const KEY_PREFIX = "workzen:sidebar:collapsed:"

export function useSidebarCollapse(scope: "tenant" | "platform") {
  const [collapsed, setCollapsed] = useState(() => {
    if (typeof window === "undefined") return false
    try {
      return window.localStorage.getItem(KEY_PREFIX + scope) === "1"
    } catch {
      // Storage can be unavailable (private mode); expanded is a safe default.
      return false
    }
  })

  const toggle = useCallback(() => {
    setCollapsed((v) => {
      const next = !v
      try { window.localStorage.setItem(KEY_PREFIX + scope, next ? "1" : "0") } catch { /* ignore */ }
      return next
    })
  }, [scope])

  return { collapsed, toggle }
}
