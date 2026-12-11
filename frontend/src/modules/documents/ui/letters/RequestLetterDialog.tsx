"use client";

import { useState } from "react";
import type { LetterTemplateDTO } from "@/modules/documents/types";
import { EmptyState } from "@/components/shared/EmptyState";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { MutButton } from "@/components/shared/MutButton";
import { Button } from "@/components/ui/button";
import {
  Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Textarea } from "@/components/ui/textarea";
import { kindLabel } from "./letter-constants";

export function RequestLetterDialog({
  open,
  onOpenChange,
  templates,
  loading,
  error,
  onRetry,
  submitting,
  onSubmit,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  templates: LetterTemplateDTO[];
  loading: boolean;
  error: string | null;
  onRetry: () => void;
  submitting: boolean;
  onSubmit: (templateId: string, note?: string) => void;
}) {
  const [templateId, setTemplateId] = useState("");
  const [note, setNote] = useState("");

  // Reset the form each time the dialog opens (guarded render-phase reset).
  const [seeded, setSeeded] = useState(false);
  if (open !== seeded) {
    setSeeded(open);
    if (open) {
      setTemplateId("");
      setNote("");
    }
  }

  const selected = templates.find((t) => t.id === templateId) ?? null;

  return (
    <Dialog open={open} onOpenChange={(o) => { if (!submitting) onOpenChange(o); }}>
      <DialogContent className="sm:max-w-md rounded-lg">
        <DialogHeader>
          <DialogTitle>Request a letter</DialogTitle>
          <DialogDescription>HR reviews the request and issues the letter with an official serial number.</DialogDescription>
        </DialogHeader>
        <div className="space-y-4">
          {loading ? (
            <p className="text-sm text-muted-foreground">Loading templates…</p>
          ) : error ? (
            <InlineErrorMessage message={error} onRetry={onRetry} />
          ) : templates.length === 0 ? (
            <EmptyState
              className="border-0 bg-transparent py-8"
              title="No active letter templates"
              description="HR has not published any letter templates yet."
            />
          ) : (
            <div className="space-y-1.5">
              <Label htmlFor="lr-template">Template</Label>
              <Select value={templateId} onValueChange={setTemplateId}>
                <SelectTrigger id="lr-template" className="w-full">
                  <SelectValue placeholder="Choose a letter template" />
                </SelectTrigger>
                <SelectContent>
                  {templates.map((t) => (
                    <SelectItem key={t.id} value={t.id}>
                      {t.name} · {kindLabel(t.kind)}
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
              {selected && (
                <p className="text-xs text-muted-foreground">
                  {selected.requiresApproval
                    ? "This letter requires HR approval before it is issued."
                    : "HR issues this letter directly on request."}
                </p>
              )}
            </div>
          )}
          <div className="space-y-1.5">
            <Label htmlFor="lr-note">
              Note <span className="text-muted-foreground">(optional)</span>
            </Label>
            <Textarea
              id="lr-note"
              value={note}
              maxLength={300}
              rows={3}
              onChange={(e) => setNote(e.target.value)}
              placeholder="e.g. Required for a visa application"
            />
          </div>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)} disabled={submitting}>
            Cancel
          </Button>
          <MutButton loading={submitting} disabled={!templateId} onClick={() => onSubmit(templateId, note.trim() || undefined)}>
            Submit request
          </MutButton>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
