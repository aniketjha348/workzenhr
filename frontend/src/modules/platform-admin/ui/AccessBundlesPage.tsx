"use client";

import { useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Boxes, LayoutGrid, LayoutList, Package, Plus, Search, Trash2 } from "lucide-react";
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
  const [name, setName] = useState("");
  const [category, setCategory] = useState("core");
  const [description, setDescription] = useState("");
  const [modulesText, setModulesText] = useState("");

  const { data, isLoading } = useQuery({
    queryKey: ["platform", "access-bundles"],
    queryFn: ({ signal }) => api.get<AccessBundle[]>("/api/v1/platform/access-bundles", signal),
  });

  const createMutation = useMutation({
    mutationFn: () =>
      api.post<AccessBundle>("/api/v1/platform/access-bundles", {
        name: name.trim(),
        category: category.trim() || "core",
        description: description.trim() || null,
        modules: modulesText.split(",").map((s) => s.trim()).filter(Boolean),
        isActive: true,
      }),
    onSuccess: () => {
      toast.success("Access bundle created");
      setOpen(false);
      setName("");
      setDescription("");
      setModulesText("");
      void queryClient.invalidateQueries({ queryKey: ["platform", "access-bundles"] });
    },
    onError: (e: Error) => toast.error(e.message || "Failed to create bundle"),
  });

  const deleteMutation = useMutation({
    mutationFn: (id: string) => api.del(`/api/v1/platform/access-bundles/${id}`),
    onSuccess: () => {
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

  return (
    <>
      <PageHeader
        icon={Boxes}
        title="Access Bundles"
        description="Reusable module packages used across plans and tenant provisioning."
        actions={
          canEdit ? (
            <Button size="sm" onClick={() => setOpen(true)}>
              <Plus className="mr-1 h-3.5 w-3.5" /> New bundle
            </Button>
          ) : undefined
        }
      />

      <div className="flex flex-wrap items-center gap-2 rounded-lg border border-border bg-card p-2 shadow-xs">
        <div className="relative min-w-48 flex-1">
          <Search className="pointer-events-none absolute left-2.5 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-muted-foreground" />
          <Input value={search} onChange={(e) => setSearch(e.target.value)} placeholder="Search bundles…" className="pl-8" />
        </div>
        <div className="inline-flex h-8 items-center rounded-lg border border-border bg-muted/40 p-0.5">
          <button
            type="button"
            onClick={() => setViewMode("grid")}
            aria-pressed={viewMode === "grid"}
            className={cn("inline-flex h-full items-center rounded-md px-2", viewMode === "grid" ? "bg-card shadow-xs" : "text-muted-foreground")}
          >
            <LayoutGrid className="h-3.5 w-3.5" />
          </button>
          <button
            type="button"
            onClick={() => setViewMode("list")}
            aria-pressed={viewMode === "list"}
            className={cn("inline-flex h-full items-center rounded-md px-2", viewMode === "list" ? "bg-card shadow-xs" : "text-muted-foreground")}
          >
            <LayoutList className="h-3.5 w-3.5" />
          </button>
        </div>
      </div>

      {isLoading ? (
        <div className="grid grid-cols-1 gap-2.5 sm:grid-cols-2 lg:grid-cols-3">
          {Array.from({ length: 4 }).map((_, i) => <Skeleton key={i} className="h-32 rounded-lg" />)}
        </div>
      ) : filtered.length === 0 ? (
        <EmptyState icon={Boxes} title="No access bundles found" description="Create a module bundle to standardize tenant access." />
      ) : viewMode === "grid" ? (
        <div className="grid grid-cols-1 gap-2.5 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4">
          {filtered.map((b) => (
            <div key={b.id} className="flex flex-col rounded-lg border border-border bg-card p-3 shadow-xs transition-all hover:border-primary/35">
              <div className="flex items-start justify-between gap-2">
                <div className="flex h-7 w-7 items-center justify-center rounded-lg bg-primary/10 text-primary">
                  <Boxes className="h-3.5 w-3.5" />
                </div>
                <div className="flex items-center gap-1">
                  <Badge variant="outline">{b.category}</Badge>
                  <Badge variant={b.isActive ? "success" : "neutral"}>{b.isActive ? "Active" : "Off"}</Badge>
                </div>
              </div>
              <h3 className="mt-2 truncate text-xs font-semibold text-foreground">{b.name}</h3>
              <p className="mt-0.5 line-clamp-2 text-[11px] text-muted-foreground">{b.description || "No description"}</p>
              <div className="mt-2 flex flex-wrap gap-1">
                {b.modules.slice(0, 5).map((m) => (
                  <Badge key={m} variant="secondary" className="font-mono text-[9px]">{m}</Badge>
                ))}
                {b.modules.length > 5 && <Badge variant="outline">+{b.modules.length - 5}</Badge>}
              </div>
              <div className="mt-auto flex items-center justify-between border-t border-border/60 pt-2 text-[10px] text-muted-foreground">
                <span className="flex items-center gap-1"><Package className="h-3 w-3" /> {b.modules.length} modules</span>
                {canEdit && (
                  <Button variant="ghost" size="icon" onClick={() => deleteMutation.mutate(b.id)} className="h-6 w-6 text-danger hover:bg-danger/10">
                    <Trash2 className="h-3 w-3" />
                  </Button>
                )}
              </div>
            </div>
          ))}
        </div>
      ) : (
        <div className="divide-y divide-border rounded-lg border border-border bg-card shadow-xs">
          {filtered.map((b) => (
            <div key={b.id} className="flex items-center justify-between gap-2 px-3 py-2 text-xs">
              <div className="min-w-0">
                <p className="truncate font-semibold">{b.name}</p>
                <p className="truncate text-[10px] text-muted-foreground">{b.modules.join(", ") || "No modules"}</p>
              </div>
              <div className="flex shrink-0 items-center gap-1.5">
                <Badge variant="outline">{b.category}</Badge>
                <Badge variant={b.isActive ? "success" : "neutral"}>{b.isActive ? "Active" : "Off"}</Badge>
                {canEdit && (
                  <Button variant="ghost" size="icon" onClick={() => deleteMutation.mutate(b.id)} className="h-6 w-6 text-danger hover:bg-danger/10">
                    <Trash2 className="h-3 w-3" />
                  </Button>
                )}
              </div>
            </div>
          ))}
        </div>
      )}

      <Dialog open={open} onOpenChange={setOpen}>
        <DialogContent className="sm:max-w-md">
          <DialogHeader>
            <DialogTitle className="text-sm">New access bundle</DialogTitle>
            <DialogDescription className="text-xs">Group workspace modules into a reusable bundle.</DialogDescription>
          </DialogHeader>
          <div className="space-y-2.5">
            <div className="space-y-1">
              <Label htmlFor="ab-name" className="text-[11px]">Name</Label>
              <Input id="ab-name" value={name} onChange={(e) => setName(e.target.value)} placeholder="Enterprise HR Suite" />
            </div>
            <div className="space-y-1">
              <Label htmlFor="ab-cat" className="text-[11px]">Category</Label>
              <Input id="ab-cat" value={category} onChange={(e) => setCategory(e.target.value)} placeholder="core" />
            </div>
            <div className="space-y-1">
              <Label htmlFor="ab-mods" className="text-[11px]">Modules (comma-separated)</Label>
              <Input id="ab-mods" value={modulesText} onChange={(e) => setModulesText(e.target.value)} placeholder="employees,attendance,leave,payroll" />
            </div>
            <div className="space-y-1">
              <Label htmlFor="ab-desc" className="text-[11px]">Description</Label>
              <Input id="ab-desc" value={description} onChange={(e) => setDescription(e.target.value)} placeholder="Included capabilities…" />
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
