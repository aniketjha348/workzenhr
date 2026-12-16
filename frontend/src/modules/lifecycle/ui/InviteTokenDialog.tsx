"use client";

// WorkZen HR — Onboarding & Exit: show-once invite-token dialog (V14).
// The raw preboarding invite token is returned by the invite/reinvite
// endpoints exactly once — only its SHA-256 hash is persisted server-side,
// so it can never be recovered later. This dialog holds the token in
// component state only, offers copy-to-clipboard, and clears it on close.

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
import type { PreboardingDto } from "./lifecycle-v14-types";

export interface IssuedInvite {
  record: PreboardingDto;
  inviteToken: string;
}

export function InviteTokenDialog({
  issued,
  onOpenChange,
}: {
  issued: IssuedInvite | null;
  onOpenChange: (open: boolean) => void;
}) {
  const [copied, setCopied] = useState(false);
  const token = issued?.inviteToken ?? null;

  async function copyToken() {
    if (!token) return;
    try {
      await navigator.clipboard.writeText(token);
      setCopied(true);
      toast.success("Invite token copied.");
      window.setTimeout(() => setCopied(false), 2000);
    } catch {
      toast.error("Copy failed — select the token and copy it manually.");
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
          <DialogTitle>Invite token — shown once</DialogTitle>
          <DialogDescription>
            {issued
              ? `For ${issued.record.firstName ?? "the candidate"}${issued.record.email ? ` (${issued.record.email})` : ""}. Share it with the candidate out-of-band (email/chat) — no mail is sent automatically.`
              : ""}
          </DialogDescription>
        </DialogHeader>
        <div className="space-y-4">
          <p className="flex items-start gap-2 rounded-md border border-warning/30 bg-warning-subtle px-3 py-2.5 text-sm text-warning dark:border-warning/30 dark:bg-warning-subtle dark:text-warning">
            <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0" />
            <span>
              This token is displayed <strong>exactly once</strong>. Only its hash is stored, so it cannot be
              recovered after you close this dialog. Copy it now — if lost, re-invite the candidate to mint a new one.
            </span>
          </p>
          <div className="flex items-center gap-2">
            <Input
              readOnly
              value={token ?? ""}
              aria-label="Preboarding invite token"
              className="font-mono text-sm"
              onFocus={(e) => e.target.select()}
            />
            <Button variant="outline" onClick={() => void copyToken()} disabled={!token}>
              {copied ? <Check className="mr-1.5 h-4 w-4 text-success" /> : <Copy className="mr-1.5 h-4 w-4" />}
              {copied ? "Copied" : "Copy"}
            </Button>
          </div>
          {issued?.record.inviteExpiresAt && (
            <p className="text-xs text-muted-foreground">
              Invite expires {fmtDateTime(issued.record.inviteExpiresAt)}. Re-inviting mints a fresh token and resets
              the expiry.
            </p>
          )}
        </div>
        <DialogFooter>
          <Button onClick={() => onOpenChange(false)}>I&apos;ve saved it</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
