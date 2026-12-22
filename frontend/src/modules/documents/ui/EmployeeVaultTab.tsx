"use client";

// ESS document vault (issue #116): GET /api/v1/tenant/documents/mine
// The employee sees what they own or signed and can re-download it anytime.
// Read-only: no permissions beyond the tenant session are required, and the
// backend scopes everything to the caller's own employee profile.

import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { toast } from "sonner";
import { Download, FileSignature, FileText, FolderLock } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { useTenantSession } from "@/modules/auth/services/session-store.client";
import { fmtDate } from "@/shared/utils/format";
import type { EmployeeDocumentVaultDTO, LetterRequestDTO } from "@/modules/documents/types";
import { EmptyState } from "@/components/shared/EmptyState";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";
import { LetterModal } from "./letters/LetterModal";
import { signatureStatusLabel } from "./document-lifecycle";

export function EmployeeVaultTab() {
  const session = useTenantSession();
  const tenantName = session?.tenant.name ?? "Your company";
  const [viewing, setViewing] = useState<LetterRequestDTO | null>(null);

  const vaultQ = useQuery({
    queryKey: ["documents", "mine"],
    queryFn: () => api.get<EmployeeDocumentVaultDTO>("/api/v1/tenant/documents/mine"),
  });

  async function download(id: string, name: string) {
    try {
      await api.download(`/api/v1/tenant/documents/${id}/download`, name);
    } catch (err) {
      toast.error(err instanceof Error ? err.message : "Download failed.");
    }
  }

  if (vaultQ.isLoading) {
    return <Skeleton className="h-48 w-full" />;
  }
  if (vaultQ.isError) {
    return (
      <InlineErrorMessage
        message={vaultQ.error instanceof Error ? vaultQ.error.message : "Could not load your documents."}
        error={vaultQ.error}
        onRetry={() => void vaultQ.refetch()}
      />
    );
  }

  const vault = vaultQ.data;
  const documents = vault?.documents ?? [];
  const letters = vault?.letters ?? [];
  const signatures = vault?.signatureRequests ?? [];
  const empty = documents.length === 0 && letters.length === 0 && signatures.length === 0;

  if (empty) {
    return (
      <EmptyState
        icon={FolderLock}
        title="Your vault is empty"
        description="Documents HR shares with you, letters you requested and signature requests appear here."
      />
    );
  }

  return (
    <div className="space-y-4">
      {signatures.length > 0 && (
        <section className="space-y-2">
          <h2 className="flex items-center gap-2 text-sm font-semibold">
            <FileSignature className="h-4 w-4" aria-hidden /> Signature requests
          </h2>
          <ul className="divide-y rounded-lg border">
            {signatures.map((signature) => (
              <li key={signature.id} className="flex flex-wrap items-center justify-between gap-2 px-3 py-2.5 text-sm">
                <div className="min-w-0">
                  <p className="truncate font-medium">{signature.subject}</p>
                  <p className="truncate text-xs text-muted-foreground">
                    Envelope {signature.envelopeId} · sent {fmtDate(signature.sentAt)}
                  </p>
                </div>
                <div className="flex items-center gap-2">
                  <Badge variant="outline" className="text-xs">{signatureStatusLabel(signature.status)}</Badge>
                  {signature.signedDocumentId && (
                    <Button
                      variant="outline"
                      size="sm"
                      onClick={() => void download(signature.signedDocumentId as string, "signed-copy.pdf")}
                    >
                      <Download className="mr-1 h-3.5 w-3.5" /> Signed copy
                    </Button>
                  )}
                </div>
              </li>
            ))}
          </ul>
        </section>
      )}

      {documents.length > 0 && (
        <section className="space-y-2">
          <h2 className="flex items-center gap-2 text-sm font-semibold">
            <FileText className="h-4 w-4" aria-hidden /> Your documents
          </h2>
          <ul className="divide-y rounded-lg border">
            {documents.map((document) => (
              <li key={document.id} className="flex flex-wrap items-center justify-between gap-2 px-3 py-2.5 text-sm">
                <div className="min-w-0">
                  <p className="truncate font-medium">{document.name}</p>
                  <p className="text-xs text-muted-foreground">
                    {document.category.replace(/_/g, " ").toLowerCase()} · uploaded {fmtDate(document.createdAt)}
                  </p>
                </div>
                <Button variant="outline" size="sm" onClick={() => void download(document.id, document.name)}>
                  <Download className="mr-1 h-3.5 w-3.5" /> Download
                </Button>
              </li>
            ))}
          </ul>
        </section>
      )}

      {letters.length > 0 && (
        <section className="space-y-2">
          <h2 className="flex items-center gap-2 text-sm font-semibold">
            <FileText className="h-4 w-4" aria-hidden /> Your letters
          </h2>
          <ul className="divide-y rounded-lg border">
            {letters.map((letter) => (
              <li key={letter.id} className="flex flex-wrap items-center justify-between gap-2 px-3 py-2.5 text-sm">
                <div className="min-w-0">
                  <p className="truncate font-medium">{letter.templateName ?? "Letter"}</p>
                  <p className="text-xs text-muted-foreground">
                    {letter.serialNumber ?? "Not issued"} · {letter.status.toLowerCase()}
                    {letter.signatureStatus ? ` · signature ${letter.signatureStatus.toLowerCase()}` : ""}
                  </p>
                </div>
                {letter.status === "ISSUED" && (
                  <Button variant="outline" size="sm" onClick={() => setViewing(letter)}>
                    View
                  </Button>
                )}
              </li>
            ))}
          </ul>
        </section>
      )}

      <LetterModal request={viewing} open={!!viewing} onOpenChange={(o) => !o && setViewing(null)} tenantName={tenantName} />
    </div>
  );
}
