"use client";

import { useState } from "react";
import type { LetterRequestDTO } from "@/modules/documents/types";
import { fmtDate } from "@/shared/utils/format";
import { MutButton } from "@/components/shared/MutButton";
import { Button } from "@/components/ui/button";
import {
  Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
import { Label } from "@/components/ui/label";
import { Textarea } from "@/components/ui/textarea";
import type { LetterAction } from "./letter-request-shared";

export function ActionDialog({
  state,
  loading,
  onClose,
  onConfirm,
}: {
  state: { act: LetterAction; request: LetterRequestDTO } | null;
  loading: boolean;
  onClose: () => void;
  onConfirm: (act: LetterAction, request: LetterRequestDTO, reviewNote?: string) => void;
}) {
  const [note, setNote] = useState("");
  const [lastKey, setLastKey] = useState<string | null>(null);
  const key = state ? `${state.request.id}:${state.act}` : null;
  if (key !== lastKey) {
    setLastKey(key);
    setNote("");
  }
  if (!state || !key) return null;

  const { act, request } = state;
  const isIssue = act === "issue";

  return (
    <Dialog open onOpenChange={(open) => { if (!open && !loading) onClose(); }}>
      <DialogContent className="sm:max-w-md rounded-lg">
        <DialogHeader>
          <DialogTitle>{isIssue ? "Issue letter" : act === "approve" ? "Approve request" : "Reject request"}</DialogTitle>
          <DialogDescription>
            {request.employeeName} · {request.templateName} · requested {fmtDate(request.createdAt)}
          </DialogDescription>
        </DialogHeader>
        {isIssue ? (
          <p className="text-sm leading-relaxed text-muted-foreground">
            The letter body is rendered from the template with {request.employeeName}&apos;s current employee data, and a
            per-year serial number (LTR-YYYY-####) is assigned automatically. The employee is notified once issued.
          </p>
        ) : (
          <div className="space-y-1.5">
            <Label htmlFor="letter-review-note">
              Note <span className="text-muted-foreground">(optional)</span>
            </Label>
            <Textarea
              id="letter-review-note"
              value={note}
              maxLength={300}
              rows={3}
              onChange={(e) => setNote(e.target.value)}
              placeholder={
                act === "reject"
                  ? "e.g. Experience letters are issued only after the exit process"
                  : "Optional note for the employee"
              }
            />
          </div>
        )}
        <DialogFooter>
          <Button variant="outline" onClick={onClose} disabled={loading}>
            Cancel
          </Button>
          <MutButton
            loading={loading}
            variant={act === "reject" ? "destructive" : "default"}
            onClick={() => onConfirm(act, request, note.trim() || undefined)}
          >
            {isIssue ? "Issue letter" : act === "approve" ? "Approve" : "Reject"}
          </MutButton>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
