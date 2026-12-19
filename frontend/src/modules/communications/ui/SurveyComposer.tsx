"use client";

// "New survey" dialog (#117). eNPS surveys ship with the standard 0-10
// likelihood question server-side; pulse surveys get a small question editor
// (NPS / rating / text / single choice / multiple choice).

import { useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Plus, X } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { MutButton } from "@/components/shared/MutButton";
import { Button } from "@/components/ui/button";
import {
  Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Textarea } from "@/components/ui/textarea";

interface DraftQuestion {
  prompt: string;
  type: string;
  options: string[];
}

const QUESTION_TYPES = [
  { value: "NPS", label: "0-10 likelihood" },
  { value: "RATING", label: "Rating (1-5)" },
  { value: "TEXT", label: "Open text" },
  { value: "SINGLE_CHOICE", label: "Single choice" },
  { value: "MULTI_CHOICE", label: "Multiple choice" },
];

function isChoice(type: string): boolean {
  return type === "SINGLE_CHOICE" || type === "MULTI_CHOICE";
}

export function SurveyComposer({ open, onOpenChange }: { open: boolean; onOpenChange: (open: boolean) => void }) {
  const qc = useQueryClient();
  const [kind, setKind] = useState("ENPS");
  const [title, setTitle] = useState("");
  const [description, setDescription] = useState("");
  const [threshold, setThreshold] = useState("5");
  const [closesAt, setClosesAt] = useState("");
  const [questions, setQuestions] = useState<DraftQuestion[]>([
    { prompt: "", type: "NPS", options: ["", ""] },
  ]);

  const thresholdValue = Number(threshold);
  const thresholdValid = Number.isInteger(thresholdValue) && thresholdValue >= 1 && thresholdValue <= 1000;
  // One stable clock read per mount (rendering must stay pure).
  const [mountedAt] = useState(() => Date.now());
  const closesMs = closesAt ? new Date(closesAt).getTime() : null;
  const closesValid = closesMs === null || (!Number.isNaN(closesMs) && closesMs > mountedAt);
  const pulseQuestionsValid =
    kind === "ENPS" ||
    (questions.length > 0 &&
      questions.every((question) => {
        if (!question.prompt.trim()) return false;
        if (!isChoice(question.type)) return true;
        const options = question.options.map((option) => option.trim()).filter(Boolean);
        return options.length >= 2 && options.length <= 10;
      }));
  const valid = title.trim().length >= 1 && title.trim().length <= 160 && thresholdValid && closesValid && pulseQuestionsValid;

  const mutation = useMutation({
    mutationFn: () =>
      api.post("/api/v1/tenant/surveys", {
        title: title.trim(),
        ...(description.trim() ? { description: description.trim() } : {}),
        kind,
        anonymityThreshold: thresholdValue,
        ...(closesAt ? { closesAt: new Date(closesAt).toISOString() } : {}),
        ...(kind === "PULSE"
          ? {
              questions: questions.map((question) => ({
                prompt: question.prompt.trim(),
                type: question.type,
                required: true,
                ...(isChoice(question.type)
                  ? { options: question.options.map((option) => option.trim()).filter(Boolean) }
                  : {}),
              })),
            }
          : {}),
      }),
    onSuccess: async () => {
      await qc.invalidateQueries({ queryKey: ["surveys"] });
      toast.success("Survey created.", { description: "It is open for responses now." });
      onOpenChange(false);
      setKind("ENPS");
      setTitle("");
      setDescription("");
      setThreshold("5");
      setClosesAt("");
      setQuestions([{ prompt: "", type: "NPS", options: ["", ""] }]);
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const setQuestion = (index: number, next: Partial<DraftQuestion>) =>
    setQuestions((current) => current.map((question, i) => (i === index ? { ...question, ...next } : question)));

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-h-[85vh] overflow-y-auto sm:max-w-lg">
        <DialogHeader>
          <DialogTitle>New survey</DialogTitle>
          <DialogDescription>
            eNPS measures advocacy on a 0-10 scale; pulse surveys ask up to 20 custom questions.
          </DialogDescription>
        </DialogHeader>

        <div className="space-y-4">
          <div className="grid gap-3 sm:grid-cols-2">
            <div className="space-y-1.5">
              <Label htmlFor="survey-kind" className="text-xs text-muted-foreground">Survey type</Label>
              <Select value={kind} onValueChange={setKind}>
                <SelectTrigger id="survey-kind" className="w-full"><SelectValue /></SelectTrigger>
                <SelectContent>
                  <SelectItem value="ENPS">eNPS</SelectItem>
                  <SelectItem value="PULSE">Pulse</SelectItem>
                </SelectContent>
              </Select>
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="survey-threshold" className="text-xs text-muted-foreground">
                Anonymity threshold
              </Label>
              <Input
                id="survey-threshold"
                type="number"
                min={1}
                max={1000}
                value={threshold}
                onChange={(event) => setThreshold(event.target.value)}
              />
              <p className="text-xs text-muted-foreground">
                Results stay hidden below this many responses.
              </p>
            </div>
          </div>

          <div className="space-y-1.5">
            <Label htmlFor="survey-title">Title <span className="text-danger">*</span></Label>
            <Input
              id="survey-title"
              value={title}
              maxLength={160}
              onChange={(event) => setTitle(event.target.value)}
              placeholder="e.g. Q4 engagement check-in"
            />
          </div>

          <div className="space-y-1.5">
            <Label htmlFor="survey-description">Description (optional)</Label>
            <Textarea
              id="survey-description"
              value={description}
              maxLength={2000}
              rows={2}
              onChange={(event) => setDescription(event.target.value)}
              placeholder="Why this survey, who should answer…"
            />
          </div>

          <div className="space-y-1.5">
            <Label htmlFor="survey-closes-at" className="text-xs text-muted-foreground">
              Closes at (optional)
            </Label>
            <Input
              id="survey-closes-at"
              type="datetime-local"
              value={closesAt}
              onChange={(event) => setClosesAt(event.target.value)}
            />
            {closesAt && !closesValid && (
              <p className="text-xs text-warning-foreground dark:text-warning">Close date must be in the future.</p>
            )}
          </div>

          {kind === "ENPS" ? (
            <div className="rounded-lg border bg-muted/40 p-3">
              <p className="text-sm font-medium">Standard eNPS question</p>
              <p className="mt-1 text-sm text-muted-foreground">
                “How likely are you to recommend working here to a friend or colleague?” · 0-10
              </p>
            </div>
          ) : (
            <div className="space-y-3">
              <div className="flex items-center justify-between">
                <Label>Questions</Label>
                <Button
                  type="button"
                  variant="outline"
                  size="sm"
                  disabled={questions.length >= 20}
                  onClick={() => setQuestions((current) => [...current, { prompt: "", type: "TEXT", options: [] }])}
                >
                  <Plus className="mr-1.5 h-3.5 w-3.5" aria-hidden="true" /> Add question
                </Button>
              </div>
              {questions.map((question, index) => (
                <div key={index} className="space-y-2 rounded-lg border p-3">
                  <div className="flex items-start gap-2">
                    <Input
                      value={question.prompt}
                      onChange={(event) => setQuestion(index, { prompt: event.target.value })}
                      placeholder={`Question ${index + 1}`}
                      aria-label={`Question ${index + 1} prompt`}
                      maxLength={500}
                    />
                    <Button
                      type="button"
                      variant="ghost"
                      size="icon"
                      className="h-9 w-9 shrink-0 text-muted-foreground hover:text-danger"
                      disabled={questions.length <= 1}
                      onClick={() => setQuestions((current) => current.filter((_, i) => i !== index))}
                      aria-label={`Remove question ${index + 1}`}
                    >
                      <X className="h-4 w-4" aria-hidden="true" />
                    </Button>
                  </div>
                  <Select
                    value={question.type}
                    onValueChange={(value) =>
                      setQuestion(index, {
                        type: value,
                        options: isChoice(value) && question.options.length < 2 ? ["", ""] : question.options,
                      })
                    }
                  >
                    <SelectTrigger aria-label={`Question ${index + 1} type`} className="w-full sm:w-56">
                      <SelectValue />
                    </SelectTrigger>
                    <SelectContent>
                      {QUESTION_TYPES.map((type) => (
                        <SelectItem key={type.value} value={type.value}>{type.label}</SelectItem>
                      ))}
                    </SelectContent>
                  </Select>
                  {isChoice(question.type) && (
                    <div className="space-y-1.5">
                      {question.options.map((option, optionIndex) => (
                        <div key={optionIndex} className="flex items-center gap-2">
                          <Input
                            value={option}
                            maxLength={160}
                            onChange={(event) =>
                              setQuestion(index, {
                                options: question.options.map((item, i) => (i === optionIndex ? event.target.value : item)),
                              })
                            }
                            placeholder={`Option ${optionIndex + 1}`}
                            aria-label={`Question ${index + 1} option ${optionIndex + 1}`}
                          />
                          <Button
                            type="button"
                            variant="ghost"
                            size="icon"
                            className="h-9 w-9 shrink-0 text-muted-foreground hover:text-danger"
                            disabled={question.options.length <= 2}
                            onClick={() =>
                              setQuestion(index, { options: question.options.filter((_, i) => i !== optionIndex) })
                            }
                            aria-label={`Remove option ${optionIndex + 1}`}
                          >
                            <X className="h-4 w-4" aria-hidden="true" />
                          </Button>
                        </div>
                      ))}
                      {question.options.length < 10 && (
                        <Button
                          type="button"
                          variant="outline"
                          size="sm"
                          onClick={() => setQuestion(index, { options: [...question.options, ""] })}
                        >
                          <Plus className="mr-1.5 h-3.5 w-3.5" aria-hidden="true" /> Add option
                        </Button>
                      )}
                    </div>
                  )}
                </div>
              ))}
            </div>
          )}
        </div>

        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)}>Cancel</Button>
          <MutButton loading={mutation.isPending} disabled={!valid} onClick={() => mutation.mutate()}>
            Create survey
          </MutButton>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
