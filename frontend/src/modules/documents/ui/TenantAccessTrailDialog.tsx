"use client";

// Tenant-wide access trail for HR admins (issue #116):
//   GET /api/v1/tenant/documents/access-logs?documentId&action&actor&page&pageSize
// The underlying table is append-only (V2 trigger), so this viewer is the
// compliance answer to "who viewed/downloaded what".

import { useState } from "react";
import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { History, Search } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { fmtDateTime } from "@/shared/utils/format";
import type { DocumentAccessTrailPageResponse } from "@/modules/documents/types";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import {
  Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Skeleton } from "@/components/ui/skeleton";

const PAGE_SIZE = 20;

export function TenantAccessTrailDialog({
  open,
  onOpenChange,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
}) {
  const [action, setAction] = useState("ALL");
  const [actor, setActor] = useState("");
  const [page, setPage] = useState(1);

  const params = new URLSearchParams({ page: String(page), pageSize: String(PAGE_SIZE) });
  if (action !== "ALL") params.set("action", action);
  if (actor.trim()) params.set("actor", actor.trim().slice(0, 120));

  const trailQ = useQuery({
    queryKey: ["documents", "access-trail", action, actor.trim(), page],
    queryFn: () =>
      api.get<DocumentAccessTrailPageResponse>(`/api/v1/tenant/documents/access-logs?${params.toString()}`),
    enabled: open,
    placeholderData: keepPreviousData,
  });

  const data = trailQ.data;
  const rows = data?.rows ?? [];
  const totalPages = Math.max(1, Math.ceil((data?.total ?? 0) / PAGE_SIZE));

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-h-[85vh] overflow-y-auto sm:max-w-3xl">
        <DialogHeader>
          <DialogTitle className="flex items-center gap-2">
            <History className="h-4 w-4" aria-hidden />
            Access trail
          </DialogTitle>
          <DialogDescription>
            Every download across the workspace, newest first. Entries are append-only and
            cannot be edited or deleted.
          </DialogDescription>
        </DialogHeader>

        <div className="flex flex-wrap items-end gap-3">
          <div className="space-y-1.5">
            <Label id="trail-action-label">Action</Label>
            <Select
              value={action}
              onValueChange={(value) => {
                setAction(value);
                setPage(1);
              }}
            >
              <SelectTrigger aria-labelledby="trail-action-label" className="w-44">
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                <SelectItem value="ALL">All actions</SelectItem>
                <SelectItem value="DOWNLOAD">Download</SelectItem>
                <SelectItem value="DOWNLOAD_VERSION">Version download</SelectItem>
              </SelectContent>
            </Select>
          </div>
          <div className="min-w-44 flex-1 space-y-1.5">
            <Label htmlFor="trail-actor">Actor email</Label>
            <div className="relative">
              <Search className="pointer-events-none absolute left-2.5 top-1/2 h-4 w-4 -translate-y-1/2 text-muted-foreground" aria-hidden />
              <Input
                id="trail-actor"
                value={actor}
                onChange={(e) => {
                  setActor(e.target.value);
                  setPage(1);
                }}
                placeholder="Filter by who downloaded…"
                className="pl-8"
              />
            </div>
          </div>
        </div>

        {trailQ.isLoading ? (
          <Skeleton className="h-40 w-full" />
        ) : trailQ.isError ? (
          <InlineErrorMessage
            message={trailQ.error instanceof Error ? trailQ.error.message : "Could not load the access trail."}
            error={trailQ.error}
            onRetry={() => void trailQ.refetch()}
          />
        ) : rows.length === 0 ? (
          <p className="rounded-lg border p-3 text-sm text-muted-foreground">
            No downloads recorded for this filter yet.
          </p>
        ) : (
          <>
            <div className="divide-y rounded-lg border">
              {rows.map((row) => (
                <div key={row.id} className="grid gap-1 px-3 py-2.5 text-sm sm:grid-cols-[1fr_auto] sm:items-center">
                  <div className="min-w-0">
                    <p className="truncate font-medium">{row.documentName ?? `Document ${row.documentId.slice(0, 8)}`}</p>
                    <p className="truncate text-xs text-muted-foreground">
                      {row.actorEmail ?? `Member ${row.userId.slice(0, 8)}`} · {fmtDateTime(row.createdAt)}
                      {row.ip ? ` · IP ${row.ip}` : ""}
                      {row.documentVersionId ? " · old version" : ""}
                    </p>
                  </div>
                  <Badge variant="outline" className="w-fit text-xs">
                    {row.action === "DOWNLOAD" ? "Downloaded" : row.action === "DOWNLOAD_VERSION" ? "Version" : row.action.toLowerCase()}
                  </Badge>
                </div>
              ))}
            </div>
            <div className="flex items-center justify-between text-sm text-muted-foreground">
              <span>{data?.total ?? 0} entries</span>
              <div className="flex items-center gap-2">
                <Button variant="outline" size="sm" disabled={page <= 1} onClick={() => setPage((p) => Math.max(1, p - 1))}>
                  Previous
                </Button>
                <span className="tabular-nums">Page {page} of {totalPages}</span>
                <Button variant="outline" size="sm" disabled={page >= totalPages} onClick={() => setPage((p) => p + 1)}>
                  Next
                </Button>
              </div>
            </div>
          </>
        )}
      </DialogContent>
    </Dialog>
  );
}
