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
import { Briefcase, FileText, Loader2, Megaphone } from "lucide-react";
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
import { quickActionsFor } from "@/modules/tenant-workspace/services/quick-actions";
import { useCommandPaletteStore } from "@/modules/tenant-workspace/services/command-palette-store.client";
import type { GlobalSearchResult } from "@/modules/reports/types";

const EMPTY_FEATURES: Record<string, boolean> = {};
const EMPTY_PLAN_MODULES: string[] = [];

export function CommandPaletteBody() {
  const open = useCommandPaletteStore((s) => s.open);
  const setOpen = useCommandPaletteStore((s) => s.setOpen);
  const permissions = usePermissions();
  const session = useTenantSession();
  const features = session?.tenant.features ?? EMPTY_FEATURES;
  const planModules = session?.planModules ?? EMPTY_PLAN_MODULES;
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

  // Same gating as the sidebar: permission + feature flag + plan entitlement.
  const navItems = useMemo(
    () =>
      NAV.flatMap((g) =>
        g.items.flatMap((item) => {
          const itemAllowed =
            (!item.perm || hasPerm(permissions, item.perm)) &&
            (!item.feature || (features[item.feature] !== false && planModules.includes(item.feature)));
          if (!itemAllowed) return [];
          const parentEntry = [{ ...item, group: g.group }];
          const childEntries = (item.children ?? [])
            .filter(
              (child) =>
                (!child.perm || hasPerm(permissions, child.perm)) &&
                (!child.feature || (features[child.feature] !== false && planModules.includes(child.feature)))
            )
            .map((child) => ({
              ...child,
              icon: child.icon ?? item.icon,
              group: `${g.group} · ${item.label}`,
            }));
          return [...parentEntry, ...childEntries];
        })
      ),
    [permissions, features, planModules]
  );

  const quickActions = useMemo(
    () => quickActionsFor(permissions, features, planModules),
    [permissions, features, planModules]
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
          <span className="pointer-events-none absolute right-4 top-1/2 flex -translate-y-1/2 items-center gap-1.5 text-xs text-muted-foreground">
            <Loader2 className="h-3.5 w-3.5 animate-spin motion-reduce:animate-none" aria-hidden="true" />
            Searching…
          </span>
        )}
      </div>
      <CommandList>
        <CommandEmpty>
          {isError ? (
            <span className="text-destructive">
              Search is temporarily unavailable.{" "}
              <button type="button" data-compact="" className="underline" onClick={() => refetch()}>Try again</button>
            </span>
          ) : (
            emptyText
          )}
        </CommandEmpty>

        <CommandGroup heading="Navigation">
          {navItems.map((item) => {
            const Icon = item.icon;
            return (
              <CommandItem key={`${item.group}-${item.to}`} value={`${item.label} ${item.group}`} onSelect={() => go(item.to)}>
                {Icon && <Icon className="h-3.5 w-3.5" />}
                <span>{item.label}</span>
                <span className="ml-auto text-[10px] text-muted-foreground">{item.group}</span>
              </CommandItem>
            );
          })}
        </CommandGroup>

        <CommandGroup heading="Quick Actions">
          {quickActions.map((action) => (
            <CommandItem key={action.label} value={`${action.label} ${action.description}`} onSelect={() => go(action.to)}>
              <span className="flex h-6 w-6 shrink-0 items-center justify-center rounded-md bg-primary/10 text-primary-strong">
                <action.icon className="h-3.5 w-3.5" aria-hidden="true" />
              </span>
              <span className="truncate font-medium">{action.label}</span>
              <span className="ml-auto hidden truncate text-xs text-muted-foreground sm:inline">{action.description}</span>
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
                <span className="ml-auto shrink-0 text-xs font-medium text-warning-foreground dark:text-warning">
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
      <div className="flex items-center gap-4 border-t bg-muted/30 px-3 py-2 text-xs text-muted-foreground">
        <span className="inline-flex items-center gap-1.5">
          <kbd className="rounded border border-border/80 bg-background px-1.5 py-0.5 font-mono text-2xs font-medium text-foreground shadow-2xs">↑↓</kbd>
          to navigate
        </span>
        <span className="inline-flex items-center gap-1.5">
          <kbd className="rounded border border-border/80 bg-background px-1.5 py-0.5 font-mono text-2xs font-medium text-foreground shadow-2xs">↵</kbd>
          to select
        </span>
        <span className="inline-flex items-center gap-1.5">
          <kbd className="rounded border border-border/80 bg-background px-1.5 py-0.5 font-mono text-2xs font-medium text-foreground shadow-2xs">esc</kbd>
          to close
        </span>
      </div>
    </CommandDialog>
  );
}
