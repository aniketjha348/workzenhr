"use client"

import { useEffect, useRef } from "react"
import { Bell, LogOut, Menu, PanelLeftClose, PanelLeftOpen, Search, X } from "lucide-react"
import { Button } from "@/components/ui/button"
import { cn } from "@/lib/utils"

export function TenantTopbar({
  tenant, user, roleLabel, unread, notifications, notifOpen, sidebarOpen, sidebarCollapsed,
  onToggleSidebar, onToggleCollapse, onGoDashboard, onSearch, onToggleNotif, onMarkAllRead, onViewNotifications, onLogout,
}: {
  tenant: { name: string; slug: string }
  user: { name: string; role: string }
  roleLabel: string
  unread: number
  notifications: Array<{ id: string; title: string; body: string | null; readAt: string | null; createdAt: string }>
  notifOpen: boolean
  sidebarOpen: boolean
  sidebarCollapsed: boolean
  onToggleSidebar: (toggleRef: HTMLButtonElement | null) => void
  onToggleCollapse: () => void
  onGoDashboard: () => void
  onSearch: () => void
  onToggleNotif: () => void
  onMarkAllRead: () => void
  onViewNotifications: () => void
  onLogout: () => void
}) {
  const notifRef = useRef<HTMLDivElement>(null)
  const sidebarToggleRef = useRef<HTMLButtonElement | null>(null)
  const notifTriggerRef = useRef<HTMLButtonElement>(null)
  const notifDialogRef = useRef<HTMLDivElement>(null)

  useEffect(() => {
    if (!notifOpen) return
    notifDialogRef.current?.focus()
    return () => { notifTriggerRef.current?.focus() }
  }, [notifOpen])

  useEffect(() => {
    if (!notifOpen) return
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape") { onToggleNotif(); return }
      if (e.key !== "Tab") return
      const focusables = notifDialogRef.current?.querySelectorAll<HTMLElement>("button, a[href], input, [tabindex]:not([tabindex='-1'])")
      if (!focusables || focusables.length === 0) return
      const first = focusables[0], last = focusables[focusables.length - 1]
      if (e.shiftKey && document.activeElement === first) { e.preventDefault(); last.focus() }
      else if (!e.shiftKey && document.activeElement === last) { e.preventDefault(); first.focus() }
    }
    const onPointer = (e: MouseEvent) => {
      if (notifRef.current && !notifRef.current.contains(e.target as Node)) onToggleNotif()
    }
    window.addEventListener("keydown", onKey)
    document.addEventListener("mousedown", onPointer)
    return () => {
      window.removeEventListener("keydown", onKey)
      document.removeEventListener("mousedown", onPointer)
    }
  }, [notifOpen, onToggleNotif])

  return (
    <header className="sticky top-0 z-30 border-b border-border bg-background/85 backdrop-blur-md">
      <div className="flex h-14 items-center justify-between gap-3 px-4 lg:px-6">
        <div className="flex items-center gap-3">
          <button ref={(el) => { sidebarToggleRef.current = el }} className="flex h-11 w-11 items-center justify-center rounded-md text-muted-foreground transition-colors hover:bg-muted lg:hidden" onClick={(e) => onToggleSidebar(e.currentTarget)} aria-label="Toggle navigation" aria-expanded={sidebarOpen}>
            {sidebarOpen ? <X className="h-5 w-5" aria-hidden /> : <Menu className="h-5 w-5" aria-hidden />}
          </button>
          <button
            type="button"
            onClick={onToggleCollapse}
            aria-label={sidebarCollapsed ? "Expand sidebar" : "Collapse sidebar"}
            aria-pressed={sidebarCollapsed}
            className="hidden h-9 w-9 items-center justify-center rounded-md text-muted-foreground transition-colors hover:bg-muted focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring lg:inline-flex"
          >
            {sidebarCollapsed ? <PanelLeftOpen className="h-4 w-4" aria-hidden /> : <PanelLeftClose className="h-4 w-4" aria-hidden />}
          </button>
          <button onClick={onGoDashboard} className="-mx-1.5 flex min-w-0 items-center gap-2.5 rounded-md px-1.5 py-1 text-left transition-colors hover:bg-muted">
            <span className="flex h-7 w-7 shrink-0 items-center justify-center rounded-md bg-primary text-xs font-bold text-primary-foreground">{tenant.name.slice(0, 2).toUpperCase()}</span>
            <span className="min-w-0 max-w-[124px] leading-tight sm:max-w-none">
              <span className="block truncate text-sm font-semibold tracking-tight text-foreground">{tenant.name}</span>
              <span className="block truncate text-[11px] text-muted-foreground">{tenant.slug}.workzenhr.in</span>
            </span>
          </button>
        </div>

        <div className="flex items-center gap-1.5">
          <button onClick={onSearch} className="hidden h-9 items-center gap-2 rounded-md border border-border px-3 text-sm text-muted-foreground transition-colors hover:bg-muted/60 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring sm:flex" aria-label="Search workspace ⌘K">
            <Search className="h-4 w-4" aria-hidden />
            <span className="text-xs">Search</span>
            <kbd className="ml-2 rounded border border-border bg-muted/60 px-1.5 py-0.5 text-[10px] text-muted-foreground">⌘K</kbd>
          </button>
          <button onClick={onSearch} className="flex h-9 w-9 items-center justify-center rounded-md text-muted-foreground hover:bg-muted sm:hidden" aria-label="Search workspace">
            <Search className="h-4 w-4" aria-hidden />
          </button>

          <div className="relative" ref={notifRef}>
            <button ref={notifTriggerRef} className="relative flex h-9 w-9 max-lg:h-11 max-lg:w-11 items-center justify-center rounded-md text-muted-foreground transition-colors hover:bg-muted" onClick={onToggleNotif} aria-label={`Notifications${unread > 0 ? `, ${unread} unread` : ""}`} aria-expanded={notifOpen} aria-haspopup="dialog">
              <Bell className="h-5 w-5" aria-hidden />
              {unread > 0 && <span className="absolute -right-0.5 -top-0.5 flex h-4 min-w-4 items-center justify-center rounded-full bg-rose-600 px-1 text-[10px] font-semibold tabular-nums text-white">{unread}</span>}
            </button>
            {notifOpen && (
              <div ref={notifDialogRef} role="dialog" aria-modal="true" aria-label="Notifications" tabIndex={-1} className="absolute right-0 top-11 z-40 w-80 overflow-hidden rounded-lg border border-border bg-card shadow-md outline-none">
                <div className="flex items-center justify-between border-b border-border/60 px-4 py-2.5">
                  <p className="text-sm font-semibold text-foreground">Notifications</p>
                  {unread > 0 && <button className="text-xs font-medium text-primary hover:underline" onClick={onMarkAllRead}>Mark all read</button>}
                </div>
                <ul className="custom-scrollbar max-h-80 divide-y divide-border/60 overflow-y-auto">
                  {notifications.length === 0 && <li className="px-4 py-6 text-center text-sm text-muted-foreground">No notifications</li>}
                  {notifications.slice(0, 10).map((n) => (
                    <li key={n.id} className={cn("px-4 py-2.5", !n.readAt && "bg-primary/5")}>
                      {!n.readAt && <span className="sr-only">Unread: </span>}
                      <p className="text-sm font-medium text-foreground">{n.title}</p>
                      {n.body && <p className="mt-0.5 text-xs text-muted-foreground">{n.body}</p>}
                      <p className="mt-1 text-[11px] text-muted-foreground">{new Date(n.createdAt).toLocaleString("en-IN", { day: "numeric", month: "short", hour: "2-digit", minute: "2-digit" })}</p>
                    </li>
                  ))}
                </ul>
                <button className="block w-full border-t border-border/60 px-4 py-2.5 text-center text-xs font-medium text-muted-foreground transition-colors hover:bg-muted/60 hover:text-foreground" onClick={onViewNotifications}>View all</button>
              </div>
            )}
          </div>

          <div className="flex items-center gap-2 border-l border-border pl-2">
            <div className="hidden text-right leading-tight sm:block">
              <p className="text-sm font-medium text-foreground">{user.name}</p>
              <p className="text-[11px] text-muted-foreground">{roleLabel}</p>
            </div>
            <Button variant="ghost" size="icon" className="h-9 w-9 max-lg:h-11 max-lg:w-11 text-muted-foreground" onClick={onLogout} aria-label="Log out">
              <LogOut className="h-4 w-4" aria-hidden />
            </Button>
          </div>
        </div>
      </div>
    </header>
  )
}
