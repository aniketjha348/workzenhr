"use client";

// Payroll — contractor portal-token show-once dialog (slice F12, mirrors the
// lifecycle `InviteTokenDialog` pattern). The raw portal token is returned by
// POST /contractors/{id}/portal-token exactly once — only its SHA-256 hash is
// persisted server-side, so it can never be recovered later. This dialog
// holds the token in parent state only and the parent clears it on close
// (never persisted or re-displayed afterwards). Minting/rotating burns the
// previous token, so "revoke" = rotate: mint a fresh token and the old one
// stops working.

import { useState } from "react";
import { toast } from "sonner";
import { AlertTriangle, Check, Copy } from "lucide-react";
import { fmtDateTime } from "@/shared/utils/format";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import type { ContractorPortalTokenDTO } from "@/modules/payroll/types";
import { publicTokenLink } from "@/shared/utils/public-token";

export interface IssuedPortalToken extends ContractorPortalTokenDTO {
  /** Display-only context from the contractor row (not part of the wire DTO). */
  contractorName?: string | null;
  portalEmail?: string | null;
}

export function ContractorPortalTokenDialog({
  issued,
  onOpenChange,
}: {
  issued: IssuedPortalToken | null;
  onOpenChange: (open: boolean) => void;
}) {
  const [copied, setCopied] = useState(false);
  const [linkCopied, setLinkCopied] = useState(false);
  const token = issued?.portalToken ?? null;
  const expiresAt = issued?.portalTokenExpiresAt ?? null;
  // The portal page (/contractor) is what actually consumes the token; the
  // raw token alone leaves HR with nothing to send. The token rides in the
  // URL fragment (#t=), which browsers never send to servers — so proxy/CDN
  // access logs and the Referer header cannot capture it on the first hit.
  const portalLink =
    token && typeof window !== "undefined"
      ? `${window.location.origin}${publicTokenLink("/contractor", token)}`
      : null;

  async function copyToken() {
    if (!token) return;
    try {
      await navigator.clipboard.writeText(token);
      setCopied(true);
      toast.success("Portal token copied.");
      window.setTimeout(() => setCopied(false), 2000);
    } catch {
      toast.error("Copy failed — select the token and copy it manually.");
    }
  }

  async function copyLink() {
    if (!portalLink) return;
    try {
      await navigator.clipboard.writeText(portalLink);
      setLinkCopied(true);
      toast.success("Portal link copied — send it to the contractor.");
      window.setTimeout(() => setLinkCopied(false), 2000);
    } catch {
      toast.error("Copy failed — select the link and copy it manually.");
    }
  }

  return (
    <Dialog
      open={Boolean(issued)}
      onOpenChange={(open) => {
        if (!open) setCopied(false);
        onOpenChange(open);
      }}
    >
      <DialogContent className="sm:max-w-lg">
        <DialogHeader>
          <DialogTitle>Portal token — shown once</DialogTitle>
          <DialogDescription>
            {issued
              ? `For ${issued.contractorName ?? "the contractor"}${issued.portalEmail ? ` (${issued.portalEmail})` : ""}. Deliver it to the contractor out-of-band (email/chat) — no message is sent automatically.`
              : ""}
          </DialogDescription>
        </DialogHeader>
        <div className="space-y-4">
          {portalLink && (
            <div className="space-y-1.5">
              <p className="text-sm font-medium">Portal link</p>
              <p className="text-xs text-muted-foreground">
                Send this link to the contractor — it opens their payslip portal with the token already attached.
              </p>
              <div className="flex items-center gap-2">
                <Input
                  readOnly
                  value={portalLink}
                  aria-label="Contractor portal link"
                  className="font-mono text-xs"
                  onFocus={(e) => e.target.select()}
                />
                <Button variant="outline" onClick={() => void copyLink()}>
                  {linkCopied ? <Check className="mr-1.5 h-4 w-4 text-success" /> : <Copy className="mr-1.5 h-4 w-4" />}
                  {linkCopied ? "Copied" : "Copy link"}
                </Button>
              </div>
            </div>
          )}
          <p className="flex items-start gap-2 rounded-md border border-warning/30 bg-warning-subtle px-3 py-2.5 text-sm text-warning dark:border-warning/30 dark:bg-warning-subtle dark:text-warning">
            <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0" />
            <span>
              This token is displayed <strong>exactly once</strong>. Only its hash is stored, so it cannot be
              recovered after you close this dialog. Copy it now — if lost, mint a new token. Rotating burns the
              previous token, so to revoke access, rotate.
            </span>
          </p>
          <div className="flex items-center gap-2">
            <Input
              readOnly
              value={token ?? ""}
              aria-label="Contractor portal token"
              className="font-mono text-sm"
              onFocus={(e) => e.target.select()}
            />
            <Button variant="outline" onClick={() => void copyToken()} disabled={!token}>
              {copied ? <Check className="mr-1.5 h-4 w-4 text-success" /> : <Copy className="mr-1.5 h-4 w-4" />}
              {copied ? "Copied" : "Copy"}
            </Button>
          </div>
          {expiresAt ? (
            <p className="text-xs text-muted-foreground">
              Portal token expires {fmtDateTime(expiresAt)}. Rotating mints a fresh token and burns the previous one.
            </p>
          ) : (
            <p className="text-xs text-muted-foreground">
              No expiry set. Rotating mints a fresh token and burns the previous one.
            </p>
          )}
          <p className="text-xs text-muted-foreground">
            Prefer a code + password? Set a portal password from the contractor row — the contractor then signs in at
            {" "}<span className="font-mono">/contractor</span> with their contractor code instead of a link.
          </p>
        </div>
        <DialogFooter>
          <Button onClick={() => onOpenChange(false)}>I&apos;ve saved it</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
