"use client";

import { useState } from "react";
import type { HrTaskTemplateDTO } from "@/modules/lifecycle/types";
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
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Switch } from "@/components/ui/switch";
import { Textarea } from "@/components/ui/textarea";
import { TASK_CATEGORY_OPTIONS } from "./CategoryChip";

export interface TemplateForm {
  kind: string;
  title: string;
  description: string;
  category: string;
  offsetDays: string;
  active: boolean;
  mandatory: boolean;
  remindBeforeDays: string;
}

const EMPTY_TEMPLATE_FORM: TemplateForm = {
  kind: "ONBOARDING",
  title: "",
  description: "",
  category: "HR",
  offsetDays: "0",
  active: true,
  mandatory: false,
  remindBeforeDays: "",
};

export function TemplateFormDialog({
  open,
  onOpenChange,
  template,
  loading,
  onSave,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  template: HrTaskTemplateDTO | null;
  loading: boolean;
  onSave: (form: TemplateForm) => void;
}) {
  const [form, setForm] = useState<TemplateForm>(EMPTY_TEMPLATE_FORM);

  // Re-seed whenever the dialog opens on a (different) template.
  const seedKey = open ? (template?.id ?? "new") : null;
  const [seeded, setSeeded] = useState<string | null>(null);
  if (seedKey !== seeded) {
    setSeeded(seedKey);
    if (seedKey !== null) {
      setForm(
        template
          ? {
              kind: template.kind,
              title: template.title,
              description: template.description ?? "",
              category: template.category,
              offsetDays: String(template.offsetDays),
              active: template.active,
              mandatory: Boolean((template as { mandatory?: boolean | null }).mandatory),
              remindBeforeDays:
                (template as { remindBeforeDays?: number | null }).remindBeforeDays != null
                  ? String((template as { remindBeforeDays?: number | null }).remindBeforeDays)
                  : "",
            }
          : EMPTY_TEMPLATE_FORM
      );
    }
  }

  const offset = Number(form.offsetDays);
  const remind = form.remindBeforeDays.trim() === "" ? null : Number(form.remindBeforeDays);
  const valid =
    form.title.trim().length > 0 &&
    Number.isInteger(offset) &&
    offset >= -365 &&
    offset <= 365 &&
    (remind === null || (Number.isInteger(remind) && remind >= 0 && remind <= 365));

  return (
    <Dialog open={open} onOpenChange={(o) => !loading && onOpenChange(o)}>
      <DialogContent className="sm:max-w-lg">
        <DialogHeader>
          <DialogTitle>{template ? `Edit ${template.title}` : "Add task template"}</DialogTitle>
          <DialogDescription>
            Templates drive the checklists generated when employees join or exit.
          </DialogDescription>
        </DialogHeader>
        <div className="space-y-4">
          <div className="space-y-1.5">
            <Label htmlFor="template-kind">Kind</Label>
            <Select value={form.kind} onValueChange={(v) => setForm({ ...form, kind: v })}>
              <SelectTrigger id="template-kind" className="w-full">
                <SelectValue placeholder="Pick a kind" />
              </SelectTrigger>
              <SelectContent>
                <SelectItem value="ONBOARDING">Onboarding</SelectItem>
                <SelectItem value="EXIT">Exit</SelectItem>
              </SelectContent>
            </Select>
            <p className="text-xs text-muted-foreground">
              {form.kind === "ONBOARDING"
                ? "Fires when an employee is added — tasks are due joining date + offset days."
                : "Fires when an exit is initiated — tasks are due last working day + offset days (usually 0 or negative)."}
            </p>
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="template-title">Title</Label>
            <Input
              id="template-title"
              value={form.title}
              onChange={(e) => setForm({ ...form, title: e.target.value })}
              placeholder="e.g. Laptop and access handover"
            />
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="template-description">Description (optional)</Label>
            <Textarea
              id="template-description"
              rows={2}
              value={form.description}
              onChange={(e) => setForm({ ...form, description: e.target.value })}
              placeholder="Optional instructions shown on the generated task"
            />
          </div>
          <div className="grid gap-4 sm:grid-cols-2">
            <div className="space-y-1.5">
              <Label htmlFor="template-category">Category</Label>
              <Select value={form.category} onValueChange={(v) => setForm({ ...form, category: v })}>
                <SelectTrigger id="template-category" className="w-full">
                  <SelectValue placeholder="Pick a category" />
                </SelectTrigger>
                <SelectContent>
                  {TASK_CATEGORY_OPTIONS.map((c) => (
                    <SelectItem key={c.value} value={c.value}>
                      {c.label}
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="template-offset">Offset days</Label>
              <Input
                id="template-offset"
                type="number"
                min={-365}
                max={365}
                step={1}
                className="tabular-nums"
                value={form.offsetDays}
                onChange={(e) => setForm({ ...form, offsetDays: e.target.value })}
              />
              <p className="text-xs text-muted-foreground">Whole days from the trigger date (−365 to 365).</p>
            </div>
          </div>
          <div className="space-y-1.5">
            <label className="flex items-center justify-between gap-2 rounded-md border bg-card px-3 py-2.5">
              <span className="text-sm font-medium">Active</span>
              <Switch checked={form.active} onCheckedChange={(v) => setForm({ ...form, active: v })} aria-label="Active" />
            </label>
            <p className="text-xs text-muted-foreground">Only active templates generate checklist tasks.</p>
          </div>
          <div className="grid gap-4 sm:grid-cols-2">
            <div className="space-y-1.5">
              <label className="flex items-center justify-between gap-2 rounded-md border bg-card px-3 py-2.5">
                <span className="text-sm font-medium">Mandatory</span>
                <Switch checked={form.mandatory} onCheckedChange={(v) => setForm({ ...form, mandatory: v })} aria-label="Mandatory" />
              </label>
              <p className="text-xs text-muted-foreground">Mandatory tasks gate checklist completion.</p>
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="template-remind">Remind before (days)</Label>
              <Input
                id="template-remind"
                type="number"
                min={0}
                max={365}
                step={1}
                className="tabular-nums"
                value={form.remindBeforeDays}
                onChange={(e) => setForm({ ...form, remindBeforeDays: e.target.value })}
                placeholder="Optional"
              />
              <p className="text-xs text-muted-foreground">Reminder lead time frozen onto generated tasks.</p>
            </div>
          </div>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)}>
            Cancel
          </Button>
          <MutButton loading={loading} disabled={!valid} onClick={() => onSave(form)}>
            {template ? "Save changes" : "Create template"}
          </MutButton>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
