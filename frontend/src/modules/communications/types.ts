// Communications module DTOs (split from `@/lib/types` per plan §6 — the
// `Announcement` (Workplace), `Ticket` (Helpdesk) and `Poll` sections move
// here verbatim; `@/lib/types` is not edited in this wave and its copies are
// deleted when the types split lands in W23).
//
// Engagement depth (#117) adds the shared custom-audience target, announcement
// read/attachment/comment/reaction fields, and the survey/eNPS surface.

/** One custom-audience target shared by announcements and polls. */
export interface AudienceTargetDTO {
  targetType: "DEPARTMENT" | "LOCATION" | "DESIGNATION";
  targetId: string;
}

export interface AnnouncementAttachmentDTO {
  id: string;
  fileName: string;
  contentType: string;
  sizeBytes: number;
}

export interface AnnouncementReactionDTO {
  emoji: string;
  count: number;
  reactedByMe: boolean;
}

export interface AnnouncementCommentDTO {
  id: string;
  announcementId: string;
  authorEmail: string;
  body: string;
  hidden: boolean;
  mine: boolean;
  createdAt: string;
}

export interface AnnouncementDTO {
  id: string;
  title: string;
  body: string;
  audience: string;
  departmentId: string | null;
  priority: string;
  pinned?: boolean;
  publishedBy: string;
  publishedByName?: string;
  publishedAt: string;
  expiresAt: string | null;
  ackCount?: number;
  ackedByMe?: boolean;
  /** Engagement depth (#117). */
  scheduledAt?: string | null;
  readCount?: number;
  readByMe?: boolean;
  attachments?: AnnouncementAttachmentDTO[];
  commentCount?: number;
  reactions?: AnnouncementReactionDTO[];
  audienceTargets?: AudienceTargetDTO[];
}

export interface TicketDTO {
  id: string;
  code: number;
  subject: string;
  body: string;
  category: string; // GENERAL | PAYROLL | LEAVE | IT | HR_POLICY | FACILITIES
  priority: string; // LOW | NORMAL | HIGH
  status: string; // OPEN | IN_PROGRESS | RESOLVED | CLOSED
  requesterEmployeeId: string;
  requesterName: string;
  requesterCode: string;
  assigneeEmail: string | null;
  resolution: string | null;
  resolvedAt: string | null;
  closedAt: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface PollOptionDTO {
  id: string;
  label: string;
  votes: number;
}

export interface PollDTO {
  id: string;
  question: string;
  description: string | null;
  status: string; // OPEN | CLOSED
  audience: string; // ALL | DEPARTMENT | CUSTOM
  departmentId: string | null;
  departmentName: string | null;
  anonymous: boolean;
  createdByEmail: string;
  closesAt: string | null;
  createdAt: string;
  options: PollOptionDTO[];
  totalVotes: number;
  myVoteOptionId: string | null;
  audienceTargets?: AudienceTargetDTO[];
}

// ------------------------------------------------------------- surveys/eNPS

export interface SurveyOptionDTO {
  id: string;
  label: string;
}

export interface SurveyQuestionDTO {
  id: string;
  prompt: string;
  type: string; // NPS | RATING | TEXT | SINGLE_CHOICE | MULTI_CHOICE
  position: number;
  required: boolean;
  scaleMin: number | null;
  scaleMax: number | null;
  options: SurveyOptionDTO[];
}

export interface SurveyDTO {
  id: string;
  title: string;
  description: string | null;
  kind: string; // ENPS | PULSE
  status: string; // OPEN | CLOSED
  anonymous: boolean;
  anonymityThreshold: number;
  closesAt: string | null;
  createdAt: string;
  createdByEmail: string;
  questions: SurveyQuestionDTO[];
  responseCount: number;
  respondedByMe: boolean;
}

export interface NpsBucketDTO {
  score: number;
  count: number;
}

export interface SurveyOptionResultDTO {
  optionId: string;
  label: string;
  count: number;
}

export interface SurveyQuestionResultDTO {
  questionId: string;
  prompt: string;
  type: string;
  answerCount: number;
  average: number | null;
  options: SurveyOptionResultDTO[];
  textAnswers: string[];
}

// ------------------------------------------------------------- engagement feed
export interface FeedGreetingDTO {
  employeeId: string;
  name: string;
  type: "BIRTHDAY" | "ANNIVERSARY" | string;
  date: string;
  count: number;
  today: boolean;
}

export interface FeedPostDTO {
  id: string;
  authorEmail: string;
  authorName: string;
  body: string;
  createdAt: string;
  reactions: AnnouncementReactionDTO[];
}

export interface FeedResponse {
  posts: FeedPostDTO[];
  pinnedAnnouncements: AnnouncementDTO[];
  greetings: FeedGreetingDTO[];
  greetingsEnabled: boolean;
  page: number;
  pageSize: number;
  total: number;
}

export interface SurveyResultsDTO {
  surveyId: string;
  title: string;
  kind: string;
  status: string;
  responseCount: number;
  anonymityThreshold: number;
  suppressed: boolean;
  eNpsScore: number | null;
  promoters: number | null;
  passives: number | null;
  detractors: number | null;
  promoterPercent: number | null;
  detractorPercent: number | null;
  distribution: NpsBucketDTO[];
  questions: SurveyQuestionResultDTO[];
}
