"use client";

// Payroll run cockpit — one primary action per state, everything else in an
// overflow popover (issue #106). The state machine itself lives in
// payroll-run-state.ts; this component only renders the decision and wires
// clicks to the run-detail handlers.

import type { ComponentType, ReactNode } from "react";
import {
  Banknote, CheckCircle2, Download, Lock, MoreHorizontal, RefreshCw, RotateCcw, Send, Trash2,
} from "lucide-react";
import type { PayrollRunDTO } from "@/modules/payroll/types";
import type { PayrollPrimaryActionKind, PayrollRunGuidance } from "./payroll-run-state";
import { Button } from "@/components/ui/button";
import { Popover, PopoverContent, PopoverTrigger } from "@/components/ui/popover";
import { ContractorGenerateButton } from "./ContractorsTab";

const PRIMARY_ICONS: Record<PayrollPrimaryActionKind, ComponentType<{ className?: string }>> = {
  submit: Send,
  approve: CheckCircle2,
  "record-payment": Banknote,
  "mark-paid": Banknote,
  lock: Lock,
};

export function PayrollRunActions({
  run,
  guidance,
  busy,
  canProcess,
  canApprove,
  onSubmit,
  onApprove,
  onRecordPayment,
  onMarkPaid,
  onLock,
  onRecalculate,
  onCancelDraft,
  onReverse,
  onExportCsv,
  onExportEcr,
  onExportEsi,
  onExportPt,
  onExportBankAdvice,
}: {
  run: PayrollRunDTO;
  guidance: PayrollRunGuidance;
  busy: boolean;
  canProcess: boolean;
  canApprove: boolean;
  onSubmit: () => void;
  onApprove: () => void;
  onRecordPayment: () => void;
  onMarkPaid: () => void;
  onLock: () => void;
  onRecalculate: () => void;
  onCancelDraft: () => void;
  onReverse: () => void;
  onExportCsv: () => void;
  onExportEcr: () => void;
  onExportEsi: () => void;
  onExportPt: () => void;
  onExportBankAdvice: () => void;
}) {
  const primary = guidance.primary;
  const PrimaryIcon = primary ? PRIMARY_ICONS[primary.kind] : null;
  const primaryHandler = (): void => {
    switch (primary?.kind) {
      case "submit":
        return onSubmit();
      case "approve":
        return onApprove();
      case "record-payment":
        return onRecordPayment();
      case "mark-paid":
        return onMarkPaid();
      case "lock":
        return onLock();
      default:
        return;
    }
  };

  return (
    <div className="flex flex-col items-end gap-1.5">
      <div className="flex flex-wrap items-center justify-end gap-2">
        {primary && (
          <Button
            disabled={primary.disabled || busy}
            loading={busy && (primary.kind === "submit" || primary.kind === "mark-paid" || primary.kind === "lock")}
            onClick={primaryHandler}
          >
            {PrimaryIcon && <PrimaryIcon className="mr-1.5 h-4 w-4" />}
            {primary.label}
          </Button>
        )}
        <Popover>
          <PopoverTrigger asChild>
            <Button variant="outline" size="icon" aria-label="More run actions" disabled={busy}>
              <MoreHorizontal className="h-4 w-4" />
            </Button>
          </PopoverTrigger>
          <PopoverContent align="end" aria-label="Run actions" className="w-72 p-2">
            <div className="space-y-1">
              <MenuGroup title="Run">
                {run.status === "DRAFT" && canProcess && (
                  <>
                    <MenuAction icon={RefreshCw} onClick={onRecalculate}>Recalculate…</MenuAction>
                    <div className="px-2 py-1">
                      <ContractorGenerateButton runId={run.id} />
                    </div>
                    <MenuAction icon={Trash2} destructive onClick={onCancelDraft}>Cancel draft…</MenuAction>
                  </>
                )}
                {run.status === "APPROVED" && canProcess && primary?.kind !== "record-payment" && (
                  <MenuAction icon={Banknote} onClick={onRecordPayment}>Record bank payment…</MenuAction>
                )}
                {run.status === "APPROVED" && canApprove && primary?.kind !== "mark-paid" && (
                  <MenuAction icon={Banknote} onClick={onMarkPaid}>Mark run paid…</MenuAction>
                )}
                {run.status === "PAID" && canApprove && (
                  <MenuAction icon={RotateCcw} destructive onClick={onReverse}>Reverse run…</MenuAction>
                )}
                {run.status !== "DRAFT" && run.status !== "APPROVED" && run.status !== "PAID" && (
                  <p className="px-2 py-1.5 text-xs text-muted-foreground">No lifecycle actions in this state.</p>
                )}
                {run.status === "DRAFT" && !canProcess && (
                  <p className="px-2 py-1.5 text-xs text-muted-foreground">Needs payroll:process to change this run.</p>
                )}
              </MenuGroup>
              <MenuGroup title="Exports">
                <MenuAction icon={Download} onClick={onExportCsv}>Payslip CSV</MenuAction>
                <MenuAction icon={Download} onClick={onExportEcr}>PF ECR</MenuAction>
                <MenuAction icon={Download} onClick={onExportEsi}>ESI MC</MenuAction>
                <MenuAction icon={Download} onClick={onExportPt}>PT statement</MenuAction>
                {(run.status === "APPROVED" || run.status === "PAID") && (
                  <MenuAction icon={Download} onClick={onExportBankAdvice}>Bank advice (NEFT)</MenuAction>
                )}
              </MenuGroup>
            </div>
          </PopoverContent>
        </Popover>
      </div>
      {guidance.hint && (
        <p className="max-w-md text-right text-xs text-muted-foreground">{guidance.hint}</p>
      )}
    </div>
  );
}

function MenuGroup({ title, children }: { title: string; children: ReactNode }) {
  return (
    <div className="space-y-0.5">
      <p className="px-2 pt-1 pb-0.5 text-2xs font-semibold uppercase tracking-wide text-muted-foreground">
        {title}
      </p>
      {children}
    </div>
  );
}

function MenuAction({
  icon: Icon,
  children,
  onClick,
  destructive,
}: {
  icon: ComponentType<{ className?: string }>;
  children: ReactNode;
  onClick: () => void;
  destructive?: boolean;
}) {
  return (
    <Button
      variant="ghost"
      className={`h-8 w-full justify-start px-2 text-sm font-normal ${destructive ? "text-danger hover:bg-danger-subtle hover:text-danger dark:text-danger dark:hover:bg-danger-subtle" : ""}`}
      onClick={onClick}
    >
      <Icon className="mr-2 h-4 w-4" />
      {children}
    </Button>
  );
}
