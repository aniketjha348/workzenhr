// Payroll run cockpit — pure state guidance (issue #106).
//
// One primary action per run state, with the reason when it is unavailable.
// Kept pure (no React, no API) so the state machine is unit-tested directly:
//   DRAFT -> Submit -> PENDING_APPROVAL -> Approve -> APPROVED
//         -> Record payment -> PAID -> Lock -> LOCKED
// The maker-checker rule mirrors the backend: a preparer cannot approve their
// own run, except an explicit OWNER (PayrollMapper.requireNotSelfApproval).
import type { PayrollRunDTO } from "../types";

export type PayrollPrimaryActionKind =
  | "submit"
  | "approve"
  | "record-payment"
  | "mark-paid"
  | "lock";

export interface PayrollPrimaryAction {
  kind: PayrollPrimaryActionKind;
  label: string;
  disabled: boolean;
}

export interface PayrollRunGuidance {
  /** The one prominent CTA for this state; null when the run is terminal. */
  primary: PayrollPrimaryAction | null;
  /** Why the primary is disabled/absent (state, permission or maker-checker). */
  hint: string | null;
}

export interface PayrollRunGuidanceInput {
  canProcess: boolean;
  canApprove: boolean;
  isPreparer: boolean;
  isOwner: boolean;
}

export function payrollRunGuidance(
  run: Pick<PayrollRunDTO, "status">,
  { canProcess, canApprove, isPreparer, isOwner }: PayrollRunGuidanceInput,
): PayrollRunGuidance {
  switch ((run.status ?? "").toUpperCase()) {
    case "DRAFT":
      return canProcess
        ? { primary: { kind: "submit", label: "Submit for approval", disabled: false }, hint: null }
        : {
            primary: { kind: "submit", label: "Submit for approval", disabled: true },
            hint: "Submitting a run needs the payroll:process permission.",
          };
    case "PENDING_APPROVAL":
      if (!canApprove) {
        return {
          primary: { kind: "approve", label: "Approve run", disabled: true },
          hint: "Approving a run needs the payroll:approve permission.",
        };
      }
      if (isPreparer && !isOwner) {
        return {
          primary: { kind: "approve", label: "Approve run", disabled: true },
          hint: "You prepared this run — another approver must approve it.",
        };
      }
      return { primary: { kind: "approve", label: "Approve run", disabled: false }, hint: null };
    case "APPROVED":
      if (canProcess) {
        return { primary: { kind: "record-payment", label: "Record payment", disabled: false }, hint: null };
      }
      if (canApprove) {
        return {
          primary: { kind: "mark-paid", label: "Mark paid", disabled: false },
          hint: "Recording the bank payment needs payroll:process; you can still mark the run paid.",
        };
      }
      return {
        primary: { kind: "record-payment", label: "Record payment", disabled: true },
        hint: "Recording a payment needs the payroll:process permission.",
      };
    case "PAID":
      return canApprove
        ? { primary: { kind: "lock", label: "Lock run", disabled: false }, hint: null }
        : {
            primary: { kind: "lock", label: "Lock run", disabled: true },
            hint: "Locking a run needs the payroll:approve permission.",
          };
    case "LOCKED":
      return { primary: null, hint: "This run is locked: it is final and cannot be changed. Exports remain available." };
    case "REVERSED":
      return {
        primary: null,
        hint: "This run was reversed; its payslips are kept as payment history. Create a new run for the period.",
      };
    case "CANCELLED":
      return { primary: null, hint: "This run was cancelled. Create a new run for the period." };
    default:
      return { primary: null, hint: null };
  }
}
