"use client";

// Payroll — "Rules" tab (payroll:read_all). Current statutory rule card with
// grouped config display, a full editable "New version" dialog (payroll:
// process) with slab row editors, plus the version history and a compliance
// notice — rates are configurable data, not legal advice.

import { useCallback, useState, type ReactNode } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { AlertTriangle, GitBranch, Plus } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import type { PayrollRuleConfig, PayrollRuleDTO } from "@/modules/payroll/types";
import { normalizeRuleConfig } from "@/modules/payroll/calculators/payroll-engine-config";
import { normalizeFbpList } from "./fbp-helpers";
import { fmtDate, inr } from "@/shared/utils/format";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { RuleVersionDialog } from "./PayrollRuleVersionDialog";

/**
 * Shared loader for the rules list (mirrors the loadPayGroups precedent).
 * The backend returns a bare List<PayrollRuleResponse> ordered version DESC
 * with `config` as a JSON string; the UI works with {current, versions} and
 * parsed config objects. Partial stored configs are upgraded via
 * normalizeRuleConfig (the BE allows partial rule docs and renders
 * dereference config.pf.enabled etc unchecked).
 */
export function normalizePayrollRuleList(payload: unknown): {
  current: PayrollRuleDTO | null;
  versions: PayrollRuleDTO[];
} {
  const rawRows = normalizeFbpList<Record<string, unknown>>(payload);
  const versions: PayrollRuleDTO[] = [];
  for (const row of rawRows) {
    if (!row || typeof row !== "object") continue;
    let parsedConfig: unknown;
    const rawConfig = row.config;
    if (typeof rawConfig === "string") {
      try {
        parsedConfig = JSON.parse(rawConfig);
      } catch {
        parsedConfig = undefined;
      }
    } else {
      parsedConfig = rawConfig;
    }
    const configInput =
      parsedConfig && typeof parsedConfig === "object"
        ? (parsedConfig as PayrollRuleConfig)
        : ({} as PayrollRuleConfig);
    versions.push({
      id: row.id as string,
      version: row.version as number,
      name: row.name as string,
      config: normalizeRuleConfig(configInput),
      effectiveFrom: row.effectiveFrom as string,
      isActive: row.isActive as boolean,
      createdAt: row.createdAt as string,
    });
  }
  const current = versions.find((v) => v.isActive === true) ?? versions[0] ?? null;
  return { current, versions };
}

export async function loadPayrollRules(): Promise<{
  current: PayrollRuleDTO | null;
  versions: PayrollRuleDTO[];
}> {
  return normalizePayrollRuleList(await api.get<unknown>("/api/v1/tenant/payroll/rules"));
}

export function RulesTab() {
  const permissions = usePermissions();
  const canProcess = hasPerm(permissions, "payroll:process");
  const qc = useQueryClient();
  const [dialogOpen, setDialogOpen] = useState(false);

  const { data, error, isLoading, isError, refetch } = useQuery({
    queryKey: ["payroll", "rules"],
    queryFn: loadPayrollRules,
  });

  // Stable handler so the InlineErrorMessage retry button keeps a stable
  // identity across renders (React Query refetch is observer-bound).
  const handleRetry = useCallback(() => {
    void refetch();
  }, [refetch]);

  const create = useMutation({
    // BE PayrollRuleCreateRequest declares config as String; Jackson rejects
    // an object token for a String field (pinned in PayrollRuleServiceImplTest),
    // so the config is stringified here.
    mutationFn: (payload: { name: string; config: PayrollRuleConfig }) =>
      api.post("/api/v1/tenant/payroll/rules", {
        name: payload.name,
        config: JSON.stringify(payload.config),
      }),
    onSuccess: () => {
      toast.success("New rule version published — previous version deactivated.");
      setDialogOpen(false);
      qc.invalidateQueries({ queryKey: ["payroll"] });
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const current = data?.current ?? null;
  const versions = data?.versions ?? [];

  return (
    <div className="space-y-4">
      {/* Compliance notice */}
      <div className="flex items-start gap-3 rounded-lg border border-warning/30 bg-warning-subtle p-4 text-sm text-warning shadow-xs dark:border-warning/30 dark:bg-warning-subtle dark:text-warning">
        <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0" />
        <p>
          Statutory rates are configurable data. Review with your compliance officer before running payroll — the defaults are illustrative Indian values.
        </p>
      </div>

      {isLoading ? (
        <div className="h-64 animate-pulse rounded-lg border bg-muted/30" />
      ) : isError ? (
        <InlineErrorMessage message="Couldn't load payroll rules." error={error} onRetry={handleRetry} />
      ) : !current ? (
        <Card className="p-0 shadow-xs">
          <CardContent className="p-6 text-sm text-muted-foreground">
            No payroll rule published yet. {canProcess ? "Publish version 1 to enable payroll runs." : "Ask payroll processing to publish a rule version."}
          </CardContent>
        </Card>
      ) : (
        <>
          <Card className="shadow-xs">
            <CardHeader className="flex flex-row flex-wrap items-center justify-between space-y-0">
              <div>
                <CardTitle as="h3" className="flex flex-wrap items-center gap-2 text-base">
                  <GitBranch className="h-4 w-4 text-primary-strong" />
                  {current.name}
                  <Badge className="bg-primary/10 text-primary-strong hover:bg-primary/10">v{current.version}</Badge>
                  <Badge variant="outline" className="bg-success-subtle text-success dark:bg-success-subtle dark:text-success">
                    Active
                  </Badge>
                </CardTitle>
                <p className="mt-1 text-xs text-muted-foreground">
                  Effective from {fmtDate(current.effectiveFrom)} · created {fmtDate(current.createdAt.slice(0, 10))}
                </p>
              </div>
              {canProcess && (
                <Button onClick={() => setDialogOpen(true)}>
                  <Plus className="mr-1.5 h-4 w-4" /> New version
                </Button>
              )}
            </CardHeader>
            <CardContent className="space-y-4">
              <div className="grid gap-4 sm:grid-cols-2">
                <StatutoryCard title="Provident Fund (PF)" enabled={current.config.pf.enabled}>
                  <Row label="Employee rate" value={pctLabel(current.config.pf.employeeRate)} />
                  <Row label="Employer rate" value={pctLabel(current.config.pf.employerRate)} />
                  <Row label="EPS wage ceiling (monthly)" value={inr(current.config.pf.wageCeilingMonthly)} />
                </StatutoryCard>
                <StatutoryCard title="ESI" enabled={current.config.esi.enabled}>
                  <Row label="Employee rate" value={pctLabel(current.config.esi.employeeRate)} />
                  <Row label="Employer rate" value={pctLabel(current.config.esi.employerRate)} />
                  <Row label="Gross threshold (monthly)" value={inr(current.config.esi.grossThresholdMonthly)} />
                </StatutoryCard>
              </div>

              <div className="grid gap-4 sm:grid-cols-2">
                <StatutoryCard title="Professional tax" enabled={current.config.professionalTax.enabled}>
                  <table aria-label="Professional tax slabs" className="w-full text-sm">
                    <thead>
                      <tr className="text-left text-xs uppercase tracking-wide text-muted-foreground">
                        <th scope="col" className="pb-1.5 font-medium">Monthly gross up to</th>
                        <th scope="col" className="pb-1.5 text-right font-medium">Amount</th>
                      </tr>
                    </thead>
                    <tbody>
                      {current.config.professionalTax.slabs.map((s, i) => (
                        <tr key={i} className="border-t">
                          <td className="py-1.5 tabular-nums">{inr(s.upToGrossMonthly)}</td>
                          <td className="py-1.5 text-right tabular-nums">{inr(s.amount)}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </StatutoryCard>
                <StatutoryCard title="TDS" enabled={current.config.tds.enabled}>
                  <Row label="Standard deduction (annual)" value={inr(current.config.tds.standardDeductionAnnual)} />
                  <Row label="Cess rate" value={pctLabel(current.config.tds.cessRate)} />
                  <Row
                    label="Rebate (new regime)"
                    value={`≤ ${inr(current.config.tds.rebateLimitAnnual ?? 0)} · max ${inr(current.config.tds.rebateMaxAmount ?? 0)}`}
                  />
                  <Row
                    label="Rebate (old regime)"
                    value={`≤ ${inr(current.config.tds.oldRebateLimitAnnual ?? 0)} · max ${inr(current.config.tds.oldRebateMaxAmount ?? 0)}`}
                  />
                  <table aria-label="TDS slabs" className="mt-2 w-full text-sm">
                    <thead>
                      <tr className="text-left text-xs uppercase tracking-wide text-muted-foreground">
                        <th scope="col" className="pb-1.5 font-medium">Annual income up to</th>
                        <th scope="col" className="pb-1.5 text-right font-medium">Rate</th>
                      </tr>
                    </thead>
                    <tbody>
                      {current.config.tds.slabs.map((s, i) => (
                        <tr key={i} className="border-t">
                          <td className="py-1.5 tabular-nums">{inr(s.upToAnnualIncome)}</td>
                          <td className="py-1.5 text-right tabular-nums">{pctLabel(s.rate)}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </StatutoryCard>
              </div>
            </CardContent>
          </Card>

          <Card className="shadow-xs">
            <CardHeader className="pb-3">
              <CardTitle as="h3" className="text-sm font-medium">Version history</CardTitle>
            </CardHeader>
            <CardContent className="divide-y">
              {versions.map((v) => (
                <div key={v.id} className="flex flex-wrap items-center justify-between gap-2 py-2.5 first:pt-0 last:pb-0">
                  <div className="flex items-center gap-2 text-sm">
                    <Badge variant="outline" className="tabular-nums">v{v.version}</Badge>
                    <span className="font-medium">{v.name}</span>
                    {v.isActive && (
                      <Badge variant="outline" className="bg-success-subtle text-success dark:bg-success-subtle dark:text-success">Active</Badge>
                    )}
                  </div>
                  <p className="text-xs text-muted-foreground">Effective {fmtDate(v.effectiveFrom)}</p>
                </div>
              ))}
            </CardContent>
          </Card>
        </>
      )}

      <RuleVersionDialog
        open={dialogOpen}
        onOpenChange={setDialogOpen}
        latest={current}
        loading={create.isPending}
        onSave={(name, config) => create.mutate({ name, config })}
      />
    </div>
  );
}

function pctLabel(rate: number): string {
  const pct = rate * 100;
  return `${Number.isInteger(pct) ? pct : pct.toFixed(2)}%`;
}

function StatutoryCard({ title, enabled, children }: { title: string; enabled: boolean; children: ReactNode }) {
  return (
    <div className="rounded-lg border bg-card p-4">
      <div className="mb-2 flex items-center justify-between">
        <p className="text-sm font-semibold">{title}</p>
        <Badge variant="outline" className={enabled ? "bg-success-subtle text-success dark:bg-success-subtle dark:text-success" : "bg-neutral-subtle text-muted-foreground dark:bg-neutral-subtle dark:text-muted-foreground"}>
          {enabled ? "Enabled" : "Disabled"}
        </Badge>
      </div>
      {children}
    </div>
  );
}

function Row({ label, value }: { label: string; value: string }) {
  return (
    <div className="flex items-center justify-between border-b py-1.5 text-sm last:border-0">
      <span className="text-muted-foreground">{label}</span>
      <span className="font-medium tabular-nums">{value}</span>
    </div>
  );
}
