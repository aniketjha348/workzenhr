"use client";

// ---------- Document card ----------

import { useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { AlertTriangle, Download, FileSignature, FileText, History, MoreVertical, Trash2 } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { daysUntil, statusLabel, timeAgo } from "@/shared/utils/format";
import type { DocumentDTO } from "@/modules/documents/types";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import {
  DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu";
import { cn } from "@/shared/utils/cn";
import { CATEGORY_ICONS, VISIBILITY_OPTIONS, fmtBytes } from "./document-constants";
import { AccessLogDialog } from "./AccessLogDialog";
import { SignatureDialog } from "./SignatureDialog";
import { VersionHistoryDialog } from "./VersionHistoryDialog";

export function DocumentCard({ document: d, canWrite, canAudit }: { document: DocumentDTO; canWrite: boolean; canAudit: boolean }) {
  const qc = useQueryClient();
  const [confirmDelete, setConfirmDelete] = useState(false);
  const [accessLogOpen, setAccessLogOpen] = useState(false);
  const [versionsOpen, setVersionsOpen] = useState(false);
  const [signatureOpen, setSignatureOpen] = useState(false);
  const [downloading, setDownloading] = useState(false);
  const Icon = CATEGORY_ICONS[d.category] ?? FileText;
  const expiresIn = daysUntil(d.expiresAt);

  const deleteMutation = useMutation({
    mutationFn: () => api.del(`/api/v1/tenant/documents/${d.id}`),
    onSuccess: async () => {
      await qc.invalidateQueries({ queryKey: ["documents"] });
      toast.success("Document deleted.");
    },
    onError: (err: Error) => toast.error(err.message),
  });

  async function handleDownload() {
    setDownloading(true);
    try {
      await api.download(`/api/v1/tenant/documents/${d.id}/download`, d.name);
    } catch (err) {
      toast.error(err instanceof Error ? err.message : "Download failed.");
    } finally {
      setDownloading(false);
    }
  }

  return (
    <>
      <Card className="group flex flex-col p-0 shadow-xs">
        <CardContent className="flex flex-1 flex-col gap-3 p-4">
          <div className="flex items-start justify-between gap-2">
            <div className="flex h-10 w-10 items-center justify-center rounded-lg border bg-muted/40">
              <Icon className="h-5 w-5 text-primary-strong" />
            </div>
            <DropdownMenu>
              <DropdownMenuTrigger asChild>
                <Button variant="ghost" size="icon" aria-label={`Document actions for ${d.name}`}>
                  <MoreVertical className="h-4 w-4" />
                </Button>
              </DropdownMenuTrigger>
              <DropdownMenuContent align="end" className="w-44">
                <DropdownMenuItem onClick={handleDownload} disabled={downloading} aria-busy={downloading} aria-label={`Download ${d.name}`}>
                  <Download className="mr-2 h-4 w-4" /> Download
                </DropdownMenuItem>
                <DropdownMenuItem onClick={() => setVersionsOpen(true)}>
                  <History className="mr-2 h-4 w-4" /> Version history
                </DropdownMenuItem>
                {(canWrite || canAudit) && (
                  <DropdownMenuItem onClick={() => setSignatureOpen(true)}>
                    <FileSignature className="mr-2 h-4 w-4" /> Signature
                  </DropdownMenuItem>
                )}
                {canAudit && (
                  <DropdownMenuItem onClick={() => setAccessLogOpen(true)}>
                    <History className="mr-2 h-4 w-4" /> Access trail
                  </DropdownMenuItem>
                )}
                {canWrite && (
                  <DropdownMenuItem className="text-danger focus:text-danger" onClick={() => setConfirmDelete(true)}>
                    <Trash2 className="mr-2 h-4 w-4" /> Delete
                  </DropdownMenuItem>
                )}
              </DropdownMenuContent>
            </DropdownMenu>
          </div>

          <div className="min-w-0 space-y-1">
            <p className="truncate text-sm font-semibold" title={d.name}>{d.name}</p>
            <p className="text-xs text-muted-foreground">
              {statusLabel(d.category)}
              {d.employeeName ? ` · ${d.employeeName}` : ""}
            </p>
          </div>

          <div className="flex flex-wrap gap-1.5">
            <Badge variant="outline" className={cn("text-xs", visibilityClass(d.visibility))}>
              {VISIBILITY_OPTIONS.find((v) => v.value === d.visibility)?.label ?? statusLabel(d.visibility)}
            </Badge>
            {expiresIn != null && expiresIn <= 30 && (
              <Badge
                variant="outline"
                className={cn(
                  "text-xs",
                  expiresIn < 0
                    ? "border-danger/25 bg-danger-subtle text-danger dark:border-danger/25 dark:bg-danger-subtle dark:text-danger"
                    : "border-warning/30 bg-warning-subtle text-warning dark:border-warning/30 dark:bg-warning-subtle dark:text-warning"
                )}
              >
                <AlertTriangle className="mr-1 h-3 w-3" />
                {expiresIn < 0 ? "Expired" : `Expires in ${expiresIn}d`}
              </Badge>
            )}
          </div>

          <p className="mt-auto border-t pt-2 text-xs text-muted-foreground">
            {fmtBytes(d.sizeBytes)} · by {d.uploadedBy.split("@")[0]} {timeAgo(d.createdAt)}
          </p>
        </CardContent>
      </Card>

      <AccessLogDialog
        document={{ id: d.id, name: d.name }}
        open={accessLogOpen}
        onOpenChange={setAccessLogOpen}
      />

      <VersionHistoryDialog
        document={d}
        open={versionsOpen}
        onOpenChange={setVersionsOpen}
        canWrite={canWrite}
      />

      <SignatureDialog
        open={signatureOpen}
        onOpenChange={setSignatureOpen}
        subjectType="DOCUMENT"
        subjectId={d.id}
        subjectTitle={d.name}
        canManage={canWrite}
      />

      <ConfirmDialog
        open={confirmDelete}
        onOpenChange={setConfirmDelete}
        title="Delete document?"
        description={`"${d.name}" will no longer be downloadable by anyone in the workspace.`}
        confirmLabel="Delete"
        destructive
        onConfirm={async () => {
          await deleteMutation.mutateAsync();
        }}
      />
    </>
  );
}

function visibilityClass(visibility: string): string {
  switch (visibility) {
    case "ALL":
      return "border-border bg-neutral-subtle text-muted-foreground dark:border-border dark:bg-neutral-subtle dark:text-muted-foreground";
    case "HR":
      return "border-success/25 bg-success-subtle text-success dark:border-success/25 dark:bg-success-subtle dark:text-success";
    case "PAYROLL":
      return "border-info/25 bg-info-subtle text-info dark:border-info/25 dark:bg-info-subtle dark:text-info";
    case "MANAGERS":
      return "border-warning/30 bg-warning-subtle text-warning dark:border-warning/30 dark:bg-warning-subtle dark:text-warning";
    default:
      return "";
  }
}
