// Pure survey/eNPS helpers shared by the surveys UI (#117). No React so the
// scale/validation rules stay unit-testable.

import type { SurveyDTO, SurveyQuestionDTO } from "@/modules/communications/types";

export interface SurveyDraftAnswer {
  numberValue?: number;
  textValue?: string;
  optionIds?: string[];
}

export function npsCategory(score: number): "promoter" | "passive" | "detractor" {
  if (score >= 9) return "promoter";
  if (score >= 7) return "passive";
  return "detractor";
}

/** Inclusive integer scale, e.g. npsScale(0, 10) -> [0..10]. */
export function npsScale(min: number, max: number): number[] {
  const values: number[] = [];
  for (let value = min; value <= max; value += 1) values.push(value);
  return values;
}

export function surveyKindLabel(kind: string): string {
  return kind === "ENPS" ? "eNPS" : "Pulse";
}

export function surveyQuestionTypeLabel(type: string): string {
  switch (type) {
    case "NPS":
      return "0-10 scale";
    case "RATING":
      return "Rating";
    case "TEXT":
      return "Open text";
    case "SINGLE_CHOICE":
      return "Single choice";
    case "MULTI_CHOICE":
      return "Multiple choice";
    default:
      return type;
  }
}

/** Whether a draft answer satisfies a question (required or not). */
export function isAnswerComplete(question: SurveyQuestionDTO, answer: SurveyDraftAnswer | undefined): boolean {
  if (!answer) return false;
  switch (question.type) {
    case "NPS":
    case "RATING":
      return typeof answer.numberValue === "number";
    case "TEXT":
      return !!answer.textValue && answer.textValue.trim().length > 0;
    case "SINGLE_CHOICE":
      return (answer.optionIds ?? []).length === 1;
    case "MULTI_CHOICE":
      return (answer.optionIds ?? []).length >= 1;
    default:
      return false;
  }
}

/** True when every required question is answered. */
export function canSubmitSurvey(
  survey: Pick<SurveyDTO, "questions">,
  answers: Record<string, SurveyDraftAnswer>,
): boolean {
  return survey.questions
    .filter((question) => question.required)
    .every((question) => isAnswerComplete(question, answers[question.id]));
}

/** Deadline-aware respondability: OPEN and not past closesAt. */
export function isSurveyAnswerable(survey: Pick<SurveyDTO, "status" | "closesAt">, now = Date.now()): boolean {
  if (survey.status !== "OPEN") return false;
  if (!survey.closesAt) return true;
  const closes = new Date(survey.closesAt).getTime();
  return Number.isFinite(closes) && closes > now;
}

/** eNPS tone for colouring a score: positive, neutral or negative. */
export function eNpsTone(score: number | null | undefined): "positive" | "neutral" | "negative" {
  if (score == null) return "neutral";
  if (score > 0) return "positive";
  if (score < 0) return "negative";
  return "neutral";
}
