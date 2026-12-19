"use client";

// Performance (issue #113) — appraisal template builder: configurable
// question sets, a rating scale and per-question weights. One dialog lists
// the tenant templates and edits the selected one (or a new one).
import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Plus, Trash2 } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import type { AppraisalTemplateDTO, TemplateQuestionDTO } from "@/modules/performance/types";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Textarea } from "@/components/ui/textarea";

const EMPTY_QUESTION: TemplateQuestionDTO = { key: "", label: "", type: "RATING", weight: 10, maxScore: 5 };

function slugify(label: string): string {
  return label.toLowerCase().replace(/[^a-z0-9]+/g, "_").replace(/^_+|_+$/g, "").slice(0, 60);
}

export function TemplateBuilderDialog({ open, onOpenChange }: { open: boolean; onOpenChange: (open: boolean) => void }) {
  const templatesQ = useQuery({
    queryKey: ["performance-templates"],
    queryFn: () => api.get<AppraisalTemplateDTO[]>("/api/v1/tenant/performance/templates"),
    enabled: open,
  });
  const [selectedId, setSelectedId] = useState<string>("new");
  const templates = templatesQ.data ?? [];
  const selected = templates.find((t) => t.id === selectedId) ?? null;

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-3xl">
        <DialogHeader>
          <DialogTitle>Appraisal templates</DialogTitle>
          <DialogDescription>
            Question sets, rating scales and weights used to launch review cycles.
          </DialogDescription>
        </DialogHeader>
        {templatesQ.error ? (
          <InlineErrorMessage message={templatesQ.error.message} error={templatesQ.error} onRetry={() => void templatesQ.refetch()} />
        ) : (
          <div className="grid gap-4 sm:grid-cols-[200px_1fr]">
            <div className="space-y-2">
              <Button
                type="button"
                variant={selectedId === "new" ? "secondary" : "outline"}
                size="sm"
                className="w-full justify-start"
                onClick={() => setSelectedId("new")}
              >
                <Plus className="mr-1.5 h-4 w-4" /> New template
              </Button>
              <ul className="space-y-1.5">
                {templates.map((template) => (
                  <li key={template.id}>
                    <button
                      type="button"
                      onClick={() => setSelectedId(template.id)}
                      aria-pressed={selectedId === template.id}
                      className={`w-full rounded-md border px-2.5 py-2 text-left text-sm ${selectedId === template.id ? "border-primary bg-primary/5" : "hover:bg-muted/50"}`}
                    >
                      <span className="flex items-center justify-between gap-2">
                        <span className="truncate font-medium">{template.name}</span>
                        {template.status === "ARCHIVED" && <Badge variant="outline" className="text-2xs">Archived</Badge>}
                      </span>
                      <span className="text-xs text-muted-foreground">
                        {template.questions.length} question(s) · 1–{template.ratingScaleMax}
                      </span>
                    </button>
                  </li>
                ))}
                {!templatesQ.isLoading && templates.length === 0 && (
                  <li className="px-1 text-xs text-muted-foreground">No templates yet.</li>
                )}
              </ul>
            </div>
            <TemplateEditor
              key={selectedId}
              template={selected}
              onSaved={() => void templatesQ.refetch()}
              onCancel={() => setSelectedId("new")}
            />
          </div>
        )}
      </DialogContent>
    </Dialog>
  );
}

function TemplateEditor({ template, onSaved, onCancel }: {
  template: AppraisalTemplateDTO | null;
  onSaved: () => void;
  onCancel: () => void;
}) {
  const qc = useQueryClient();
  const [name, setName] = useState(template?.name ?? "");
  const [description, setDescription] = useState(template?.description ?? "");
  const [scaleMax, setScaleMax] = useState(String(template?.ratingScaleMax ?? 5));
  const [status, setStatus] = useState(template?.status ?? "ACTIVE");
  const [questions, setQuestions] = useState<TemplateQuestionDTO[]>(
    template?.questions.length ? template.questions : [{ ...EMPTY_QUESTION }]
  );

  const mutation = useMutation({
    mutationFn: (body: Record<string, unknown>) =>
      template
        ? api.patch(`/api/v1/tenant/performance/templates/${template.id}`, body)
        : api.post("/api/v1/tenant/performance/templates", body),
    onSuccess: async () => {
      await qc.invalidateQueries({ queryKey: ["performance-templates"] });
      toast.success(template ? "Template updated." : "Template created.");
      onSaved();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  function patchQuestion(index: number, patch: Partial<TemplateQuestionDTO>) {
    setQuestions((rows) => rows.map((row, i) => (i === index ? { ...row, ...patch } : row)));
  }

  const scale = Number(scaleMax);
  const questionsValid = questions.length > 0 && questions.every((q) =>
    q.label.trim().length > 0 && (q.key.trim().length > 0) && (q.type === "TEXT" || (Number(q.maxScore) >= 1 && Number(q.maxScore) <= 10))
  ) && questions.some((q) => q.type === "RATING");
  const valid = name.trim().length >= 2 && scale >= 1 && scale <= 10 && questionsValid;

  return (
    <div className="space-y-3">
      <div className="grid gap-3 sm:grid-cols-2">
        <div className="space-y-1.5 sm:col-span-2">
          <Label htmlFor="perf-template-name">Template name</Label>
          <Input id="perf-template-name" value={name} onChange={(e) => setName(e.target.value)} placeholder="e.g. Annual appraisal" />
        </div>
        <div className="space-y-1.5 sm:col-span-2">
          <Label htmlFor="perf-template-description">Description (optional)</Label>
          <Textarea id="perf-template-description" value={description} rows={2} onChange={(e) => setDescription(e.target.value)} />
        </div>
        <div className="space-y-1.5">
          <Label htmlFor="perf-template-scale">Rating scale max</Label>
          <Input id="perf-template-scale" type="number" min={1} max={10} value={scaleMax} onChange={(e) => setScaleMax(e.target.value)} />
        </div>
        <div className="space-y-1.5">
          <Label id="perf-template-status-label">Status</Label>
          <Select value={status} onValueChange={setStatus}>
            <SelectTrigger aria-labelledby="perf-template-status-label"><SelectValue /></SelectTrigger>
            <SelectContent>
              <SelectItem value="ACTIVE">Active</SelectItem>
              <SelectItem value="ARCHIVED">Archived</SelectItem>
            </SelectContent>
          </Select>
        </div>
      </div>

      <div className="space-y-2">
        <div className="flex items-center justify-between">
          <p className="text-sm font-semibold">Questions</p>
          <Button type="button" variant="outline" size="sm"
            onClick={() => setQuestions((rows) => [...rows, { ...EMPTY_QUESTION }])}>
            <Plus className="mr-1.5 h-3.5 w-3.5" /> Add question
          </Button>
        </div>
        <ul className="space-y-2">
          {questions.map((question, index) => (
            <li key={index} className="grid grid-cols-12 items-end gap-2 rounded-md border p-2.5">
              <div className="col-span-12 space-y-1 sm:col-span-4">
                <Label htmlFor={`perf-q-label-${index}`} className="text-xs">Label</Label>
                <Input id={`perf-q-label-${index}`} value={question.label}
                  onChange={(e) => {
                    const label = e.target.value;
                    setQuestions((rows) => rows.map((row, i) => i === index
                      ? { ...row, label, key: row.key === slugify(row.label) || row.key === "" ? slugify(label) : row.key }
                      : row));
                  }} />
              </div>
              <div className="col-span-4 space-y-1 sm:col-span-2">
                <Label htmlFor={`perf-q-key-${index}`} className="text-xs">Key</Label>
                <Input id={`perf-q-key-${index}`} value={question.key} onChange={(e) => patchQuestion(index, { key: e.target.value })} />
              </div>
              <div className="col-span-4 space-y-1 sm:col-span-2">
                <Label className="text-xs" id={`perf-q-type-${index}`}>Type</Label>
                <Select value={question.type} onValueChange={(v) => patchQuestion(index, { type: v as TemplateQuestionDTO["type"], maxScore: v === "TEXT" ? null : (question.maxScore ?? scale) })}>
                  <SelectTrigger aria-labelledby={`perf-q-type-${index}`}><SelectValue /></SelectTrigger>
                  <SelectContent>
                    <SelectItem value="RATING">Rating</SelectItem>
                    <SelectItem value="TEXT">Text</SelectItem>
                  </SelectContent>
                </Select>
              </div>
              <div className="col-span-3 space-y-1 sm:col-span-1">
                <Label htmlFor={`perf-q-weight-${index}`} className="text-xs">Weight</Label>
                <Input id={`perf-q-weight-${index}`} type="number" min={0} max={100} value={question.weight}
                  onChange={(e) => patchQuestion(index, { weight: Number(e.target.value) })} />
              </div>
              <div className="col-span-3 space-y-1 sm:col-span-1">
                <Label htmlFor={`perf-q-max-${index}`} className="text-xs">Max</Label>
                <Input id={`perf-q-max-${index}`} type="number" min={1} max={10} disabled={question.type === "TEXT"}
                  value={question.maxScore ?? ""} onChange={(e) => patchQuestion(index, { maxScore: e.target.value === "" ? null : Number(e.target.value) })} />
              </div>
              <div className="col-span-2 flex justify-end sm:col-span-2">
                <Button type="button" variant="ghost" size="icon" aria-label={`Remove question ${index + 1}`}
                  disabled={questions.length === 1}
                  onClick={() => setQuestions((rows) => rows.filter((_, i) => i !== index))}>
                  <Trash2 className="h-4 w-4" />
                </Button>
              </div>
            </li>
          ))}
        </ul>
        <p className="text-xs text-muted-foreground">At least one RATING question is required. Weights are 0–100.</p>
      </div>

      <div className="flex justify-end gap-2">
        <Button type="button" variant="ghost" onClick={onCancel}>Cancel</Button>
        <Button type="button" disabled={!valid || mutation.isPending}
          onClick={() => mutation.mutate({
            name: name.trim(),
            description: description.trim() || null,
            ratingScaleMax: scale,
            status,
            questions: questions.map((q) => ({
              key: q.key.trim(),
              label: q.label.trim(),
              type: q.type,
              weight: Number(q.weight) || 0,
              maxScore: q.type === "TEXT" ? null : Number(q.maxScore),
            })),
          })}>
          {template ? "Save template" : "Create template"}
        </Button>
      </div>
    </div>
  );
}
