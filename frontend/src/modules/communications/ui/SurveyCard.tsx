"use client";

// One survey card (#117): kind/status, deadline, anonymity note and the
// member action (respond) plus manager actions (results, close/reopen, delete).

import { useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { BarChart3, CalendarClock, CheckCircle2, Lock, LockOpen, Trash2 } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import type { SurveyDTO } from "@/modules/communications/types";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { Button } from "@/components/ui/button";
import { Badge } from "@/components/ui/badge";
import { Card, CardContent } from "@/components/ui/card";
import { SurveyResponseDialog } from "./SurveyResponseDialog";
import { SurveyResultsDialog } from "./SurveyResultsDialog";
import { isSurveyAnswerable, surveyKindLabel } from "./survey-format";

export function SurveyCard({ survey, canManage }: { survey: SurveyDTO; canManage: boolean }) {
  const qc = useQueryClient();
  const [respondOpen, setRespondOpen] = useState(false);
  const [resultsOpen, setResultsOpen] = useState(false);
  const [confirmDelete, setConfirmDelete] = useState(false);

  const lifecycleMutation = useMutation({
    mutationFn: (action: "close" | "reopen") =>
      api.patch(`/api/v1/tenant/surveys/${survey.id}`, { action }),
    onSuccess: async (_result, action) => {
      await qc.invalidateQueries({ queryKey: ["surveys"] });
      await qc.invalidateQueries({ queryKey: ["survey-results", survey.id] });
      toast.success(action === "close" ? "Survey closed." : "Survey reopened.");
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const deleteMutation = useMutation({
    mutationFn: () => api.del(`/api/v1/tenant/surveys/${survey.id}`),
    onSuccess: async () => {
      await qc.invalidateQueries({ queryKey: ["surveys"] });
      toast.success("Survey deleted.");
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const answerable = isSurveyAnswerable(survey);

  return (
    <>
      <Card className="p-0 shadow-xs">
        <CardContent className="space-y-3 p-4 sm:p-5">
          <div className="flex items-start justify-between gap-3">
            <div className="min-w-0 space-y-1">
              <div className="flex flex-wrap items-center gap-2">
                <Badge variant="outline">{surveyKindLabel(survey.kind)}</Badge>
                <Badge variant={survey.status === "OPEN" ? "default" : "secondary"}>
                  {survey.status === "OPEN" ? "Open" : "Closed"}
                </Badge>
                {survey.anonymous && (
                  <Badge variant="outline" className="text-xs">
                    <Lock className="mr-1 h-3 w-3" aria-hidden="true" /> Anonymous
                  </Badge>
                )}
                {survey.respondedByMe && (
                  <Badge variant="outline" className="border-success/30 bg-success-subtle text-xs text-success">
                    <CheckCircle2 className="mr-1 h-3 w-3" aria-hidden="true" /> Responded
                  </Badge>
                )}
              </div>
              <p className="font-semibold">{survey.title}</p>
              {survey.description && (
                <p className="text-sm text-muted-foreground">{survey.description}</p>
              )}
              <p className="text-xs text-muted-foreground">
                {survey.questions.length} {survey.questions.length === 1 ? "question" : "questions"}
                {survey.closesAt && ` · closes ${new Date(survey.closesAt).toLocaleDateString()}`}
                {` · ${survey.responseCount} ${survey.responseCount === 1 ? "response" : "responses"}`}
                {survey.anonymous && ` · results after ${survey.anonymityThreshold}`}
              </p>
            </div>
            <div className="flex shrink-0 items-center gap-1">
              {canManage && (
                <>
                  <Button
                    variant="ghost"
                    size="icon"
                    className="h-8 w-8 text-muted-foreground hover:text-foreground"
                    onClick={() => setResultsOpen(true)}
                    aria-label="View survey results"
                  >
                    <BarChart3 className="h-4 w-4" aria-hidden="true" />
                  </Button>
                  <Button
                    variant="ghost"
                    size="icon"
                    className="h-8 w-8 text-muted-foreground hover:text-foreground"
                    disabled={lifecycleMutation.isPending}
                    onClick={() => lifecycleMutation.mutate(survey.status === "OPEN" ? "close" : "reopen")}
                    aria-label={survey.status === "OPEN" ? "Close survey" : "Reopen survey"}
                  >
                    {survey.status === "OPEN" ? (
                      <Lock className="h-4 w-4" aria-hidden="true" />
                    ) : (
                      <LockOpen className="h-4 w-4" aria-hidden="true" />
                    )}
                  </Button>
                  <Button
                    variant="ghost"
                    size="icon"
                    className="h-8 w-8 text-muted-foreground hover:text-danger"
                    onClick={() => setConfirmDelete(true)}
                    aria-label="Delete survey"
                  >
                    <Trash2 className="h-4 w-4" aria-hidden="true" />
                  </Button>
                </>
              )}
            </div>
          </div>

          <div className="flex flex-wrap items-center justify-between gap-2 border-t pt-2.5">
            <span className="inline-flex items-center gap-1.5 text-xs text-muted-foreground">
              <CalendarClock className="h-3.5 w-3.5" aria-hidden="true" />
              {answerable
                ? "Open for responses"
                : survey.respondedByMe
                  ? "You have responded"
                  : "Not accepting responses"}
            </span>
            {answerable && !survey.respondedByMe && (
              <Button size="sm" onClick={() => setRespondOpen(true)}>Respond</Button>
            )}
          </div>
        </CardContent>
      </Card>

      <SurveyResponseDialog
        key={respondOpen ? survey.id : "closed"}
        survey={survey}
        open={respondOpen}
        onOpenChange={setRespondOpen}
      />
      <SurveyResultsDialog survey={survey} open={resultsOpen} onOpenChange={setResultsOpen} />
      <ConfirmDialog
        open={confirmDelete}
        onOpenChange={setConfirmDelete}
        title="Delete survey?"
        description={`"${survey.title}" and its questions will be removed. Responses are retained for audit.`}
        confirmLabel="Delete"
        destructive
        onConfirm={async () => {
          await deleteMutation.mutateAsync();
        }}
      />
    </>
  );
}
