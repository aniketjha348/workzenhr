"use client";

// ESS document vault card (issue #116): a compact view of the employee's
// documents, letters and signature envelopes with a link to the full vault
// tab in the Documents module. Self-hides when the documents module is off or
// the vault is empty, so the ESS page stays focused.

import { useQuery } from "@tanstack/react-query";
import { FileSignature, FileText, FolderLock } from "lucide-react";
import { Link } from "@/components/layout/router.client";
import { api } from "@/shared/middleware/client-api.client";
import { useTenantSession } from "@/modules/auth/services/session-store.client";
import { fmtDate } from "@/shared/utils/format";
import type { EmployeeDocumentVaultDTO } from "@/modules/documents/types";
import { Badge } from "@/components/ui/badge";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { signatureStatusLabel } from "@/modules/documents/ui/document-lifecycle";

export function EssDocumentsCard() {
  const session = useTenantSession();
  const documentsOn = session?.tenant.features?.documents !== false;

  const vaultQ = useQuery({
    queryKey: ["documents", "mine"],
    queryFn: () => api.get<EmployeeDocumentVaultDTO>("/api/v1/tenant/documents/mine"),
    enabled: documentsOn,
  });

  if (!documentsOn || !vaultQ.data) return null;
  const vault = vaultQ.data;
  // Defensive against partial payloads (a proxy/fixture returning {}): the
  // ESS page must never crash because the vault response is incomplete.
  const signatureRequests = vault.signatureRequests ?? [];
  const documents = vault.documents ?? [];
  const letters = vault.letters ?? [];
  const openSignatures = signatureRequests.filter((s) => s.status === "SENT");
  const latestDocuments = documents.slice(0, 3);
  const issuedLetters = letters.filter((l) => l.status === "ISSUED").length;
  if (openSignatures.length === 0 && latestDocuments.length === 0 && issuedLetters === 0) return null;

  return (
    <Card className="shadow-xs">
      <CardHeader className="flex flex-row items-center justify-between gap-2 pb-2">
        <CardTitle as="h3" className="flex items-center gap-2 text-sm">
          <FolderLock className="h-4 w-4" aria-hidden /> My documents
        </CardTitle>
        <Link to="/app/documents?view=vault" className="text-xs font-medium text-primary-strong underline-offset-2 hover:underline">
          Open vault
        </Link>
      </CardHeader>
      <CardContent className="space-y-2 text-sm">
        {openSignatures.map((signature) => (
          <div key={signature.id} className="flex items-center justify-between gap-2 rounded-md border px-2.5 py-1.5">
            <span className="flex min-w-0 items-center gap-1.5">
              <FileSignature className="h-3.5 w-3.5 shrink-0 text-warning" aria-hidden />
              <span className="truncate">{signature.subject}</span>
            </span>
            <Badge variant="outline" className="shrink-0 text-xs">
              {signatureStatusLabel(signature.status)}
            </Badge>
          </div>
        ))}
        {latestDocuments.map((document) => (
          <div key={document.id} className="flex items-center justify-between gap-2 rounded-md border px-2.5 py-1.5">
            <span className="flex min-w-0 items-center gap-1.5">
              <FileText className="h-3.5 w-3.5 shrink-0 text-muted-foreground" aria-hidden />
              <span className="truncate">{document.name}</span>
            </span>
            <span className="shrink-0 text-xs text-muted-foreground">{fmtDate(document.createdAt)}</span>
          </div>
        ))}
        {issuedLetters > 0 && (
          <p className="text-xs text-muted-foreground">
            {issuedLetters} issued letter{issuedLetters === 1 ? "" : "s"} available in the vault.
          </p>
        )}
      </CardContent>
    </Card>
  );
}
