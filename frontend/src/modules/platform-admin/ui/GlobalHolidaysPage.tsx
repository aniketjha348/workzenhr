"use client";

import { useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Calendar, Plus, Search, Trash2 } from "lucide-react";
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
  const [year, setYear] = useState(new Date().getFullYear());
  const [search, setSearch] = useState("");
  const [open, setOpen] = useState(false);
  const [name, setName] = useState("");
  const [date, setDate] = useState(`${new Date().getFullYear()}-01-01`);
  const [type, setType] = useState("NATIONAL");
  const [countryCode, setCountryCode] = useState("IN");
  const [description, setDescription] = useState("");

  const { data, isLoading } = useQuery({
    queryKey: ["platform", "global-holidays", year],
    queryFn: ({ signal }) => api.get<GlobalHoliday[]>(`/api/v1/platform/global-holidays?year=${year}`, signal),
  });

  const createMutation = useMutation({
    mutationFn: () =>
      api.post<GlobalHoliday>("/api/v1/platform/global-holidays", {
        name: name.trim(),
        date,
        type: type.trim() || "NATIONAL",
        countryCode: countryCode.trim() || "IN",
        description: description.trim() || null,
      }),
    onSuccess: () => {
      toast.success("Global holiday added");
      setOpen(false);
      setName("");
      setDescription("");
      void queryClient.invalidateQueries({ queryKey: ["platform", "global-holidays"] });
    },
    onError: (e: Error) => toast.error(e.message || "Failed to add holiday"),
  });

  const deleteMutation = useMutation({
    mutationFn: (id: string) => api.del(`/api/v1/platform/global-holidays/${id}`),
    onSuccess: () => {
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

  return (
    <>
      <PageHeader
        icon={Calendar}
        title="Global Holidays"
        description="System-wide national and public holiday catalog for tenant calendars."
        actions={
          <div className="flex items-center gap-1.5">
            <select
              aria-label="Year"
              value={year}
              onChange={(e) => setYear(Number(e.target.value))}
              className="h-8 rounded-lg border border-border bg-card px-2 text-xs outline-none focus-visible:ring-[3px] focus-visible:ring-ring/50"
            >
              {[2025, 2026, 2027, 2028].map((y) => (
                <option key={y} value={y}>{y}</option>
              ))}
            </select>
            {canEdit && (
              <Button size="sm" onClick={() => setOpen(true)}>
                <Plus className="mr-1 h-3.5 w-3.5" /> Add holiday
              </Button>
            )}
          </div>
        }
      />

      <div className="flex items-center gap-2 rounded-lg border border-border bg-card p-2 shadow-xs">
        <div className="relative flex-1">
          <Search className="pointer-events-none absolute left-2.5 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-muted-foreground" />
          <Input value={search} onChange={(e) => setSearch(e.target.value)} placeholder="Search holidays by name or type…" className="pl-8" />
        </div>
        <Badge variant="outline">{filtered.length} holidays</Badge>
      </div>

      <div className="overflow-hidden rounded-lg border border-border bg-card shadow-xs">
        {isLoading ? (
          <div className="space-y-2 p-3">{Array.from({ length: 5 }).map((_, i) => <Skeleton key={i} className="h-7 w-full" />)}</div>
        ) : filtered.length === 0 ? (
          <EmptyState icon={Calendar} title={`No global holidays for ${year}`} description="Add a public or national holiday above." />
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
                    <span className="rounded bg-primary/10 px-1.5 py-0.5 font-mono text-[10px] font-semibold text-primary-strong">
                      {h.date}
                    </span>
                  </TableCell>
                  <TableCell>
                    <p className="font-semibold text-foreground">{h.name}</p>
                    {h.description && <p className="text-[10px] text-muted-foreground">{h.description}</p>}
                  </TableCell>
                  <TableCell>
                    <Badge variant={h.type === "NATIONAL" ? "success" : "secondary"}>{h.type}</Badge>
                  </TableCell>
                  <TableCell className="font-mono">{h.countryCode}</TableCell>
                  <TableCell className="font-mono text-[10px] text-muted-foreground">{h.holidayKey}</TableCell>
                  {canEdit && (
                    <TableCell className="text-right">
                      <Button variant="ghost" size="icon" onClick={() => deleteMutation.mutate(h.id)} className="h-6 w-6 text-danger hover:bg-danger/10">
                        <Trash2 className="h-3 w-3" />
                      </Button>
                    </TableCell>
                  )}
                </TableRow>
              ))}
            </TableBody>
          </Table>
        )}
      </div>

      <Dialog open={open} onOpenChange={setOpen}>
        <DialogContent className="sm:max-w-md">
          <DialogHeader>
            <DialogTitle className="text-sm">Add global holiday</DialogTitle>
            <DialogDescription className="text-xs">Published to the system-wide holiday catalog.</DialogDescription>
          </DialogHeader>
          <div className="space-y-2.5">
            <div className="space-y-1">
              <Label htmlFor="gh-name" className="text-[11px]">Name</Label>
              <Input id="gh-name" value={name} onChange={(e) => setName(e.target.value)} placeholder="Republic Day" />
            </div>
            <div className="grid grid-cols-2 gap-2">
              <div className="space-y-1">
                <Label htmlFor="gh-date" className="text-[11px]">Date</Label>
                <Input id="gh-date" type="date" value={date} onChange={(e) => setDate(e.target.value)} />
              </div>
              <div className="space-y-1">
                <Label htmlFor="gh-cc" className="text-[11px]">Country</Label>
                <Input id="gh-cc" value={countryCode} onChange={(e) => setCountryCode(e.target.value)} maxLength={8} />
              </div>
            </div>
            <div className="space-y-1">
              <Label htmlFor="gh-type" className="text-[11px]">Type</Label>
              <select
                id="gh-type"
                value={type}
                onChange={(e) => setType(e.target.value)}
                className="h-8 w-full rounded-lg border border-border bg-card px-2 text-xs"
              >
                <option value="NATIONAL">NATIONAL</option>
                <option value="PUBLIC">PUBLIC</option>
                <option value="OPTIONAL">OPTIONAL</option>
              </select>
            </div>
            <div className="space-y-1">
              <Label htmlFor="gh-desc" className="text-[11px]">Description</Label>
              <Input id="gh-desc" value={description} onChange={(e) => setDescription(e.target.value)} placeholder="Optional notes…" />
            </div>
          </div>
          <DialogFooter>
            <Button variant="outline" size="sm" onClick={() => setOpen(false)}>Cancel</Button>
            <Button size="sm" disabled={!name.trim() || !date} loading={createMutation.isPending} onClick={() => createMutation.mutate()}>Save</Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>
    </>
  );
}
