"use client";

import { useState } from "react";
import type { LetterTemplateDTO } from "@/modules/documents/types";
import { Button } from "@/components/ui/button";
import {
  Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Switch } from "@/components/ui/switch";
import { Textarea } from "@/components/ui/textarea";
import { MutButton } from "@/components/shared/MutButton";
import { LETTER_KINDS, LETTER_PLACEHOLDERS, kindLabel } from "./letter-constants";

// ---------- Template add / edit dialog ----------

export interface TemplateForm {
  name: string;
  kind: string;
  body: string;
  requiresApproval: boolean;
  active: boolean;
}

const DEFAULT_TEMPLATE_BODY = `To Whom It May Concern,

This is to certify that {{employeeName}} ({{employeeCode}}) has been employed with {{companyName}} as {{designation}} in the {{department}} department since {{joiningDate}}.

This letter is issued on request and is valid for official purposes.

Sincerely,
{{companyName}}`;

function appendPlaceholder(body: string, token: string): string {
  const chip = `{{${token}}}`;
  if (body.includes(chip)) return body;
  return body + (body.length === 0 || /\s$/.test(body) ? "" : " ") + chip;
}

export function TemplateDialog({
  open,
  onOpenChange,
  template,
  loading,
  onSave,
  onPreview,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  template: LetterTemplateDTO | null;
  loading: boolean;
  onSave: (form: TemplateForm) => void;
  onPreview: (name: string, body: string) => void;
}) {
  const [form, setForm] = useState<TemplateForm>({
    name: "",
    kind: "EXPERIENCE",
    body: DEFAULT_TEMPLATE_BODY,
    requiresApproval: true,
    active: true,
  });

  // Re-seed the form whenever the dialog opens on a (different) template —
  // guarded render-phase reset (React docs pattern), not an effect.
  const seedKey = open ? (template?.id ?? "new") : null;
  const [seeded, setSeeded] = useState<string | null>(null);
  if (seedKey !== seeded) {
    setSeeded(seedKey);
    if (seedKey !== null) {
      setForm(
        template
          ? {
              name: template.name,
              kind: template.kind,
              body: template.body,
              requiresApproval: template.requiresApproval,
              active: template.active,
            }
          : {
              name: "",
              kind: "EXPERIENCE",
              body: DEFAULT_TEMPLATE_BODY,
              requiresApproval: true,
              active: true,
            }
      );
    }
  }

  const hasPlaceholder = /\{\{\w+\}\}/.test(form.body);
  const valid = form.name.trim().length >= 2 && form.body.trim().length >= 10 && hasPlaceholder;

  return (
    <Dialog open={open} onOpenChange={(o) => { if (!loading) onOpenChange(o); }}>
      <DialogContent className="max-h-[85vh] overflow-y-auto sm:max-w-2xl rounded-lg">
        <DialogHeader>
          <DialogTitle>{template ? `Edit ${template.name}` : "Add letter template"}</DialogTitle>
          <DialogDescription>
            Use {"{{placeholders}}"} in the body — they are filled from the employee record when the letter is issued.
          </DialogDescription>
        </DialogHeader>
        <div className="space-y-4">
          <div className="grid gap-4 sm:grid-cols-2">
            <div className="space-y-1.5">
              <Label htmlFor="lt-name">Name</Label>
              <Input
                id="lt-name"
                value={form.name}
                maxLength={80}
                onChange={(e) => setForm({ ...form, name: e.target.value })}
                placeholder="e.g. Experience Letter"
              />
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="lt-kind">Kind</Label>
              <Select value={form.kind} onValueChange={(v) => setForm({ ...form, kind: v })}>
                <SelectTrigger id="lt-kind" className="w-full">
                  <SelectValue placeholder="Choose a kind" />
                </SelectTrigger>
                <SelectContent>
                  {LETTER_KINDS.map((k) => (
                    <SelectItem key={k} value={k}>
                      {kindLabel(k)}
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>
          </div>

          <div className="space-y-1.5">
            <div className="flex items-center justify-between">
              <Label htmlFor="lt-body">Body</Label>
              <span className="text-xs text-muted-foreground">click a chip to insert</span>
            </div>
            <Textarea
              id="lt-body"
              value={form.body}
              rows={12}
              maxLength={8000}
              onChange={(e) => setForm({ ...form, body: e.target.value })}
              className="font-mono text-xs leading-relaxed"
            />
            {form.body.trim().length > 0 && !hasPlaceholder && (
              <p className="text-xs text-warning dark:text-warning">
                The body must contain at least one {"{{placeholder}}"}.
              </p>
            )}
            <div className="flex flex-wrap gap-1.5 pt-0.5">
              {LETTER_PLACEHOLDERS.map((p) => (
                <button
                  key={p.token}
                  type="button"
                  title={p.hint}
                  onClick={() => setForm({ ...form, body: appendPlaceholder(form.body, p.token) })}
                  className="rounded-md border bg-muted/40 px-2.5 py-2 min-h-11 sm:min-h-0 sm:py-0.5 font-mono text-xs text-muted-foreground hover:bg-muted focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
                >
                  {`{{${p.token}}}`}
                </button>
              ))}
            </div>
          </div>

          <div className="grid gap-2 sm:grid-cols-2">
            <label className="flex items-center justify-between gap-2 rounded-md border bg-card px-3 py-2.5">
              <span className="text-sm">Requires HR approval</span>
              <Switch checked={form.requiresApproval} onCheckedChange={(v) => setForm({ ...form, requiresApproval: v })} />
            </label>
            <label className="flex items-center justify-between gap-2 rounded-md border bg-card px-3 py-2.5">
              <span className="text-sm">Active for requests</span>
              <Switch checked={form.active} onCheckedChange={(v) => setForm({ ...form, active: v })} />
            </label>
          </div>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)} disabled={loading}>
            Cancel
          </Button>
          <Button variant="secondary" onClick={() => onPreview(form.name.trim() || "Untitled template", form.body)}>
            Preview
          </Button>
          <MutButton loading={loading} disabled={!valid} onClick={() => onSave(form)}>
            {template ? "Save changes" : "Create template"}
          </MutButton>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
