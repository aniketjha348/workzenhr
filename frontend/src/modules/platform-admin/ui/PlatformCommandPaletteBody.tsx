"use client";

import { useDeferredValue, useMemo, useState } from "react";
import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { Building2, Plus } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { navigate } from "@/components/layout/router.client";
import { hasPlatformRank } from "@/shared/permissions/permissions";
import { usePlatformSession } from "@/modules/auth/services/session-store.client";
import {
  CommandDialog,
  CommandEmpty,
  CommandGroup,
  CommandInput,
  CommandItem,
  CommandList,
} from "@/components/ui/command";
import { PLATFORM_NAV } from "@/modules/platform-admin/services/navigation";
import { usePlatformCommandPaletteStore } from "@/modules/platform-admin/services/command-palette-store.client";
import type { ListResponse } from "@/shared/types/common.types";
import type { TenantDTO } from "@/modules/platform-admin/types";

export function PlatformCommandPaletteBody() {
  const open = usePlatformCommandPaletteStore((s) => s.open);
  const setOpen = usePlatformCommandPaletteStore((s) => s.setOpen);
  const session = usePlatformSession();
  const role = session?.user.role;
  const [search, setSearch] = useState("");
  const deferredQ = useDeferredValue(search.trim());

  const canQuery = open && deferredQ.length >= 2;
  const { data, isFetching, isError, refetch } = useQuery({
    queryKey: ["platform", "command-search", deferredQ],
    queryFn: ({ signal }) => {
      const params = new URLSearchParams({ search: deferredQ, page: "1", pageSize: "6" });
      return api.get<ListResponse<TenantDTO>>(`/api/v1/platform/tenants?${params.toString()}`, signal);
    },
    enabled: canQuery,
    placeholderData: keepPreviousData,
    staleTime: 15_000,
  });

  const navItems = useMemo(
    () =>
      PLATFORM_NAV.flatMap((g) =>
        g.items
          .filter((item) => hasPlatformRank(role, item.minRole))
          .map((item) => ({ ...item, group: g.group })),
      ),
    [role],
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
      ? "Type at least 2 characters to search organizations."
      : searching
        ? "Searching…"
        : `No results found for "${q}".`;

  const tenants = data?.rows ?? [];

  return (
    <CommandDialog
      open={open}
      onOpenChange={(next) => (next ? setOpen(true) : close())}
      title="Platform command palette"
      description="Jump to a platform view, search organizations, or provision a workspace."
      className="sm:max-w-xl"
      showCloseButton={false}
    >
      <div className="relative">
        <CommandInput
          value={search}
          onValueChange={setSearch}
          placeholder="Search views or organizations…"
          aria-label="Search platform"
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
              Organization search is temporarily unavailable.{" "}
              <button type="button" data-compact="" className="underline" onClick={() => void refetch()}>
                Try again
              </button>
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
          <CommandItem value="New organization provision tenant" onSelect={() => go("/admin/tenants?action=new")}>
            <Plus className="h-4 w-4" />
            <span>New organization</span>
          </CommandItem>
        </CommandGroup>

        <CommandGroup heading="Organizations">
          {tenants.map((t) => (
            <CommandItem
              key={t.id}
              value={`${t.name} ${t.slug} ${t.ownerEmail} ${q}`}
              onSelect={() => go(`/admin/tenants/${t.id}`)}
            >
              <Building2 className="h-4 w-4" />
              <span className="truncate">{t.name}</span>
              <span className="ml-auto flex shrink-0 items-center gap-2 text-xs text-muted-foreground">
                {t.planName && <span className="hidden sm:inline">{t.planName}</span>}
                <span className="rounded border bg-muted px-1 py-0.5 font-mono text-xs">{t.slug}</span>
              </span>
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
