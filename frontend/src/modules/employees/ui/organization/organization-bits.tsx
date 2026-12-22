"use client";

// Organization — shared bits (tab actions, icon actions, skeleton grid, org
// mutation hook) extracted from `OrganizationPage.tsx` (behavior-preserving
// split).

import { Pencil, Plus, Trash2 } from "lucide-react";
import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import { useSaveOrgEntity } from "@/modules/employees/services/employee-queries";
import { cn } from "@/shared/utils/cn";
import type { OrgKind } from "./organization-types";

export function TabActions({ title, canWrite, addLabel, onAdd }: { title: string; canWrite: boolean; addLabel: string; onAdd: () => void }) {
  return (
    <div className="flex items-center justify-between">
      <p className="text-sm text-muted-foreground">{title}</p>
      {canWrite && (
        <Button size="sm" onClick={onAdd}>
          <Plus className="mr-1.5 h-3.5 w-3.5" /> {addLabel}
        </Button>
      )}
    </div>
  );
}

export function EntityActions({ name, onEdit, onDelete }: { name?: string; onEdit: () => void; onDelete: () => void }) {
  return (
    <div className="flex shrink-0 gap-1">
      <IconAction label={name ? `Edit ${name}` : "Edit"} onClick={onEdit}><Pencil className="h-3.5 w-3.5" /></IconAction>
      <IconAction label={name ? `Delete ${name}` : "Delete"} destructive onClick={onDelete}><Trash2 className="h-3.5 w-3.5" /></IconAction>
    </div>
  );
}

export function IconAction({
  label, destructive, onClick, children,
}: {
  label: string;
  destructive?: boolean;
  onClick: () => void;
  children: React.ReactNode;
}) {
  return (
    <button
      type="button"
      onClick={(e) => { e.stopPropagation(); onClick(); }}
      title={label}
      aria-label={label}
      className={cn(
        "rounded-md border bg-card p-1.5 text-muted-foreground hover:bg-muted hover:text-foreground",
        destructive && "hover:text-danger"
      )}
    >
      {children}
    </button>
  );
}

export function CardSkeletonGrid() {
  return (
    <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">
      {[1, 2, 3].map((i) => (
        <Card key={i} className="p-0 shadow-xs">
          <CardContent className="space-y-3 p-5">
            <div className="h-4 w-24 animate-pulse rounded bg-muted" />
            <div className="h-3 w-full animate-pulse rounded bg-muted" />
            <div className="h-3 w-2/3 animate-pulse rounded bg-muted" />
          </CardContent>
        </Card>
      ))}
    </div>
  );
}

/** Shared create/update mutation for organization entities. */
export function useOrgMutation(kind: OrgKind, entity: { id?: string } | null, close: () => void) {
  return useSaveOrgEntity(kind, entity?.id ?? null, close);
}
