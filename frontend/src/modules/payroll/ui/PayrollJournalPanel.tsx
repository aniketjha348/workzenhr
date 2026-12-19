"use client";

// Payroll run detail — GL journal panel (slice R3). Contract = backend
// `PayrollJournalController`:
//   POST /api/v1/tenant/payroll/runs/{id}/journal?employeeLevel=false&timing=CASH (payroll:process)
//   GET  /api/v1/tenant/payroll/runs/{id}/journal                    (payroll:read_all; 404 = none yet)
//   GET  /api/v1/tenant/payroll/runs/{id}/journal/export             (CSV via api.download)
// Generation is PAID/LOCKED-only (backend 409 otherwise) and idempotent:
// regenerating replaces the posted journal wholesale, hence the confirm.
// The journal must balance — debit/credit totals are shown side by side
// with an explicit Balanced / Out-of-balance verdict.
// F12 timing: `timing=ACCRUAL|CASH` (default CASH = paidAt dating, ACCRUAL =
// period-end dating). The journal date/narration are displayed exactly as
// returned — a basis label is shown only when the DTO exposes a timing
// field, never inferred from the date or narration.
// F15/F20 reversal (backend U2 + V2): an ACCRUAL journal that is not itself a
// reversal gets a "Reverse accrual" action posting a paired reversing
// entry. Verified contract: GET always returns the ORIGINAL journal (the
// reversal journal itself is reachable only as the POST reverse-accrual
// response, which carries `reversesJournalId` / `isReversal`); V2 nests a
// `reversal` summary (id/journalDate/narration/totals) on the original's
// GET response when it has been reversed (`?includeReversal` defaults
// true) — the Reversed badge/info line prefer that DTO summary and fall
// back to this session's POST response until the refetch lands. The DTO
// exposes no `isReversed` flag — never inferred.

import { useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { AlertTriangle, CheckCircle2, Download, RefreshCw, Undo2 } from "lucide-react";
import { api, ApiClientError } from "@/shared/middleware/client-api.client";
import type { PayrollJournalDTO, PayrollJournalLineDTO, PayrollJournalTiming } from "@/modules/payroll/types";
import { fmtDate, inr, statusLabel } from "@/shared/utils/format";
import { ConfirmDialog } from "@/components/shared/ConfirmDialog";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import { MutButton } from "@/components/shared/MutButton";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import {
  Select, SelectContent, SelectItem, SelectTrigger, SelectValue,
} from "@/components/ui/select";
import { Switch } from "@/components/ui/switch";
import { GL_CONFIG_QUERY_KEY, loadGlConfig } from "./GlConfigTab";

const EMPTY_LINES: PayrollJournalLineDTO[] = [];
const journalLineRowKey = (l: PayrollJournalLineDTO) => l.id;

const JOURNAL_NOT_PAID_TITLE = "GL journal is available after payment";

const JOURNAL_TIMING_OPTIONS: { value: PayrollJournalTiming; label: string }[] = [
  { value: "CASH", label: "Cash (payment date)" },
  { value: "ACCRUAL", label: "Accrual (period end)" },
];

/** Basis label for a timing value returned on the journal DTO. Returns null
 *  when the DTO exposes no timing field — the basis is never inferred from
 *  `journalDate` or `narration`. Unknown values display as returned. */
function journalBasisLabel(raw: string | null | undefined): string | null {
  if (!raw) return null;
  const v = raw.trim().toUpperCase();
  if (v === "ACCRUAL") return "Accrual basis — period end";
  if (v === "CASH") return "Cash basis — payment date";
  return raw;
}

export function PayrollJournalPanel({
  runId,
  runStatus,
  canProcess,
  employeeNameById,
}: {
  runId: string;
  runStatus: string;
  /** Visual gate only — the backend enforces payroll:process (403). */
  canProcess: boolean;
  /** Resolves employee-level line employeeIds to "Name (CODE)" when the
   *  run detail already loaded them; raw ids otherwise. */
  employeeNameById?: ReadonlyMap<string, string>;
}) {
  const qc = useQueryClient();
  const [employeeLevel, setEmployeeLevel] = useState(false);
  const glConfigQ = useQuery({
    queryKey: GL_CONFIG_QUERY_KEY,
    queryFn: loadGlConfig,
    staleTime: 60_000,
  });
  const defaultTiming: PayrollJournalTiming = glConfigQ.data?.accrualDefault ? "ACCRUAL" : "CASH";
  const [timingOverride, setTimingOverride] = useState<PayrollJournalTiming | null>(null);
  const timing: PayrollJournalTiming = timingOverride ?? defaultTiming;
  const [regenConfirmOpen, setRegenConfirmOpen] = useState(false);
  const [reverseConfirmOpen, setReverseConfirmOpen] = useState(false);
  // The reversal journal returned by the reverse-accrual POST in this
  // session. GET never returns the reversal journal itself (original
  // only), but V2's GET now nests a `reversal` summary on the original —
  // this session copy bridges the gap until the refetch lands and is
  // cleared on regeneration (the backend deletes the reversal with the
  // superseded original).
  const [postedReversal, setPostedReversal] = useState<PayrollJournalDTO | null>(null);
  const [exporting, setExporting] = useState(false);
  const [syncing, setSyncing] = useState(false);

  const eligible = runStatus === "PAID" || runStatus === "LOCKED";
  const queryKey = ["payroll", "run", runId, "journal"] as const;

  const journalQ = useQuery({
    queryKey,
    queryFn: () => api.get<PayrollJournalDTO>(`/api/v1/tenant/payroll/runs/${runId}/journal`),
    // Only PAID/LOCKED runs can have a journal; a 404 there just means
    // "not posted yet" (handled below), anything else is a real failure.
    enabled: eligible,
    retry: false,
  });

  const notFoundYet =
    journalQ.error instanceof ApiClientError && journalQ.error.status === 404;
  const journal = notFoundYet ? null : (journalQ.data ?? null);
  const lines = useMemo(() => journal?.lines ?? EMPTY_LINES, [journal]);
  const hasEmployeeLines = useMemo(() => lines.some((l) => !!l.employeeId), [lines]);

  const journalBasis = journalBasisLabel(journal?.timing);

  // F15/F20 reversal state — read only from fields the DTO actually exposes:
  // a reversal journal carries `reversesJournalId` and/or `isReversal`.
  // The DTO has no `isReversed` flag; V2's nested `reversal` summary on
  // the original's GET response is the durable "already reversed" signal,
  // with this session's POST response (matched back by
  // `reversesJournalId`) as the bridge until the refetch lands.
  const journalIsAccrual = journal?.timing?.trim().toUpperCase() === "ACCRUAL";
  const journalIsReversal = journal?.isReversal === true || !!journal?.reversesJournalId;
  const dtoReversal = journal?.reversal?.id ? journal.reversal : null;
  const postedReversalForJournal =
    postedReversal && journal && postedReversal.reversesJournalId === journal.id
      ? postedReversal
      : null;
  const journalIsReversed = dtoReversal !== null || postedReversalForJournal !== null;
  // Both shapes carry `id` + `journalDate` (summary vs full reversal DTO).
  const reversalInfo = dtoReversal ?? postedReversalForJournal;
  const showReverseAccrual =
    !!journal && journalIsAccrual && !journalIsReversal && !journalIsReversed;

  const totalDebit = Number(journal?.totalDebit ?? 0);
  const totalCredit = Number(journal?.totalCredit ?? 0);
  const balanced = Math.abs(totalDebit - totalCredit) < 0.005;

  const generate = useMutation({
    mutationFn: ({ level, timing: t }: { level: boolean; timing: PayrollJournalTiming }) =>
      api.post<PayrollJournalDTO>(
        `/api/v1/tenant/payroll/runs/${runId}/journal?employeeLevel=${level}&timing=${t}`,
      ),
    onSuccess: (res, { level, timing: t }) => {
      qc.setQueryData(queryKey, res);
      // A freshly (re)generated original has no reversal — the backend
      // deletes any prior reversal in the same transaction.
      setPostedReversal(null);
      const basis = t === "ACCRUAL" ? "accrual · period end" : "cash · payment date";
      toast.success(
        level
          ? `Employee-level journal posted (${basis}).`
          : `Journal posted (${basis}) — debits and credits balance.`,
      );
    },
    // Backend 409s (unpaid run / no payslips / unbalanced) carry the copy.
    onError: (err: Error) => toast.error(err.message),
  });

  // U2 reverse-accrual: the POST response is the REVERSAL journal (mirrored
  // lines, dated the day after the accrual), not the original GET returns —
  // so it is kept in session state and the panel REFRESHES via invalidation
  // rather than adopting the response as the displayed journal. Backend
  // 409s (cash journal / already reversed) carry the copy.
  const reverseAccrual = useMutation({
    mutationFn: () =>
      api.post<PayrollJournalDTO>(
        `/api/v1/tenant/payroll/runs/${runId}/journal/reverse-accrual`,
      ),
    onSuccess: (res) => {
      setPostedReversal(res);
      toast.success("Accrual reversal posted.");
      void qc.invalidateQueries({ queryKey });
    },
    onError: (err: Error) => {
      toast.error(err.message);
      // A 409 here usually means the journal is CASH-basis or was already
      // reversed (possibly in another session) — refetch so the V2
      // `reversal` summary on the original drives the badge/button state.
      if (err instanceof ApiClientError && err.status === 409) {
        void qc.invalidateQueries({ queryKey });
      }
    },
  });

  const requestGenerate = () => {
    if (journal) {
      setRegenConfirmOpen(true);
    } else {
      generate.mutate({ level: employeeLevel, timing });
    }
  };

  const exportJournalCsv = async () => {
    setExporting(true);
    try {
      await api.download(
        `/api/v1/tenant/payroll/runs/${runId}/journal/export`,
        `payroll-journal-${runId}.csv`,
      );
      toast.success("Journal CSV exported.");
    } catch (err) {
      toast.error((err as Error).message);
    } finally {
      setExporting(false);
    }
  };

  // Books-sync payload (backend POST /journals/{id}/sync-payload): prepares
  // the Zoho Books import JSON and downloads it. No API push happens here —
  // the accountant imports the file; identical payloads are hash-recorded
  // once server-side (alreadySynced just changes the toast).
  const syncBooksPayload = async () => {
    if (!journal) {
      return;
    }
    setSyncing(true);
    try {
      const res = await api.post<{
        journalId: string;
        payloadJson: string;
        payloadHash: string;
        alreadySynced: boolean;
      }>(`/api/v1/tenant/payroll/journals/${journal.id}/sync-payload`);
      const blob = new Blob([res.payloadJson], { type: "application/json" });
      const href = URL.createObjectURL(blob);
      const link = document.createElement("a");
      link.href = href;
      link.download = `books-journal-${res.journalId}.json`;
      document.body.appendChild(link);
      link.click();
      link.remove();
      window.setTimeout(() => URL.revokeObjectURL(href), 1000);
      toast.success(
        res.alreadySynced
          ? "Books payload already prepared for this journal — downloaded again."
          : "Books payload prepared and downloaded.",
      );
    } catch (err) {
      toast.error((err as Error).message);
    } finally {
      setSyncing(false);
    }
  };

  const columns = useMemo<Column<PayrollJournalLineDTO>[]>(() => {
    const cols: Column<PayrollJournalLineDTO>[] = [
      {
        key: "accountCode",
        header: "Account",
        render: (l) => (
          <span className="inline-flex flex-wrap items-baseline gap-2">
            <span className="font-medium">{l.accountCode}</span>
            <span className="text-muted-foreground">{l.accountName}</span>
          </span>
        ),
      },
      { key: "componentKey", header: "Component", render: (l) => <span className="text-muted-foreground">{l.componentKey}</span> },
      { key: "debit", header: "Debit", className: "text-right", render: (l) => (l.debit ? inr(Number(l.debit)) : "—") },
      { key: "credit", header: "Credit", className: "text-right", render: (l) => (l.credit ? inr(Number(l.credit)) : "—") },
    ];
    if (hasEmployeeLines) {
      cols.push({
        key: "employee",
        header: "Employee",
        render: (l) =>
          l.employeeId ? (
            <span className="text-muted-foreground">{employeeNameById?.get(l.employeeId) ?? l.employeeId}</span>
          ) : (
            "—"
          ),
      });
    }
    return cols;
  }, [hasEmployeeLines, employeeNameById]);

  const generateDisabledReason = !eligible
    ? JOURNAL_NOT_PAID_TITLE
    : !canProcess
      ? "Requires payroll:process permission"
      : undefined;

  return (
    <section className="space-y-4 rounded-lg border bg-card p-5 shadow-xs" aria-label="GL journal">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h3 className="text-sm font-semibold">GL journal</h3>
          <p className="mt-0.5 text-sm text-muted-foreground">
            Posting for the books import — generated from this run&apos;s payslips once paid.
          </p>
        </div>
        <div className="flex flex-wrap items-center gap-3">
          <div className="flex items-center gap-2 text-sm">
            <span id="journal-timing-label" className="text-muted-foreground">Timing</span>
            <Select
              value={timing}
              onValueChange={(v) => setTimingOverride(v as PayrollJournalTiming)}
              disabled={!eligible || !canProcess || generate.isPending}
            >
              <SelectTrigger id="journal-timing" aria-labelledby="journal-timing-label" className="h-9 w-52 bg-card">
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                {JOURNAL_TIMING_OPTIONS.map((o) => (
                  <SelectItem key={o.value} value={o.value}>{o.label}</SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>
          <label className="flex items-center gap-2 text-sm" htmlFor="journal-employee-level">
            <Switch
              id="journal-employee-level"
              checked={employeeLevel}
              disabled={!eligible || !canProcess || generate.isPending}
              onCheckedChange={setEmployeeLevel}
            />
            <span>Employee-level lines</span>
          </label>
          {eligible && canProcess ? (
            <MutButton
              size="sm"
              variant="outline"
              loading={generate.isPending}
              onClick={requestGenerate}
            >
              <RefreshCw className="mr-1.5 h-3.5 w-3.5" /> {journal ? "Regenerate journal" : "Generate journal"}
            </MutButton>
          ) : (
            <Button variant="outline" size="sm" disabled title={generateDisabledReason}>
              <RefreshCw className="mr-1.5 h-3.5 w-3.5" /> Generate journal
            </Button>
          )}
          <Button
            variant="outline"
            size="sm"
            disabled={!journal || exporting}
            title={journal ? undefined : "Generate a journal first"}
            onClick={() => void exportJournalCsv()}
          >
            <Download className="mr-1.5 h-3.5 w-3.5" /> {exporting ? "Exporting…" : "Export CSV"}
          </Button>
          <Button
            variant="outline"
            size="sm"
            disabled={!journal || syncing}
            title={journal ? "Download the Zoho Books import JSON (no API push)" : "Generate a journal first"}
            onClick={() => void syncBooksPayload()}
          >
            <Download className="mr-1.5 h-3.5 w-3.5" /> {syncing ? "Preparing…" : "Books payload"}
          </Button>
          {showReverseAccrual &&
            (canProcess ? (
              <MutButton
                size="sm"
                variant="outline"
                loading={reverseAccrual.isPending}
                onClick={() => setReverseConfirmOpen(true)}
              >
                <Undo2 className="mr-1.5 h-3.5 w-3.5" /> Reverse accrual
              </MutButton>
            ) : (
              <Button variant="outline" size="sm" disabled title="Requires payroll:process permission">
                <Undo2 className="mr-1.5 h-3.5 w-3.5" /> Reverse accrual
              </Button>
            ))}
        </div>
      </div>

      {!eligible ? (
        <p className="flex items-start gap-2 rounded-lg bg-muted/40 p-3 text-sm text-muted-foreground">
          <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0" />
          <span>
            Journal available after payment — mark this run as paid first. (Current status:{" "}
            {statusLabel(runStatus)}.)
          </span>
        </p>
      ) : journalQ.isLoading ? (
        <div className="h-24 animate-pulse rounded-lg border bg-muted/30" />
      ) : journalQ.error && !notFoundYet ? (
        <div className="flex flex-wrap items-center gap-3 rounded-lg border border-danger/25 bg-danger-subtle p-3 text-sm text-danger dark:border-danger/25 dark:bg-danger-subtle dark:text-danger" role="alert">
          <span className="inline-flex items-center gap-2">
            <AlertTriangle className="h-4 w-4 shrink-0" /> Couldn&apos;t load the journal — {journalQ.error.message}
          </span>
          <Button variant="outline" size="sm" className="ml-auto" onClick={() => void journalQ.refetch()}>
            Try again
          </Button>
        </div>
      ) : !journal ? (
        <p className="text-sm text-muted-foreground">
          No journal posted yet for this {statusLabel(runStatus.toLowerCase())} run.
          {canProcess
            ? " Generate one to post the payroll entry for the books."
            : " Generating needs the payroll:process permission."}
        </p>
      ) : (
        <>
          <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
            <div className="rounded-lg border bg-muted/20 p-3">
              <p className="text-xs font-medium uppercase tracking-wide text-muted-foreground">Journal date</p>
              <p className="mt-1 font-semibold tabular-nums">{fmtDate(journal.journalDate)}</p>
              {journalBasis && (
                <p className="mt-0.5 text-xs text-muted-foreground">{journalBasis}</p>
              )}
            </div>
            <div className="rounded-lg border bg-muted/20 p-3">
              <p className="text-xs font-medium uppercase tracking-wide text-muted-foreground">Total debit</p>
              <p className="mt-1 font-semibold tabular-nums">{inr(totalDebit)}</p>
            </div>
            <div className="rounded-lg border bg-muted/20 p-3">
              <p className="text-xs font-medium uppercase tracking-wide text-muted-foreground">Total credit</p>
              <p className="mt-1 font-semibold tabular-nums">{inr(totalCredit)}</p>
            </div>
            <div className="rounded-lg border bg-muted/20 p-3">
              <p className="text-xs font-medium uppercase tracking-wide text-muted-foreground">Status</p>
              <p className="mt-1 flex flex-wrap items-center gap-2">
                <StatusBadge value={journal.status} />
                {balanced ? (
                  <Badge variant="outline" className="bg-success-subtle text-success dark:bg-success-subtle dark:text-success">
                    <CheckCircle2 className="mr-1 h-3 w-3" /> Balanced
                  </Badge>
                ) : (
                  <Badge variant="outline" className="bg-danger-subtle text-danger dark:bg-danger-subtle dark:text-danger">
                    Out of balance by {inr(Math.abs(totalDebit - totalCredit))}
                  </Badge>
                )}
                {journalIsReversal && (
                  <Badge variant="outline" className="bg-neutral-subtle text-muted-foreground dark:bg-neutral-subtle dark:text-muted-foreground">
                    Reversal
                  </Badge>
                )}
                {journalIsReversed && (
                  <Badge variant="outline" className="bg-warning-subtle text-warning dark:bg-warning-subtle dark:text-warning">
                    Reversed
                  </Badge>
                )}
              </p>
            </div>
          </div>
          {journal.narration && (
            <p className="text-sm text-muted-foreground">
              <span className="font-medium text-foreground">Narration:</span> {journal.narration}
              {journal.createdBy && (
                <>
                  {" "}· posted by {journal.createdBy}
                  {journal.createdAt ? ` · ${fmtDate(journal.createdAt)}` : ""}
                </>
              )}
            </p>
          )}
          {journal.reversesJournalId && (
            <p className="text-sm text-muted-foreground">
              Reversal of journal {journal.reversesJournalId}.
            </p>
          )}
          {reversalInfo && (
            <p className="text-sm text-muted-foreground">
              Reversing journal {reversalInfo.id} dated{" "}
              {fmtDate(reversalInfo.journalDate)}.
            </p>
          )}
          <DataTable
            columns={columns}
            rows={lines}
            rowKey={journalLineRowKey}
            compact
            emptyTitle="No journal lines"
            emptyDescription="This journal carries no lines yet."
          />
        </>
      )}

      <ConfirmDialog
        open={regenConfirmOpen}
        onOpenChange={setRegenConfirmOpen}
        title="Regenerate the GL journal?"
        description={`The existing posted journal for this run will be replaced with a freshly generated one (run-level or employee-level, per the toggle) with timing set to ${timing === "ACCRUAL" ? "Accrual (period end)" : "Cash (payment date)"}. This is the repair path after a GL account mapping fix.`}
        confirmLabel="Regenerate journal"
        onConfirm={async () => {
          await generate.mutateAsync({ level: employeeLevel, timing });
        }}
      />

      <ConfirmDialog
        open={reverseConfirmOpen}
        onOpenChange={setReverseConfirmOpen}
        title="Reverse this accrual journal?"
        description="This posts a paired reversing journal — the exact mirror of this accrual entry, with every debit and credit swapped, dated +1 day (the day after this journal's date) — so the accrual unwinds in the following period. The original journal stays as posted; regenerating it later removes the reversal."
        confirmLabel="Reverse accrual"
        onConfirm={async () => {
          await reverseAccrual.mutateAsync();
        }}
      />
    </section>
  );
}
