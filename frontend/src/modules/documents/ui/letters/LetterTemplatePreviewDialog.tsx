"use client";

import { fmtDate } from "@/shared/utils/format";
import {
  Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
import { substituteLetterBody } from "./letter-constants";

/** Sample values used by the template preview dialog. */
function letterSampleValues(tenantName: string): Record<string, string> {
  return {
    employeeName: "Asha Menon",
    employeeCode: "MER-0042",
    designation: "Senior Engineer",
    department: "Engineering",
    joiningDate: "03 Apr 2023",
    exitDate: "Present",
    managerName: "Rohit Verma",
    companyName: tenantName,
    date: fmtDate(new Date()),
    salaryMonthly: "₹85,000",
    serialNumber: `LTR-${new Date().getFullYear()}-0042`,
  };
}

// ---------- Template preview (sample substitution) ----------

export function TemplatePreviewDialog({
  preview,
  tenantName,
  onClose,
}: {
  preview: { name: string; body: string } | null;
  tenantName: string;
  onClose: () => void;
}) {
  if (!preview) return null;
  return (
    <Dialog open onOpenChange={(o) => !o && onClose()}>
      <DialogContent className="max-h-[85vh] overflow-y-auto sm:max-w-2xl rounded-lg">
        <DialogHeader>
          <DialogTitle>Preview — {preview.name}</DialogTitle>
          <DialogDescription>
            Placeholders filled with sample data. Real values are resolved from the employee record when a letter is issued.
          </DialogDescription>
        </DialogHeader>
        <div className="rounded-lg border border-border bg-white p-6 text-neutral-foreground sm:p-8">
          <div className="flex items-start justify-between gap-4 border-b border-border pb-4">
            <div>
              <p className="text-base font-bold tracking-tight sm:text-lg">{tenantName}</p>
              <p className="mt-0.5 text-xs uppercase tracking-wide text-neutral-foreground">Letter preview</p>
            </div>
            <div className="text-right text-xs text-neutral-foreground">
              <p className="font-semibold text-neutral-foreground">{`LTR-${new Date().getFullYear()}-0042`}</p>
              <p>Issued {fmtDate(new Date())}</p>
            </div>
          </div>
          <div className="mt-6 whitespace-pre-wrap text-sm leading-relaxed">
            {substituteLetterBody(preview.body, letterSampleValues(tenantName))}
          </div>
        </div>
      </DialogContent>
    </Dialog>
  );
}
