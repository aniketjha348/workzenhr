"use client";

// Version history for one document (issue #116):
//   GET  /api/v1/tenant/documents/{id}/versions
//   POST /api/v1/tenant/documents/{id}/versions   (multipart, documents:write)
//   GET  /api/v1/tenant/documents/{id}/versions/{versionId}/download
// The chain is append-only: a re-upload supersedes the previous version but
// never deletes it, so any version stays downloadable.

import { useRef, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Download, History, Upload } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { fmtBytes } from "./document-constants";
import { fmtDateTime } from "@/shared/utils/format";
import type { DocumentDTO, DocumentVersionDTO } from "@/modules/documents/types";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { MutButton } from "@/components/shared/MutButton";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import {
  Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Skeleton } from "@/components/ui/skeleton";

const MAX_BYTES = 5 * 1024 * 1024;

export function VersionHistoryDialog({
  document: doc,
  open,
  onOpenChange,
  canWrite,
}: {
  document: DocumentDTO | null;
  open: boolean;
  onOpenChange: (open: boolean) => void;
  canWrite: boolean;
}) {
  const qc = useQueryClient();
  const fileInputRef = useRef<HTMLInputElement>(null);
  const [file, setFile] = useState<File | null>(null);
  const [note, setNote] = useState("");
  const documentId = doc?.id;

  const versionsQ = useQuery({
    queryKey: ["documents", documentId, "versions"],
    queryFn: () => api.get<DocumentVersionDTO[]>(`/api/v1/tenant/documents/${documentId}/versions`),
    enabled: open && !!documentId,
  });

  const upload = useMutation({
    mutationFn: () => {
      const fd = new FormData();
      fd.append("file", file as File);
      if (note.trim()) fd.append("note", note.trim());
      return api.postForm<DocumentVersionDTO>(`/api/v1/tenant/documents/${documentId}/versions`, fd);
    },
    onSuccess: async () => {
      await qc.invalidateQueries({ queryKey: ["documents"] });
      toast.success("New version uploaded — the previous one is preserved.");
      setFile(null);
      setNote("");
    },
    onError: (err: Error) => toast.error(err.message),
  });

  async function download(version: DocumentVersionDTO) {
    if (!doc) return;
    try {
      await api.download(
        `/api/v1/tenant/documents/${doc.id}/versions/${version.id}/download`,
        `${doc.name}-v${version.versionNumber}`
      );
    } catch (err) {
      toast.error(err instanceof Error ? err.message : "Download failed.");
    }
  }

  function pickFile(f: File | null) {
    if (f && f.size > MAX_BYTES) {
      toast.error("Documents are limited to 5 MB.");
      return;
    }
    setFile(f);
  }

  const rows = versionsQ.data ?? [];

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-h-[85vh] overflow-y-auto sm:max-w-xl">
        <DialogHeader>
          <DialogTitle className="flex items-center gap-2">
            <History className="h-4 w-4" aria-hidden />
            Version history
          </DialogTitle>
          <DialogDescription>
            {doc?.name ?? "Document"} — every upload is kept with who uploaded it and when.
            The newest version is what the register shows.
          </DialogDescription>
        </DialogHeader>

        {versionsQ.isLoading ? (
          <Skeleton className="h-28 w-full" />
        ) : versionsQ.isError ? (
          <InlineErrorMessage
            message={versionsQ.error instanceof Error ? versionsQ.error.message : "Could not load versions."}
            error={versionsQ.error}
            onRetry={() => void versionsQ.refetch()}
          />
        ) : rows.length === 0 ? (
          <p className="rounded-lg border p-3 text-sm text-muted-foreground">
            No versions recorded yet. The next upload starts the chain.
          </p>
        ) : (
          <ol className="divide-y rounded-lg border">
            {rows.map((v) => (
              <li key={v.id} className="flex flex-wrap items-center justify-between gap-2 px-3 py-2.5 text-sm">
                <div className="min-w-0">
                  <p className="flex items-center gap-2 font-medium">
                    Version {v.versionNumber}
                    {v.current && <Badge variant="outline" className="text-xs">Current</Badge>}
                  </p>
                  <p className="truncate text-xs text-muted-foreground">
                    {fmtDateTime(v.createdAt)} · {v.uploadedBy} · {fmtBytes(v.sizeBytes ?? 0)}
                  </p>
                  {v.note && <p className="mt-0.5 line-clamp-2 text-xs text-muted-foreground">{v.note}</p>}
                </div>
                <Button variant="outline" size="sm" onClick={() => void download(v)}>
                  <Download className="mr-1 h-3.5 w-3.5" /> Download
                </Button>
              </li>
            ))}
          </ol>
        )}

        {canWrite && (
          <div className="space-y-3 rounded-lg border bg-muted/30 p-3">
            <p className="text-sm font-medium">Upload a new version</p>
            <div className="flex flex-wrap items-center gap-2">
              <input
                ref={fileInputRef}
                type="file"
                className="sr-only"
                accept=".pdf,.png,.jpg,.jpeg,.txt,.doc,.docx,.xls,.xlsx"
                onChange={(e) => pickFile(e.target.files?.[0] ?? null)}
              />
              <Button variant="outline" size="sm" onClick={() => fileInputRef.current?.click()}>
                <Upload className="mr-1 h-3.5 w-3.5" /> Choose file
              </Button>
              <span className="truncate text-xs text-muted-foreground">
                {file ? `${file.name} · ${fmtBytes(file.size)}` : "PDF, image, text or Office file up to 5 MB"}
              </span>
            </div>
            <div className="space-y-1.5">
              <Label htmlFor={`version-note-${documentId}`}>Reason (optional)</Label>
              <Input
                id={`version-note-${documentId}`}
                value={note}
                maxLength={500}
                onChange={(e) => setNote(e.target.value)}
                placeholder="e.g. renewed certificate for 2027"
              />
            </div>
            <DialogFooter>
              <MutButton loading={upload.isPending} disabled={!file} onClick={() => upload.mutate()}>
                Upload version
              </MutButton>
            </DialogFooter>
          </div>
        )}
      </DialogContent>
    </Dialog>
  );
}
