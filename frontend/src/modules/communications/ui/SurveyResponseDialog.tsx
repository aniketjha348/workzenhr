"use client";

// Survey response dialog (#117): renders one control per question type and
// submits a single anonymous response. Client validation mirrors the server
// (required questions, one option for single choice, at least one for multi).

import { useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Lock } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import type { SurveyDTO, SurveyQuestionDTO } from "@/modules/communications/types";
import { MutButton } from "@/components/shared/MutButton";
import { Button } from "@/components/ui/button";
import {
  Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Textarea } from "@/components/ui/textarea";
import { cn } from "@/shared/utils/cn";
import {
  canSubmitSurvey,
  isAnswerComplete,
  npsCategory,
  npsScale,
  surveyKindLabel,
  type SurveyDraftAnswer,
} from "./survey-format";

export function SurveyResponseDialog({
  survey,
  open,
  onOpenChange,
}: {
  survey: SurveyDTO;
  open: boolean;
  onOpenChange: (open: boolean) => void;
}) {
  const qc = useQueryClient();
  const [answers, setAnswers] = useState<Record<string, SurveyDraftAnswer>>({});

  const mutation = useMutation({
    mutationFn: () => {
      const payload = Object.entries(answers)
        .filter(([questionId]) => {
          const question = survey.questions.find((q) => q.id === questionId);
          return question ? isAnswerComplete(question, answers[questionId]) : false;
        })
        .map(([questionId, answer]) => ({
          questionId,
          ...(answer.numberValue !== undefined ? { numberValue: answer.numberValue } : {}),
          ...(answer.textValue ? { textValue: answer.textValue } : {}),
          ...(answer.optionIds ? { optionIds: answer.optionIds } : {}),
        }));
      return api.post(`/api/v1/tenant/surveys/${survey.id}/responses`, { answers: payload });
    },
    onSuccess: async () => {
      await qc.invalidateQueries({ queryKey: ["surveys"] });
      toast.success("Response submitted.", {
        description: survey.anonymous
          ? "Your answers are anonymous and stored without your name."
          : "Thanks for sharing your feedback.",
      });
      onOpenChange(false);
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const set = (questionId: string, next: SurveyDraftAnswer) =>
    setAnswers((current) => ({ ...current, [questionId]: next }));

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-h-[85vh] overflow-y-auto sm:max-w-lg">
        <DialogHeader>
          <DialogTitle>{survey.title}</DialogTitle>
          <DialogDescription>
            {surveyKindLabel(survey.kind)} survey
            {survey.anonymous
              ? ` · anonymous · results only shown after ${survey.anonymityThreshold} responses`
              : " · your response is attributed to you"}
          </DialogDescription>
        </DialogHeader>

        {survey.description && <p className="text-sm text-muted-foreground">{survey.description}</p>}

        <div className="space-y-5">
          {survey.questions.map((question) => (
            <div key={question.id} className="space-y-2">
              <Label className="text-sm">
                {question.prompt}
                {question.required && <span className="ml-1 text-danger">*</span>}
              </Label>
              <QuestionControl
                question={question}
                answer={answers[question.id]}
                onChange={(next) => set(question.id, next)}
              />
            </div>
          ))}
        </div>

        {survey.anonymous && (
          <p className="flex items-center gap-1.5 text-xs text-muted-foreground">
            <Lock className="h-3 w-3" aria-hidden="true" />
            One response per person; answers are never linked to your name in results.
          </p>
        )}

        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)}>Cancel</Button>
          <MutButton
            loading={mutation.isPending}
            disabled={!canSubmitSurvey(survey, answers)}
            onClick={() => mutation.mutate()}
          >
            Submit response
          </MutButton>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}

function QuestionControl({
  question,
  answer,
  onChange,
}: {
  question: SurveyQuestionDTO;
  answer: SurveyDraftAnswer | undefined;
  onChange: (next: SurveyDraftAnswer) => void;
}) {
  if (question.type === "NPS") {
    const min = question.scaleMin ?? 0;
    const max = question.scaleMax ?? 10;
    return (
      <div className="space-y-1.5">
        <div className="flex flex-wrap gap-1" role="group" aria-label={question.prompt}>
          {npsScale(min, max).map((score) => {
            const category = npsCategory(score);
            const selected = answer?.numberValue === score;
            return (
              <button
                key={score}
                type="button"
                aria-pressed={selected}
                onClick={() => onChange({ numberValue: score })}
                className={cn(
                  "h-8 min-w-8 rounded-md border px-2 text-xs font-medium transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring",
                  selected
                    ? category === "promoter"
                      ? "border-success bg-success text-success-foreground"
                      : category === "passive"
                        ? "border-warning bg-warning text-warning-foreground"
                        : "border-danger bg-danger text-danger-foreground"
                    : "bg-background hover:bg-muted",
                )}
              >
                {score}
              </button>
            );
          })}
        </div>
        <div className="flex justify-between text-[11px] text-muted-foreground">
          <span>Not likely</span>
          <span>Very likely</span>
        </div>
      </div>
    );
  }

  if (question.type === "RATING") {
    const min = question.scaleMin ?? 1;
    const max = question.scaleMax ?? 5;
    return (
      <div className="flex flex-wrap gap-1" role="group" aria-label={question.prompt}>
        {npsScale(min, max).map((score) => (
          <button
            key={score}
            type="button"
            aria-pressed={answer?.numberValue === score}
            onClick={() => onChange({ numberValue: score })}
            className={cn(
              "h-8 min-w-8 rounded-md border px-2 text-xs font-medium focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring",
              answer?.numberValue === score ? "border-primary bg-primary text-primary-foreground" : "bg-background hover:bg-muted",
            )}
          >
            {score}
          </button>
        ))}
      </div>
    );
  }

  if (question.type === "TEXT") {
    return (
      <Textarea
        value={answer?.textValue ?? ""}
        onChange={(event) => onChange({ textValue: event.target.value })}
        placeholder="Share your thoughts…"
        aria-label={question.prompt}
        rows={3}
        maxLength={2000}
      />
    );
  }

  if (question.type === "SINGLE_CHOICE") {
    return (
      <div className="space-y-1" role="radiogroup" aria-label={question.prompt}>
        {question.options.map((option) => (
          <label key={option.id} className="flex cursor-pointer items-center gap-2 text-sm">
            <Input
              type="radio"
              name={`q-${question.id}`}
              checked={(answer?.optionIds ?? [])[0] === option.id}
              onChange={() => onChange({ optionIds: [option.id] })}
              className="h-4 w-4"
            />
            {option.label}
          </label>
        ))}
      </div>
    );
  }

  if (question.type === "MULTI_CHOICE") {
    const selected = answer?.optionIds ?? [];
    return (
      <div className="space-y-1" role="group" aria-label={question.prompt}>
        {question.options.map((option) => (
          <label key={option.id} className="flex cursor-pointer items-center gap-2 text-sm">
            <Input
              type="checkbox"
              checked={selected.includes(option.id)}
              onChange={(event) =>
                onChange({
                  optionIds: event.target.checked
                    ? [...selected, option.id]
                    : selected.filter((id) => id !== option.id),
                })
              }
              className="h-4 w-4"
            />
            {option.label}
          </label>
        ))}
      </div>
    );
  }

  return <p className="text-sm text-muted-foreground">Unsupported question type.</p>;
}
