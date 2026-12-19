"use client";

// E-sign flow (issue #116), UI states first and a provider adapter behind:
//   GET   /api/v1/tenant/documents/signature-requests?subjectType=&subjectId=
//   POST  /api/v1/tenant/documents/signature-requests
//   PATCH /api/v1/tenant/documents/signature-requests/{id}   SIGN|DECLINE|VOID
//   POST  /api/v1/tenant/documents/signature-requests/{id}/signed-copy (multipart)
// The manual provider mints an envelope id; no external e-sign call happens
// yet, so HR records the signer outcome and returns the signed PDF.

import { useRef, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Check, FileSignature, Plus, Trash2, Upload, X } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { fmtDateTime } from "@/shared/utils/format";
import type { DocumentSignatureRequestDTO } from "@/modules/documents/types";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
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
import { Textarea } from "@/components/ui/textarea";
import { isOpenEnvelope, nextPendingSigner, signatureStatusLabel, signatureTone } from "./document-lifecycle";

const MAX_BYTES = 5 * 1024 * 1024;
const BASE = "/api/v1/tenant/documents/signature-requests";

export type SignatureSubjectType = "DOCUMENT" | "LETTER_REQUEST" | "OFFER";

export function SignatureDialog({
  open,
  onOpenChange,
  subjectType,
  subjectId,
  subjectTitle,
  canManage,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  subjectType: SignatureSubjectType;
  subjectId: string;
  subjectTitle: string;
  canManage: boolean;
}) {
  const qc = useQueryClient();
  const fileInputRef = useRef<HTMLInputElement>(null);
  const [signers, setSigners] = useState([{ name: "", email: "" }]);
  const [message, setMessage] = useState("");
  const [signedFile, setSignedFile] = useState<File | null>(null);
  const [confirm, setConfirm] = useState<"DECLINE" | "VOID" | null>(null);

  const seedKey = open ? `${subjectType}:${subjectId}` : null;
  const [seeded, setSeeded] = useState<string | null>(null);
  if (seedKey !== seeded) {
    setSeeded(seedKey);
    setSigners([{ name: "", email: "" }]);
    setMessage("");
    setSignedFile(null);
    setConfirm(null);
  }

  const requestsQ = useQuery({
    queryKey: ["documents", "signature", subjectType, subjectId],
    queryFn: () =>
      api.get<DocumentSignatureRequestDTO[]>(
        `${BASE}?subjectType=${encodeURIComponent(subjectType)}&subjectId=${encodeURIComponent(subjectId)}`
      ),
    enabled: open && !!subjectId,
  });

  const latest = (requestsQ.data ?? [])[0] ?? null;
  const openEnvelope = latest ? isOpenEnvelope(latest.status) : false;
  const nextSigner = nextPendingSigner(latest?.signers);

  const invalidate = () => {
    void qc.invalidateQueries({ queryKey: ["documents", "signature", subjectType, subjectId] });
    void qc.invalidateQueries({ queryKey: ["letters"] });
    void qc.invalidateQueries({ queryKey: ["lifecycle", "offers"] });
  };

  const filledSigners = signers
    .map((s) => ({ name: s.name.trim(), email: s.email.trim() }))
    .filter((s) => s.name || s.email);
  const hasIncompleteSigner = filledSigners.some((s) => !s.name || !s.email);
  const hasInvalidEmail = filledSigners.some((s) => s.email && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(s.email));

  const send = useMutation({
    mutationFn: () =>
      api.post<DocumentSignatureRequestDTO>(BASE, {
        subjectType,
        subjectId,
        subject: subjectTitle,
        message: message.trim() || null,
        signers: filledSigners,
      }),
    onSuccess: () => {
      toast.success("Sent for signature.");
      setSigners([{ name: "", email: "" }]);
      setMessage("");
      invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const transition = useMutation({
    mutationFn: ({ action }: { action: "SIGN" | "DECLINE" | "VOID" }) =>
      api.patch<DocumentSignatureRequestDTO>(`${BASE}/${latest?.id}`, { action }),
    onSuccess: (_data, vars) => {
      toast.success(vars.action === "SIGN" ? "Signer marked signed." : vars.action === "DECLINE" ? "Signature declined." : "Request voided.");
      setConfirm(null);
      invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const signedCopy = useMutation({
    mutationFn: () => {
      const fd = new FormData();
      fd.append("file", signedFile as File);
      return api.postForm(`${BASE}/${latest?.id}/signed-copy`, fd);
    },
    onSuccess: () => {
      toast.success("Signed copy stored in the documents register.");
      setSignedFile(null);
      void qc.invalidateQueries({ queryKey: ["documents"] });
      invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  async function downloadSigned() {
    if (!latest?.signedDocumentId) return;
    try {
      await api.download(`/api/v1/tenant/documents/${latest.signedDocumentId}/download`, "signed-copy.pdf");
    } catch (err) {
      toast.error(err instanceof Error ? err.message : "Download failed.");
    }
  }

  const canSend =
    canManage && !openEnvelope && filledSigners.length > 0 && !hasIncompleteSigner && !hasInvalidEmail;

  return (
    <>
      <Dialog open={open} onOpenChange={onOpenChange}>
        <DialogContent className="max-h-[85vh] overflow-y-auto sm:max-w-xl">
          <DialogHeader>
            <DialogTitle className="flex items-center gap-2">
              <FileSignature className="h-4 w-4" aria-hidden />
              Signature
            </DialogTitle>
            <DialogDescription>
              {subjectTitle} — send-to-signer list and envelope status. The provider adapter is
              manual today: HR records the outcome and uploads the returned signed PDF.
            </DialogDescription>
          </DialogHeader>

          {requestsQ.isLoading ? (
            <Skeleton className="h-28 w-full" />
          ) : requestsQ.isError ? (
            <InlineErrorMessage
              message={requestsQ.error instanceof Error ? requestsQ.error.message : "Could not load the signature request."}
              error={requestsQ.error}
              onRetry={() => void requestsQ.refetch()}
            />
          ) : latest ? (
            <div className="space-y-3">
              <div className="flex flex-wrap items-center justify-between gap-2 rounded-lg border p-3">
                <div className="min-w-0">
                  <p className="flex flex-wrap items-center gap-2 text-sm font-medium">
                    <SignatureBadge status={latest.status} />
                    <span className="font-mono text-xs text-muted-foreground">{latest.envelopeId}</span>
                  </p>
                  <p className="mt-0.5 text-xs text-muted-foreground">
                    Sent {fmtDateTime(latest.sentAt)}
                    {latest.completedAt ? ` · completed ${fmtDateTime(latest.completedAt)}` : ""} · {latest.provider}
                  </p>
                </div>
                {latest.signedDocumentId && (
                  <Button variant="outline" size="sm" onClick={() => void downloadSigned()}>
                    Signed PDF
                  </Button>
                )}
              </div>

              {latest.message && <p className="text-sm text-muted-foreground">“{latest.message}”</p>}

              <ol className="divide-y rounded-lg border">
                {latest.signers.map((signer) => (
                  <li key={signer.id} className="flex items-center justify-between gap-2 px-3 py-2 text-sm">
                    <div className="min-w-0">
                      <p className="truncate font-medium">{signer.signerName}</p>
                      <p className="truncate text-xs text-muted-foreground">{signer.signerEmail}</p>
                    </div>
                    <div className="text-right">
                      <Badge variant="outline" className="text-xs">{signer.status}</Badge>
                      {signer.signedAt && (
                        <p className="mt-0.5 text-xs text-muted-foreground">{fmtDateTime(signer.signedAt)}</p>
                      )}
                    </div>
                  </li>
                ))}
              </ol>

              {canManage && openEnvelope && (
                <div className="flex flex-wrap gap-2">
                  <MutButton
                    size="sm"
                    loading={transition.isPending && transition.variables?.action === "SIGN"}
                    disabled={!nextSigner || transition.isPending}
                    onClick={() => transition.mutate({ action: "SIGN" })}
                  >
                    <Check className="mr-1 h-3.5 w-3.5" />
                    {nextSigner ? `Mark ${nextSigner.signerName} signed` : "No signer left"}
                  </MutButton>
                  <Button
                    size="sm"
                    variant="outline"
                    className="text-danger hover:text-danger"
                    disabled={transition.isPending}
                    onClick={() => setConfirm("DECLINE")}
                  >
                    <X className="mr-1 h-3.5 w-3.5" /> Decline
                  </Button>
                  <Button size="sm" variant="ghost" disabled={transition.isPending} onClick={() => setConfirm("VOID")}>
                    Void
                  </Button>
                </div>
              )}

              {canManage && latest.status === "SIGNED" && !latest.signedDocumentId && (
                <div className="space-y-2 rounded-lg border bg-muted/30 p-3">
                  <p className="text-sm font-medium">Return the signed PDF</p>
                  <input
                    ref={fileInputRef}
                    type="file"
                    className="sr-only"
                    accept=".pdf,.png,.jpg,.jpeg"
                    onChange={(e) => {
                      const f = e.target.files?.[0] ?? null;
                      if (f && f.size > MAX_BYTES) {
                        toast.error("Documents are limited to 5 MB.");
                        return;
                      }
                      setSignedFile(f);
                    }}
                  />
                  <div className="flex flex-wrap items-center gap-2">
                    <Button variant="outline" size="sm" onClick={() => fileInputRef.current?.click()}>
                      <Upload className="mr-1 h-3.5 w-3.5" /> Choose signed file
                    </Button>
                    <span className="truncate text-xs text-muted-foreground">
                      {signedFile ? signedFile.name : "PDF or scanned image up to 5 MB"}
                    </span>
                    <MutButton
                      size="sm"
                      loading={signedCopy.isPending}
                      disabled={!signedFile}
                      onClick={() => signedCopy.mutate()}
                    >
                      Upload
                    </MutButton>
                  </div>
                </div>
              )}
            </div>
          ) : (
            <p className="rounded-lg border p-3 text-sm text-muted-foreground">
              No signature request yet for this record.
            </p>
          )}

          {canManage && !openEnvelope && (!latest || latest.status === "DECLINED" || latest.status === "VOIDED") && (
            <div className="space-y-3 rounded-lg border bg-muted/30 p-3">
              <p className="text-sm font-medium">Send for signature</p>
              <div className="space-y-2">
                {signers.map((signer, index) => (
                  <div key={index} className="flex flex-wrap items-center gap-2">
                    <Input
                      aria-label={`Signer ${index + 1} name`}
                      placeholder="Name"
                      value={signer.name}
                      onChange={(e) => setSigners((rows) =>
                        rows.map((row, i) => (i === index ? { ...row, name: e.target.value } : row)))}
                      className="min-w-32 flex-1"
                    />
                    <Input
                      aria-label={`Signer ${index + 1} email`}
                      placeholder="email@example.com"
                      type="email"
                      value={signer.email}
                      onChange={(e) => setSigners((rows) =>
                        rows.map((row, i) => (i === index ? { ...row, email: e.target.value } : row)))}
                      className="min-w-44 flex-1"
                    />
                    {signers.length > 1 && (
                      <Button
                        variant="ghost"
                        size="icon"
                        aria-label={`Remove signer ${index + 1}`}
                        onClick={() => setSigners((rows) => rows.filter((_, i) => i !== index))}
                      >
                        <Trash2 className="h-4 w-4" />
                      </Button>
                    )}
                  </div>
                ))}
                {hasIncompleteSigner && (
                  <p className="text-xs text-danger" role="alert">
                    Enter both a name and email for every signer row before sending.
                  </p>
                )}
                {!hasIncompleteSigner && hasInvalidEmail && (
                  <p className="text-xs text-danger" role="alert">
                    Enter a valid email address for every signer.
                  </p>
                )}
                {signers.length < 10 && (
                  <Button
                    variant="outline"
                    size="sm"
                    onClick={() => setSigners((rows) => [...rows, { name: "", email: "" }])}
                  >
                    <Plus className="mr-1 h-3.5 w-3.5" /> Add signer
                  </Button>
                )}
              </div>
              <div className="space-y-1.5">
                <Label htmlFor={`signature-message-${subjectId}`}>Message (optional)</Label>
                <Textarea
                  id={`signature-message-${subjectId}`}
                  value={message}
                  maxLength={1000}
                  onChange={(e) => setMessage(e.target.value)}
                  placeholder="Please review and sign the attached letter."
                />
              </div>
              <DialogFooter>
                <MutButton loading={send.isPending} disabled={!canSend} onClick={() => send.mutate()}>
                  Send for signature
                </MutButton>
              </DialogFooter>
            </div>
          )}
        </DialogContent>
      </Dialog>

      <ConfirmDialog
        open={confirm !== null}
        onOpenChange={(o) => !o && setConfirm(null)}
        title={confirm === "DECLINE" ? "Decline this signature request?" : "Void this signature request?"}
        description={
          confirm === "DECLINE"
            ? "The envelope closes as declined; the record keeps the history."
            : "The envelope closes as voided and signers can no longer act on it."
        }
        confirmLabel={confirm === "DECLINE" ? "Decline" : "Void"}
        destructive
        onConfirm={async () => {
          if (confirm && !transition.isPending) {
            await transition.mutateAsync({ action: confirm });
          }
        }}
      />
    </>
  );
}

function SignatureBadge({ status }: { status: string }) {
  const tone = signatureTone(status);
  const className =
    tone === "success"
      ? "border-success/25 bg-success-subtle text-success"
      : tone === "warning"
        ? "border-warning/30 bg-warning-subtle text-warning"
        : tone === "danger"
          ? "border-danger/25 bg-danger-subtle text-danger"
          : "border-border bg-neutral-subtle text-muted-foreground";
  return <Badge variant="outline" className={className}>{signatureStatusLabel(status)}</Badge>;
}
