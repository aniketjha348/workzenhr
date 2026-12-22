"use client";

// Reports — saved reports (issue #114).
//
// Saved definitions are re-run/exported through the same validated builder
// path as ad-hoc reports. Sharing is by tenant role; pinned reports and a
// copyable link stand in for scheduled delivery until a scheduler exists
// (the Schedule dialog says so instead of pretending).

import { useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import {
  CalendarClock,
  Download,
  Pencil,
  Pin,
  PinOff,
  Play,
  Trash2,
} from "lucide-react";
import { toast } from "sonner";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import { Checkbox } from "@/components/ui/checkbox";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { DataTable, type Column } from "@/components/shared/DataTable";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { CopyButton } from "@/components/shared/CopyButton";
import { EmptyState } from "@/components/shared/EmptyState";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { MutButton } from "@/components/shared/MutButton";
import { useRoute } from "@/components/layout/router.client";
import {
  deleteSavedReport,
  exportSavedReport,
  fetchSavedReports,
  runSavedReport,
  updateSavedReport,
  type CustomReportResult,
  type CustomReportRow,
  type SavedReportRow,
} from "../services/reports-api";
import {
  canExportResult,
  definitionSummary,
  exportBlockedReason,
  savedReportDeepLink,
  shareRoleLabel,
} from "./report-parameters";

function SavedResultDialog({
  open,
  onOpenChange,
  name,
  result,
  error,
  onRetry,
  onExport,
  exporting,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  name: string;
  result: CustomReportResult | null;
  error: Error | null;
  onRetry: () => void;
  onExport: () => void;
  exporting: boolean;
}) {
  const columns: Column<CustomReportRow>[] = useMemo(
    () => (result?.columns ?? []).map((column) => ({
      key: column.key,
      header: column.label,
      render: (row) => {
        const value = row[column.key];
        if (row.suppressed === true && column.key !== "group") {
          return <span className="text-muted-foreground">Hidden</span>;
        }
        if (value === null || value === undefined) return <span className="text-muted-foreground">—</span>;
        return <span>{String(value)}</span>;
      },
    })),
    [result],
  );
  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-h-[85vh] overflow-y-auto sm:max-w-3xl">
        <DialogHeader>
          <DialogTitle>{name}</DialogTitle>
          <DialogDescription>Saved report result (complete dataset unless flagged).</DialogDescription>
        </DialogHeader>
        {error ? (
          <InlineErrorMessage
            message={error.message || "Could not run this report."}
            error={error}
            onRetry={onRetry}
          />
        ) : result ? (
          <div className="space-y-3">
            {result.privacyNotice && (
              <p className="rounded-md border border-warning/40 bg-warning/10 px-3 py-2 text-xs">
                {result.privacyNotice}
              </p>
            )}
            {result.truncated && (
              <p className="rounded-md border border-warning/40 bg-warning/10 px-3 py-2 text-xs">
                The result hit the row cap; export is disabled until the report is narrowed.
              </p>
            )}
            <DataTable
              columns={columns}
              rows={result.rows}
              rowKey={(_, index) => String(index)}
              emptyTitle="No rows match"
              compact
            />
          </div>
        ) : (
          <p className="text-sm text-muted-foreground">Running…</p>
        )}
        <DialogFooter>
          <Button type="button" variant="outline" size="sm" onClick={() => onOpenChange(false)}>Close</Button>
          <MutButton
            type="button"
            size="sm"
            loading={exporting}
            disabled={!canExportResult(result)}
            title={exportBlockedReason(result) ?? "Download the complete result as CSV (audited)."}
            onClick={onExport}
          >
            <Download className="mr-1.5 h-3.5 w-3.5" aria-hidden="true" /> Export CSV
          </MutButton>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}

export function SavedReports({ focusId }: { focusId?: string }) {
  const queryClient = useQueryClient();
  const route = useRoute();
  const origin = typeof window !== "undefined" ? window.location.origin : undefined;
  const savedQ = useQuery({ queryKey: ["saved-reports"], queryFn: fetchSavedReports });
  const [runRow, setRunRow] = useState<SavedReportRow | null>(null);
  const [result, setResult] = useState<CustomReportResult | null>(null);
  const [runError, setRunError] = useState<Error | null>(null);
  const [editRow, setEditRow] = useState<SavedReportRow | null>(null);
  const [editName, setEditName] = useState("");
  const [editDescription, setEditDescription] = useState("");
  const [editRoles, setEditRoles] = useState<string[]>([]);
  const [editPinned, setEditPinned] = useState(false);
  const [scheduleRow, setScheduleRow] = useState<SavedReportRow | null>(null);
  const [deleteRow, setDeleteRow] = useState<SavedReportRow | null>(null);

  const refresh = () => queryClient.invalidateQueries({ queryKey: ["saved-reports"] });

  const runMutation = useMutation({
    mutationFn: (row: SavedReportRow) => runSavedReport(row.id),
    onSuccess: (data) => {
      setRunError(null);
      setResult(data);
    },
    onError: (error: Error) => {
      setRunError(error);
      toast.error(error.message);
    },
  });
  const exportMutation = useMutation({
    mutationFn: (row: SavedReportRow) => exportSavedReport(row),
    onSuccess: () => toast.success("Export downloaded."),
    onError: (error: Error) => toast.error(error.message),
  });
  const pinMutation = useMutation({
    mutationFn: (row: SavedReportRow) => updateSavedReport(row.id, { pinned: !row.pinned }),
    onSuccess: () => void refresh(),
    onError: (error: Error) => toast.error(error.message),
  });
  const editMutation = useMutation({
    mutationFn: () => updateSavedReport(editRow!.id, {
      name: editName.trim(),
      description: editDescription.trim() || null,
      sharedRoles: editRoles,
      pinned: editPinned,
    }),
    onSuccess: () => {
      toast.success("Report updated.");
      setEditRow(null);
      void refresh();
    },
    onError: (error: Error) => toast.error(error.message),
  });
  const deleteMutation = useMutation({
    mutationFn: (row: SavedReportRow) => deleteSavedReport(row.id),
    onSuccess: () => {
      toast.success("Report deleted.");
      void refresh();
    },
    onError: (error: Error) => toast.error(error.message),
  });

  const openEdit = (row: SavedReportRow) => {
    setEditRow(row);
    setEditName(row.name);
    setEditDescription(row.description ?? "");
    setEditRoles(row.sharedRoles);
    setEditPinned(row.pinned);
  };

  const rows = savedQ.data?.rows ?? [];
  const shareableRoles = savedQ.data?.shareableRoles ?? [];

  if (savedQ.error) {
    return <InlineErrorMessage message={savedQ.error.message} error={savedQ.error} onRetry={() => void savedQ.refetch()} />;
  }
  if (savedQ.isLoading) {
    return <EmptyState title="Loading saved reports" description="Fetching your library." />;
  }
  if (rows.length === 0) {
    return (
      <EmptyState
        title="No saved reports yet"
        description="Build a report in the Builder tab and save it here for one-click runs."
      />
    );
  }

  return (
    <div className="space-y-3">
      {rows.map((row) => {
        const focused = focusId === row.id;
        return (
          <Card
            key={row.id}
            className={focused ? "border-primary/60 p-0 ring-1 ring-primary/30" : "p-0"}
          >
            <CardContent className="flex flex-wrap items-start justify-between gap-3 p-4">
              <div className="min-w-0 space-y-1">
                <div className="flex flex-wrap items-center gap-2">
                  {row.pinned && <Pin className="h-3.5 w-3.5 text-primary-strong" aria-label="Pinned" />}
                  <h3 className="text-sm font-semibold">{row.name}</h3>
                  {row.sharedWithMe && <Badge variant="secondary" className="text-2xs">Shared with me</Badge>}
                  {row.pinned && <Badge variant="outline" className="text-2xs">Pinned</Badge>}
                </div>
                {row.description && <p className="text-xs text-muted-foreground">{row.description}</p>}
                <p className="text-2xs text-muted-foreground">
                  {definitionSummary(row.definition)}
                  {row.createdByEmail ? ` · by ${row.createdByEmail}` : ""}
                </p>
                {row.sharedRoles.length > 0 && (
                  <div className="flex flex-wrap gap-1 pt-0.5">
                    {row.sharedRoles.map((role) => (
                      <Badge key={role} variant="secondary" className="text-2xs">{shareRoleLabel(role)}</Badge>
                    ))}
                  </div>
                )}
              </div>
              <div className="flex flex-wrap items-center gap-1.5">
                <Button
                  type="button"
                  size="sm"
                  variant="outline"
                  disabled={runMutation.isPending}
                  onClick={() => {
                    setRunRow(row);
                    setResult(null);
                    setRunError(null);
                    runMutation.mutate(row);
                  }}
                >
                  <Play className="mr-1 h-3.5 w-3.5" aria-hidden="true" /> Run
                </Button>
                <Button
                  type="button"
                  size="sm"
                  variant="outline"
                  onClick={() => exportMutation.mutate(row)}
                  disabled={exportMutation.isPending}
                >
                  <Download className="mr-1 h-3.5 w-3.5" aria-hidden="true" /> Export
                </Button>
                <Button
                  type="button"
                  size="sm"
                  variant="ghost"
                  aria-label={row.pinned ? "Unpin report" : "Pin report"}
                  title={row.pinned ? "Unpin report" : "Pin report"}
                  disabled={!row.canEdit || pinMutation.isPending}
                  onClick={() => pinMutation.mutate(row)}
                >
                  {row.pinned ? <PinOff className="h-3.5 w-3.5" /> : <Pin className="h-3.5 w-3.5" />}
                </Button>
                <Button
                  type="button"
                  size="sm"
                  variant="ghost"
                  aria-label="Schedule delivery"
                  title="Schedule delivery"
                  onClick={() => setScheduleRow(row)}
                >
                  <CalendarClock className="h-3.5 w-3.5" />
                </Button>
                <CopyButton
                  text={savedReportDeepLink(route.path, row.id, origin)}
                  label="report link"
                  successMessage="Report link copied"
                  className="mx-1"
                />
                {row.canEdit && (
                  <>
                    <Button
                      type="button"
                      size="sm"
                      variant="ghost"
                      aria-label="Edit report"
                      title="Edit report"
                      onClick={() => openEdit(row)}
                    >
                      <Pencil className="h-3.5 w-3.5" />
                    </Button>
                    <Button
                      type="button"
                      size="sm"
                      variant="ghost"
                      aria-label="Delete report"
                      title="Delete report"
                      onClick={() => setDeleteRow(row)}
                    >
                      <Trash2 className="h-3.5 w-3.5" />
                    </Button>
                  </>
                )}
              </div>
            </CardContent>
          </Card>
        );
      })}

      <SavedResultDialog
        open={runRow !== null}
        onOpenChange={(open) => {
          if (!open) {
            setRunRow(null);
            setResult(null);
            setRunError(null);
          }
        }}
        name={runRow?.name ?? "Saved report"}
        result={result}
        error={runError}
        onRetry={() => {
          if (!runRow) return;
          setRunError(null);
          setResult(null);
          runMutation.mutate(runRow);
        }}
        exporting={exportMutation.isPending}
        onExport={() => runRow && exportMutation.mutate(runRow)}
      />

      <Dialog open={scheduleRow !== null} onOpenChange={(open) => !open && setScheduleRow(null)}>
        <DialogContent className="sm:max-w-md">
          <DialogHeader>
            <DialogTitle>Schedule delivery</DialogTitle>
            <DialogDescription>
              Scheduled email delivery (frequency + recipients) is not available yet — there is no
              scheduler in this deployment. Until it lands, pin the report or share its link.
            </DialogDescription>
          </DialogHeader>
          <div className="flex flex-wrap items-center gap-2">
            <CopyButton
              text={scheduleRow ? savedReportDeepLink(route.path, scheduleRow.id, origin) : null}
              label="report link"
              successMessage="Report link copied"
              className="mx-1"
            />
            <span className="text-xs text-muted-foreground">Copy link</span>
            <Button
              type="button"
              size="sm"
              variant="outline"
              disabled={!scheduleRow?.canEdit || pinMutation.isPending}
              onClick={() => scheduleRow && pinMutation.mutate(scheduleRow)}
            >
              {scheduleRow?.pinned ? "Unpin" : "Pin"} report
            </Button>
          </div>
          <DialogFooter>
            <Button type="button" size="sm" variant="outline" onClick={() => setScheduleRow(null)}>Close</Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>

      <Dialog open={editRow !== null} onOpenChange={(open) => !open && setEditRow(null)}>
        <DialogContent className="max-h-[85vh] overflow-y-auto sm:max-w-md">
          <DialogHeader>
            <DialogTitle>Edit saved report</DialogTitle>
            <DialogDescription>Rename, re-share or pin this report.</DialogDescription>
          </DialogHeader>
          <div className="space-y-3">
            <div className="space-y-1.5">
              <Label htmlFor="edit-saved-name">Name</Label>
              <Input id="edit-saved-name" value={editName} maxLength={160} onChange={(e) => setEditName(e.target.value)} />
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="edit-saved-description">Description</Label>
              <Input id="edit-saved-description" value={editDescription} maxLength={500} onChange={(e) => setEditDescription(e.target.value)} />
            </div>
            <fieldset className="space-y-2">
              <legend className="text-xs text-muted-foreground">Share with roles</legend>
              <div className="grid gap-2 sm:grid-cols-2">
                {shareableRoles.map((role) => (
                  <label key={role} className="flex items-center gap-2 rounded-md border px-2.5 py-1.5 text-sm">
                    <Checkbox
                      checked={editRoles.includes(role)}
                      onCheckedChange={(checked) =>
                        setEditRoles(checked ? [...editRoles, role] : editRoles.filter((candidate) => candidate !== role))
                      }
                    />
                    {shareRoleLabel(role)}
                  </label>
                ))}
              </div>
            </fieldset>
            <label htmlFor="edit-saved-pinned" className="flex items-center gap-2 text-sm">
              <Checkbox
                id="edit-saved-pinned"
                checked={editPinned}
                onCheckedChange={(checked) => setEditPinned(checked === true)}
              />
              Pinned
            </label>
            {editMutation.error && <p role="alert" className="text-xs text-danger">{editMutation.error.message}</p>}
          </div>
          <DialogFooter>
            <Button type="button" variant="outline" size="sm" onClick={() => setEditRow(null)}>Cancel</Button>
            <MutButton
              type="button"
              size="sm"
              loading={editMutation.isPending}
              disabled={!editName.trim()}
              onClick={() => editMutation.mutate()}
            >
              Save changes
            </MutButton>
          </DialogFooter>
        </DialogContent>
      </Dialog>

      <ConfirmDialog
        open={deleteRow !== null}
        onOpenChange={(open) => !open && setDeleteRow(null)}
        title="Delete saved report?"
        description={deleteRow ? `"${deleteRow.name}" will be removed for everyone it was shared with.` : undefined}
        confirmLabel="Delete"
        destructive
        onConfirm={async () => {
          if (deleteRow) await deleteMutation.mutateAsync(deleteRow).catch(() => undefined);
        }}
      />
    </div>
  );
}
