"use client";

// Payslip viewer + printer — the single canonical payslip document/modal
// (the former timemoney copy now re-exports this module). The dialog shows an
// on-screen preview; the Print button portals a clean `.print-root` document
// to <body> so only the payslip reaches paper (page chrome and dialog
// overlays are excluded while printing).
import { useEffect, useMemo, useState } from "react";
import { createPortal } from "react-dom";
import { useQuery } from "@tanstack/react-query";
import { Printer } from "lucide-react";
import { Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { fmtDate, inr, statusLabel } from "@/shared/utils/format";
import { api } from "@/shared/middleware/client-api.client";
import type {
  PayslipArrearsDTO, PayslipDTO, PayslipFbpLineSnapshot, PayslipFbpSnapshot,
} from "@/modules/payroll/types";
import { ArrearsBadge, PayslipArrearsBreakup } from "./PayslipArrears";
import { useTenantSession } from "@/modules/auth/services/session-store.client";
import { brandOnLight } from "@/shared/utils/brand-color";

function periodLabel(month?: number, year?: number): string {
  if (!month || !year) return "Payslip";
  return new Date(year, month - 1, 1).toLocaleDateString("en-IN", { month: "long", year: "numeric" });
}

function Row({ label, value }: { label: string; value: number }) {
  return (
    <tr className="border-b border-dashed border-border/70 last:border-0">
      <td className="py-1.5 text-muted-foreground">{label}</td>
      <td className="py-1.5 text-right font-medium tabular-nums text-foreground">{inr(value)}</td>
    </tr>
  );
}

function TotalRow({ label, value }: { label: string; value: number }) {
  return (
    <tr className="border-t border-border">
      <td className="pt-2.5 pb-1 font-semibold text-foreground">{label}</td>
      <td className="pt-2.5 pb-1 text-right font-semibold tabular-nums text-foreground">{inr(value)}</td>
    </tr>
  );
}

// ------------------------------------------------------------------
// FBP breakup (slice F11): parsed from the payslip calculationSnapshot.
// T1 adds per-line fbp fields + a summary to the snapshot; the parser
// below tolerates the current bare `[{key,category,amount}]` shape,
// flat per-line `fbp*` fields, a nested per-line `fbp` object, and
// `fbp`/`fbpSummary` summary objects (aliases included). No fbp data
// at all -> null -> no section and no badge (graceful absence).
// ------------------------------------------------------------------

/** Shared "FBP" chip for payslip surfaces (mirrors the Arrears chip). */
export function FbpBadge() {
  return (
    <span className="rounded-full border border-info/25 bg-info-subtle px-2 py-0.5 text-xs font-medium text-info dark:border-info/25 dark:bg-info-subtle dark:text-info">
      FBP
    </span>
  );
}

function asRec(value: unknown): Record<string, unknown> | null {
  return value && typeof value === "object" && !Array.isArray(value)
    ? (value as Record<string, unknown>)
    : null;
}

function numOf(rec: Record<string, unknown> | null, keys: string[]): number | null {
  if (!rec) return null;
  for (const key of keys) {
    const v = rec[key];
    const n = typeof v === "number" ? v : typeof v === "string" ? Number(v) : NaN;
    if (Number.isFinite(n)) return n;
  }
  return null;
}

function strOf(rec: Record<string, unknown> | null, keys: string[]): string | null {
  if (!rec) return null;
  for (const key of keys) {
    const v = rec[key];
    if (typeof v === "string" && v.trim() !== "") return v;
  }
  return null;
}

function boolOf(rec: Record<string, unknown> | null, keys: string[]): boolean | null {
  if (!rec) return null;
  for (const key of keys) {
    if (typeof rec[key] === "boolean") return rec[key] as boolean;
  }
  return null;
}

function fbpLineLabel(key: string): string {
  return key
    .replace(/_/g, " ")
    .toLowerCase()
    .replace(/\b\w/g, (c) => c.toUpperCase());
}

function normalizeFbpLine(raw: unknown): PayslipFbpLineSnapshot | null {
  const rec = asRec(raw);
  if (!rec) return null;
  const nested = asRec(rec.fbp);
  const allocated =
    numOf(nested, ["allocatedMonthly", "allocated", "fbpAllocatedMonthly"]) ??
    numOf(rec, ["fbpAllocatedMonthly", "allocatedMonthly", "fbpAllocated", "allocated"]);
  let effective =
    numOf(nested, ["effectiveMonthly", "effective", "fbpEffectiveMonthly"]) ??
    numOf(rec, ["fbpEffectiveMonthly", "effectiveMonthly", "fbpEffective", "effective"]);
  const prorated =
    numOf(nested, ["proratedMonthly", "prorated", "fbpProratedMonthly"]) ??
    numOf(rec, ["fbpProratedMonthly", "proratedMonthly", "fbpProrated", "prorated"]);
  const proratedExempt =
    numOf(nested, ["proratedExemptMonthly", "proratedExempt"]) ??
    numOf(rec, ["proratedExemptMonthly"]);
  const hasFbpSignal =
    nested !== null || allocated !== null || effective !== null || prorated !== null ||
    boolOf(nested, ["exempt", "isExempt"]) !== null ||
    boolOf(rec, ["fbpExempt", "exempt", "isExempt"]) !== null;
  if (!hasFbpSignal) return null;
  // The evaluated snapshot line amount IS the full-month effective amount
  // for an FBP head (the assembler overwrites it), so it is a safe
  // fallback when no explicit effective field was written.
  if (effective === null) effective = numOf(rec, ["amount"]);
  const key =
    strOf(rec, ["key", "componentKey"]) ??
    strOf(nested, ["key", "componentKey", "componentId"]) ??
    strOf(rec, ["componentId"]) ??
    "";
  const category =
    strOf(nested, ["category"]) ?? strOf(rec, ["category", "fbpCategory"]);
  const exempt =
    boolOf(nested, ["exempt", "isExempt"]) ??
    boolOf(rec, ["fbpExempt", "exempt", "isExempt"]) ??
    (category ? category.trim().toUpperCase() === "REIMBURSEMENT" : null);
  return {
    key,
    label:
      strOf(rec, ["label", "name"]) ??
      strOf(nested, ["label", "name", "componentKey", "key"]) ??
      (key ? fbpLineLabel(key) : "FBP head"),
    category,
    exempt,
    allocatedMonthly: allocated,
    effectiveMonthly: effective,
    proratedMonthly: prorated,
    proratedExemptMonthly: proratedExempt,
  };
}

/**
 * Parses FBP metadata out of a `calculationSnapshot` JSON string.
 * Returns null when the snapshot carries no fbp data (legacy/pre-T1
 * payslips) so callers render nothing. Never throws.
 */
export function parsePayslipFbpSnapshot(
  snapshot: string | null | undefined,
): PayslipFbpSnapshot | null {
  if (!snapshot) return null;
  let root: unknown;
  try {
    root = JSON.parse(snapshot);
  } catch {
    return null;
  }
  const rootRec = asRec(root);
  const fbpRec = asRec(rootRec?.fbp) ?? asRec(rootRec?.fbpSummary) ?? asRec(rootRec?.summary);
  const listOf = (rec: Record<string, unknown> | null): unknown[] =>
    rec && Array.isArray(rec.lines)
      ? (rec.lines as unknown[])
      : rec && Array.isArray(rec.components)
        ? (rec.components as unknown[])
        : [];

  // Prefer an explicit fbp summary line list; else the snapshot lines.
  let rawLines = listOf(fbpRec);
  if (rawLines.length === 0 && Array.isArray(root)) rawLines = root as unknown[];
  if (rawLines.length === 0 && rootRec) rawLines = listOf(rootRec);
  let lines = rawLines
    .map(normalizeFbpLine)
    .filter((l): l is PayslipFbpLineSnapshot => l !== null);
  if (lines.length === 0 && fbpRec && rootRec) {
    // Summary-only shape without a lines array: nothing to itemise, but
    // the totals below may still justify the section.
    lines = [];
  }

  // Landed T1 shape: root is the legacy line array; each FBP line's
  // nested `fbp.summary` carries the (proof-adjusted) totals, identical
  // on every FBP line. Prefer it over line-summed fallbacks so proof
  // gating is reflected in the exempt totals.
  const embeddedSummary = (() => {
    for (const raw of rawLines) {
      const rec = asRec(raw);
      const summary = asRec(asRec(rec?.fbp)?.summary);
      if (summary) return summary;
    }
    return null;
  })();
  const summaryRec = embeddedSummary ?? fbpRec ?? rootRec;
  const totalOf = (keys: string[]) => numOf(summaryRec, keys);
  const sumLines = (pick: (l: PayslipFbpLineSnapshot) => number | null, exemptOnly: boolean) => {
    let any = false;
    let sum = 0;
    for (const line of lines) {
      if (exemptOnly && line.exempt !== true) continue;
      const v = pick(line);
      if (v === null) continue;
      any = true;
      sum += v;
    }
    return any ? sum : null;
  };

  const parsed: PayslipFbpSnapshot = {
    lines,
    totalAllocatedMonthly:
      totalOf(["totalAllocatedMonthly", "totalAllocated"]) ??
      sumLines((l) => l.allocatedMonthly, false),
    totalEffectiveMonthly:
      totalOf(["totalEffectiveMonthly", "totalEffective"]) ??
      sumLines((l) => l.effectiveMonthly, false),
    totalProratedMonthly:
      totalOf(["totalProratedMonthly", "totalProrated"]) ??
      sumLines((l) => l.proratedMonthly, false),
    totalExemptMonthly:
      totalOf(["totalExemptMonthly", "totalExempt", "exemptMonthly"]) ??
      sumLines((l) => l.effectiveMonthly, true),
    totalProratedExemptMonthly:
      totalOf(["totalProratedExemptMonthly", "proratedExemptMonthly"]) ??
      sumLines((l) => l.proratedExemptMonthly ?? l.proratedMonthly, true),
    totalExemptAnnualized: totalOf(["totalExemptAnnualized", "exemptAnnualized"]),
    basketMonthly: totalOf(["basketMonthly", "basket"]),
    residualMonthly: totalOf(["residualMonthly", "residual"]),
    proratedResidualMonthly: totalOf(["proratedResidualMonthly", "residualProratedMonthly"]),
  };

  const hasTotals = [
    parsed.totalAllocatedMonthly,
    parsed.totalEffectiveMonthly,
    parsed.totalProratedMonthly,
    parsed.totalExemptMonthly,
    parsed.totalProratedExemptMonthly,
    parsed.residualMonthly,
    parsed.proratedResidualMonthly,
  ].some((v) => v !== null);
  if (parsed.lines.length === 0 && !hasTotals) return null;
  return parsed;
}

function fbpAmount(value: number | null): string {
  return value != null ? inr(value) : "—";
}

export function PayslipFbpBreakup({ fbp }: { fbp: PayslipFbpSnapshot | null | undefined }) {
  if (!fbp || (fbp.lines.length === 0 && fbp.totalExemptMonthly === null && fbp.totalProratedExemptMonthly === null)) {
    return null;
  }
  const showProrated = fbp.lines.some((l) => l.proratedMonthly !== null) || fbp.totalProratedMonthly !== null;
  const residualNote =
    fbp.residualMonthly !== null || fbp.proratedResidualMonthly !== null
      ? `Unallocated flexible amount (${fbpAmount(fbp.residualMonthly)} full-month` +
        `${fbp.proratedResidualMonthly !== null ? `, ${fbpAmount(fbp.proratedResidualMonthly)} this period` : ""}) ` +
        `is paid as taxable other allowances in gross above.`
      : "Any amount not allocated to these heads is paid as taxable other allowances in gross above.";

  return (
    <section className="mt-4 border-t pt-4">
      <div className="flex items-center justify-between gap-2">
        <p className="text-xs font-semibold uppercase tracking-wide text-muted-foreground">
          Flexible benefit breakup
        </p>
        <FbpBadge />
      </div>
      <p className="mt-1 text-xs text-muted-foreground">
        Flexible benefit amounts already included in gross earnings above — shown here for breakup only.
      </p>

      {fbp.lines.length > 0 && (
        <div className="mt-3">
          <div className="overflow-x-auto rounded-lg border border-border/80">
            <table aria-label="Flexible benefit breakup" className="w-full text-sm">
              <thead className="border-b bg-surface-sunken text-2xs uppercase tracking-wider text-muted-foreground">
                <tr className="text-left">
                  <th scope="col" className="px-3 py-2 font-semibold">Plan head</th>
                  <th scope="col" className="px-3 py-2 font-semibold">Allocated → Effective</th>
                  {showProrated && <th scope="col" className="px-3 py-2 text-right font-semibold">This period</th>}
                  <th scope="col" className="px-3 py-2 text-right font-semibold">Tax</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-border/70">
                {fbp.lines.map((line, i) => (
                  <tr key={`${line.key}:${i}`} className="transition-colors duration-(--motion-duration-fast) hover:bg-muted/25">
                    <td className="px-3 py-2 font-medium text-foreground">{line.label}</td>
                    <td className="px-3 py-2 whitespace-nowrap tabular-nums text-muted-foreground">
                      {fbpAmount(line.allocatedMonthly)} → <span className="font-medium text-foreground">{fbpAmount(line.effectiveMonthly)}</span>
                    </td>
                    {showProrated && (
                      <td className="px-3 py-2 text-right font-medium tabular-nums">{fbpAmount(line.proratedMonthly)}</td>
                    )}
                    <td
                      className={`px-3 py-2 text-right font-medium ${
                        line.exempt === true
                          ? "text-success"
                          : "text-muted-foreground"
                      }`}
                    >
                      {line.exempt === true ? "Exempt" : line.exempt === false ? "Taxable" : "—"}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <p className="mt-1 text-xs text-muted-foreground">
            Allocated/effective are full-month amounts (effective is capped at the head limit);
            this-period amounts are after paid-days proration. Exempt totals reflect approved
            proofs where a proof exists for the head.
          </p>
        </div>
      )}

      <table className="mt-3 w-full text-sm">
        <tbody>
          {fbp.totalExemptMonthly !== null && (
            <Row label="Exempt flexible benefits (full-month)" value={fbp.totalExemptMonthly} />
          )}
          {fbp.totalProratedExemptMonthly !== null && (
            <Row label="Exempt flexible benefits (this period)" value={fbp.totalProratedExemptMonthly} />
          )}
          {fbp.totalExemptAnnualized !== null && (
            <Row label="Exempt annualized (used for TDS)" value={fbp.totalExemptAnnualized} />
          )}
          {fbp.residualMonthly !== null && (
            <Row label="Residual to taxable allowances (full-month)" value={fbp.residualMonthly} />
          )}
          {fbp.proratedResidualMonthly !== null && (
            <Row label="Residual to taxable allowances (this period)" value={fbp.proratedResidualMonthly} />
          )}
        </tbody>
      </table>
      <p className="mt-1 text-xs text-muted-foreground">{residualNote}</p>
    </section>
  );
}

function PayslipDocument({
  payslip,
  tenantName,
  brandColor,
  logoText = "W",
  arrears,
  fbpSnapshot,
}: {
  payslip: PayslipDTO;
  tenantName: string;
  brandColor?: string;
  logoText?: string;
  // Wave F5: fetched by PayslipModal; rendered inside the document so the
  // printed payslip carries the same breakup. Null/absent = no section.
  arrears?: PayslipArrearsDTO | null;
  // Slice F11: FBP metadata parsed from payslip.calculationSnapshot by
  // PayslipModal; null/absent (no fbp key) = no section.
  fbpSnapshot?: PayslipFbpSnapshot | null;
}) {
  const chipColor = brandColor ? (brandOnLight(brandColor) ?? undefined) : undefined;
  return (
    <div className="print-root rounded-lg border bg-card p-6 text-sm">
      <div className="flex items-start justify-between border-b pb-4">
        <div className="flex items-center gap-3">
          <div
            className="flex h-10 w-10 items-center justify-center rounded-lg bg-primary text-sm font-bold text-primary-foreground"
            style={chipColor ? { backgroundColor: chipColor } : undefined}
          >
            {logoText.slice(0, 2)}
          </div>
          <div>
            <p className="text-base font-semibold">{tenantName}</p>
            <p className="text-xs text-muted-foreground">Payslip for {periodLabel(payslip.periodMonth, payslip.periodYear)}</p>
          </div>
        </div>
        <div className="text-right text-xs text-muted-foreground">
          <p className="font-semibold text-foreground">{payslip.employeeName}</p>
          <p className="font-mono text-2xs">{payslip.employeeCode}</p>
          <p className="tabular-nums">
            {payslip.paidDays} paid · {payslip.lopDays} LOP of {payslip.workingDays} days
          </p>
        </div>
      </div>

      <div className="mt-4 grid gap-4 sm:grid-cols-2">
        <div className="rounded-lg border border-border/80 bg-surface-sunken/35 p-3.5 print:border-border print:bg-transparent">
          <p className="mb-2 text-2xs font-semibold uppercase tracking-wider text-muted-foreground">Earnings</p>
          <table className="w-full">
            <tbody>
              <Row label="Basic" value={payslip.basic} />
              <Row label="House rent allowance" value={payslip.hra} />
              <Row label="Other allowances" value={payslip.allowances} />
              <Row label="Variable pay" value={payslip.variablePay} />
              <TotalRow label="Gross earnings" value={payslip.gross} />
            </tbody>
          </table>
        </div>
        <div className="rounded-lg border border-border/80 bg-surface-sunken/35 p-3.5 print:border-border print:bg-transparent">
          <p className="mb-2 text-2xs font-semibold uppercase tracking-wider text-muted-foreground">Deductions</p>
          <table className="w-full">
            <tbody>
              <Row label="Provident fund (PF)" value={payslip.pfEmployee} />
              <Row label="Employee state insurance (ESI)" value={payslip.esiEmployee} />
              <Row label="TDS" value={payslip.tds} />
              <Row label="Professional tax" value={payslip.professionalTax} />
              {(payslip.lwf ?? 0) > 0 && (
                <Row label="Labour Welfare Fund" value={payslip.lwf ?? 0} />
              )}
              <Row label="Other deductions" value={payslip.otherDeductions} />
              <TotalRow label="Total deductions" value={payslip.totalDeductions} />
            </tbody>
          </table>
        </div>
      </div>

      <div
        className={`mt-4 flex items-center justify-between rounded-lg border px-4 py-3.5 ${
          payslip.net < 0
            ? "border-danger/30 bg-danger-subtle"
            : "border-primary/25 bg-primary/8"
        }`}
      >
        <div>
          <p className="text-sm font-semibold text-foreground">Net pay</p>
          <p className="text-2xs text-muted-foreground">
            {payslip.net < 0 ? "Negative net — review deductions" : "Take-home credited for this period"}
          </p>
        </div>
        <p
          className={`font-display text-xl font-bold tracking-tight tabular-nums ${
            payslip.net < 0 ? "text-danger" : "text-primary-strong"
          }`}
        >
          {inr(payslip.net)}
        </p>
      </div>

      <PayslipArrearsBreakup arrears={arrears} />

      <PayslipFbpBreakup fbp={fbpSnapshot} />

      <p className="mt-3 text-xs text-muted-foreground">
        Processed with payroll rule v{payslip.ruleVersion}. Generated by WorkZen HR — this is a system-generated statement.
      </p>
    </div>
  );
}

export function PayslipModal({
  payslip,
  tenantName,
  open,
  onOpenChange,
}: {
  payslip: PayslipDTO | null;
  // Optional so callers that omit it (the former timemoney module's API)
  // fall back to the session tenant — see the module header note.
  tenantName?: string;
  open: boolean;
  onOpenChange: (open: boolean) => void;
}) {
  const tenant = useTenantSession()?.tenant;
  const [printing, setPrinting] = useState(false);

  // Printing: portal the payslip to <body>, tag the body so every other
  // top-level node is hidden for the duration of window.print().
  useEffect(() => {
    if (!printing) return;
    document.body.classList.add("payslip-printing");
    const after = () => setPrinting(false);
    window.addEventListener("afterprint", after);
    const timer = window.setTimeout(() => window.print(), 50);
    return () => {
      document.body.classList.remove("payslip-printing");
      window.removeEventListener("afterprint", after);
      window.clearTimeout(timer);
    };
  }, [printing]);

  // Wave F5: arrears folded into this payslip, fetched once per payslip.
  // Loaded here (not inside PayslipDocument) so Print can wait for it;
  // a failure never blocks the payslip itself — see the retry affordance.
  const payslipId = payslip?.id;
  const arrearsQ = useQuery({
    queryKey: ["payroll", "payslip-arrears", payslipId],
    queryFn: () => api.get<PayslipArrearsDTO>(`/api/v1/tenant/payroll/payslips/${payslipId}/arrears`),
    enabled: !!payslipId && open,
  });

  // Slice F11: FBP breakup metadata lives in the calculation snapshot
  // (no fetch). Null when the snapshot has no fbp data — no section/badge.
  const fbpSnapshot = useMemo(
    () => parsePayslipFbpSnapshot(payslip?.calculationSnapshot),
    [payslip?.calculationSnapshot],
  );

  if (!payslip) return null;

  const resolvedTenantName = tenantName ?? tenant?.name ?? "Workspace";
  const brandColor = tenant?.brandColor ?? undefined;
  const logoText = tenant?.logoText || resolvedTenantName[0] || "W";

  return (
    <>
      <style>{`
#print-payslip-portal { display: none; }
@media print {
  body.payslip-printing > *:not(#print-payslip-portal) { display: none !important; }
  body.payslip-printing #print-payslip-portal { display: block !important; }
}`}</style>
      {printing &&
        createPortal(
          <div id="print-payslip-portal">
            <PayslipDocument payslip={payslip} tenantName={resolvedTenantName} brandColor={brandColor} logoText={logoText} arrears={arrearsQ.data ?? null} fbpSnapshot={fbpSnapshot} />
          </div>,
          document.body
        )}
      <Dialog open={open} onOpenChange={onOpenChange}>
        <DialogContent className="max-w-2xl overflow-y-auto rounded-lg">
          <DialogHeader className="no-print">
            <DialogTitle className="flex flex-wrap items-center justify-between gap-2">
              <span>Payslip — {periodLabel(payslip.periodMonth, payslip.periodYear)}</span>
              <span className="flex items-center gap-2">
                <StatusBadge value={payslip.runStatus ?? undefined} />
                {(arrearsQ.data?.hasArrears || payslip.hasArrears) && <ArrearsBadge />}
                {fbpSnapshot && <FbpBadge />}
                <button
                  type="button"
                  onClick={() => setPrinting(true)}
                  disabled={arrearsQ.isLoading}
                  title={arrearsQ.isLoading ? "Loading arrears breakup…" : undefined}
                  className="inline-flex items-center gap-1.5 rounded-md border bg-card px-2.5 py-1.5 text-xs font-medium hover:bg-muted disabled:cursor-not-allowed disabled:opacity-50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring focus-visible:ring-offset-1"
                >
                  <Printer className="h-3.5 w-3.5" /> Print
                </button>
              </span>
            </DialogTitle>
            <DialogDescription>Review, print or save as PDF from the print dialog.</DialogDescription>
          </DialogHeader>
          {payslip.paymentStatus && (
            <div className="no-print mb-2 flex flex-wrap items-center gap-2 text-xs text-muted-foreground">
              <span className="font-medium text-foreground">Payment</span>
              <StatusBadge value={payslip.paymentStatus} />
              {payslip.paymentDate && <span>{fmtDate(payslip.paymentDate)}</span>}
              {payslip.paymentReference && <span>Ref {payslip.paymentReference}</span>}
              {payslip.paymentStatus === "FAILED" && payslip.paymentFailureReason && (
                <span className="text-danger">{payslip.paymentFailureReason}</span>
              )}
              {payslip.paymentStatus === "HELD" && payslip.paymentHoldReason && (
                <span className="text-warning">On hold: {payslip.paymentHoldReason}</span>
              )}
            </div>
          )}
          <div className="no-print mb-2 text-xs text-muted-foreground">
            Run status: {statusLabel(payslip.runStatus)} · {payslip.paidDays} paid days · {payslip.lopDays} loss of pay
            {arrearsQ.isLoading && <span> · Loading arrears breakup…</span>}
            {arrearsQ.isError && (
              <button
                type="button"
                onClick={() => void arrearsQ.refetch()}
                className="ml-1 rounded-md underline hover:text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring focus-visible:ring-offset-1"
              >
                Arrears breakup unavailable — retry
              </button>
            )}
          </div>
          <PayslipDocument payslip={payslip} tenantName={resolvedTenantName} brandColor={brandColor} logoText={logoText} arrears={arrearsQ.data ?? null} fbpSnapshot={fbpSnapshot} />
        </DialogContent>
      </Dialog>
    </>
  );
}
