"use client";

import { useMemo, useState, type FormEvent } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Copy, Pencil, Plus, Search, Shield, Trash2, Users } from "lucide-react";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import { hasPlatformRank } from "@/shared/permissions/platform-roles";
import { usePlatformSession } from "@/modules/auth/services/session-store.client";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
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
  const [editing, setEditing] = useState<RoleTemplate | null>(null);
  const [name, setName] = useState("");
  const [roleType, setRoleType] = useState("CUSTOM");
  const [description, setDescription] = useState("");
  const [permsText, setPermsText] = useState("");
  const [formError, setFormError] = useState<string | null>(null);
  const [deleteTarget, setDeleteTarget] = useState<RoleTemplate | null>(null);
  const [duplicatingId, setDuplicatingId] = useState<string | null>(null);

  const { data, isLoading, isError, error, refetch } = useQuery({
    queryKey: ["platform", "role-templates"],
    queryFn: ({ signal }) => api.get<RoleTemplate[]>("/api/v1/platform/role-templates", signal),
  });

  const resetForm = () => {
    setEditing(null);
    setName("");
    setRoleType("CUSTOM");
    setDescription("");
    setPermsText("");
    setFormError(null);
  };

  const openCreate = () => {
    resetForm();
    setOpen(true);
  };

  const openEdit = (t: RoleTemplate) => {
    setEditing(t);
    setName(t.name);
    setRoleType(t.roleType);
    setDescription(t.description ?? "");
    setPermsText(t.permissions.join(", "));
    setFormError(null);
    setOpen(true);
  };

  const closeDialog = () => {
    setOpen(false);
    resetForm();
  };

  const saveMutation = useMutation({
    mutationFn: () => {
      const payload = {
        name: name.trim(),
        roleType: roleType.trim() || "CUSTOM",
        description: description.trim() || null,
        permissions: permsText.split(",").map((s) => s.trim()).filter(Boolean),
        isActive: editing ? editing.isActive : true,
      };
      return editing
        ? api.put<RoleTemplate>(`/api/v1/platform/role-templates/${editing.id}`, payload)
        : api.post<RoleTemplate>("/api/v1/platform/role-templates", payload);
    },
    onSuccess: () => {
      toast.success(editing ? "Role template updated" : "Role template created");
      closeDialog();
      void queryClient.invalidateQueries({ queryKey: ["platform", "role-templates"] });
    },
    onError: (e: Error) => toast.error(e.message || (editing ? "Failed to update template" : "Failed to create template")),
  });

  const duplicateMutation = useMutation({
    mutationFn: (id: string) => api.post(`/api/v1/platform/role-templates/${id}/duplicate`),
    onMutate: (id) => setDuplicatingId(id),
    onSettled: () => setDuplicatingId(null),
    onSuccess: () => {
      toast.success("Template duplicated");
      void queryClient.invalidateQueries({ queryKey: ["platform", "role-templates"] });
    },
    onError: (e: Error) => toast.error(e.message || "Failed to duplicate template"),
  });

  const deleteMutation = useMutation({
    mutationFn: (id: string) => api.del(`/api/v1/platform/role-templates/${id}`),
    onSuccess: () => {
      setDeleteTarget(null);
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

  const onSubmit = (e: FormEvent) => {
    e.preventDefault();
    if (!canEdit) return;
    if (!name.trim()) {
      setFormError("Template name is required.");
      return;
    }
    const perms = permsText.split(",").map((s) => s.trim()).filter(Boolean);
    if (perms.some((p) => !/^[a-z0-9_:*.-]+$/i.test(p))) {
      setFormError("Permissions must be comma-separated keys like payroll:read.");
      return;
    }
    setFormError(null);
    saveMutation.mutate();
  };

  return (
    <>
      <PageHeader
        icon={Shield}
        title="Role Templates"
        description="Standard RBAC role blueprints available across all workspaces."
        actions={
          canEdit ? (
            <Button size="sm" onClick={openCreate}>
              <Plus className="mr-1 h-3.5 w-3.5" aria-hidden="true" /> New template
            </Button>
          ) : undefined
        }
      />

      <div className="rounded-lg border border-border bg-card p-3 shadow-xs">
        <div className="relative">
          <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-muted-foreground" aria-hidden="true" />
          <Input
            aria-label="Search role templates"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            placeholder="Search role templates…"
            className="h-10 bg-muted/40 pl-8"
          />
        </div>
      </div>

      {isLoading ? (
        <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-3">
          {Array.from({ length: 5 }).map((_, i) => <Skeleton key={i} className="h-36 rounded-lg" />)}
        </div>
      ) : isError ? (
        <InlineErrorMessage message={(error as Error).message || "Failed to load role templates."} error={error} onRetry={() => void refetch()} />
      ) : filtered.length === 0 ? (
        <EmptyState
          icon={Users}
          title={search.trim() ? "No matching templates" : "No role templates yet"}
          description={search.trim() ? "Try adjusting your search query." : "Create a role blueprint to get started."}
          action={
            search.trim() ? (
              <Button variant="outline" size="sm" onClick={() => setSearch("")}>Clear search</Button>
            ) : canEdit ? (
              <Button size="sm" onClick={openCreate}>
                <Plus className="mr-1 h-3.5 w-3.5" aria-hidden="true" /> New template
              </Button>
            ) : undefined
          }
        />
      ) : (
        <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4">
          {filtered.map((t) => (
            <div key={t.id} className="flex flex-col rounded-lg border border-border bg-card p-4 shadow-xs transition-[border-color,box-shadow,transform] hover:border-primary/35 hover:shadow-pop">
              <div className="flex items-start justify-between gap-2">
                <div className="flex h-8 w-8 items-center justify-center rounded-lg bg-primary/10 text-primary-strong">
                  <Users className="h-4 w-4" aria-hidden="true" />
                </div>
                <div className="flex items-center gap-1">
                  {t.isSystem && <Badge variant="warning">System</Badge>}
                  <Badge variant="info">{t.roleType}</Badge>
                </div>
              </div>
              <h2 className="mt-2.5 truncate text-sm font-semibold text-foreground">{t.name}</h2>
              <p className="mt-1 line-clamp-2 text-xs text-muted-foreground">{t.description || "No description"}</p>
              <div className="mt-2.5 flex items-center gap-1.5 text-2xs text-muted-foreground">
                <Shield className="h-3.5 w-3.5" aria-hidden="true" /> {t.permissions.length} permissions
              </div>
              <div className="mt-auto flex items-center justify-end gap-1 border-t border-border/60 pt-2.5">
                {canEdit && (
                  <>
                    <Button
                      variant="ghost"
                      size="sm"
                      aria-label={`Edit role template ${t.name}`}
                      disabled={duplicatingId === t.id || (deleteMutation.isPending && deleteTarget?.id === t.id)}
                      onClick={() => openEdit(t)}
                    >
                      <Pencil className="h-3 w-3" aria-hidden="true" /> Edit
                    </Button>
                    <Button
                      variant="ghost"
                      size="sm"
                      disabled={duplicatingId === t.id || (deleteMutation.isPending && deleteTarget?.id === t.id)}
                      loading={duplicatingId === t.id}
                      onClick={() => duplicateMutation.mutate(t.id)}
                    >
                      <Copy className="h-3 w-3" aria-hidden="true" /> Duplicate
                    </Button>
                    {!t.isSystem && (
                      <Button
                        variant="ghost"
                        size="icon"
                        aria-label={`Delete role template ${t.name}`}
                        disabled={duplicatingId === t.id || (deleteMutation.isPending && deleteTarget?.id === t.id)}
                        onClick={() => setDeleteTarget(t)}
                        className="h-8 w-8 text-danger hover:bg-danger/10 hover:text-danger"
                      >
                        <Trash2 className="h-3.5 w-3.5" aria-hidden="true" />
                      </Button>
                    )}
                  </>
                )}
              </div>
            </div>
          ))}
        </div>
      )}

      <Dialog open={open} onOpenChange={(next) => (next ? setOpen(true) : closeDialog())}>
        <DialogContent className="sm:max-w-md">
          <DialogHeader>
            <DialogTitle className="text-sm">{editing ? "Edit role template" : "New role template"}</DialogTitle>
            <DialogDescription className="text-xs">
              {editing
                ? `Update "${editing.name}" — changes apply to tenants using this blueprint.`
                : "Define a reusable permission set for tenant roles."}
            </DialogDescription>
          </DialogHeader>
          <form onSubmit={onSubmit} noValidate className="space-y-3">
            <div className="space-y-1">
              <Label htmlFor="rt-name" className="text-xs">Name</Label>
              <Input id="rt-name" maxLength={120} required value={name} onChange={(e) => setName(e.target.value)} placeholder="Finance Reviewer" />
            </div>
            <div className="space-y-1">
              <Label htmlFor="rt-type" className="text-xs">Role type</Label>
              <select
                id="rt-type"
                value={roleType}
                onChange={(e) => setRoleType(e.target.value)}
                className="h-9 w-full rounded-lg border border-border bg-card px-2.5 text-compact outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
              >
                {!["CUSTOM", "ADMIN", "MANAGER", "SPECIALIST", "MEMBER"].includes(roleType) && (
                  <option value={roleType}>{roleType}</option>
                )}
                <option value="CUSTOM">CUSTOM</option>
                <option value="ADMIN">ADMIN</option>
                <option value="MANAGER">MANAGER</option>
                <option value="SPECIALIST">SPECIALIST</option>
                <option value="MEMBER">MEMBER</option>
              </select>
            </div>
            <div className="space-y-1">
              <Label htmlFor="rt-perms" className="text-xs">Permissions (comma-separated)</Label>
              <Input id="rt-perms" value={permsText} onChange={(e) => setPermsText(e.target.value)} placeholder="payroll:read,reports:read" />
            </div>
            <div className="space-y-1">
              <Label htmlFor="rt-desc" className="text-xs">Description</Label>
              <Input id="rt-desc" maxLength={512} value={description} onChange={(e) => setDescription(e.target.value)} placeholder="Read-only finance access…" />
            </div>
            {formError && <p role="alert" className="text-xs text-danger">{formError}</p>}
            <DialogFooter>
              <Button type="button" variant="outline" size="sm" onClick={closeDialog}>Cancel</Button>
              <Button type="submit" size="sm" loading={saveMutation.isPending} disabled={!canEdit}>
                {editing ? "Save changes" : "Create"}
              </Button>
            </DialogFooter>
          </form>
        </DialogContent>
      </Dialog>

      <ConfirmDialog
        open={Boolean(deleteTarget)}
        onOpenChange={(next) => { if (!next) setDeleteTarget(null); }}
        title="Delete role template?"
        description={`Template "${deleteTarget?.name ?? ""}" will be removed permanently.`}
        confirmLabel="Delete template"
        destructive
        onConfirm={async () => {
          if (deleteTarget) await deleteMutation.mutateAsync(deleteTarget.id);
        }}
      />
    </>
  );
}
