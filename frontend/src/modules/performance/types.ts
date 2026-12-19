// Performance module DTOs (split from `@/lib/types` per plan §6).
// Issue #113 adds the cycle engine: templates, cycles, participants,
// calibration/9-box, 360 feedback and PIPs.

export interface PerformanceReviewDTO {
  id: string;
  employeeId: string;
  employeeName: string;
  employeeCode: string;
  reviewerId: string | null;
  reviewerName: string | null;
  cycleName: string;
  periodStart: string;
  periodEnd: string;
  status: string;
  dueDate: string | null;
  ratings: Record<string, number> | null;
  overallRating: number | null;
  strengths: string | null;
  improvements: string | null;
  employeeComment: string | null;
  submittedAt: string | null;
  acknowledgedAt: string | null;
}

export interface GoalDTO {
  id: string;
  employeeId: string;
  employeeName: string;
  title: string;
  description: string | null;
  metric: string;
  targetValue: number;
  currentValue: number;
  unit: string | null;
  progress: number;
  status: string;
  quarter: string;
  dueDate: string | null;
  /** Issue #113 alignment cascade: parent goal, weight and level. */
  parentGoalId: string | null;
  weight: number | null;
  alignmentLevel: string | null;
}

export interface GoalNodeDTO {
  goal: GoalDTO;
  children: GoalNodeDTO[];
}

// ---------- Appraisal templates (#113) ----------

export interface TemplateQuestionDTO {
  key: string;
  label: string;
  type: "RATING" | "TEXT";
  weight: number;
  maxScore: number | null;
}

export interface AppraisalTemplateDTO {
  id: string;
  name: string;
  description: string | null;
  questions: TemplateQuestionDTO[];
  ratingScaleMax: number;
  status: string;
  createdAt: string;
  updatedAt: string;
}

// ---------- Review cycles (#113) ----------

export interface ReviewCycleDTO {
  id: string;
  name: string;
  templateId: string;
  templateName: string | null;
  periodStart: string;
  periodEnd: string;
  stage: string;
  status: string;
  participants: number;
  selfDone: number;
  managerDone: number;
  calibrated: number;
  shared: number;
  acknowledged: number;
  completionPct: number;
  myStage: string | null;
  myRole: string | null;
  selfDueDate: string | null;
  managerDueDate: string | null;
  calibrationDueDate: string | null;
  shareDueDate: string | null;
  acknowledgeDueDate: string | null;
  createdAt: string;
}

export interface CycleParticipantDTO {
  id: string;
  employeeId: string;
  employeeName: string | null;
  reviewerId: string | null;
  reviewerName: string | null;
  stage: string;
  potentialRating: number | null;
  selfRating: number | null;
  selfComment: string | null;
  managerRating: number | null;
  managerComment: string | null;
  calibratedRating: number | null;
  finalRating: number | null;
  sharedAt: string | null;
  acknowledgedAt: string | null;
  canSubmitSelf: boolean;
  canSubmitManager: boolean;
  canCalibrate: boolean;
  canShare: boolean;
  canAcknowledge: boolean;
}

export interface CycleActionStateDTO {
  canManage: boolean;
  canAdvance: boolean;
  stage: string;
  nextStage: string | null;
  advanceBlockedReason: string | null;
}

export interface ReviewCycleDetailDTO {
  cycle: ReviewCycleDTO;
  participants: CycleParticipantDTO[];
  actions: CycleActionStateDTO;
}

// ---------- Calibration / 9-box (#113) ----------

export interface CalibrationRowDTO {
  participantId: string;
  employeeId: string;
  employeeName: string | null;
  reviewerName: string | null;
  managerRating: number | null;
  calibratedRating: number | null;
  finalRating: number | null;
  potentialRating: number | null;
}

export interface RatingBucketDTO {
  label: string;
  minInclusive: number;
  maxExclusive: number;
  count: number;
  pct: number;
}

export interface NineBoxCellDTO {
  performanceBox: number;
  potentialBox: number;
  label: string;
  employeeNames: string[];
}

export interface CalibrationViewDTO {
  cycleId: string;
  cycleName: string;
  stage: string;
  participantCount: number;
  rows: CalibrationRowDTO[];
  distribution: RatingBucketDTO[];
  nineBox: NineBoxCellDTO[];
}

export interface ForcedDistributionBandDTO {
  rating: number;
  percent: number;
}

export interface ForcedDistributionRowDTO {
  participantId: string;
  employeeName: string | null;
  currentRating: number | null;
  suggestedRating: number | null;
}

export interface ForcedDistributionSuggestionDTO {
  rows: ForcedDistributionRowDTO[];
  note: string;
}

// ---------- Hike recommendations (#113) ----------

export interface HikeRecommendationDTO {
  participantId: string;
  employeeId: string;
  employeeName: string | null;
  finalRating: number | null;
  recommendedPct: number | null;
  bandLabel: string | null;
}

// ---------- 360 feedback (#113) ----------

export interface Feedback360DTO {
  id: string;
  participantId: string;
  revieweeEmployeeId: string;
  revieweeName: string | null;
  raterEmployeeId: string | null;
  raterName: string | null;
  relation: string;
  anonymous: boolean;
  status: string;
  ratings: Record<string, number> | null;
  comment: string | null;
  submittedAt: string | null;
  /** RATING questions of the cycle template (rater inbox only). */
  questions: TemplateQuestionDTO[];
}

export interface FeedbackRelationSummaryDTO {
  relation: string;
  count: number;
  averageRating: number | null;
}

export interface FeedbackCommentDTO {
  authorName: string | null;
  comment: string;
  anonymous: boolean;
}

export interface Feedback360AggregateDTO {
  participantId: string;
  employeeName: string | null;
  responseCount: number;
  pendingCount: number;
  threshold: number;
  aggregateVisible: boolean;
  averageRating: number | null;
  byRelation: FeedbackRelationSummaryDTO[];
  comments: FeedbackCommentDTO[];
  note: string | null;
}

// ---------- PIP (#113) ----------

export interface PipObjectiveDTO {
  title: string;
  target: string | null;
  status: string;
}

export interface PipCheckinDTO {
  date: string;
  note: string | null;
  status: string;
}

export interface PipDTO {
  id: string;
  employeeId: string;
  employeeName: string | null;
  managerEmployeeId: string | null;
  managerName: string | null;
  title: string;
  reason: string | null;
  objectives: PipObjectiveDTO[];
  startDate: string;
  endDate: string;
  checkins: PipCheckinDTO[];
  outcome: string;
  outcomeNote: string | null;
  createdByEmail: string | null;
  createdAt: string;
}
