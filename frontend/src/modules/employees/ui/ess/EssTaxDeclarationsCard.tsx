"use client";

// ESS — my tax declarations and investment proofs card.
// Extracted verbatim from `EssPage.tsx` (behavior-preserving split).

import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { EmptyState } from "@/components/shared/EmptyState";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { MutButton } from "@/components/shared/MutButton";
import { StatusBadge } from "@/components/shared/StatusBadge";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Skeleton } from "@/components/ui/skeleton";
import { currentFinancialYear } from "@/modules/payroll/calculators/financial-year";
import { ApiClientError, api } from "@/shared/middleware/client-api.client";
import { inr } from "@/shared/utils/format";


const ESS_DECLARATION_SECTIONS = [
  { key: "80C", label: "80C (PF, ELSS, LIC…)" },
  { key: "80CCD2", label: "80CCD(2) employer NPS" },
  { key: "80CCD1B", label: "80CCD(1B) NPS" },
  { key: "80D", label: "80D medical" },
  { key: "HOME_LOAN_INTEREST", label: "Home loan interest" },
  { key: "80G", label: "80G donations" },
  { key: "80TTA", label: "80TTA savings interest" },
];

interface EssTaxProfileRow {
  hasProfile: boolean;
  declarationStatus?: string;
  reviewedByEmail?: string | null;
  reviewNote?: string | null;
  declarations: Record<string, number>;
}

interface EssProofRow {
  id: string;
  section: string;
  label: string;
  amount: number;
  status: string;
}

export function TaxDeclarationsCard({ employeeId, enabled = true }: { employeeId: string | null; enabled?: boolean }) {
  const qc = useQueryClient();
  const financialYear = currentFinancialYear();
  const [section, setSection] = useState("80C");
  const [label, setLabel] = useState("");
  const [amount, setAmount] = useState("");

  const invalidate = () => {
    void qc.invalidateQueries({ queryKey: ["ess", "tax-declarations"] });
    void qc.invalidateQueries({ queryKey: ["ess", "tax-proofs"] });
  };

  const profileQ = useQuery({
    queryKey: ["ess", "tax-declarations", financialYear],
    queryFn: ({ signal }) =>
      api.get<{ rows: EssTaxProfileRow[] }>(
        `/api/v1/tenant/payroll/tax-profiles?financialYear=${encodeURIComponent(financialYear)}&scope=mine`,
        signal
      ),
    enabled,
  });
  const proofsQ = useQuery({
    queryKey: ["ess", "tax-proofs", financialYear],
    queryFn: ({ signal }) =>
      api.get<{ rows: EssProofRow[] }>(
        `/api/v1/tenant/payroll/tax-profiles/proofs?financialYear=${encodeURIComponent(financialYear)}`,
        signal
      ),
    enabled,
  });

  const submitMutation = useMutation({
    mutationFn: () => api.post("/api/v1/tenant/payroll/tax-profiles/submit", { employeeId, financialYear }),
    onSuccess: () => {
      toast.success("Declaration submitted for payroll review");
      invalidate();
    },
    onError: (e: Error) => toast.error(e.message),
  });

  const addProofMutation = useMutation({
    mutationFn: () =>
      api.post("/api/v1/tenant/payroll/tax-profiles/proofs", {
        employeeId,
        financialYear,
        section,
        label: label.trim(),
        amount: Number(amount),
      }),
    onSuccess: () => {
      toast.success("Proof added");
      setLabel("");
      setAmount("");
      invalidate();
    },
    onError: (e: Error) => toast.error(e.message),
  });

  const row = profileQ.data?.rows?.[0] ?? null;
  const proofs = proofsQ.data?.rows ?? [];
  const status = row?.hasProfile ? row.declarationStatus ?? "DRAFT" : null;
  const canSubmit = Boolean(employeeId && row?.hasProfile && (status === "DRAFT" || status === "REJECTED"));
  const canAddProof = Boolean(employeeId && label.trim().length >= 1 && Number(amount) > 0);

  return (
    <Card>
      <CardHeader className="pb-3">
        <CardTitle as="h2" className="text-sm font-semibold">My tax declarations</CardTitle>
        <p className="mt-1 text-xs text-muted-foreground">
          FY {financialYear} · submit your declaration and add investment proofs for payroll to verify. Verified proofs
          replace the declared amounts in your tax calculation.
        </p>
      </CardHeader>
      <CardContent className="space-y-4">
        {profileQ.isLoading ? (
          <Skeleton className="h-10 w-full" />
        ) : profileQ.isError ? (
          <InlineErrorMessage
            message={profileQ.error instanceof ApiClientError ? profileQ.error.message : "Could not load your declaration."}
            error={profileQ.error} onRetry={() => void profileQ.refetch()}
          />
        ) : !row?.hasProfile ? (
          <EmptyState
            title="No declaration captured yet"
            description="Payroll will set up your tax profile, then you can submit it here."
            className="py-6"
          />
        ) : (
          <div className="flex flex-wrap items-center gap-3">
            <StatusBadge value={status ?? "DRAFT"} />
            {status === "VERIFIED" && row.reviewedByEmail && (
              <span className="text-xs text-muted-foreground">Verified by {row.reviewedByEmail}</span>
            )}
            {status === "REJECTED" && (
              <span className="text-xs text-muted-foreground">
                Rejected{row.reviewNote ? `: ${row.reviewNote}` : ""} — edit your declaration and resubmit.
              </span>
            )}
            {canSubmit && (
              <Button size="sm" disabled={submitMutation.isPending} onClick={() => submitMutation.mutate()}>
                {submitMutation.isPending ? "Submitting…" : "Submit declaration"}
              </Button>
            )}
          </div>
        )}

        <div className="space-y-2 border-t pt-3">
          <p className="text-xs font-semibold uppercase tracking-wide text-muted-foreground">Investment proofs</p>
          {proofsQ.isLoading ? (
            <Skeleton className="h-16 w-full" />
          ) : proofsQ.isError ? (
            <InlineErrorMessage
              message={proofsQ.error instanceof ApiClientError ? proofsQ.error.message : "Could not load your proofs."}
              error={proofsQ.error} onRetry={() => void proofsQ.refetch()}
            />
          ) : proofs.length === 0 ? (
            <EmptyState title="No proofs added yet." className="py-6" />
          ) : (
            <ul className="divide-y">
              {proofs.map((p) => (
                <li key={p.id} className="flex items-center gap-3 py-2">
                  <div className="min-w-0 flex-1">
                    <p className="truncate text-sm font-medium">
                      {p.section} · {p.label}
                    </p>
                    <p className="text-xs text-muted-foreground">{inr(p.amount)}</p>
                  </div>
                  <StatusBadge value={p.status} />
                </li>
              ))}
            </ul>
          )}

          <form
            onSubmit={(e) => {
              e.preventDefault();
              if (!canAddProof || addProofMutation.isPending) return;
              addProofMutation.mutate();
            }}
            className="grid gap-2 pt-1 sm:grid-cols-[1fr_1fr_10rem_auto] sm:items-end"
          >
            <div className="space-y-1.5">
              <Label id="ess-proof-section-label" className="text-xs text-muted-foreground">Section</Label>
              <Select value={section} onValueChange={setSection}>
                <SelectTrigger id="ess-proof-section" aria-labelledby="ess-proof-section-label" className="w-full">
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  {ESS_DECLARATION_SECTIONS.map((s) => (
                    <SelectItem key={s.key} value={s.key}>{s.label}</SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="ess-proof-label" className="text-xs text-muted-foreground">Proof label / receipt ref</Label>
              <Input
                id="ess-proof-label"
                value={label}
                onChange={(e) => setLabel(e.target.value)}
                placeholder="e.g. LIC premium receipt #402"
              />
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="ess-proof-amount" className="text-xs text-muted-foreground">Amount (₹)</Label>
              <Input
                id="ess-proof-amount"
                type="number"
                min={1}
                value={amount}
                onChange={(e) => setAmount(e.target.value)}
                placeholder="60000"
              />
            </div>
            <MutButton
              type="submit"
              size="sm"
              loading={addProofMutation.isPending}
              disabled={!canAddProof}
            >
              Add proof
            </MutButton>
          </form>
          {addProofMutation.isError && (
            <InlineErrorMessage
              message={addProofMutation.error instanceof ApiClientError ? addProofMutation.error.message : "Could not add proof."}
            error={addProofMutation.error} />
          )}
        </div>
      </CardContent>
    </Card>
  );
}
