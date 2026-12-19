"use client";

// Results view for a survey (#117): anonymity-threshold gate, headline eNPS,
// promoter/passive/detractor split, 0-10 distribution chart and per-question
// aggregates (averages, option counts, anonymized text answers).

import { useQuery } from "@tanstack/react-query";
import { BarChart3, Lock } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { CHART } from "@/shared/utils/format";
import type { SurveyDTO, SurveyResultsDTO } from "@/modules/communications/types";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { KpiSkeleton } from "@/components/shared/KpiSkeleton";
import { StatCard } from "@/components/shared/StatCard";
import { SimpleBarChart } from "@/components/shared/Charts";
import {
  Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
import { Progress } from "@/components/ui/progress";
import { cn } from "@/shared/utils/cn";
import { eNpsTone, surveyKindLabel } from "./survey-format";

export function SurveyResultsDialog({
  survey,
  open,
  onOpenChange,
}: {
  survey: SurveyDTO;
  open: boolean;
  onOpenChange: (open: boolean) => void;
}) {
  const resultsQ = useQuery({
    queryKey: ["survey-results", survey.id],
    queryFn: ({ signal }) =>
      api.get<SurveyResultsDTO>(`/api/v1/tenant/surveys/${survey.id}/results`, signal),
    enabled: open,
  });

  const results = resultsQ.data;

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-h-[85vh] overflow-y-auto sm:max-w-2xl">
        <DialogHeader>
          <DialogTitle>{survey.title} · results</DialogTitle>
          <DialogDescription>
            {surveyKindLabel(survey.kind)} survey · aggregates only, never respondent identities.
          </DialogDescription>
        </DialogHeader>

        {resultsQ.isLoading ? (
          <KpiSkeleton count={2} />
        ) : resultsQ.error ? (
          <InlineErrorMessage
            message={resultsQ.error.message}
            error={resultsQ.error}
            onRetry={() => resultsQ.refetch()}
          />
        ) : results?.suppressed ? (
          <div className="space-y-3 rounded-lg border p-4">
            <p className="flex items-center gap-2 text-sm font-medium">
              <Lock className="h-4 w-4" aria-hidden="true" /> Results are hidden to protect anonymity
            </p>
            <p className="text-sm text-muted-foreground">
              A breakdown appears only after at least {results.anonymityThreshold} responses.{" "}
              {results.responseCount} received so far.
            </p>
            <Progress
              value={Math.min(100, (results.responseCount / Math.max(1, results.anonymityThreshold)) * 100)}
              aria-label={`${results.responseCount} of ${results.anonymityThreshold} responses`}
            />
          </div>
        ) : results ? (
          <div className="space-y-5">
            <div className="grid gap-3 sm:grid-cols-4">
              <StatCard
                label="eNPS"
                value={results.eNpsScore ?? "—"}
                icon={BarChart3}
                hint={eNpsTone(results.eNpsScore) === "positive" ? "More promoters than detractors" : undefined}
              />
              <StatCard label="Promoters" value={results.promoters ?? 0} hint={results.promoterPercent != null ? `${results.promoterPercent}%` : undefined} />
              <StatCard label="Passives" value={results.passives ?? 0} />
              <StatCard label="Detractors" value={results.detractors ?? 0} hint={results.detractorPercent != null ? `${results.detractorPercent}%` : undefined} />
            </div>

            <div className="space-y-2">
              <p className="text-sm font-medium">Score distribution</p>
              <div className="h-52">
                <SimpleBarChart
                  data={results.distribution.map((bucket) => ({ label: String(bucket.score), responses: bucket.count }))}
                  series={[{ key: "responses", name: "Responses", color: CHART.primary }]}
                  yWidth={28}
                  label="eNPS score distribution"
                  description="Number of responses for each 0-10 likelihood score."
                  xLabel="Score"
                />
              </div>
            </div>

            <div className="space-y-3">
              {results.questions.map((question) => (
                <div key={question.questionId} className="space-y-2 rounded-lg border p-3">
                  <div className="flex flex-wrap items-baseline justify-between gap-2">
                    <p className="text-sm font-medium">{question.prompt}</p>
                    <span className="text-xs text-muted-foreground">
                      {question.answerCount} {question.answerCount === 1 ? "answer" : "answers"}
                      {question.average != null && ` · avg ${question.average}`}
                    </span>
                  </div>
                  {question.options.length > 0 && (
                    <ul className="space-y-1.5">
                      {question.options.map((option) => {
                        const total = question.options.reduce((sum, item) => sum + item.count, 0);
                        const percent = total === 0 ? 0 : Math.round((option.count / total) * 100);
                        return (
                          <li key={option.optionId} className="space-y-1">
                            <div className="flex justify-between gap-2 text-xs">
                              <span>{option.label}</span>
                              <span className="text-muted-foreground">{option.count} · {percent}%</span>
                            </div>
                            <Progress value={percent} aria-label={`${option.label}: ${percent}%`} />
                          </li>
                        );
                      })}
                    </ul>
                  )}
                  {question.textAnswers.length > 0 && (
                    <ul className="space-y-1.5">
                      {question.textAnswers.map((text, index) => (
                        <li
                          key={`${question.questionId}-${index}`}
                          className={cn("rounded-md bg-muted px-2.5 py-1.5 text-sm whitespace-pre-line")}
                        >
                          {text}
                        </li>
                      ))}
                    </ul>
                  )}
                </div>
              ))}
            </div>

            <p className="text-xs text-muted-foreground">
              {results.responseCount} responses · anonymity threshold {results.anonymityThreshold}
            </p>
          </div>
        ) : null}
      </DialogContent>
    </Dialog>
  );
}
