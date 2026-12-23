"use client";

import { useMemo, useState, type FormEvent } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Calendar, Pencil, Plus, Search, Trash2 } from "lucide-react";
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
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@/components/ui/table";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Label } from "@/components/ui/label";

interface GlobalHoliday {
  id: string;
  holidayKey: string;
  name: string;
  date: string;
  year: number;
  countryCode: string;
  type: string;
  description: string | null;
}

export default function GlobalHolidaysPage() {
  const queryClient = useQueryClient();
  const canEdit = hasPlatformRank(usePlatformSession()?.user.role, "OPERATIONS");
  const currentYear = new Date().getFullYear();
  const yearOptions = useMemo(
    () => Array.from({ length: 6 }, (_, i) => currentYear - 1 + i),
    [currentYear],
  );

  const [year, setYear] = useState(currentYear);
  const [search, setSearch] = useState("");
  const [open, setOpen] = useState(false);
  const [editing, setEditing] = useState<GlobalHoliday | null>(null);
  const [name, setName] = useState("");
  const [date, setDate] = useState(`${currentYear}-01-01`);
  const [type, setType] = useState("NATIONAL");
  const [countryCode, setCountryCode] = useState("IN");
  const [description, setDescription] = useState("");
  const [formError, setFormError] = useState<string | null>(null);
  const [deleteTarget, setDeleteTarget] = useState<GlobalHoliday | null>(null);

  const { data, isLoading, isError, error, refetch } = useQuery({
    queryKey: ["platform", "global-holidays", year],
    queryFn: ({ signal }) => api.get<GlobalHoliday[]>(`/api/v1/platform/global-holidays?year=${year}`, signal),
  });

  const resetForm = () => {
    setEditing(null);
    setName("");
    setDate(`${year}-01-01`);
    setType("NATIONAL");
    setCountryCode("IN");
    setDescription("");
    setFormError(null);
  };

  const openAddDialog = () => {
    resetForm();
    setOpen(true);
  };

  const openEdit = (h: GlobalHoliday) => {
    setEditing(h);
    setName(h.name);
    setDate(h.date);
    setType(h.type);
    setCountryCode(h.countryCode);
    setDescription(h.description ?? "");
    setFormError(null);
    setOpen(true);
  };

  const closeDialog = () => {
    setOpen(false);
    resetForm();
  };

  const saveMutation = useMutation({
    mutationFn: () => {
      const base = {
        name: name.trim(),
        date,
        type: type.trim() || "NATIONAL",
        countryCode: countryCode.trim() || "IN",
        description: description.trim() || null,
      };
      return editing
        ? api.put<GlobalHoliday>(`/api/v1/platform/global-holidays/${editing.id}`, {
            ...base,
            holidayKey: editing.holidayKey,
          })
        : api.post<GlobalHoliday>("/api/v1/platform/global-holidays", base);
    },
    onSuccess: () => {
      toast.success(editing ? "Global holiday updated" : "Global holiday added");
      closeDialog();
      void queryClient.invalidateQueries({ queryKey: ["platform", "global-holidays"] });
    },
    onError: (e: Error) => toast.error(e.message || (editing ? "Failed to update holiday" : "Failed to add holiday")),
  });

  const deleteMutation = useMutation({
    mutationFn: (id: string) => api.del(`/api/v1/platform/global-holidays/${id}`),
    onSuccess: () => {
      setDeleteTarget(null);
      toast.success("Holiday deleted");
      void queryClient.invalidateQueries({ queryKey: ["platform", "global-holidays"] });
    },
    onError: (e: Error) => toast.error(e.message || "Failed to delete holiday"),
  });

  const filtered = useMemo(() => {
    const q = search.trim().toLowerCase();
    return (data ?? []).filter(
      (h) => !q || h.name.toLowerCase().includes(q) || h.type.toLowerCase().includes(q) || h.countryCode.toLowerCase().includes(q),
    );
  }, [data, search]);

  const onSubmit = (e: FormEvent) => {
    e.preventDefault();
    if (!canEdit) return;
    if (!name.trim()) {
      setFormError("Holiday name is required.");
      return;
    }
    if (!/^\d{4}-\d{2}-\d{2}$/.test(date)) {
      setFormError("Choose a valid date (YYYY-MM-DD).");
      return;
    }
    setFormError(null);
    saveMutation.mutate();
  };

  return (
    <>
      <PageHeader
        icon={Calendar}
        title="Global Holidays"
        description="System-wide national and public holiday catalog for tenant calendars."
        actions={
          <div className="flex items-center gap-2">
            <select
              aria-label="Year"
              value={year}
              onChange={(e) => setYear(Number(e.target.value))}
              className="h-8 rounded-md border border-input bg-card px-2.5 text-compact outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
            >
              {yearOptions.map((y) => (
                <option key={y} value={y}>{y}</option>
              ))}
            </select>
            {canEdit && (
              <Button size="sm" onClick={openAddDialog}>
                <Plus className="h-3.5 w-3.5" aria-hidden="true" /> Add holiday
              </Button>
            )}
          </div>
        }
      />

      <div className="flex items-center gap-3 rounded-lg border border-border bg-card p-3 shadow-xs">
        <div className="relative flex-1">
          <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-muted-foreground" aria-hidden="true" />
          <Input
            aria-label="Search global holidays"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            placeholder="Search holidays by name or type…"
            className="h-10 bg-muted/40 pl-8"
          />
        </div>
        <Badge variant="outline">{filtered.length} holidays</Badge>
      </div>

      <div className="overflow-hidden rounded-lg border border-border bg-card shadow-xs">
        {isLoading ? (
          <div className="space-y-2 p-4">{Array.from({ length: 5 }).map((_, i) => <Skeleton key={i} className="h-8 w-full" />)}</div>
        ) : isError ? (
          <div className="p-4">
            <InlineErrorMessage message={(error as Error).message || "Failed to load global holidays."} error={error} onRetry={() => void refetch()} />
          </div>
        ) : filtered.length === 0 ? (
          <EmptyState
            icon={Calendar}
            title={search.trim() ? "No matching holidays" : `No global holidays for ${year}`}
            description={search.trim() ? "Try adjusting your search query." : "Add a public or national holiday above."}
            action={
              search.trim() ? (
                <Button variant="outline" size="sm" onClick={() => setSearch("")}>Clear search</Button>
              ) : canEdit ? (
                <Button size="sm" onClick={openAddDialog}>
                  <Plus className="mr-1 h-3.5 w-3.5" aria-hidden="true" /> Add holiday
                </Button>
              ) : undefined
            }
          />
        ) : (
          <Table>
            <TableHeader>
              <TableRow>
                <TableHead>Date</TableHead>
                <TableHead>Holiday</TableHead>
                <TableHead>Type</TableHead>
                <TableHead>Country</TableHead>
                <TableHead>Key</TableHead>
                {canEdit && <TableHead className="text-right">Action</TableHead>}
              </TableRow>
            </TableHeader>
            <TableBody>
              {filtered.map((h) => (
                <TableRow key={h.id}>
                  <TableCell>
                    <span className="rounded bg-primary/10 px-2 py-0.5 font-mono text-2xs font-semibold text-primary-strong">
                      {h.date}
                    </span>
                  </TableCell>
                  <TableCell>
                    <p className="font-semibold text-foreground">{h.name}</p>
                    {h.description && <p className="text-2xs text-muted-foreground">{h.description}</p>}
                  </TableCell>
                  <TableCell>
                    <Badge variant={h.type === "NATIONAL" ? "success" : "secondary"}>{h.type}</Badge>
                  </TableCell>
                  <TableCell className="font-mono">{h.countryCode}</TableCell>
                  <TableCell className="font-mono text-2xs text-muted-foreground">{h.holidayKey}</TableCell>
                  {canEdit && (
                    <TableCell className="text-right">
                      <div className="flex items-center justify-end gap-0.5">
                        <Button
                          variant="ghost"
                          size="sm"
                          aria-label={`Edit holiday ${h.name}`}
                          disabled={deleteMutation.isPending && deleteTarget?.id === h.id}
                          onClick={() => openEdit(h)}
                        >
                          <Pencil className="h-3.5 w-3.5" aria-hidden="true" /> Edit
                        </Button>
                        <Button
                          variant="ghost"
                          size="icon"
                          aria-label={`Delete holiday ${h.name}`}
                          disabled={deleteMutation.isPending && deleteTarget?.id === h.id}
                          onClick={() => setDeleteTarget(h)}
                          className="text-danger hover:bg-danger/10 hover:text-danger"
                        >
                          <Trash2 className="h-3.5 w-3.5" aria-hidden="true" />
                        </Button>
                      </div>
                    </TableCell>
                  )}
                </TableRow>
              ))}
            </TableBody>
          </Table>
        )}
      </div>

      <Dialog open={open} onOpenChange={(next) => (next ? setOpen(true) : closeDialog())}>
        <DialogContent className="sm:max-w-md">
          <DialogHeader>
            <DialogTitle className="text-sm">{editing ? "Edit global holiday" : "Add global holiday"}</DialogTitle>
            <DialogDescription className="text-xs">
              {editing
                ? `Update "${editing.name}" — changes apply to the system-wide catalog.`
                : "Published to the system-wide holiday catalog."}
            </DialogDescription>
          </DialogHeader>
          <form onSubmit={onSubmit} noValidate className="space-y-3">
            <div className="space-y-1">
              <Label htmlFor="gh-name" className="text-xs">Name</Label>
              <Input id="gh-name" maxLength={160} required value={name} onChange={(e) => setName(e.target.value)} placeholder="Republic Day" />
            </div>
            <div className="grid grid-cols-2 gap-2.5">
              <div className="space-y-1">
                <Label htmlFor="gh-date" className="text-xs">Date</Label>
                <Input id="gh-date" type="date" required value={date} onChange={(e) => setDate(e.target.value)} />
              </div>
              <div className="space-y-1">
                <Label htmlFor="gh-cc" className="text-xs">Country</Label>
                <Input id="gh-cc" maxLength={8} value={countryCode} onChange={(e) => setCountryCode(e.target.value)} />
              </div>
            </div>
            <div className="space-y-1">
              <Label htmlFor="gh-type" className="text-xs">Type</Label>
              <select
                id="gh-type"
                value={type}
                onChange={(e) => setType(e.target.value)}
                className="h-9 w-full rounded-lg border border-border bg-card px-2.5 text-compact outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
              >
                <option value="NATIONAL">NATIONAL</option>
                <option value="PUBLIC">PUBLIC</option>
                <option value="OPTIONAL">OPTIONAL</option>
              </select>
            </div>
            <div className="space-y-1">
              <Label htmlFor="gh-desc" className="text-xs">Description</Label>
              <Input id="gh-desc" maxLength={512} value={description} onChange={(e) => setDescription(e.target.value)} placeholder="Optional notes…" />
            </div>
            {formError && <p role="alert" className="text-xs text-danger">{formError}</p>}
            <DialogFooter>
              <Button type="button" variant="outline" size="sm" onClick={closeDialog}>Cancel</Button>
              <Button type="submit" size="sm" loading={saveMutation.isPending} disabled={!canEdit}>
                {editing ? "Save changes" : "Save"}
              </Button>
            </DialogFooter>
          </form>
        </DialogContent>
      </Dialog>

      <ConfirmDialog
        open={Boolean(deleteTarget)}
        onOpenChange={(next) => { if (!next) setDeleteTarget(null); }}
        title="Delete global holiday?"
        description={`"${deleteTarget?.name ?? ""}" (${deleteTarget?.date ?? ""}) will be removed from the global catalog.`}
        confirmLabel="Delete holiday"
        destructive
        onConfirm={async () => {
          if (deleteTarget) await deleteMutation.mutateAsync(deleteTarget.id);
        }}
      />
    </>
  );
}
