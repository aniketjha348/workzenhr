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
// The payslip history dialog reads the nested `/{id}/payslips` list endpoint
// (payroll:read_all) directly; a failure renders an inline error with retry.
// Optional ?year=&month= filters exist on the backend and are not surfaced
// yet — the dialog shows the newest-first full history.

import { useCallback, useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Download, KeyRound, LockKeyhole, Plus, Users } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import type { ListResponse } from "@/shared/types/common.types";
import type {
  ContractorDTO, ContractorGenerationSummaryDTO, ContractorPortalTokenDTO,
} from "@/modules/payroll/types";
import { ContractorPortalTokenDialog, type IssuedPortalToken } from "./ContractorPortalTokenDialog";
import {
  CONTRACTORS_QUERY_KEY, CONTRACTOR_TDS_SECTION_LABELS, buildPayload,
  contractorHasPortalToken, contractorPortalTokenExpired, contractorPortalTokenExpiresInLabel,
  contractorPortalTokenExpiresSoon, type ContractorForm,
} from "./contractor-shared";
import { ContractorDialog, ContractorPayslipsDialog, PortalPasswordDialog } from "./contractor-dialogs";
import { fmtDate, inr } from "@/shared/utils/format";
import { currentFinancialYear, currentQuarter } from "@/modules/payroll/calculators/financial-year";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import {
  Select, SelectContent, SelectItem, SelectTrigger, SelectValue,
} from "@/components/ui/select";

// ---------- Options / labels ----------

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
const contractorRowKey = (c: ContractorDTO) => c.id;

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

