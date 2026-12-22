"use client";

import { useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Copy, Plus, Search, Shield, Trash2, Users } from "lucide-react";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import { hasPlatformRank } from "@/shared/permissions/platform-roles";
import { usePlatformSession } from "@/modules/auth/services/session-store.client";
import { PageHeader } from "@/components/shared/PageHeader";
import { EmptyState } from "@/components/shared/EmptyState";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Badge } from "@/components/ui/badge";
import { Skeleton } from "@/components/ui/skeleton";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Label } from "@/components/ui/label";

interface RoleTemplate {
  id: string;
  slug: string;
  name: string;
  description: string | null;
  roleType: string;
  permissions: string[];
  isSystem: boolean;
  isActive: boolean;
}

export default function RoleTemplatesPage() {
  const queryClient = useQueryClient();
  const canEdit = hasPlatformRank(usePlatformSession()?.user.role, "OPERATIONS");
  const [search, setSearch] = useState("");
  const [open, setOpen] = useState(false);
  const [name, setName] = useState("");
  const [roleType, setRoleType] = useState("CUSTOM");
  const [description, setDescription] = useState("");
  const [permsText, setPermsText] = useState("");

  const { data, isLoading } = useQuery({
    queryKey: ["platform", "role-templates"],
    queryFn: ({ signal }) => api.get<RoleTemplate[]>("/api/v1/platform/role-templates", signal),
  });

  const createMutation = useMutation({
    mutationFn: () =>
      api.post<RoleTemplate>("/api/v1/platform/role-templates", {
        name: name.trim(),
        roleType: roleType.trim() || "CUSTOM",
        description: description.trim() || null,
        permissions: permsText.split(",").map((s) => s.trim()).filter(Boolean),
        isActive: true,
      }),
    onSuccess: () => {
      toast.success("Role template created");
      setOpen(false);
      setName("");
      setDescription("");
      setPermsText("");
      void queryClient.invalidateQueries({ queryKey: ["platform", "role-templates"] });
    },
    onError: (e: Error) => toast.error(e.message || "Failed to create template"),
  });

  const duplicateMutation = useMutation({
    mutationFn: (id: string) => api.post(`/api/v1/platform/role-templates/${id}/duplicate`),
    onSuccess: () => {
      toast.success("Template duplicated");
      void queryClient.invalidateQueries({ queryKey: ["platform", "role-templates"] });
    },
    onError: (e: Error) => toast.error(e.message || "Failed to duplicate template"),
  });

  const deleteMutation = useMutation({
    mutationFn: (id: string) => api.del(`/api/v1/platform/role-templates/${id}`),
    onSuccess: () => {
      toast.success("Role template deleted");
      void queryClient.invalidateQueries({ queryKey: ["platform", "role-templates"] });
    },
    onError: (e: Error) => toast.error(e.message || "Failed to delete template"),
  });

  const filtered = useMemo(() => {
    const q = search.trim().toLowerCase();
    return (data ?? []).filter(
      (t) =>
        !q ||
        t.name.toLowerCase().includes(q) ||
        t.slug.toLowerCase().includes(q) ||
        t.roleType.toLowerCase().includes(q) ||
        (t.description ?? "").toLowerCase().includes(q),
    );
  }, [data, search]);

  return (
    <>
      <PageHeader
        icon={Shield}
        title="Role Templates"
        description="Standard RBAC role blueprints available across all workspaces."
        actions={
          canEdit ? (
            <Button size="sm" onClick={() => setOpen(true)}>
              <Plus className="mr-1 h-3.5 w-3.5" /> New template
            </Button>
          ) : undefined
        }
      />

      <div className="rounded-lg border border-border bg-card p-2 shadow-xs">
        <div className="relative">
          <Search className="pointer-events-none absolute left-2.5 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-muted-foreground" />
          <Input value={search} onChange={(e) => setSearch(e.target.value)} placeholder="Search role templates…" className="pl-8" />
        </div>
      </div>

      {isLoading ? (
        <div className="grid grid-cols-1 gap-2.5 sm:grid-cols-2 lg:grid-cols-3">
          {Array.from({ length: 5 }).map((_, i) => <Skeleton key={i} className="h-32 rounded-lg" />)}
        </div>
      ) : filtered.length === 0 ? (
        <EmptyState icon={Users} title="No role templates found" description="Create or adjust your search filter." />
      ) : (
        <div className="grid grid-cols-1 gap-2.5 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4">
          {filtered.map((t) => (
            <div key={t.id} className="flex flex-col rounded-lg border border-border bg-card p-3 shadow-xs transition-all hover:border-primary/35">
              <div className="flex items-start justify-between gap-2">
                <div className="flex h-7 w-7 items-center justify-center rounded-lg bg-primary/10 text-primary">
                  <Users className="h-3.5 w-3.5" />
                </div>
                <div className="flex items-center gap-1">
                  {t.isSystem && <Badge variant="warning">System</Badge>}
                  <Badge variant="info">{t.roleType}</Badge>
                </div>
              </div>
              <h3 className="mt-2 truncate text-xs font-semibold text-foreground">{t.name}</h3>
              <p className="mt-0.5 line-clamp-2 text-[11px] text-muted-foreground">{t.description || "No description"}</p>
              <div className="mt-2 flex items-center gap-1.5 text-[10px] text-muted-foreground">
                <Shield className="h-3 w-3" /> {t.permissions.length} permissions
              </div>
              <div className="mt-auto flex items-center justify-end gap-1 border-t border-border/60 pt-2">
                {canEdit && (
                  <>
                    <Button variant="ghost" size="sm" onClick={() => duplicateMutation.mutate(t.id)} className="h-6 px-1.5 text-[10px]">
                      <Copy className="mr-1 h-2.5 w-2.5" /> Duplicate
                    </Button>
                    {!t.isSystem && (
                      <Button variant="ghost" size="icon" onClick={() => deleteMutation.mutate(t.id)} className="h-6 w-6 text-danger hover:bg-danger/10">
                        <Trash2 className="h-3 w-3" />
                      </Button>
                    )}
                  </>
                )}
              </div>
            </div>
          ))}
        </div>
      )}

      <Dialog open={open} onOpenChange={setOpen}>
        <DialogContent className="sm:max-w-md">
          <DialogHeader>
            <DialogTitle className="text-sm">New role template</DialogTitle>
            <DialogDescription className="text-xs">Define a reusable permission set for tenant roles.</DialogDescription>
          </DialogHeader>
          <div className="space-y-2.5">
            <div className="space-y-1">
              <Label htmlFor="rt-name" className="text-[11px]">Name</Label>
              <Input id="rt-name" value={name} onChange={(e) => setName(e.target.value)} placeholder="Finance Reviewer" />
            </div>
            <div className="space-y-1">
              <Label htmlFor="rt-type" className="text-[11px]">Role type</Label>
              <Input id="rt-type" value={roleType} onChange={(e) => setRoleType(e.target.value)} placeholder="MANAGER" />
            </div>
            <div className="space-y-1">
              <Label htmlFor="rt-perms" className="text-[11px]">Permissions (comma-separated)</Label>
              <Input id="rt-perms" value={permsText} onChange={(e) => setPermsText(e.target.value)} placeholder="payroll:read,reports:read" />
            </div>
            <div className="space-y-1">
              <Label htmlFor="rt-desc" className="text-[11px]">Description</Label>
              <Input id="rt-desc" value={description} onChange={(e) => setDescription(e.target.value)} placeholder="Read-only finance access…" />
            </div>
          </div>
          <DialogFooter>
            <Button variant="outline" size="sm" onClick={() => setOpen(false)}>Cancel</Button>
            <Button size="sm" disabled={!name.trim()} loading={createMutation.isPending} onClick={() => createMutation.mutate()}>Create</Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>
    </>
  );
}
