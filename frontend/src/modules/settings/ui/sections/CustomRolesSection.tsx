"use client";

// Custom roles cards (Roles tab) — extracted verbatim from `RolesTab` in
// `SettingsPage.tsx`.
import { Pencil, Plus, ShieldCheck, Trash2 } from "lucide-react";
import { EmptyState } from "@/components/shared/EmptyState";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import type { RolesPayload } from "./settings-types";

export function CustomRolesSection({
  custom,
  onNewRole,
  onEditRole,
  onDeleteRole,
}: {
  custom: RolesPayload["custom"];
  onNewRole: () => void;
  onEditRole: (role: RolesPayload["custom"][number]) => void;
  onDeleteRole: (role: RolesPayload["custom"][number]) => void;
}) {
  return (
    <section className="space-y-3">
      <div className="flex items-center justify-between">
        <h2 className="text-sm font-semibold">Custom roles</h2>
        <Button onClick={onNewRole}>
          <Plus className="mr-1.5 h-4 w-4" /> New role
        </Button>
      </div>
      {custom.length === 0 ? (
        <EmptyState
          icon={ShieldCheck}
          title="No custom roles"
          description="Create a role with a tailored permission set for contractors or auditors."
          action={<Button variant="outline" onClick={onNewRole}><Plus className="mr-1.5 h-4 w-4" /> New role</Button>}
        />
      ) : (
        <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">
          {custom.map((r) => (
            <Card key={r.id} className="p-0 shadow-xs">
              <CardContent className="space-y-3 p-4">
                <div className="flex items-start justify-between gap-2">
                  <div className="min-w-0">
                    <p className="truncate font-semibold">{r.name}</p>
                    <p className="mt-0.5 line-clamp-2 text-xs text-muted-foreground">{r.description ?? "No description"}</p>
                  </div>
                  <Badge variant="secondary">{r.permissions.length} perms</Badge>
                </div>
                <div className="flex items-center justify-end gap-1 border-t pt-2">
                  <Button variant="ghost" size="icon" className="h-8 w-8" onClick={() => onEditRole(r)} aria-label="Edit role">
                    <Pencil className="h-3.5 w-3.5" />
                  </Button>
                  <Button
                    variant="ghost"
                    size="icon"
                    className="h-8 w-8 text-muted-foreground hover:text-danger"
                    onClick={() => onDeleteRole(r)}
                    aria-label="Delete role"
                  >
                    <Trash2 className="h-4 w-4" />
                  </Button>
                </div>
              </CardContent>
            </Card>
          ))}
        </div>
      )}
    </section>
  );
}
