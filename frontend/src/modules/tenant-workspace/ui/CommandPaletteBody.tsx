"use client";

// WorkZen HR — command palette body (lazy-loaded by command-palette.tsx
// on first open, so cmdk + its nested Radix Dialog stay out of the
// tenant shell's initial bundle). The Ctrl/Cmd+K listener lives in the
// wrapper so the shortcut works before this chunk loads.
//
// Groups (in order):
//   Navigation    — every sidebar destination the current user can access
//                   (same perm/feature gating as the sidebar, via NAV).
//   Quick Actions — perm-gated shortcuts that navigate to the target page.
//   Search        — deferred (useDeferredValue) global search via /api/v1/tenant/search;
//                   the API already filters each section by permissions.
import { useDeferredValue, useMemo, useState } from "react";
import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { Briefcase, FileText, Megaphone, UserPlus, Wallet } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { navigate } from "@/components/layout/router.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions, useTenantSession } from "@/modules/auth/services/session-store.client";
import { UserAvatar } from "@/components/shared/UserAvatar";
import {
  CommandDialog,
  CommandEmpty,
  CommandGroup,
  CommandInput,
  CommandItem,
  CommandList,
} from "@/components/ui/command";
import { NAV } from "@/modules/tenant-workspace/services/navigation";
import { useCommandPaletteStore } from "@/modules/tenant-workspace/services/command-palette-store.client";
import type { GlobalSearchResult } from "@/modules/reports/types";

// Permission keys verified against PERMISSION_CATALOG (src/lib/rbac.ts).
// `feature` mirrors the sidebar NAV feature gating of the destination page.
const QUICK_ACTIONS: { label: string; to: string; icon: typeof UserPlus; perm: string; feature?: string }[] = [
  { label: "Add employee", to: "/app/employees", icon: UserPlus, perm: "employees:write" },
  { label: "New announcement", to: "/app/announcements", icon: Megaphone, perm: "announcements:write" },
  { label: "Run payroll", to: "/app/payroll", icon: Wallet, perm: "payroll:process", feature: "payroll" },
  { label: "Add candidate", to: "/app/recruitment", icon: Briefcase, perm: "recruitment:write", feature: "recruitment" },
];

const EMPTY_FEATURES: Record<string, boolean> = {};

export function CommandPaletteBody() {
  const open = useCommandPaletteStore((s) => s.open);
  const setOpen = useCommandPaletteStore((s) => s.setOpen);
  const permissions = usePermissions();
  const features = useTenantSession()?.tenant.features ?? EMPTY_FEATURES;
  const [search, setSearch] = useState("");
  // The input stays urgent (raw `search`); the deferred value drives the
  // query, so keystrokes never wait on the search render/fetch cycle.
  const deferredQ = useDeferredValue(search.trim());

  const canQuery = open && deferredQ.length >= 2;
  const { data, isFetching, isError, refetch } = useQuery({
    queryKey: ["global-search", deferredQ],
    queryFn: ({ signal }) => api.get<GlobalSearchResult>(`/api/v1/tenant/search?q=${encodeURIComponent(deferredQ)}`, signal),
    enabled: canQuery,
    placeholderData: keepPreviousData,
    staleTime: 15_000,
  });

  // Same gating as the sidebar: permission + feature flag.
  const navItems = useMemo(
    () =>
      NAV.flatMap((g) =>
        g.items
          .filter(
            (item) => (!item.perm || hasPerm(permissions, item.perm)) && (!item.feature || features[item.feature] !== false)
          )
          .map((item) => ({ ...item, group: g.group }))
      ),
    [permissions, features]
  );

  const quickActions = useMemo(
    () =>
      QUICK_ACTIONS.filter((a) => hasPerm(permissions, a.perm) && (!a.feature || features[a.feature] !== false)),
    [permissions, features]
  );

  function close() {
    setOpen(false);
    setSearch("");
  }
  function go(to: string) {
    navigate(to);
    close();
  }

  const q = search.trim();
  const searching = q.length >= 2 && (q !== deferredQ || isFetching);
  const emptyText =
    q.length < 2
      ? "Keep typing to search all records."
      : searching
        ? "Searching…"
        : `No results found for "${q}".`;

  const employees = data?.employees ?? [];
  const announcements = data?.announcements ?? [];
  const documents = data?.documents ?? [];
  const jobs = data?.jobs ?? [];

  return (
    <CommandDialog
      open={open}
      onOpenChange={(next) => (next ? setOpen(true) : close())}
      title="Command palette"
      description="Search the workspace, jump to a page, or run a quick action."
      className="sm:max-w-xl"
      showCloseButton={false}
    >
      <div className="relative">
        <CommandInput
          value={search}
          onValueChange={setSearch}
          placeholder="Search employees, announcements, documents…"
          aria-label="Search workspace"
        />
        {isFetching && canQuery && (
          <span className="pointer-events-none absolute right-4 top-1/2 -translate-y-1/2 text-xs text-muted-foreground">
            Searching…
          </span>
        )}
      </div>
      <CommandList>
        <CommandEmpty>
          {isError ? (
            <span className="text-destructive">
              Search is temporarily unavailable.{" "}
              <button type="button" className="underline" onClick={() => refetch()}>Try again</button>
            </span>
          ) : (
            emptyText
          )}
        </CommandEmpty>

        <CommandGroup heading="Navigation">
          {navItems.map((item) => (
            <CommandItem key={item.to} value={`${item.label} ${item.group}`} onSelect={() => go(item.to)}>
              <item.icon className="h-4 w-4" />
              <span>{item.label}</span>
              <span className="ml-auto text-xs text-muted-foreground">{item.group}</span>
            </CommandItem>
          ))}
        </CommandGroup>

        <CommandGroup heading="Quick Actions">
          {quickActions.map((action) => (
            <CommandItem key={action.label} value={action.label} onSelect={() => go(action.to)}>
              <action.icon className="h-4 w-4" />
              <span>{action.label}</span>
            </CommandItem>
          ))}
        </CommandGroup>

        {/* Server-side results — each section is already permission-filtered by the API.
            The active query is appended to every value so server-matched records always
            pass cmdk's client-side filter (the API matches fields the payload omits,
            e.g. employee email). */}
        <CommandGroup heading="Employees">
          {employees.map((e) => (
            <CommandItem
              key={e.id}
              value={`${e.name} ${e.employeeCode} ${e.designationTitle ?? ""} ${q}`}
              onSelect={() => go(`/app/employees/${e.id}`)}
            >
              <UserAvatar name={e.name} className="h-6 w-6 text-xs" />
              <span className="truncate">{e.name}</span>
              <span className="ml-auto flex shrink-0 items-center gap-2 text-xs text-muted-foreground">
                {e.designationTitle && <span className="hidden sm:inline">{e.designationTitle}</span>}
                <span className="rounded border bg-muted px-1 py-0.5 font-mono text-xs">{e.employeeCode}</span>
              </span>
            </CommandItem>
          ))}
        </CommandGroup>

        <CommandGroup heading="Announcements">
          {announcements.map((a) => (
            <CommandItem key={a.id} value={`${a.title} ${q}`} onSelect={() => go("/app/announcements")}>
              <Megaphone className="h-4 w-4" />
              <span className="truncate">{a.title}</span>
              {a.priority !== "NORMAL" && (
                <span className="ml-auto shrink-0 text-xs font-medium text-warning dark:text-warning">
                  {a.priority}
                </span>
              )}
            </CommandItem>
          ))}
        </CommandGroup>

        <CommandGroup heading="Documents">
          {documents.map((d) => (
            <CommandItem key={d.id} value={`${d.name} ${d.category} ${q}`} onSelect={() => go("/app/documents")}>
              <FileText className="h-4 w-4" />
              <span className="truncate">{d.name}</span>
              <span className="ml-auto shrink-0 text-xs text-muted-foreground">{d.category}</span>
            </CommandItem>
          ))}
        </CommandGroup>

        <CommandGroup heading="Job Openings">
          {jobs.map((j) => (
            <CommandItem key={j.id} value={`${j.title} ${j.status} ${q}`} onSelect={() => go("/app/recruitment")}>
              <Briefcase className="h-4 w-4" />
              <span className="truncate">{j.title}</span>
              <span className="ml-auto shrink-0 text-xs text-muted-foreground">{j.status}</span>
            </CommandItem>
          ))}
        </CommandGroup>
      </CommandList>
      <div className="flex items-center gap-4 border-t px-3 py-2 text-xs text-muted-foreground">
        <span>
          <kbd className="font-mono font-medium">↑↓</kbd> to navigate
        </span>
        <span>
          <kbd className="font-mono font-medium">↵</kbd> to select
        </span>
        <span>
          <kbd className="font-mono font-medium">esc</kbd> to close
        </span>
      </div>
    </CommandDialog>
  );
}
