"use client";

// Payroll — "Contractors" tab (payroll:read_all; mutations payroll:process).
// Slice F7: admin for contractor masters + payslip scaffolding on backend
// slice R4 (`ContractorController`):
//   GET    /api/v1/tenant/payroll/contractors?status=ACTIVE|ENDED   -> bare array
//   POST   /api/v1/tenant/payroll/contractors                        (create)
//   PATCH  /api/v1/tenant/payroll/contractors/{id}                   (null = unchanged)
//   POST   /api/v1/tenant/payroll/contractors/{id}/end-contract      (confirm)
//   POST   /api/v1/tenant/payroll/contractors/{id}/portal-token      (mint/rotate; raw token returned once, F12)
//   POST   /api/v1/tenant/payroll/contractors/generate-payslips?runId= (per-run, idempotent)
//   GET    /api/v1/tenant/payroll/contractors/{id}/payslips          (history dialog)
//   GET    /api/v1/tenant/payroll/contractors/tds-26q.txt?fy=&quarter= (F20, V3 26Q text download via api.download)
// The full bank account number is write-only: responses carry only the
// derived last-4, so the edit form seeds the account input empty and
// displays "•••• {last4}" as the placeholder.
// NOTE (follow-up): R4 shipped `ContractorPayslipResponse` but no payslip
// list endpoint ("No read endpoint ships in this foundation slice"). The
// history dialog targets the nested `/{id}/payslips` path and degrades to
// an inline unavailable message (with retry) until the read lands.

import { useCallback, useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Download, KeyRound, LockKeyhole, Plus, Users } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import type { ListResponse } from "@/shared/types/common.types";
import type { EmployeeOptionDTO } from "@/modules/employees/types";
import type {
  ContractorDTO, ContractorGenerationSummaryDTO, ContractorPaymentMethod,
  ContractorPayslipDTO, ContractorPortalTokenDTO, ContractorTdsSection,
} from "@/modules/payroll/types";
import { ContractorPortalTokenDialog, type IssuedPortalToken } from "./ContractorPortalTokenDialog";
import { fmtDate, inr } from "@/shared/utils/format";
import { periodLabel } from "@/shared/utils/date-utils";
import { currentFinancialYear, currentQuarter } from "@/modules/payroll/calculators/financial-year";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import { Field } from "@/components/shared/Field";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { MutButton } from "@/components/shared/MutButton";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import {
  Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Switch } from "@/components/ui/switch";
import {
  Select, SelectContent, SelectItem, SelectTrigger, SelectValue,
} from "@/components/ui/select";

// ---------- Options / labels (backend enums: ContractorMapper / ContractorTdsSection) ----------

export const CONTRACTOR_TDS_SECTION_LABELS: Record<string, string> = {
  NONE: "No TDS",
  TECHNICAL_194J: "Technical 194J · 2%",
  PROFESSIONAL_194J: "Professional 194J · 10%",
};

const TDS_SECTION_OPTIONS: { value: ContractorTdsSection; label: string }[] = [
  { value: "NONE", label: "No TDS (NONE)" },
  { value: "TECHNICAL_194J", label: "Technical services — 194J (2%)" },
  { value: "PROFESSIONAL_194J", label: "Professional services — 194J (10%)" },
];

const PAYMENT_METHOD_OPTIONS: { value: ContractorPaymentMethod; label: string }[] = [
  { value: "BANK_TRANSFER", label: "Bank transfer" },
  { value: "CASH", label: "Cash" },
  { value: "CHEQUE", label: "Cheque" },
  { value: "MANUAL", label: "Manual" },
];

export const CONTRACTOR_PAYMENT_METHOD_LABELS: Record<string, string> = {
  BANK_TRANSFER: "Bank transfer",
  CASH: "Cash",
  CHEQUE: "Cheque",
  MANUAL: "Manual",
};

/** Sentinel for the optional manager select (Radix forbids an empty value). */
const NO_MANAGER = "__none__";

/** FY options for the 26Q download (F20): the current financial year ±2,
 *  labelled "2026-27" — the `fy` format the 26Q endpoint expects. */
const FINANCIAL_YEAR_OPTIONS: string[] = (() => {
  const start = Number(currentFinancialYear().slice(0, 4)) || new Date().getFullYear();
  return Array.from({ length: 5 }, (_, i) => {
    const y = start - 2 + i;
    return `${y}-${String(y + 1).slice(2)}`;
  });
})();

const QUARTER_OPTIONS: { value: string; label: string }[] = [1, 2, 3, 4].map((q) => ({
  value: String(q),
  label: `Q${q}`,
}));

const EMPTY_CONTRACTORS: ContractorDTO[] = [];
const EMPTY_PAYSLIPS: ContractorPayslipDTO[] = [];
const contractorRowKey = (c: ContractorDTO) => c.id;
const payslipRowKey = (p: ContractorPayslipDTO) => p.id;

export const CONTRACTORS_QUERY_KEY = ["payroll", "contractors"] as const;

type ContractorListPayload = ListResponse<ContractorDTO> | ContractorDTO[] | { contractors?: ContractorDTO[] };

export function normalizeContractorList(payload: ContractorListPayload | null | undefined): ContractorDTO[] {
  if (!payload) return EMPTY_CONTRACTORS;
  if (Array.isArray(payload)) return payload;
  const structural = payload as { rows?: unknown; contractors?: unknown };
  if (Array.isArray(structural.rows)) return structural.rows as ContractorDTO[];
  if (Array.isArray(structural.contractors)) return structural.contractors as ContractorDTO[];
  return EMPTY_CONTRACTORS;
}

/** Shared loader. The backend accepts ONE status per call (default ACTIVE),
 *  so "ALL" fetches ACTIVE + ENDED and merges client-side. */
export async function loadContractors(statusFilter: string): Promise<ContractorDTO[]> {
  if (statusFilter === "ALL") {
    const [active, ended] = await Promise.all([
      api.get<ContractorListPayload>("/api/v1/tenant/payroll/contractors?status=ACTIVE"),
      api.get<ContractorListPayload>("/api/v1/tenant/payroll/contractors?status=ENDED"),
    ]);
    return [...normalizeContractorList(active), ...normalizeContractorList(ended)]
      .sort((a, b) => a.contractorCode.localeCompare(b.contractorCode));
  }
  const payload = await api.get<ContractorListPayload>(
    `/api/v1/tenant/payroll/contractors?status=${encodeURIComponent(statusFilter)}`,
  );
  return normalizeContractorList(payload);
}

/** Display rate for a contractor: override fraction when present, else the
 *  stored section label (which already carries the statutory rate). */
function tdsBadgeLabel(c: ContractorDTO): string {
  const base = CONTRACTOR_TDS_SECTION_LABELS[c.tdsSection ?? ""] ?? c.tdsSection ?? "No TDS";
  if (c.tdsRateOverride == null) return base;
  const pct = Number((Number(c.tdsRateOverride) * 100).toFixed(4));
  return `${base} · override ${pct}%`;
}

function ratePctDisplay(fraction: number | null | undefined): string | null {
  if (fraction == null) return null;
  return `${Number((Number(fraction) * 100).toFixed(4))}%`;
}

/** Portal-token presence as exposed on the DTO (F12): the backend
 *  `ContractorResponse` carries only `portalTokenExpiresAt` (null = no token
 *  minted OR a legacy never-expiring token), so a non-null expiry is the
 *  only positive has-token signal available. */
function contractorHasPortalToken(c: ContractorDTO): boolean {
  return !!c.portalTokenExpiresAt;
}

function contractorPortalTokenExpired(c: ContractorDTO): boolean {
  if (!c.portalTokenExpiresAt) return false;
  const t = new Date(c.portalTokenExpiresAt).getTime();
  return !Number.isNaN(t) && t < Date.now();
}

/** Relative hint ("expires in N days") for a future portal-token expiry
 *  (F15 polish). Null when there is no expiry, it is unparseable, or it has
 *  already passed (the expired badge covers that state). Whole days remaining,
 *  rounded up so a token expiring later today still reads "1 day". */
function contractorPortalTokenExpiresInLabel(c: ContractorDTO): string | null {
  if (!c.portalTokenExpiresAt) return null;
  const t = new Date(c.portalTokenExpiresAt).getTime();
  if (Number.isNaN(t)) return null;
  const diffMs = t - Date.now();
  if (diffMs <= 0) return null;
  const days = Math.ceil(diffMs / 86_400_000);
  return days === 1 ? "expires in 1 day" : `expires in ${days} days`;
}

/** Expires-soon warning (F18 polish): the token is still valid but its expiry
 *  falls within 7 days. Null, unparseable or past expiries are not "soon" —
 *  the dash / expired badge already cover those states. */
function contractorPortalTokenExpiresSoon(c: ContractorDTO): boolean {
  if (!c.portalTokenExpiresAt) return false;
  const t = new Date(c.portalTokenExpiresAt).getTime();
  if (Number.isNaN(t)) return false;
  const diffMs = t - Date.now();
  return diffMs > 0 && diffMs <= 7 * 86_400_000;
}

// ---------- Per-run generation button (used by run detail, DRAFT runs) ----------

/** "Generate contractor payslips" for one run. Generation is run-scoped and
 *  idempotent per contractor/period on the backend, so an off-cycle run's
 *  DRAFT screen gets the same button with no period assumptions beyond the
 *  run context. The backend refuses PAID/LOCKED/REVERSED/CANCELLED runs
 *  (409 copy surfaced via toast); totals in the summary cover only the
 *  slips generated by THIS call. */
export function ContractorGenerateButton({ runId }: { runId: string }) {
  const qc = useQueryClient();
  const generate = useMutation({
    mutationFn: () =>
      api.post<ContractorGenerationSummaryDTO>(
        `/api/v1/tenant/payroll/contractors/generate-payslips?runId=${encodeURIComponent(runId)}`,
      ),
    onSuccess: (summary) => {
      const parts =
        summary.generatedCount > 0
          ? `Generated ${summary.generatedCount} contractor payslip${summary.generatedCount === 1 ? "" : "s"} · net ${inr(summary.totalNet)}.`
          : "No new contractor payslips generated.";
      toast.success(
        summary.skippedExistingCount > 0
          ? `${parts} ${summary.skippedExistingCount} already existed for this period (skipped).`
          : parts,
      );
      // Run totals/payslips may have merged contractor amounts server-side.
      void qc.invalidateQueries({ queryKey: ["payroll"] });
    },
    onError: (err: Error) => toast.error(err.message),
  });
  return (
    <Button
      variant="outline"
      size="sm"
      disabled={generate.isPending}
      onClick={() => generate.mutate()}
    >
      <Users className="mr-1.5 h-3.5 w-3.5" /> {generate.isPending ? "Generating…" : "Generate contractor payslips"}
    </Button>
  );
}

// ---------- Form ----------

interface ContractorForm {
  contractorCode: string;
  name: string;
  email: string;
  phone: string;
  pan: string;
  payRateMonthly: string;
  paymentMethod: ContractorPaymentMethod;
  tdsSection: ContractorTdsSection;
  /** Percent as typed (e.g. "5"); converted to a fraction (0.05) on submit. */
  tdsRateOverridePct: string;
  epfEnabled: boolean;
  esiEnabled: boolean;
  uan: string;
  esiNumber: string;
  bankName: string;
  /** Write-only: never seeded from the DTO (responses carry only last-4). */
  bankAccountNumber: string;
  bankIfsc: string;
  contractStart: string;
  contractEnd: string;
  /** "" = no manager (sentinel-handled at the select). */
  managerEmployeeId: string;
  portalEmail: string;
}

const EMPTY_FORM: ContractorForm = {
  contractorCode: "", name: "", email: "", phone: "", pan: "",
  payRateMonthly: "", paymentMethod: "BANK_TRANSFER", tdsSection: "NONE",
  tdsRateOverridePct: "", epfEnabled: false, esiEnabled: false,
  uan: "", esiNumber: "", bankName: "", bankAccountNumber: "", bankIfsc: "",
  contractStart: "", contractEnd: "", managerEmployeeId: "", portalEmail: "",
};

function formFromContractor(c: ContractorDTO): ContractorForm {
  return {
    contractorCode: c.contractorCode,
    name: c.name,
    email: c.email ?? "",
    phone: c.phone ?? "",
    pan: c.pan ?? "",
    payRateMonthly: c.payRateMonthly == null ? "" : String(c.payRateMonthly),
    paymentMethod: (PAYMENT_METHOD_OPTIONS.some((o) => o.value === c.paymentMethod)
      ? c.paymentMethod
      : "BANK_TRANSFER") as ContractorPaymentMethod,
    tdsSection: (TDS_SECTION_OPTIONS.some((o) => o.value === c.tdsSection)
      ? c.tdsSection
      : "NONE") as ContractorTdsSection,
    tdsRateOverridePct: c.tdsRateOverride == null ? "" : String(Number((Number(c.tdsRateOverride) * 100).toFixed(4))),
    epfEnabled: c.epfEnabled === true,
    esiEnabled: c.esiEnabled === true,
    uan: c.uan ?? "",
    esiNumber: c.esiNumber ?? "",
    bankName: c.bankName ?? "",
    bankAccountNumber: "",
    bankIfsc: c.bankIfsc ?? "",
    contractStart: c.contractStart ? c.contractStart.slice(0, 10) : "",
    contractEnd: c.contractEnd ? c.contractEnd.slice(0, 10) : "",
    managerEmployeeId: c.managerEmployeeId ?? "",
    portalEmail: c.portalEmail ?? "",
  };
}

function validateForm(form: ContractorForm): boolean {
  if (!form.contractorCode.trim() || !form.name.trim()) return false;
  const rate = Number(form.payRateMonthly);
  if (form.payRateMonthly.trim() === "" || !Number.isFinite(rate) || rate < 0) return false;
  if (form.tdsRateOverridePct.trim() !== "") {
    const pct = Number(form.tdsRateOverridePct);
    if (!Number.isFinite(pct) || pct < 0 || pct > 100) return false;
  }
  if (form.contractStart && form.contractEnd && form.contractEnd < form.contractStart) return false;
  return true;
}

/** Builds the create/PATCH payload. Blank optional strings are omitted
 *  (undefined) — on PATCH the backend treats null/absent as "unchanged",
 *  and a blank bank account must never clear the stored number. The TDS
 *  override percent becomes the backend fraction (0.05 = 5%). */
function buildPayload(form: ContractorForm) {
  const opt = (v: string) => (v.trim() ? v.trim() : undefined);
  return {
    contractorCode: form.contractorCode.trim(),
    name: form.name.trim(),
    email: opt(form.email),
    phone: opt(form.phone),
    pan: opt(form.pan),
    bankAccountNumber: opt(form.bankAccountNumber),
    bankIfsc: opt(form.bankIfsc),
    bankName: opt(form.bankName),
    payRateMonthly: Number(form.payRateMonthly),
    paymentMethod: form.paymentMethod,
    tdsSection: form.tdsSection,
    tdsRateOverride:
      form.tdsRateOverridePct.trim() === "" ? undefined : Number(form.tdsRateOverridePct) / 100,
    epfEnabled: form.epfEnabled,
    esiEnabled: form.esiEnabled,
    uan: opt(form.uan),
    esiNumber: opt(form.esiNumber),
    managerEmployeeId: opt(form.managerEmployeeId),
    contractStart: opt(form.contractStart),
    contractEnd: opt(form.contractEnd),
    portalEmail: opt(form.portalEmail),
  };
}

// ---------- Tab ----------

export function ContractorsTab() {
  const permissions = usePermissions();
  const canProcess = hasPerm(permissions, "payroll:process");
  const qc = useQueryClient();

  const [statusFilter, setStatusFilter] = useState<string>("ACTIVE");
  // 26Q download selection (F20): defaults to the current FY/quarter.
  const [fy26q, setFy26q] = useState<string>(currentFinancialYear);
  const [quarter26q, setQuarter26q] = useState<string>(() => String(currentQuarter()));
  const [downloading26q, setDownloading26q] = useState(false);
  const [dialogOpen, setDialogOpen] = useState(false);
  const [editing, setEditing] = useState<ContractorDTO | null>(null);
  const [ending, setEnding] = useState<ContractorDTO | null>(null);
  const [historyFor, setHistoryFor] = useState<ContractorDTO | null>(null);
  // Raw portal token lives only here until the show-once dialog closes.
  const [issuedPortalToken, setIssuedPortalToken] = useState<IssuedPortalToken | null>(null);
  const [passwordFor, setPasswordFor] = useState<ContractorDTO | null>(null);

  const { data, isLoading, isError, refetch } = useQuery({
    queryKey: [...CONTRACTORS_QUERY_KEY, statusFilter],
    queryFn: () => loadContractors(statusFilter),
  });
  const contractors = useMemo(() => data ?? EMPTY_CONTRACTORS, [data]);
  const handleRetry = useCallback(() => {
    void refetch();
  }, [refetch]);

  const invalidate = () => qc.invalidateQueries({ queryKey: CONTRACTORS_QUERY_KEY });

  // F20 26Q text export (backend V3 `GET /contractors/tds-26q.txt`): a
  // WorkZenHR-shaped (NOT verified FVU) text file for one FY quarter,
  // downloaded via api.download. Invalid fy/quarter answers the
  // service's 400, surfaced via toast.
  const download26q = async () => {
    setDownloading26q(true);
    try {
      await api.download(
        `/api/v1/tenant/payroll/contractors/tds-26q.txt?fy=${encodeURIComponent(fy26q)}&quarter=${quarter26q}`,
        `contractor-26q-${fy26q}-q${quarter26q}.txt`,
      );
      toast.success("26Q text file downloaded.");
    } catch (err) {
      toast.error((err as Error).message);
    } finally {
      setDownloading26q(false);
    }
  };

  const create = useMutation({
    mutationFn: (form: ContractorForm) =>
      api.post("/api/v1/tenant/payroll/contractors", buildPayload(form)),
    onSuccess: () => {
      toast.success("Contractor created.");
      setDialogOpen(false);
      setEditing(null);
      void invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const update = useMutation({
    mutationFn: ({ id, form }: { id: string; form: ContractorForm }) =>
      api.patch(`/api/v1/tenant/payroll/contractors/${id}`, buildPayload(form)),
    onSuccess: () => {
      toast.success("Contractor updated.");
      setDialogOpen(false);
      setEditing(null);
      void invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  // Mint/rotate: the raw token is returned exactly once and shown in the
  // show-once dialog; it is never persisted client-side. The edit dialog (if
  // the mint starts there) stays underneath so unsaved form values survive.
  const mintPortalToken = useMutation({
    mutationFn: async (contractor: ContractorDTO): Promise<IssuedPortalToken> => {
      const res = await api.post<ContractorPortalTokenDTO>(
        `/api/v1/tenant/payroll/contractors/${contractor.id}/portal-token`,
        {},
      );
      return {
        contractorId: res.contractorId ?? contractor.id,
        portalToken: res.portalToken,
        contractorName: contractor.name,
        portalEmail: contractor.portalEmail,
        portalTokenExpiresAt: res.portalTokenExpiresAt ?? null,
      };
    },
    onSuccess: (issued) => {
      void invalidate();
      setIssuedPortalToken(issued);
    },
    onError: (err: Error) => toast.error(err.message),
  });

  // W3/V35: set/change the contractor's portal password. The backend hashes
  // it (never echoed), so this dialog is the only UI for the code+password
  // login path on /contractor.
  const endContract = useMutation({
    mutationFn: (id: string) =>
      // {} → contractEndDate null → backend keeps the recorded end, else today.
      api.post(`/api/v1/tenant/payroll/contractors/${id}/end-contract`, {}),
    onSuccess: () => {
      toast.success("Contract ended — the contractor is no longer eligible for new payslips.");
      setEnding(null);
      void invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const openCreate = useCallback(() => {
    setEditing(null);
    setDialogOpen(true);
  }, []);
  const openEdit = useCallback((c: ContractorDTO) => {
    setEditing(c);
    setDialogOpen(true);
  }, []);
  const openHistory = useCallback((c: ContractorDTO) => setHistoryFor(c), []);
  const requestEnd = useCallback((c: ContractorDTO) => setEnding(c), []);

  const columns = useMemo<Column<ContractorDTO>[]>(() => {
    // Portal column appears only when the DTO exposes `portalTokenExpiresAt`
    // (key present on the row payload, whatever its value) — older cached
    // payloads without the key keep the previous look.
    const hasPortalFields = contractors.some((c) => "portalTokenExpiresAt" in c);
    const cols: Column<ContractorDTO>[] = [
      { key: "code", header: "Code", render: (c) => <span className="text-muted-foreground">{c.contractorCode}</span> },
      {
        key: "name",
        header: "Contractor",
        render: (c) => (
          <span className="leading-tight">
            <span className="block font-medium">{c.name}</span>
            {(c.email || c.portalEmail) && (
              <span className="block text-xs text-muted-foreground">{c.email ?? c.portalEmail}</span>
            )}
          </span>
        ),
      },
      {
        key: "tdsSection",
        header: "TDS section",
        render: (c) => <Badge variant="outline">{tdsBadgeLabel(c)}</Badge>,
      },
      {
        key: "payRate",
        header: "Pay rate",
        render: (c) => (
          c.payRateMonthly == null
            ? <span className="text-muted-foreground">—</span>
            : <span className="tabular-nums">{inr(Number(c.payRateMonthly))}<span className="text-muted-foreground"> /mo</span></span>
        ),
      },
      {
        key: "status",
        header: "Status",
        render: (c) => (
          <span className="inline-flex flex-wrap items-center gap-1.5">
            <StatusBadge value={c.status} />
            {c.epfEnabled && <Badge variant="secondary">EPF</Badge>}
            {c.esiEnabled && <Badge variant="secondary">ESI</Badge>}
          </span>
        ),
      },
      {
        key: "contractEnd",
        header: "Contract end",
        render: (c) => (
          c.contractEnd
            ? <span className="tabular-nums">{fmtDate(c.contractEnd.slice(0, 10))}</span>
            : <span className="text-muted-foreground">Open-ended</span>
        ),
      },
    ];
    if (hasPortalFields) {
      cols.push({
        key: "portal",
        header: "Portal access",
        render: (c) => {
          // Null expiry is ambiguous (no token vs legacy never-expiring):
          // render a neutral dash rather than claiming either state.
          if (!contractorHasPortalToken(c)) {
            return <span className="text-muted-foreground">—</span>;
          }
          const expired = contractorPortalTokenExpired(c);
          const expiresSoon = contractorPortalTokenExpiresSoon(c);
          const expiresIn = contractorPortalTokenExpiresInLabel(c);
          return (
            <span className="inline-flex flex-wrap items-center gap-1.5">
              <Badge
                variant="outline"
                className={
                  expired
                    ? "bg-danger-subtle text-danger dark:bg-danger-subtle dark:text-danger"
                    : expiresSoon
                      ? "bg-warning-subtle text-warning dark:bg-warning-subtle dark:text-warning"
                      : "bg-success-subtle text-success dark:bg-success-subtle dark:text-success"
                }
              >
                {expired ? "Portal token expired" : expiresSoon ? "Portal token expiring soon" : "Portal token"}
              </Badge>
              {c.portalTokenExpiresAt && (
                <span className={expiresSoon ? "text-xs text-warning dark:text-warning" : "text-xs text-muted-foreground"}>
                  Expires {fmtDate(c.portalTokenExpiresAt)}
                  {expiresIn && <> · {expiresIn}</>}
                </span>
              )}
            </span>
          );
        },
      });
    }
    cols.push({
      key: "actions",
      header: "",
      className: "w-64 text-right",
      render: (c) => (
        <span className="inline-flex flex-wrap justify-end gap-2">
          <Button variant="outline" size="sm" className="h-7" onClick={() => openHistory(c)}>
            Payslips
          </Button>
          {canProcess && (
            <Button
              variant="outline"
              size="sm"
              className="h-7"
              disabled={mintPortalToken.isPending}
              onClick={() => mintPortalToken.mutate(c)}
            >
              <KeyRound className="mr-1.5 h-3.5 w-3.5" />
              {contractorHasPortalToken(c) ? "Rotate token" : "Mint token"}
            </Button>
          )}
          {canProcess && (
            <Button variant="outline" size="sm" className="h-7" onClick={() => setPasswordFor(c)}>
              <LockKeyhole className="mr-1.5 h-3.5 w-3.5" /> Portal password
            </Button>
          )}
          {canProcess && (
            <Button variant="outline" size="sm" className="h-7" onClick={() => openEdit(c)}>
              Edit
            </Button>
          )}
          {canProcess && c.status !== "ENDED" && (
            <Button
              variant="outline"
              size="sm"
              className="h-7 text-danger hover:bg-danger-subtle hover:text-danger dark:text-danger dark:hover:bg-danger-subtle"
              disabled={endContract.isPending}
              onClick={() => requestEnd(c)}
            >
              End contract
            </Button>
          )}
        </span>
      ),
    });
    return cols;
  }, [canProcess, contractors, openEdit, openHistory, requestEnd, endContract, mintPortalToken]);

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <p className="text-sm text-muted-foreground">
          Contractor masters with §393/194J TDS and optional EPF/ESI. Payslips are generated per run from the run detail.
        </p>
        <div className="flex items-center gap-2">
          <Select value={statusFilter} onValueChange={setStatusFilter}>
            <SelectTrigger className="h-9 w-40 bg-card" aria-label="Filter by status">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value="ACTIVE">Active</SelectItem>
              <SelectItem value="ENDED">Ended</SelectItem>
              <SelectItem value="ALL">All statuses</SelectItem>
            </SelectContent>
          </Select>
          {canProcess && (
            <Button onClick={openCreate}>
              <Plus className="mr-1.5 h-4 w-4" /> New contractor
            </Button>
          )}
        </div>
      </div>

      <section
        className="flex flex-wrap items-end gap-3 rounded-lg border bg-card p-4 shadow-xs"
        aria-label="Contractor TDS return (Form 26Q)"
      >
        <div className="space-y-1.5">
          <label htmlFor="contractor-26q-fy" className="text-sm font-medium">26Q financial year</label>
          <Select value={fy26q} onValueChange={setFy26q} disabled={downloading26q}>
            <SelectTrigger id="contractor-26q-fy" className="h-9 w-36 bg-card">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              {FINANCIAL_YEAR_OPTIONS.map((fy) => (
                <SelectItem key={fy} value={fy}>{fy}</SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
        <div className="space-y-1.5">
          <label htmlFor="contractor-26q-quarter" className="text-sm font-medium">Quarter</label>
          <Select value={quarter26q} onValueChange={setQuarter26q} disabled={downloading26q}>
            <SelectTrigger id="contractor-26q-quarter" className="h-9 w-28 bg-card">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              {QUARTER_OPTIONS.map((o) => (
                <SelectItem key={o.value} value={o.value}>{o.label}</SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
        <Button
          variant="outline"
          disabled={downloading26q || !fy26q}
          onClick={() => void download26q()}
        >
          <Download className="mr-1.5 h-4 w-4" /> {downloading26q ? "Downloading…" : "Download 26Q (.txt)"}
        </Button>
        <p className="text-xs text-muted-foreground">
          WorkZenHR-shaped 26Q text export for the selected quarter — not a verified FVU/NSDL file.
        </p>
      </section>

      <DataTable
        columns={columns}
        rows={contractors}
        loading={isLoading}
        error={isError}
        onRetry={handleRetry}
        rowKey={contractorRowKey}
        compact
        emptyTitle="No contractors yet"
        emptyDescription={canProcess ? "Create the first contractor to generate payslips for a run." : "Contractors appear once payroll processing adds them."}
      />

      <ContractorDialog
        open={dialogOpen}
        onOpenChange={setDialogOpen}
        editing={editing}
        loading={create.isPending || update.isPending}
        onSave={(form) => (editing ? update.mutate({ id: editing.id, form }) : create.mutate(form))}
        onMintPortalToken={editing ? () => mintPortalToken.mutate(editing) : undefined}
        portalTokenMinting={mintPortalToken.isPending}
      />

      <ContractorPortalTokenDialog
        issued={issuedPortalToken}
        onOpenChange={(open) => !open && setIssuedPortalToken(null)}
      />

      {passwordFor && (
        <PortalPasswordDialog
          key={passwordFor.id}
          contractor={passwordFor}
          onClose={() => setPasswordFor(null)}
        />
      )}

      <ConfirmDialog
        open={!!ending}
        onOpenChange={(open) => !open && setEnding(null)}
        title={`End the contract for ${ending?.name ?? "this contractor"}?`}
        description="The contractor becomes ENDED: no further payslips are generated for them. The contract end falls back to the recorded end date, or today when none is set. This cannot be undone here."
        confirmLabel="End contract"
        destructive
        onConfirm={async () => {
          if (!ending) return;
          await endContract.mutateAsync(ending.id);
        }}
      />

      <ContractorPayslipsDialog contractor={historyFor} onClose={() => setHistoryFor(null)} />
    </div>
  );
}

// ---------- Create / edit dialog ----------

function ContractorDialog({
  open,
  onOpenChange,
  editing,
  loading,
  onSave,
  onMintPortalToken,
  portalTokenMinting,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  editing: ContractorDTO | null;
  loading: boolean;
  onSave: (form: ContractorForm) => void;
  /** F12: mint/rotate the portal token for the contractor being edited
   *  (payroll:process parent; the raw token is shown once in its own dialog). */
  onMintPortalToken?: () => void;
  portalTokenMinting?: boolean;
}) {
  const [form, setForm] = useState<ContractorForm>(EMPTY_FORM);

  // Reset on open (guarded render-phase re-seed, PayGroupsTab pattern).
  // The bank account input always seeds EMPTY (write-only): the DTO only
  // carries bankAccountLast4, shown as the placeholder on edit.
  const seedKey = open ? editing?.id ?? "new" : null;
  const [seeded, setSeeded] = useState<string | null>(null);
  if (seedKey !== seeded) {
    setSeeded(seedKey);
    if (seedKey !== null) {
      setForm(editing ? formFromContractor(editing) : EMPTY_FORM);
    }
  }

  // Manager picker (same employees-options source as the loans dialog);
  // fails soft — the select still offers "No manager".
  const managersQ = useQuery({
    queryKey: ["tm", "employees", "options", "contractor-manager"],
    queryFn: () => api.get<{ rows: EmployeeOptionDTO[] }>("/api/v1/tenant/employees/options?limit=200"),
    enabled: open,
    retry: false,
  });
  const managerOptions = useMemo(() => managersQ.data?.rows ?? [], [managersQ.data]);
  const managerMissing =
    !!form.managerEmployeeId &&
    !managerOptions.some((e) => e.id === form.managerEmployeeId);

  const set = <K extends keyof ContractorForm>(key: K, value: ContractorForm[K]) =>
    setForm((f) => ({ ...f, [key]: value }));

  const valid = validateForm(form);
  const sectionHint =
    form.tdsSection === "NONE"
      ? "No TDS withheld."
      : form.tdsSection === "TECHNICAL_194J"
        ? "Statutory rate 2% (Technical, §393/194J)."
        : "Statutory rate 10% (Professional, §393/194J).";

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-2xl">
        <DialogHeader>
          <DialogTitle>{editing ? "Edit contractor" : "New contractor"}</DialogTitle>
          <DialogDescription>
            Contractor master used when a run generates contractor payslips. Bank account numbers are write-only — only the last 4 digits are ever shown.
          </DialogDescription>
        </DialogHeader>

        <div className="space-y-5">
          <div className="grid gap-4 sm:grid-cols-2">
            <Field label="Contractor code" controlId="contractor-code" required>
              <Input id="contractor-code" value={form.contractorCode} onChange={(e) => set("contractorCode", e.target.value)} placeholder="e.g. CTR-001" />
            </Field>
            <Field label="Full name" controlId="contractor-name" required>
              <Input id="contractor-name" value={form.name} onChange={(e) => set("name", e.target.value)} placeholder="e.g. Priya Nair" />
            </Field>
            <Field label="Email" controlId="contractor-email">
              <Input id="contractor-email" type="email" value={form.email} onChange={(e) => set("email", e.target.value)} placeholder="name@example.com" />
            </Field>
            <Field label="Phone" controlId="contractor-phone">
              <Input id="contractor-phone" value={form.phone} onChange={(e) => set("phone", e.target.value)} />
            </Field>
            <Field label="PAN" controlId="contractor-pan">
              <Input id="contractor-pan" value={form.pan} onChange={(e) => set("pan", e.target.value)} placeholder="ABCDE1234F" />
            </Field>
            <Field label="Portal email" controlId="contractor-portal-email" hint="Optional — login email for the contractor portal.">
              <Input id="contractor-portal-email" type="email" value={form.portalEmail} onChange={(e) => set("portalEmail", e.target.value)} />
            </Field>
          </div>

          <div className="space-y-4">
            <h4 className="text-xs font-semibold uppercase tracking-wide text-muted-foreground">Pay &amp; TDS</h4>
            <div className="grid gap-4 sm:grid-cols-2">
              <Field label="Monthly pay rate (₹)" controlId="contractor-pay-rate" required>
                <Input id="contractor-pay-rate" type="number" min={0} step="0.01" value={form.payRateMonthly} onChange={(e) => set("payRateMonthly", e.target.value)} placeholder="e.g. 80000" />
              </Field>
              <Field labelMode="labelledBy" label="Payment method" labelId="contractor-payment-method">
                {({ labelId }) => (
                  <Select value={form.paymentMethod} onValueChange={(v) => set("paymentMethod", v as ContractorPaymentMethod)}>
                    <SelectTrigger aria-labelledby={labelId} className="w-full">
                      <SelectValue />
                    </SelectTrigger>
                    <SelectContent>
                      {PAYMENT_METHOD_OPTIONS.map((o) => (
                        <SelectItem key={o.value} value={o.value}>{o.label}</SelectItem>
                      ))}
                    </SelectContent>
                  </Select>
                )}
              </Field>
              <Field labelMode="labelledBy" label="TDS section" labelId="contractor-tds-section" hint={sectionHint}>
                {({ labelId, hintId }) => (
                  <Select value={form.tdsSection} onValueChange={(v) => set("tdsSection", v as ContractorTdsSection)}>
                    <SelectTrigger aria-labelledby={labelId} aria-describedby={hintId} className="w-full">
                      <SelectValue />
                    </SelectTrigger>
                    <SelectContent>
                      {TDS_SECTION_OPTIONS.map((o) => (
                        <SelectItem key={o.value} value={o.value}>{o.label}</SelectItem>
                      ))}
                    </SelectContent>
                  </Select>
                )}
              </Field>
              <Field label="TDS rate override (%)" controlId="contractor-tds-override" hint="Optional. Leave blank for the section rate (e.g. 5 = 5%).">
                <Input id="contractor-tds-override" type="number" min={0} max={100} step="0.01" value={form.tdsRateOverridePct} onChange={(e) => set("tdsRateOverridePct", e.target.value)} placeholder="Section rate" />
              </Field>
            </div>
            <div className="grid gap-4 sm:grid-cols-2">
              <div className="flex items-center justify-between gap-3 rounded-lg border p-3">
                <div>
                  <p className="text-sm font-medium">EPF enabled</p>
                  <p className="text-xs text-muted-foreground">Employee PF applies to this contractor.</p>
                </div>
                <Switch id="contractor-epf" checked={form.epfEnabled} onCheckedChange={(v) => set("epfEnabled", v)} aria-label="EPF enabled" />
              </div>
              <div className="flex items-center justify-between gap-3 rounded-lg border p-3">
                <div>
                  <p className="text-sm font-medium">ESI enabled</p>
                  <p className="text-xs text-muted-foreground">Employee ESI applies to this contractor.</p>
                </div>
                <Switch id="contractor-esi" checked={form.esiEnabled} onCheckedChange={(v) => set("esiEnabled", v)} aria-label="ESI enabled" />
              </div>
              <Field label="UAN" controlId="contractor-uan">
                <Input id="contractor-uan" value={form.uan} onChange={(e) => set("uan", e.target.value)} />
              </Field>
              <Field label="ESI number" controlId="contractor-esi-number">
                <Input id="contractor-esi-number" value={form.esiNumber} onChange={(e) => set("esiNumber", e.target.value)} />
              </Field>
            </div>
          </div>

          <div className="space-y-4">
            <h4 className="text-xs font-semibold uppercase tracking-wide text-muted-foreground">Bank</h4>
            <div className="grid gap-4 sm:grid-cols-2">
              <Field label="Bank name" controlId="contractor-bank-name">
                <Input id="contractor-bank-name" value={form.bankName} onChange={(e) => set("bankName", e.target.value)} placeholder="e.g. HDFC Bank" />
              </Field>
              <Field label="IFSC" controlId="contractor-bank-ifsc">
                <Input id="contractor-bank-ifsc" value={form.bankIfsc} onChange={(e) => set("bankIfsc", e.target.value)} placeholder="HDFC0001234" />
              </Field>
              <Field
                label="Account number"
                controlId="contractor-bank-account"
                hint={editing ? "Write-only — leave blank to keep the saved account." : "Stored server-side; only the last 4 digits are shown afterwards."}
              >
                <Input
                  id="contractor-bank-account"
                  value={form.bankAccountNumber}
                  onChange={(e) => set("bankAccountNumber", e.target.value)}
                  placeholder={editing?.bankAccountLast4 ? `•••• ${editing.bankAccountLast4} (saved)` : "Account number"}
                  autoComplete="off"
                />
              </Field>
            </div>
          </div>

          <div className="space-y-4">
            <h4 className="text-xs font-semibold uppercase tracking-wide text-muted-foreground">Contract</h4>
            <div className="grid gap-4 sm:grid-cols-2">
              <Field label="Contract start" controlId="contractor-start">
                <Input id="contractor-start" type="date" value={form.contractStart} onChange={(e) => set("contractStart", e.target.value)} />
              </Field>
              <Field label="Contract end" controlId="contractor-end" hint="Blank = open-ended.">
                <Input id="contractor-end" type="date" value={form.contractEnd} onChange={(e) => set("contractEnd", e.target.value)} />
              </Field>
              <Field labelMode="labelledBy" label="Manager (optional)" labelId="contractor-manager">
                {({ labelId }) => (
                  <Select
                    value={form.managerEmployeeId || NO_MANAGER}
                    onValueChange={(v) => set("managerEmployeeId", v === NO_MANAGER ? "" : v)}
                  >
                    <SelectTrigger aria-labelledby={labelId} className="w-full">
                      <SelectValue />
                    </SelectTrigger>
                    <SelectContent>
                      <SelectItem value={NO_MANAGER}>No manager</SelectItem>
                      {managerMissing && (
                        <SelectItem value={form.managerEmployeeId}>Manager (current)</SelectItem>
                      )}
                      {managerOptions.map((e) => (
                        <SelectItem key={e.id} value={e.id}>{e.name} ({e.employeeCode})</SelectItem>
                      ))}
                    </SelectContent>
                  </Select>
                )}
              </Field>
            </div>
            {!valid && (
              <p className="text-xs text-muted-foreground">
                Code, name and a pay rate of ₹0 or more are required; the override must be 0–100% and the contract end cannot precede the start.
              </p>
            )}
          </div>

          {editing && onMintPortalToken && (
            <div className="space-y-3">
              <h4 className="text-xs font-semibold uppercase tracking-wide text-muted-foreground">Portal access</h4>
              <div className="space-y-2 rounded-lg border p-3">
                <div className="flex flex-wrap items-center justify-between gap-3">
                  <div>
                    {contractorHasPortalToken(editing) ? (
                      <>
                        <p className="text-sm font-medium">
                          Portal token {contractorPortalTokenExpired(editing) ? "expired" : "minted"}
                        </p>
                        <p className={contractorPortalTokenExpiresSoon(editing) ? "text-xs text-warning dark:text-warning" : "text-xs text-muted-foreground"}>
                          {editing.portalTokenExpiresAt
                            ? `Expires ${fmtDate(editing.portalTokenExpiresAt)}${
                                contractorPortalTokenExpiresInLabel(editing)
                                  ? ` · ${contractorPortalTokenExpiresInLabel(editing)}`
                                  : ""
                              }`
                            : "No expiry set"}
                        </p>
                      </>
                    ) : (
                      <p className="text-sm font-medium">Portal token is shown once when minted</p>
                    )}
                  </div>
                  <MutButton variant="outline" loading={portalTokenMinting} onClick={onMintPortalToken}>
                    <KeyRound className="mr-1.5 h-3.5 w-3.5" />
                    {contractorHasPortalToken(editing) ? "Rotate portal token" : "Mint portal token"}
                  </MutButton>
                </div>
                <p className="text-xs text-muted-foreground">
                  Minting returns the raw token once — copy it and deliver it to the contractor out-of-band.
                  Rotating mints a new token and burns the previous one, so revoke portal access by rotating.
                </p>
              </div>
            </div>
          )}
        </div>

        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)}>Cancel</Button>
          <MutButton loading={loading} disabled={!valid} onClick={() => onSave(form)}>
            {editing ? "Save changes" : "Create contractor"}
          </MutButton>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}

// ---------- Payslip history dialog ----------

type ContractorPayslipPayload = ContractorPayslipDTO[] | { rows?: ContractorPayslipDTO[]; payslips?: ContractorPayslipDTO[] };

function normalizeContractorPayslips(payload: ContractorPayslipPayload | null | undefined): ContractorPayslipDTO[] {
  if (!payload) return EMPTY_PAYSLIPS;
  if (Array.isArray(payload)) return payload;
  if (Array.isArray(payload.rows)) return payload.rows;
  if (Array.isArray(payload.payslips)) return payload.payslips;
  return EMPTY_PAYSLIPS;
}

const payslipColumns: Column<ContractorPayslipDTO>[] = [
  {
    key: "period",
    header: "Period",
    render: (p) => <span className="font-medium">{periodLabel(p.periodMonth ?? undefined, p.periodYear ?? undefined)}</span>,
  },
  { key: "gross", header: "Gross", render: (p) => inr(p.gross) },
  {
    key: "tds",
    header: "TDS",
    render: (p) => (
      <span className="inline-flex flex-wrap items-baseline gap-1.5">
        {inr(p.tds)}
        {ratePctDisplay(p.tdsRateApplied) && (
          <span className="text-xs text-muted-foreground">({ratePctDisplay(p.tdsRateApplied)})</span>
        )}
      </span>
    ),
  },
  { key: "net", header: "Net", render: (p) => <span className="font-semibold tabular-nums">{inr(p.net)}</span> },
  { key: "status", header: "Status", render: (p) => <StatusBadge value={p.paymentStatus} /> },
];

function ContractorPayslipsDialog({
  contractor,
  onClose,
}: {
  contractor: ContractorDTO | null;
  onClose: () => void;
}) {
  const contractorId = contractor?.id;
  const payslipsQ = useQuery({
    queryKey: [...CONTRACTORS_QUERY_KEY, contractorId, "payslips"],
    queryFn: async () =>
      normalizeContractorPayslips(
        await api.get<ContractorPayslipPayload>(
          `/api/v1/tenant/payroll/contractors/${contractorId}/payslips`,
        ),
      ),
    enabled: !!contractorId,
    retry: false,
  });
  const payslips = useMemo(() => payslipsQ.data ?? EMPTY_PAYSLIPS, [payslipsQ.data]);
  const handleRetry = useCallback(() => {
    void payslipsQ.refetch();
  }, [payslipsQ]);

  return (
    <Dialog open={!!contractor} onOpenChange={(open) => !open && onClose()}>
      <DialogContent className="sm:max-w-2xl">
        <DialogHeader>
          <DialogTitle>Payslips — {contractor?.name ?? ""}</DialogTitle>
          <DialogDescription>
            Generated contractor payslips for {contractor?.contractorCode ?? ""}, newest first. Amounts are frozen at generation time.
          </DialogDescription>
        </DialogHeader>
        {payslipsQ.error ? (
          <InlineErrorMessage
            message={`Payslip history is unavailable right now. (${payslipsQ.error.message})`}
            onRetry={handleRetry}
          />
        ) : (
          <DataTable
            columns={payslipColumns}
            rows={payslips}
            loading={payslipsQ.isLoading}
            rowKey={payslipRowKey}
            compact
            emptyTitle="No payslips yet"
            emptyDescription="Payslips appear once a run generates them for this contractor."
          />
        )}
        <DialogFooter>
          <Button variant="outline" onClick={onClose}>Close</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}

// ---------- Portal password dialog (W3/V35) ----------

/** Sets the contractor's portal password for the code+password login on
 *  /contractor. Mirrors the backend v1 rule: at least 8 characters with a
 *  letter and a digit. The password is hashed server-side and never returned,
 *  so there is nothing to show after saving. */
function PortalPasswordDialog({
  contractor,
  onClose,
}: {
  contractor: ContractorDTO;
  onClose: () => void;
}) {
  const qc = useQueryClient();
  const [password, setPassword] = useState("");
  const [confirm, setConfirm] = useState("");

  const save = useMutation({
    mutationFn: () =>
      api.post(`/api/v1/tenant/payroll/contractors/${contractor.id}/portal-password`, { password }),
    onSuccess: () => {
      toast.success(`Portal password set for ${contractor.name}.`);
      void qc.invalidateQueries({ queryKey: ["payroll"] });
      onClose();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const strongEnough = password.length >= 8 && /[A-Za-z]/.test(password) && /\d/.test(password);
  const matches = password.length > 0 && password === confirm;
  const canSave = strongEnough && matches && !save.isPending;

  return (
    <Dialog open onOpenChange={(open) => !open && onClose()}>
      <DialogContent className="sm:max-w-md">
        <DialogHeader>
          <DialogTitle>Portal password — {contractor.name}</DialogTitle>
          <DialogDescription>
            The contractor signs in at <span className="font-mono">/contractor</span> with code{" "}
            <span className="font-mono">{contractor.contractorCode}</span> and this password. Setting a new password
            replaces the old one immediately; existing portal-token links keep working.
          </DialogDescription>
        </DialogHeader>
        <div className="space-y-4">
          <Field
            label="New password"
            controlId="contractor-portal-password"
            required
            hint="At least 8 characters, including a letter and a digit."
          >
            <Input
              id="contractor-portal-password"
              type="password"
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              autoComplete="new-password"
            />
          </Field>
          <Field
            label="Confirm password"
            controlId="contractor-portal-password-confirm"
            required
            error={confirm.length > 0 && !matches ? "Passwords do not match." : undefined}
          >
            <Input
              id="contractor-portal-password-confirm"
              type="password"
              value={confirm}
              onChange={(e) => setConfirm(e.target.value)}
              autoComplete="new-password"
            />
          </Field>
          <p className="text-xs text-muted-foreground">
            Share the password with the contractor out-of-band. It is stored hashed and cannot be viewed later —
            setting a new one is how you reset it.
          </p>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={onClose} disabled={save.isPending}>
            Cancel
          </Button>
          <Button onClick={() => save.mutate()} disabled={!canSave}>
            {save.isPending ? "Saving…" : "Set password"}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
