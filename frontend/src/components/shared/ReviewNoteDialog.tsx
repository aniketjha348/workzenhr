"use client";

import { useId, useState, type ReactNode } from "react";
import { Button } from "@/components/ui/button";
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Label } from "@/components/ui/label";
import { Textarea } from "@/components/ui/textarea";
import { MutButton } from "./MutButton";

// ---------- ReviewNoteDialog (approve/reject with optional note) ----------

export type ReviewNoteDialogProps = {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  title: string;
  description?: ReactNode;
  /** Extra block between the header and the note field (e.g. expenses receipt/description). */
  extra?: ReactNode;
  /**
   * Rendered verbatim in a muted span right after the "Note" label when
   * non-empty — include the leading space, e.g. " (optional)". The CALLER
   * computes it per action/domain (leave: reject only; expenses: always),
   * so this component stays copy-agnostic. Omit or "" for no suffix.
   */
  optionalSuffix?: string;
  placeholderApprove: string;
  placeholderReject: string;
  action: "approve" | "reject";
  confirmLabel: string;
  loading: boolean;
  /**
   * When true the confirm button stays disabled until a non-blank note is
   * typed (rejections always need a reason). Default false keeps the
   * approve/reject-with-optional-note behaviour for callers that do not pass it.
   */
  noteRequired?: boolean;
  /** Called with the trimmed note (undefined when blank). Does NOT close — see below. */
  onConfirm: (note?: string) => void;
};

/**
 * Approve/reject dialog with an optional review note (dedupe of the leave
 * and expenses clones; callers pass their own title/description/extra/
 * placeholders verbatim).
 *
 * Mount pattern: the note-holding inner form is rendered only while
 * `open` (`open && <ReviewNoteDialogForm/>` inside DialogContent), so
 * closing unmounts it and every reopen starts with a fresh, empty note —
 * no lastKey/seeding state. Callers may keep this dialog always-mounted
 * (open derived from nullable state) or mount it conditionally; both
 * reset, because the inner form unmounts whenever `open` goes false.
 *
 * Close guard: the Radix `onOpenChange` wrapper ignores close requests
 * while `loading` — Esc, overlay click and the X all route through it —
 * and Cancel is disabled while loading. Confirm calls
 * `onConfirm(note.trim() || undefined)` and does NOT close itself: the
 * caller closes on mutation success by calling its own
 * `onOpenChange(false)` directly (or clearing the state behind `open`),
 * which bypasses the guard — intentional, same semantics as FormDialog.
 * On failure nothing closes and the typed note is preserved.
 */
export function ReviewNoteDialog({
  open,
  onOpenChange,
  title,
  description,
  extra,
  optionalSuffix,
  placeholderApprove,
  placeholderReject,
  action,
  confirmLabel,
  loading,
  noteRequired,
  onConfirm,
}: ReviewNoteDialogProps) {
  const handleOpenChange = (next: boolean) => {
    if (!next && loading) return;
    onOpenChange(next);
  };
  return (
    <Dialog open={open} onOpenChange={handleOpenChange}>
      <DialogContent className="sm:max-w-md">
        {open && (
          <ReviewNoteDialogForm
            title={title}
            description={description}
            extra={extra}
            optionalSuffix={optionalSuffix}
            placeholderApprove={placeholderApprove}
            placeholderReject={placeholderReject}
            action={action}
            confirmLabel={confirmLabel}
            loading={loading}
            noteRequired={noteRequired}
            onConfirm={onConfirm}
            onOpenChange={handleOpenChange}
          />
        )}
      </DialogContent>
    </Dialog>
  );
}

function ReviewNoteDialogForm({
  title,
  description,
  extra,
  optionalSuffix,
  placeholderApprove,
  placeholderReject,
  action,
  confirmLabel,
  loading,
  noteRequired,
  onConfirm,
  onOpenChange,
}: Omit<ReviewNoteDialogProps, "open">) {
  const [note, setNote] = useState("");
  const noteId = `review-note-${useId()}`;
  return (
    <>
      <DialogHeader>
        <DialogTitle>{title}</DialogTitle>
        {description && <DialogDescription>{description}</DialogDescription>}
      </DialogHeader>
      {extra}
      <div className="space-y-1.5">
        <Label htmlFor={noteId}>
          Note{optionalSuffix && <span className="text-muted-foreground">{optionalSuffix}</span>}
          {noteRequired && <span className="text-danger" aria-hidden="true"> *</span>}
        </Label>
        <Textarea
          id={noteId}
          value={note}
          onChange={(e) => setNote(e.target.value)}
          placeholder={action === "reject" ? placeholderReject : placeholderApprove}
          rows={3}
          aria-required={noteRequired || undefined}
        />
      </div>
      <DialogFooter>
        <Button variant="outline" disabled={loading} onClick={() => onOpenChange(false)}>
          Cancel
        </Button>
        <MutButton
          loading={loading}
          disabled={noteRequired && !note.trim()}
          variant={action === "reject" ? "destructive" : "default"}
          onClick={() => onConfirm(note.trim() || undefined)}
        >
          {confirmLabel}
        </MutButton>
      </DialogFooter>
    </>
  );
}
