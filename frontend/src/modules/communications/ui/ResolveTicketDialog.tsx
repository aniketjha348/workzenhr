"use client";

// Resolve-ticket dialog. Split from `helpdesk-bits.tsx` per plan section 6 (Wave 4);
// renamed ResolveDialog -> ResolveTicketDialog per the §6 target name.
import { useState } from "react";
import type { TicketDTO } from "@/modules/communications/types";
import { MutButton } from "@/components/shared/MutButton";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Label } from "@/components/ui/label";
import { Textarea } from "@/components/ui/textarea";

// ---------- Resolve ----------

export function ResolveTicketDialog({
  ticket,
  loading,
  onClose,
  onConfirm,
}: {
  ticket: TicketDTO | null;
  loading: boolean;
  onClose: () => void;
  onConfirm: (resolution: string) => void;
}) {
  const [note, setNote] = useState("");
  const [lastKey, setLastKey] = useState<string | null>(null);
  const key = ticket?.id ?? null;
  if (key !== lastKey) {
    setLastKey(key);
    setNote("");
  }
  if (!ticket) return null;

  const trimmed = note.trim();
  const valid = trimmed.length >= 5 && trimmed.length <= 1000;

  return (
    <Dialog open onOpenChange={(o) => !o && !loading && onClose()}>
      <DialogContent className="sm:max-w-md">
        <DialogHeader>
          <DialogTitle>Resolve ticket #{ticket.code}</DialogTitle>
          <DialogDescription>
            {ticket.subject} · raised by {ticket.requesterName}
          </DialogDescription>
        </DialogHeader>
        <div className="rounded-md bg-muted/40 px-3 py-2 text-sm text-muted-foreground">
          <p className="line-clamp-2">{ticket.body}</p>
        </div>
        <div className="space-y-1.5">
          <Label htmlFor="ticket-resolution">Resolution note</Label>
          <Textarea
            id="ticket-resolution"
            rows={4}
            maxLength={1000}
            value={note}
            onChange={(e) => setNote(e.target.value)}
            placeholder="What was done to fix this? Shared with the requester."
          />
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={onClose}>
            Cancel
          </Button>
          <MutButton loading={loading} disabled={!valid} onClick={() => onConfirm(trimmed)}>
            Resolve
          </MutButton>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
