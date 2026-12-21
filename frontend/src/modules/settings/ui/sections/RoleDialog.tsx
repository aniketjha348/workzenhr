"use client";

// Custom role create/edit dialog — moved verbatim from `SettingsPage.tsx`.
import { useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import { PERMISSION_GROUPS, PERMISSION_CATALOG } from "@/shared/permissions/permissions";
import { cn } from "@/shared/utils/cn";
import { MutButton } from "@/components/shared/MutButton";
import { Button } from "@/components/ui/button";
import { Checkbox } from "@/components/ui/checkbox";
import {
  Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import type { RolesPayload } from "./settings-types";

export function RoleDialog({
  open,
  role,
  heldPermissions,
  onOpenChange,
}: {
  open: boolean;
  role: RolesPayload["custom"][number] | null;
  /** Permissions the current user holds; non-owners may only grant these (server-enforced ceiling). */
  heldPermissions: string[];
  onOpenChange: (open: boolean) => void;
}) {
  const qc = useQueryClient();
  const [name, setName] = useState(role?.name ?? "");
  const [description, setDescription] = useState(role?.description ?? "");
  const [selected, setSelected] = useState<Set<string>>(new Set(role?.permissions ?? []));
  const [touched, setTouched] = useState(false);
  const canGrantAll = heldPermissions.includes("*");
  const grantable = (key: string) => canGrantAll || heldPermissions.includes(key);

  const toggle = (key: string) => {
    // Non-grantable permissions may be removed (uncheck) but never added.
    if (!grantable(key) && !selected.has(key)) return;
    setTouched(true);
    setSelected((s) => {
      const next = new Set(s);
      if (next.has(key)) next.delete(key);
      else next.add(key);
      return next;
    });
  };

  const mutation = useMutation({
    mutationFn: () => {
      const body = { name: name.trim(), description: description.trim() || null, permissions: [...selected] };
      return role
        ? api.patch(`/api/v1/tenant/roles/${role.id}`, body)
        : api.post("/api/v1/tenant/roles", body);
    },
    onSuccess: async () => {
      await qc.invalidateQueries({ queryKey: ["tenant-roles"] });
      toast.success(role ? "Custom role updated." : "Custom role created.");
      onOpenChange(false);
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const valid = name.trim().length >= 2 && selected.size >= 1;

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-h-[85vh] overflow-y-auto sm:max-w-2xl">
        <DialogHeader>
          <DialogTitle>{role ? `Edit role — ${role.name}` : "New custom role"}</DialogTitle>
          <DialogDescription>Pick exactly what this role can do. All custom roles also get self-service and announcement read access.</DialogDescription>
        </DialogHeader>

        <div className="space-y-4">
          <div className="grid gap-3 sm:grid-cols-2">
            <div className="space-y-1.5">
              <Label htmlFor="custom-role-name">Role name</Label>
              <Input id="custom-role-name" value={name} onChange={(e) => { setTouched(true); setName(e.target.value); }} onBlur={() => setTouched(true)} placeholder="e.g. Payroll Viewer" aria-describedby="custom-role-validity-hint" />
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="custom-role-description">Description (optional)</Label>
              <Input id="custom-role-description" value={description} onChange={(e) => setDescription(e.target.value)} placeholder="What this role is for" />
            </div>
          </div>

          <div role="group" aria-labelledby="custom-role-permissions-label" className="space-y-3">
            <div className="flex items-center justify-between">
              <Label id="custom-role-permissions-label">Permissions ({selected.size})</Label>
              <button
                type="button"
                className="text-xs font-medium text-primary-strong hover:underline"
                onClick={() => { setTouched(true); setSelected((s) => (s.size > 0 ? new Set() : new Set(Object.keys(PERMISSION_CATALOG).filter(grantable)))); }}
              >
                {selected.size > 0 ? "Clear all" : "Select all"}
              </button>
            </div>
            {!canGrantAll && (
              <p className="text-xs text-muted-foreground">You can only grant permissions you hold yourself; permissions you don&apos;t hold are locked.</p>
            )}
            <div className="grid gap-3 md:grid-cols-2">
              {PERMISSION_GROUPS.map((group) => (
                <div key={group.group} className="space-y-1.5 rounded-lg border p-3">
                  <p className="text-xs font-semibold uppercase tracking-wide text-muted-foreground">{group.group}</p>
                  {group.permissions.map((p) => (
                    <label key={p.key} className={cn("flex items-start gap-2 text-sm", grantable(p.key) || selected.has(p.key) ? "cursor-pointer" : "cursor-not-allowed opacity-50")}>
                      <Checkbox
                        checked={selected.has(p.key)}
                        disabled={!grantable(p.key) && !selected.has(p.key)}
                        onCheckedChange={() => toggle(p.key)}
                        className="mt-0.5"
                      />
                      <span>
                        {p.label}
                        <span className="block text-xs text-muted-foreground font-mono">{p.key}</span>
                      </span>
                    </label>
                  ))}
                </div>
              ))}
            </div>
          </div>
        </div>

        <p id="custom-role-validity-hint" className={!valid && touched ? "text-xs text-danger" : "text-xs text-muted-foreground"}>
          Name needs 2+ characters · pick at least one permission
        </p>

        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)}>Cancel</Button>
          <MutButton loading={mutation.isPending} disabled={!valid} onClick={() => mutation.mutate()}>
            {role ? "Save role" : "Create role"}
          </MutButton>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
