import { describe, expect, test } from "bun:test";
import {
  addAudienceTarget,
  describeAudienceTarget,
  removeAudienceTarget,
} from "@/modules/communications/ui/audience";
import {
  canSubmitSurvey,
  eNpsTone,
  isAnswerComplete,
  isSurveyAnswerable,
  npsCategory,
  npsScale,
  surveyKindLabel,
  surveyQuestionTypeLabel,
} from "@/modules/communications/ui/survey-format";
import type { SurveyQuestionDTO } from "@/modules/communications/types";

function question(overrides: Partial<SurveyQuestionDTO>): SurveyQuestionDTO {
  return {
    id: "q1",
    prompt: "Prompt",
    type: "NPS",
    position: 0,
    required: true,
    scaleMin: 0,
    scaleMax: 10,
    options: [],
    ...overrides,
  };
}

describe("survey/eNPS helpers", () => {
  test("npsCategory splits promoters, passives and detractors", () => {
    expect(npsCategory(0)).toBe("detractor");
    expect(npsCategory(6)).toBe("detractor");
    expect(npsCategory(7)).toBe("passive");
    expect(npsCategory(8)).toBe("passive");
    expect(npsCategory(9)).toBe("promoter");
    expect(npsCategory(10)).toBe("promoter");
  });

  test("npsScale is inclusive and ordered", () => {
    expect(npsScale(0, 3)).toEqual([0, 1, 2, 3]);
    expect(npsScale(1, 1)).toEqual([1]);
  });

  test("kind and type labels stay human readable", () => {
    expect(surveyKindLabel("ENPS")).toBe("eNPS");
    expect(surveyKindLabel("PULSE")).toBe("Pulse");
    expect(surveyQuestionTypeLabel("MULTI_CHOICE")).toBe("Multiple choice");
  });

  test("isAnswerComplete follows the question type", () => {
    expect(isAnswerComplete(question({ type: "NPS" }), { numberValue: 9 })).toBe(true);
    expect(isAnswerComplete(question({ type: "NPS" }), {})).toBe(false);
    expect(isAnswerComplete(question({ type: "TEXT" }), { textValue: "  " })).toBe(false);
    expect(isAnswerComplete(question({ type: "TEXT" }), { textValue: "Great" })).toBe(true);
    expect(isAnswerComplete(question({ type: "SINGLE_CHOICE" }), { optionIds: ["a"] })).toBe(true);
    expect(isAnswerComplete(question({ type: "SINGLE_CHOICE" }), { optionIds: ["a", "b"] })).toBe(false);
    expect(isAnswerComplete(question({ type: "MULTI_CHOICE" }), { optionIds: [] })).toBe(false);
    expect(isAnswerComplete(question({ type: "MULTI_CHOICE" }), { optionIds: ["a", "b"] })).toBe(true);
  });

  test("canSubmitSurvey only requires answered required questions", () => {
    const survey = {
      questions: [
        question({ id: "q1", required: true }),
        question({ id: "q2", type: "TEXT", required: false }),
      ],
    };
    expect(canSubmitSurvey(survey, { q1: { numberValue: 8 } })).toBe(true);
    expect(canSubmitSurvey(survey, {})).toBe(false);
  });

  test("isSurveyAnswerable respects status and deadline", () => {
    const now = Date.parse("2026-06-01T10:00:00Z");
    expect(isSurveyAnswerable({ status: "OPEN", closesAt: null }, now)).toBe(true);
    expect(isSurveyAnswerable({ status: "CLOSED", closesAt: null }, now)).toBe(false);
    expect(isSurveyAnswerable({ status: "OPEN", closesAt: "2026-06-02T10:00:00Z" }, now)).toBe(true);
    expect(isSurveyAnswerable({ status: "OPEN", closesAt: "2026-05-01T10:00:00Z" }, now)).toBe(false);
  });

  test("eNpsTone maps score sign to a tone", () => {
    expect(eNpsTone(20)).toBe("positive");
    expect(eNpsTone(0)).toBe("neutral");
    expect(eNpsTone(-20)).toBe("negative");
    expect(eNpsTone(null)).toBe("neutral");
  });
});

describe("shared audience helpers", () => {
  test("addAudienceTarget dedupes and removeAudienceTarget drops one", () => {
    const first = addAudienceTarget([], { targetType: "DEPARTMENT", targetId: "d1" });
    const duplicate = addAudienceTarget(first, { targetType: "DEPARTMENT", targetId: "d1" });
    expect(duplicate).toHaveLength(1);
    const withLocation = addAudienceTarget(first, { targetType: "LOCATION", targetId: "l1" });
    expect(withLocation).toHaveLength(2);
    expect(removeAudienceTarget(withLocation, { targetType: "LOCATION", targetId: "l1" })).toEqual(first);
  });

  test("describeAudienceTarget resolves org names with an id fallback", () => {
    expect(
      describeAudienceTarget(
        { targetType: "DESIGNATION", targetId: "des-1" },
        { DESIGNATION: { "des-1": "Engineer" } },
      ),
    ).toBe("Designation: Engineer");
    expect(describeAudienceTarget({ targetType: "LOCATION", targetId: "loc-9" }, {})).toBe(
      "Location: loc-9",
    );
  });
});
