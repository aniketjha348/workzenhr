"use client";

// Expenses -- policy administration (issue #115).
//
// One row per category with optional monthly/annual limits and the
// receipt-mandatory toggle. Limits are advisory at entry (the wizard warns);
// the receipt rule is enforced on submit. Policies are tenant-wide: grade/
// role-scoped limits are not modelled yet (the employee grade is not exposed by
// any foundation port), which is stated in the panel instead of pretended.
import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Save, ShieldCheck } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import type { ExpensePolicyDTO } from "@/modules/expenses/types";
import { inr } from "@/shared/utils/format";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { KpiSkeleton } from "@/components/shared/KpiSkeleton";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Switch } from "@/components/ui/switch";
import { EXPENSE_POLICIES_URL, categoryLabel } from "./expenses-constants";

interface PolicyDraft {
  monthlyLimit: string;
  annualLimit: string;
  receiptRequired: boolean;
}

function draftOf(policy: ExpensePolicyDTO): PolicyDraft {
  return {
    monthlyLimit: policy.monthlyLimit == null ? "" : String(policy.monthlyLimit),
    annualLimit: policy.annualLimit == null ? "" : String(policy.annualLimit),
    receiptRequired: policy.receiptRequired,
  };
}

function limitValue(raw: string): number | null {
  const trimmed = raw.trim();
  if (!trimmed) return null;
  const parsed = Number(trimmed);
  return Number.isFinite(parsed) ? parsed : NaN;
}

export function ExpensePoliciesTab() {
  const qc = useQueryClient();
  const policies = useQuery({
    queryKey: ["expenses", "policies"],
    queryFn: () => api.get<{ rows: ExpensePolicyDTO[] }>(EXPENSE_POLICIES_URL),
  });

  const save = useMutation({
    mutationFn: ({ category, draft }: { category: string; draft: PolicyDraft }) =>
      api.put<ExpensePolicyDTO>(`${EXPENSE_POLICIES_URL}/${encodeURIComponent(category)}`, {
        monthlyLimit: limitValue(draft.monthlyLimit),
        annualLimit: limitValue(draft.annualLimit),
        receiptRequired: draft.receiptRequired,
      }),
    onSuccess: (saved) => {
      toast.success(`${categoryLabel(saved.category)} policy saved.`);
      void qc.invalidateQueries({ queryKey: ["expenses", "policies"] });
    },
    onError: (err: Error) => toast.error(err.message),
  });

  if (policies.isError) {
    return (
      <InlineErrorMessage
        message={policies.error.message}
        error={policies.error}
        onRetry={() => void policies.refetch()}
      />
    );
  }

  const rows = policies.data?.rows;
  if (!rows) return <KpiSkeleton count={3} />;

  return (
    <div className="space-y-4">
      <div className="rounded-lg border bg-muted/30 px-4 py-3 text-sm">
        <p className="flex items-center gap-1.5 font-medium">
          <ShieldCheck className="h-4 w-4" aria-hidden="true" /> Reimbursement policy
        </p>
        <p className="mt-1 text-muted-foreground">
          Limits apply per employee and category. A claim over a limit is warned while filing, never
          rejected during approval. A category with a mandatory receipt cannot be submitted without one.
        </p>
        <p className="mt-1 text-xs text-muted-foreground">
          Tenant-wide policies only: grade/role-scoped limits are not available yet.
        </p>
      </div>

      <div className="divide-y rounded-lg border bg-card">
        {rows.map((policy) => (
          <PolicyRow
            key={policy.category}
            policy={policy}
            saving={save.isPending && save.variables?.category === policy.category}
            onSave={(draft) => save.mutate({ category: policy.category, draft })}
          />
        ))}
      </div>
    </div>
  );
}

function PolicyRow({
  policy,
  saving,
  onSave,
}: {
  policy: ExpensePolicyDTO;
  saving: boolean;
  onSave: (draft: PolicyDraft) => void;
}) {
  const [draft, setDraft] = useState<PolicyDraft>(() => draftOf(policy));
  const initial = draftOf(policy);
  const dirty =
    draft.monthlyLimit !== initial.monthlyLimit ||
    draft.annualLimit !== initial.annualLimit ||
    draft.receiptRequired !== initial.receiptRequired;
  const monthly = limitValue(draft.monthlyLimit);
  const annual = limitValue(draft.annualLimit);
  const invalid =
    Number.isNaN(monthly) || Number.isNaN(annual) || (monthly ?? 0) < 0 || (annual ?? 0) < 0 ||
    (monthly !== null && annual !== null && monthly > annual);

  return (
    <div className="flex flex-wrap items-end gap-3 px-4 py-3">
      <div className="min-w-32 flex-1">
        <p className="text-sm font-medium">{categoryLabel(policy.category)}</p>
        <p className="text-xs text-muted-foreground">
          {policy.configured
            ? `${policy.monthlyLimit == null ? "No monthly cap" : `${inr(policy.monthlyLimit, { decimals: 2 })}/month`} · ${
                policy.annualLimit == null ? "no annual cap" : `${inr(policy.annualLimit, { decimals: 2 })}/year`
              }`
            : "No limit set"}
        </p>
      </div>

      <div className="w-32 space-y-1">
        <Label htmlFor={`policy-monthly-${policy.category}`} className="text-xs text-muted-foreground">
          Monthly limit
        </Label>
        <Input
          id={`policy-monthly-${policy.category}`}
          type="number"
          min={0}
          step="0.01"
          placeholder="No cap"
          value={draft.monthlyLimit}
          onChange={(e) => setDraft((d) => ({ ...d, monthlyLimit: e.target.value }))}
        />
      </div>

      <div className="w-32 space-y-1">
        <Label htmlFor={`policy-annual-${policy.category}`} className="text-xs text-muted-foreground">
          Annual limit
        </Label>
        <Input
          id={`policy-annual-${policy.category}`}
          type="number"
          min={0}
          step="0.01"
          placeholder="No cap"
          value={draft.annualLimit}
          onChange={(e) => setDraft((d) => ({ ...d, annualLimit: e.target.value }))}
        />
      </div>

      <div className="flex items-center gap-2 pb-1">
        <Switch
          id={`policy-receipt-${policy.category}`}
          checked={draft.receiptRequired}
          onCheckedChange={(checked) => setDraft((d) => ({ ...d, receiptRequired: checked }))}
        />
        <Label htmlFor={`policy-receipt-${policy.category}`} className="text-xs text-muted-foreground">
          Receipt required
        </Label>
      </div>

      <Button size="sm" variant="outline" disabled={!dirty || invalid || saving} onClick={() => onSave(draft)}>
        <Save className="mr-1.5 h-3.5 w-3.5" aria-hidden="true" />
        {saving ? "Saving…" : "Save"}
      </Button>
    </div>
  );
}
