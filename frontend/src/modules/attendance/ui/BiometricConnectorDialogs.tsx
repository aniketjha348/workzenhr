"use client";

// Biometric connector create + show-once token dialogs. Split out of
// BiometricTab.tsx; the tab owns the mutations and token state, these
// components own their local UI state (name input, clipboard copy).
import { useState } from "react";
import { toast } from "sonner";
import { Copy } from "lucide-react";
import { FormDialog } from "@/components/shared/FormDialog";
import { Button } from "@/components/ui/button";
import {
  Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import type { TokenMintedDto } from "./biometric-types";

export function BiometricConnectorDialog({
  open,
  onOpenChange,
  loading,
  onSave,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  loading: boolean;
  onSave: (name: string) => void;
}) {
  const [name, setName] = useState("");

  // Reset on open (guarded render-phase re-seed, same pattern as the FBP
  // dialogs) so the discard guard compares against the blank baseline.
  const seedKey = open ? "open" : null;
  const [seeded, setSeeded] = useState<string | null>(null);
  if (seedKey !== seeded) {
    setSeeded(seedKey);
    if (seedKey !== null) setName("");
  }
  const dirty = name !== "";

  return (
    <FormDialog
      open={open}
      onOpenChange={onOpenChange}
      title="Add connector"
      description="Name the LAN machine that will run the Workzen connector service. You mint its token next."
      maxWidth="md"
      dirty={dirty}
      submitting={loading}
      footer={null}
      onSubmit={() => {
        if (name.trim()) onSave(name);
      }}
    >
      <div className="space-y-1.5">
        <Label htmlFor="bio-connector-name">Connector name</Label>
        <Input
          id="bio-connector-name"
          value={name}
          onChange={(e) => setName(e.target.value)}
          placeholder="e.g. Gate-PC (office LAN)"
        />
      </div>
      <FormDialog.Footer>
        <FormDialog.Cancel />
        <FormDialog.Submit disabled={!name.trim()}>Create connector</FormDialog.Submit>
      </FormDialog.Footer>
    </FormDialog>
  );
}

export function BiometricTokenDialog({
  token,
  onClose,
}: {
  token: TokenMintedDto | null;
  onClose: () => void;
}) {
  const copyToken = async () => {
    if (!token) return;
    try {
      await navigator.clipboard.writeText(token.token);
      toast.success("Token copied.");
    } catch {
      toast.error("Copy failed — select and copy the token manually.");
    }
  };

  return (
    <Dialog open={token !== null} onOpenChange={(open) => { if (!open) onClose(); }}>
      <DialogContent className="sm:max-w-md">
        <DialogHeader>
          <DialogTitle>Connector token</DialogTitle>
          <DialogDescription>
            Shown once — Workzen HR stores only its hash. Copy it into the connector config now;
            rotating later invalidates this token.
          </DialogDescription>
        </DialogHeader>
        <div className="flex items-center gap-2">
          <code className="min-w-0 flex-1 truncate rounded-md border bg-muted px-3 py-2 text-xs">{token?.token}</code>
          <Button variant="outline" size="sm" onClick={() => void copyToken()}>
            <Copy className="mr-1 h-3.5 w-3.5" /> Copy
          </Button>
        </div>
        <DialogFooter>
          <Button onClick={onClose}>Done</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
