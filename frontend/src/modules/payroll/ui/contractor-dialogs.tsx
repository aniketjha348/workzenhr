"use client";

// Contractor create/edit, payslip-history and portal-password dialogs.
// Split out of ContractorsTab.tsx; behavior is unchanged.
import { useCallback, useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { KeyRound } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import type { EmployeeOptionDTO } from "@/modules/employees/types";
import { useEmployeeOptions } from "@/modules/employees/ui/use-employee-options";
import type { ContractorDTO, ContractorPayslipDTO } from "@/modules/payroll/types";
import { fmtDate, inr } from "@/shared/utils/format";
import { periodLabel } from "@/shared/utils/date-utils";
import { DataTable } from "@/components/shared/DataTable";
import type { Column } from "@/components/shared/DataTable";
import { Field } from "@/components/shared/Field";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { MutButton } from "@/components/shared/MutButton";
import { FormDialog } from "@/components/shared/FormDialog";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Button } from "@/components/ui/button";
import {
  Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Switch } from "@/components/ui/switch";
import {
  Select, SelectContent, SelectItem, SelectTrigger, SelectValue,
} from "@/components/ui/select";
import {
  CONTRACTORS_QUERY_KEY, EMPTY_FORM, EMPTY_PAYSLIPS, NO_MANAGER, PAYMENT_METHOD_OPTIONS,
  TDS_SECTION_OPTIONS, contractorHasPortalToken, contractorPortalTokenExpired,
  contractorPortalTokenExpiresInLabel, contractorPortalTokenExpiresSoon, formFromContractor,
  normalizeContractorPayslips, payslipRowKey, ratePctDisplay, validateForm,
  type ContractorForm, type ContractorPayslipPayload,
} from "./contractor-shared";

// ---------- Create / edit dialog ----------

export function ContractorDialog({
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
  const managersQ = useEmployeeOptions({ enabled: open });
  const managerOptions = useMemo(() => managersQ.data ?? [], [managersQ.data]);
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

  const baseline = editing ? formFromContractor(editing) : EMPTY_FORM;
  const dirty = JSON.stringify(form) !== JSON.stringify(baseline);
  return (
    <FormDialog
      open={open}
      onOpenChange={onOpenChange}
      title={editing ? "Edit contractor" : "New contractor"}
      description="Contractor master used when a run generates contractor payslips. Bank account numbers are write-only — only the last 4 digits are ever shown."
      maxWidth="2xl"
      className="max-h-[90vh] overflow-y-auto"
      dirty={dirty}
      submitting={loading}
      footer={null}
      onSubmit={() => {
        if (valid) onSave(form);
      }}
    >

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
                  <Select value={form.paymentMethod} onValueChange={(v) => set("paymentMethod", v as ContractorForm["paymentMethod"])}>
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
                  <Select value={form.tdsSection} onValueChange={(v) => set("tdsSection", v as ContractorForm["tdsSection"])}>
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

        <FormDialog.Footer>
          <FormDialog.Cancel />
          <FormDialog.Submit disabled={!valid}>
            {editing ? "Save changes" : "Create contractor"}
          </FormDialog.Submit>
        </FormDialog.Footer>
      </FormDialog>
  );
}

// ---------- Payslip history dialog ----------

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

export function ContractorPayslipsDialog({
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
            error={payslipsQ.error} onRetry={handleRetry}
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
export function PortalPasswordDialog({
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
  const dirty = password !== "" || confirm !== "";

  return (
    <FormDialog
      open
      onOpenChange={(o) => { if (!o) onClose(); }}
      title={`Portal password — ${contractor.name}`}
      description={
        <>
          The contractor signs in at <span className="font-mono">/contractor</span> with code{" "}
          <span className="font-mono">{contractor.contractorCode}</span> and this password. Setting a new password
          replaces the old one immediately; existing portal-token links keep working.
        </>
      }
      maxWidth="md"
      dirty={dirty}
      submitting={save.isPending}
      footer={null}
      onSubmit={() => {
        if (canSave) save.mutate();
      }}
    >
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
        <FormDialog.Footer>
          <FormDialog.Cancel />
          <FormDialog.Submit disabled={!canSave}>Set password</FormDialog.Submit>
        </FormDialog.Footer>
    </FormDialog>
  );
}
