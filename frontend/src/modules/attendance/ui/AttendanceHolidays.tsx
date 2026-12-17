"use client";

// Attendance — "Holidays" tab (attendance:manage_holidays). Year selector +
// holidays grouped by month, with add/edit dialog and delete confirmation.

import { useCallback, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { CalendarPlus, Pencil, Trash2 } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import type { ListResponse } from "@/shared/types/common.types";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { EmptyState } from "@/components/shared/EmptyState";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { MutButton } from "@/components/shared/MutButton";
import { FormDialog } from "@/components/shared/FormDialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select, SelectContent, SelectItem, SelectTrigger, SelectValue,
} from "@/components/ui/select";
import { MONTH_NAMES, pad2 } from "@/shared/utils/date-utils";
import type { HolidayRow } from "@/modules/attendance/types";

const TYPE_STYLES: Record<string, string> = {
  PUBLIC: "bg-success-subtle text-success border-success/25",
  OPTIONAL: "bg-warning-subtle text-warning border-warning/30",
  COMPANY: "bg-info-subtle text-info border-info/25",
};

export function HolidaysTab() {
  const qc = useQueryClient();
  // G1 defence-in-depth: mirror the page gate inside the tab.
  const canManageHolidays = hasPerm(usePermissions(), "attendance:manage_holidays");
  const thisYear = new Date().getFullYear();
  const [year, setYear] = useState(String(thisYear));
  const [editing, setEditing] = useState<HolidayRow | null>(null);
  const [dialogOpen, setDialogOpen] = useState(false);
  const [deleting, setDeleting] = useState<HolidayRow | null>(null);

  const { data, error, isLoading, isError, refetch } = useQuery({
    queryKey: ["att", "holidays", year],
    queryFn: () => api.get<ListResponse<HolidayRow>>(`/api/v1/tenant/attendance/holidays?year=${year}`),
  });
  const handleRetry = useCallback(() => {
    void refetch();
  }, [refetch]);

  const save = useMutation({
    mutationFn: (form: { name: string; date: string; type: string }) =>
      editing
        ? api.patch(`/api/v1/tenant/attendance/holidays/${editing.id}`, form)
        : api.post("/api/v1/tenant/attendance/holidays", form),
    onSuccess: () => {
      toast.success(editing ? "Holiday updated." : "Holiday added.");
      setDialogOpen(false);
      qc.invalidateQueries({ queryKey: ["att", "holidays"] });
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const remove = useMutation({
    mutationFn: (id: string) => api.del(`/api/v1/tenant/attendance/holidays/${id}`),
    onSuccess: () => {
      toast.success("Holiday deleted.");
      setDeleting(null);
      qc.invalidateQueries({ queryKey: ["att", "holidays"] });
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const rows = data?.rows ?? [];
  const byMonth = new Map<number, HolidayRow[]>();
  for (const h of rows) {
    const m = Number(h.date.slice(5, 7));
    if (!byMonth.has(m)) byMonth.set(m, []);
    byMonth.get(m)!.push(h);
  }

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div className="space-y-1.5">
          <Label htmlFor="holiday-year" className="text-xs text-muted-foreground">Year</Label>
          <Select value={year} onValueChange={setYear}>
            <SelectTrigger id="holiday-year" className="h-9 w-32 bg-card">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              {[thisYear - 1, thisYear, thisYear + 1].map((y) => (
                <SelectItem key={y} value={String(y)}>{y}</SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
        {canManageHolidays && (
          <Button
            onClick={() => {
              setEditing(null);
              setDialogOpen(true);
            }}
          >
            <CalendarPlus className="mr-1.5 h-4 w-4" aria-hidden="true" /> Add holiday
          </Button>
        )}
      </div>

      {isLoading ? (
        <div className="space-y-3">
          {Array.from({ length: 3 }).map((_, i) => (
            <div key={i} className="h-16 animate-pulse rounded-lg border bg-muted/30" />
          ))}
        </div>
      ) : isError ? (
        <InlineErrorMessage message="Couldn't load holidays." error={error} onRetry={handleRetry} />
      ) : rows.length === 0 ? (
        <EmptyState
          title={`No holidays in ${year}`}
          description="Add public, optional and company holidays — they are excluded from leave day counts and payroll working days."
        />
      ) : (
        <div className="space-y-5">
          {[...byMonth.entries()]
            .sort((a, b) => a[0] - b[0])
            .map(([month, items]) => (
              <div key={month}>
                <p className="mb-2 text-xs font-semibold uppercase tracking-widest text-muted-foreground">
                  {MONTH_NAMES[month - 1]}
                </p>
                <div className="divide-y rounded-lg border bg-card shadow-xs">
                  {items.map((h) => (
                    <div key={h.id} className="flex items-center gap-3 px-4 py-2.5">
                      <span className="w-14 shrink-0 text-sm font-semibold tabular-nums">
                        {pad2(Number(h.date.slice(8, 10)))} {MONTH_NAMES[month - 1].slice(0, 3)}
                      </span>
                      <span className="min-w-0 flex-1 truncate text-sm">{h.name}</span>
                      <Badge variant="outline" className={TYPE_STYLES[h.type] ?? TYPE_STYLES.PUBLIC}>
                        {h.type.charAt(0) + h.type.slice(1).toLowerCase()}
                      </Badge>
                      {canManageHolidays && (
                      <div className="flex gap-1">
                        <Button
                          variant="ghost"
                          size="icon"
                          className="h-8 w-8"
                          aria-label={`Edit ${h.name}`}
                          onClick={() => {
                            setEditing(h);
                            setDialogOpen(true);
                          }}
                        >
                          <Pencil className="h-4 w-4" aria-hidden="true" />
                        </Button>
                        <Button
                          variant="ghost"
                          size="icon"
                          className="h-8 w-8 text-danger hover:text-danger dark:text-danger"
                          aria-label={`Delete ${h.name}`}
                          onClick={() => setDeleting(h)}
                        >
                          <Trash2 className="h-4 w-4" aria-hidden="true" />
                        </Button>
                      </div>
                      )}
                    </div>
                  ))}
                </div>
              </div>
            ))}
        </div>
      )}

      <HolidayDialog
        open={dialogOpen}
        onOpenChange={setDialogOpen}
        holiday={editing}
        loading={save.isPending}
        onSave={(form) => save.mutate(form)}
      />

      <ConfirmDialog
        open={!!deleting}
        onOpenChange={(open) => !open && setDeleting(null)}
        title={`Delete "${deleting?.name ?? ""}"?`}
        description="The date becomes a regular working day for leave and payroll calculations."
        confirmLabel="Delete holiday"
        destructive
        onConfirm={async () => {
          if (deleting) await remove.mutateAsync(deleting.id);
        }}
      />
    </div>
  );
}

function HolidayDialog({
  open,
  onOpenChange,
  holiday,
  loading,
  onSave,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  holiday: HolidayRow | null;
  loading: boolean;
  onSave: (form: { name: string; date: string; type: string }) => void;
}) {
  const [name, setName] = useState("");
  const [date, setDate] = useState("");
  const [type, setType] = useState("PUBLIC");

  // Reset on open (guarded render-phase re-seed).
  const seedKey = open ? (holiday?.id ?? "new") : null;
  const [seeded, setSeeded] = useState<string | null>(null);
  // Dirty baseline for the discard guard: the seeded values as of open.
  const [baseline, setBaseline] = useState("");
  if (seedKey !== seeded) {
    setSeeded(seedKey);
    if (seedKey !== null) {
      const seededValues = {
        name: holiday?.name ?? "",
        date: holiday?.date ?? "",
        type: holiday?.type ?? "PUBLIC",
      };
      setName(seededValues.name);
      setDate(seededValues.date);
      setType(seededValues.type);
      setBaseline(JSON.stringify(seededValues));
    }
  }
  const dirty = baseline !== "" && JSON.stringify({ name, date, type }) !== baseline;

  const valid = name.trim().length > 0 && /^\d{4}-\d{2}-\d{2}$/.test(date);

  return (
    <FormDialog
      open={open}
      onOpenChange={onOpenChange}
      title={holiday ? `Edit ${holiday.name}` : "Add holiday"}
      description="Holidays are excluded from leave day counts and payroll working days."
      maxWidth="md"
      dirty={dirty}
      submitting={loading}
      onSubmit={() => {
        if (valid) onSave({ name: name.trim(), date, type });
      }}
    >
        <div className="space-y-4">
          <div className="space-y-1.5">
            <Label htmlFor="holiday-name">Name</Label>
            <Input id="holiday-name" value={name} onChange={(e) => setName(e.target.value)} placeholder="e.g. Diwali" />
          </div>
          <div className="grid grid-cols-2 gap-4">
            <div className="space-y-1.5">
              <Label htmlFor="holiday-date">Date</Label>
              <Input id="holiday-date" type="date" value={date} onChange={(e) => setDate(e.target.value)} />
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="holiday-type">Type</Label>
              <Select value={type} onValueChange={setType}>
                <SelectTrigger id="holiday-type" className="w-full" aria-label="Holiday type">
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  <SelectItem value="PUBLIC">Public</SelectItem>
                  <SelectItem value="OPTIONAL">Optional</SelectItem>
                  <SelectItem value="COMPANY">Company</SelectItem>
                </SelectContent>
              </Select>
            </div>
          </div>
        </div>
        <FormDialog.Footer>
          <FormDialog.Cancel />
          <FormDialog.Submit disabled={!valid}>
            {holiday ? "Save changes" : "Add holiday"}
          </FormDialog.Submit>
        </FormDialog.Footer>
    </FormDialog>
  );
}
