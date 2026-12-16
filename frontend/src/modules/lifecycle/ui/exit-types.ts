// WorkZen HR — Onboarding & Exit: shared exit types for the Exits tab and
// its dialogs. Split from ExitsTab.tsx (behavior-preserving refactor).

import type { ExitRecordDTO, HrTaskDTO } from "@/modules/lifecycle/types";

/** Live Full & Final preview returned by GET /exits/[id] (before settling). */
export interface ExitFnfPreview {
  salaryBase: number;
  earnedTillLwd: number;
  leaveEncashment: number;
  encashedDays: number;
  unreturnedAssetCount: number;
  otherCredits: number;
  recoveries: number;
  statutoryDeductions: number;
  netPayable: number;
}

export interface ExitDetailResponse {
  exit: ExitRecordDTO;
  tasks: HrTaskDTO[];
  preview: ExitFnfPreview;
}

export interface ExitForm {
  employeeId: string;
  type: string;
  reason: string;
  noticeDate: string;
  lastWorkingDate: string;
  notes: string;
}
