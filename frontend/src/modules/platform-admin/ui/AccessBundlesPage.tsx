"use client";

import { useMemo, useState, type FormEvent } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Boxes, LayoutGrid, LayoutList, Package, Pencil, Plus, Search, Trash2 } from "lucide-react";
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
import { cn } from "@/shared/utils/cn";

interface AccessBundle {
  id: string;
  slug: string;
  name: string;
  description: string | null;
  category: string;
  modules: string[];
  isActive: boolean;
}

export default function AccessBundlesPage() {
  const queryClient = useQueryClient();
  const canEdit = hasPlatformRank(usePlatformSession()?.user.role, "OPERATIONS");
  const [search, setSearch] = useState("");
  const [viewMode, setViewMode] = useState<"grid" | "list">("grid");
  const [open, setOpen] = useState(false);
  const [editing, setEditing] = useState<AccessBundle | null>(null);
  const [name, setName] = useState("");
  const [category, setCategory] = useState("core");
  const [description, setDescription] = useState("");
  const [modulesText, setModulesText] = useState("");
  const [formError, setFormError] = useState<string | null>(null);
  const [deleteTarget, setDeleteTarget] = useState<AccessBundle | null>(null);

  const { data, isLoading, isError, error, refetch } = useQuery({
    queryKey: ["platform", "access-bundles"],
    queryFn: ({ signal }) => api.get<AccessBundle[]>("/api/v1/platform/access-bundles", signal),
  });

  const resetForm = () => {
    setEditing(null);
    setName("");
    setCategory("core");
    setDescription("");
    setModulesText("");
    setFormError(null);
  };

  const openCreate = () => {
    resetForm();
    setOpen(true);
  };

  const openEdit = (b: AccessBundle) => {
    setEditing(b);
    setName(b.name);
    setCategory(b.category);
    setDescription(b.description ?? "");
    setModulesText(b.modules.join(", "));
    setFormError(null);
    setOpen(true);
  };

  const closeDialog = () => {
    setOpen(false);
    resetForm();
  };

  const createMutation = useMutation({
    mutationFn: () => {
      const payload = {
        name: name.trim(),
        category: category.trim() || "core",
        description: description.trim() || null,
        modules: modulesText.split(",").map((s) => s.trim()).filter(Boolean),
        isActive: editing ? editing.isActive : true,
      };
      return editing
        ? api.put<AccessBundle>(`/api/v1/platform/access-bundles/${editing.id}`, payload)
        : api.post<AccessBundle>("/api/v1/platform/access-bundles", payload);
    },
    onSuccess: () => {
      toast.success(editing ? "Access bundle updated" : "Access bundle created");
      closeDialog();
      void queryClient.invalidateQueries({ queryKey: ["platform", "access-bundles"] });
    },
    onError: (e: Error) => toast.error(e.message || (editing ? "Failed to update bundle" : "Failed to create bundle")),
  });

  const deleteMutation = useMutation({
    mutationFn: (id: string) => api.del(`/api/v1/platform/access-bundles/${id}`),
    onSuccess: () => {
      setDeleteTarget(null);
      toast.success("Access bundle deleted");
      void queryClient.invalidateQueries({ queryKey: ["platform", "access-bundles"] });
    },
    onError: (e: Error) => toast.error(e.message || "Failed to delete bundle"),
  });

  const filtered = useMemo(() => {
    const q = search.trim().toLowerCase();
    return (data ?? []).filter(
      (b) =>
        !q ||
        b.name.toLowerCase().includes(q) ||
        b.slug.toLowerCase().includes(q) ||
        b.category.toLowerCase().includes(q) ||
        (b.description ?? "").toLowerCase().includes(q),
    );
  }, [data, search]);

  const onSubmit = (e: FormEvent) => {
    e.preventDefault();
    if (!canEdit) return;
    if (!name.trim()) {
      setFormError("Bundle name is required.");
      return;
    }
    const mods = modulesText.split(",").map((s) => s.trim()).filter(Boolean);
    if (mods.some((m) => !/^[a-z0-9_-]+$/i.test(m))) {
      setFormError("Modules must be comma-separated keys (letters, numbers, - or _).");
      return;
    }
    setFormError(null);
    createMutation.mutate();
  };

  return (
    <>
      <PageHeader
        icon={Boxes}
        title="Access Bundles"
        description="Reusable module packages used across plans and tenant provisioning."
        actions={
          canEdit ? (
            <Button size="sm" onClick={openCreate}>
              <Plus className="mr-1 h-3.5 w-3.5" aria-hidden="true" /> New bundle
            </Button>
          ) : undefined
        }
      />

      <div className="flex flex-wrap items-center gap-3 rounded-lg border border-border bg-card p-3 shadow-xs">
        <div className="relative min-w-48 flex-1">
          <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-muted-foreground" aria-hidden="true" />
          <Input
            aria-label="Search access bundles"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            placeholder="Search bundles…"
            className="h-10 bg-muted/40 pl-8"
          />
        </div>
        <div className="inline-flex h-10 items-center rounded-lg border border-border bg-muted/40 p-0.5" role="group" aria-label="View mode">
          <button
            type="button"
            data-compact=""
            aria-label="Grid view"
            title="Grid view"
            aria-pressed={viewMode === "grid"}
            onClick={() => setViewMode("grid")}
            className={cn(
              "inline-flex h-full items-center rounded-md px-2 outline-none focus-visible:ring-2 focus-visible:ring-ring",
              viewMode === "grid" ? "bg-card text-foreground shadow-xs" : "text-muted-foreground hover:text-foreground",
            )}
          >
            <LayoutGrid className="h-4 w-4" aria-hidden="true" />
          </button>
          <button
            type="button"
            data-compact=""
            aria-label="List view"
            title="List view"
            aria-pressed={viewMode === "list"}
            onClick={() => setViewMode("list")}
            className={cn(
              "inline-flex h-full items-center rounded-md px-2 outline-none focus-visible:ring-2 focus-visible:ring-ring",
              viewMode === "list" ? "bg-card text-foreground shadow-xs" : "text-muted-foreground hover:text-foreground",
            )}
          >
            <LayoutList className="h-4 w-4" aria-hidden="true" />
          </button>
        </div>
      </div>

      {isLoading ? (
        <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-3">
          {Array.from({ length: 4 }).map((_, i) => <Skeleton key={i} className="h-36 rounded-lg" />)}
        </div>
      ) : isError ? (
        <InlineErrorMessage message={(error as Error).message || "Failed to load access bundles."} error={error} onRetry={() => void refetch()} />
      ) : filtered.length === 0 ? (
        <EmptyState
          icon={Boxes}
          title={search.trim() ? "No matching bundles" : "No access bundles yet"}
          description={search.trim() ? "Try clearing your search query." : "Create a module bundle to standardize tenant access."}
          action={
            search.trim() ? (
              <Button variant="outline" size="sm" onClick={() => setSearch("")}>Clear search</Button>
            ) : canEdit ? (
              <Button size="sm" onClick={openCreate}>
                <Plus className="mr-1 h-3.5 w-3.5" aria-hidden="true" /> New bundle
              </Button>
            ) : undefined
          }
        />
      ) : viewMode === "grid" ? (
        <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4">
          {filtered.map((b) => (
            <div key={b.id} className="flex flex-col rounded-lg border border-border bg-card p-4 shadow-xs transition-[border-color,box-shadow,transform] hover:border-primary/35 hover:shadow-pop">
              <div className="flex items-start justify-between gap-2">
                <div className="flex h-8 w-8 items-center justify-center rounded-lg bg-primary/10 text-primary-strong">
                  <Boxes className="h-4 w-4" aria-hidden="true" />
                </div>
                <div className="flex items-center gap-1">
                  <Badge variant="outline">{b.category}</Badge>
                  <Badge variant={b.isActive ? "success" : "neutral"}>{b.isActive ? "Active" : "Off"}</Badge>
                </div>
              </div>
              <h2 className="mt-2.5 truncate text-sm font-semibold text-foreground">{b.name}</h2>
              <p className="mt-1 line-clamp-2 text-xs text-muted-foreground">{b.description || "No description"}</p>
              <div className="mt-2.5 flex flex-wrap gap-1">
                {b.modules.slice(0, 5).map((m) => (
                  <Badge key={m} variant="secondary" className="font-mono text-2xs">{m}</Badge>
                ))}
                {b.modules.length > 5 && <Badge variant="outline">+{b.modules.length - 5}</Badge>}
              </div>
              <div className="mt-auto flex items-center justify-between border-t border-border/60 pt-2.5 text-2xs text-muted-foreground">
                <span className="flex items-center gap-1"><Package className="h-3.5 w-3.5" aria-hidden="true" /> {b.modules.length} modules</span>
                {canEdit && (
                  <div className="flex items-center gap-0.5">
                    <Button
                      variant="ghost"
                      size="sm"
                      aria-label={`Edit bundle ${b.name}`}
                      onClick={() => openEdit(b)}
                    >
                      <Pencil className="h-3.5 w-3.5" aria-hidden="true" /> Edit
                    </Button>
                    <Button
                      variant="ghost"
                      size="icon"
                      aria-label={`Delete bundle ${b.name}`}
                      disabled={deleteMutation.isPending && deleteTarget?.id === b.id}
                      onClick={() => setDeleteTarget(b)}
                      className="text-danger hover:bg-danger/10 hover:text-danger"
                    >
                      <Trash2 className="h-3.5 w-3.5" aria-hidden="true" />
                    </Button>
                  </div>
                )}
              </div>
            </div>
          ))}
        </div>
      ) : (
        <div className="divide-y divide-border rounded-lg border border-border bg-card shadow-xs">
          {filtered.map((b) => (
            <div key={b.id} className="flex items-center justify-between gap-2 px-4 py-2.5 text-xs">
              <div className="min-w-0">
                <p className="truncate font-semibold text-foreground">{b.name}</p>
                <p className="truncate text-2xs text-muted-foreground">{b.modules.join(", ") || "No modules"}</p>
              </div>
              <div className="flex shrink-0 items-center gap-1.5">
                <Badge variant="outline">{b.category}</Badge>
                <Badge variant={b.isActive ? "success" : "neutral"}>{b.isActive ? "Active" : "Off"}</Badge>
                {canEdit && (
                  <>
                    <Button
                      variant="ghost"
                      size="sm"
                      aria-label={`Edit bundle ${b.name}`}
                      onClick={() => openEdit(b)}
                    >
                      <Pencil className="h-3.5 w-3.5" aria-hidden="true" /> Edit
                    </Button>
                    <Button
                      variant="ghost"
                      size="icon"
                      aria-label={`Delete bundle ${b.name}`}
                      disabled={deleteMutation.isPending && deleteTarget?.id === b.id}
                      onClick={() => setDeleteTarget(b)}
                      className="text-danger hover:bg-danger/10 hover:text-danger"
                    >
                      <Trash2 className="h-3.5 w-3.5" aria-hidden="true" />
                    </Button>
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
            <DialogTitle className="text-sm">{editing ? "Edit access bundle" : "New access bundle"}</DialogTitle>
            <DialogDescription className="text-xs">
              {editing
                ? `Update "${editing.name}" — changes apply to future assignments.`
                : "Group workspace modules into a reusable bundle."}
            </DialogDescription>
          </DialogHeader>
          <form onSubmit={onSubmit} noValidate className="space-y-3">
            <div className="space-y-1">
              <Label htmlFor="ab-name" className="text-xs">Name</Label>
              <Input id="ab-name" maxLength={120} required value={name} onChange={(e) => setName(e.target.value)} placeholder="Enterprise HR Suite" />
            </div>
            <div className="space-y-1">
              <Label htmlFor="ab-cat" className="text-xs">Category</Label>
              <Input id="ab-cat" maxLength={64} value={category} onChange={(e) => setCategory(e.target.value)} placeholder="core" />
            </div>
            <div className="space-y-1">
              <Label htmlFor="ab-mods" className="text-xs">Modules (comma-separated)</Label>
              <Input id="ab-mods" value={modulesText} onChange={(e) => setModulesText(e.target.value)} placeholder="employees,attendance,leave,payroll" />
            </div>
            <div className="space-y-1">
              <Label htmlFor="ab-desc" className="text-xs">Description</Label>
              <Input id="ab-desc" maxLength={512} value={description} onChange={(e) => setDescription(e.target.value)} placeholder="Included capabilities…" />
            </div>
            {formError && <p role="alert" className="text-xs text-danger">{formError}</p>}
            <DialogFooter>
              <Button type="button" variant="outline" size="sm" onClick={closeDialog}>Cancel</Button>
              <Button type="submit" size="sm" loading={createMutation.isPending} disabled={!canEdit}>
                {editing ? "Save changes" : "Create"}
              </Button>
            </DialogFooter>
          </form>
        </DialogContent>
      </Dialog>

      <ConfirmDialog
        open={Boolean(deleteTarget)}
        onOpenChange={(next) => { if (!next) setDeleteTarget(null); }}
        title="Delete access bundle?"
        description={`Bundle "${deleteTarget?.name ?? ""}" will be removed permanently.`}
        confirmLabel="Delete bundle"
        destructive
        onConfirm={async () => {
          if (deleteTarget) await deleteMutation.mutateAsync(deleteTarget.id);
        }}
      />
    </>
  );
}
