"use client";

// Payroll — "GL config" tab (payroll:read_all; save payroll:process).
// Slice F15: tenant GL configuration for journal generation. Contract =
// backend slice T10 (`PayrollGlConfigController`):
//   GET /api/v1/tenant/payroll/gl-config  -> effective config (stored row, else
//                                            builder defaults SALARY_PAYABLE_NET
//                                            / "Salary payable (net)" / false)
//   PUT /api/v1/tenant/payroll/gl-config  {clearingAccountCode, clearingAccountName,
//                                            accrualDefault} -> stored config
// The clearing account receives the net-pay credit line of every generated
// journal; the accrual-default flag picks the posting basis when journal
// generation is called without an explicit timing. A blank clearing code is
// a backend 400, mirrored here by the required-field state.

import { useMemo, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import type { PayrollGlConfigDTO } from "@/modules/payroll/types";
import { Field } from "@/components/shared/Field";
import { InlineErrorMessage } from "@/components/shared/InlineErrorMessage";
import { MutButton } from "@/components/shared/MutButton";
import { Input } from "@/components/ui/input";
import { Switch } from "@/components/ui/switch";

export const GL_CONFIG_QUERY_KEY = ["payroll", "gl-config"] as const;

/** Builder defaults the backend returns when no config row exists yet
 *  (`PayrollGlConfigResponse` GET contract); used to seed the form before
 *  the first GET lands and as fallbacks for blank wire values. */
export const DEFAULT_GL_CONFIG: PayrollGlConfigDTO = {
  clearingAccountCode: "SALARY_PAYABLE_NET",
  clearingAccountName: "Salary payable (net)",
  accrualDefault: false,
};

export async function loadGlConfig(): Promise<PayrollGlConfigDTO> {
  return normalizeGlConfig(
    await api.get<PayrollGlConfigDTO>("/api/v1/tenant/payroll/gl-config"),
  );
}

/** Tolerates a sparse wire payload: blank code/name fall back to the builder
 *  defaults generation would actually use. */
export function normalizeGlConfig(payload: PayrollGlConfigDTO | null | undefined): PayrollGlConfigDTO {
  return {
    clearingAccountCode: payload?.clearingAccountCode?.trim()
      ? payload.clearingAccountCode
      : DEFAULT_GL_CONFIG.clearingAccountCode,
    clearingAccountName: payload?.clearingAccountName ?? DEFAULT_GL_CONFIG.clearingAccountName,
    accrualDefault: payload?.accrualDefault === true,
  };
}

interface GlConfigForm {
  clearingAccountCode: string;
  clearingAccountName: string;
  accrualDefault: boolean;
}

function formFromConfig(c: PayrollGlConfigDTO): GlConfigForm {
  return {
    clearingAccountCode: c.clearingAccountCode,
    clearingAccountName: c.clearingAccountName ?? "",
    accrualDefault: c.accrualDefault === true,
  };
}

function validateForm(form: GlConfigForm): boolean {
  // Mirrors the backend: a blank clearing account code is a 400.
  return form.clearingAccountCode.trim().length > 0;
}

export function GlConfigTab() {
  const permissions = usePermissions();
  const canProcess = hasPerm(permissions, "payroll:process");
  const qc = useQueryClient();

  const [form, setForm] = useState<GlConfigForm>(() => formFromConfig(DEFAULT_GL_CONFIG));

  const configQ = useQuery({
    queryKey: GL_CONFIG_QUERY_KEY,
    queryFn: loadGlConfig,
  });
  const savedConfig = useMemo(
    () => configQ.data ?? null,
    [configQ.data],
  );

  // Prefill from GET (guarded render-phase re-seed, ContractorsTab pattern):
  // seed once per distinct saved config, so later background refetches of the
  // same values never overwrite in-progress edits. After a successful PUT the
  // cache holds the stored config, whose key reseeds the form to match.
  const seedKey = savedConfig
    ? `${savedConfig.clearingAccountCode}|${savedConfig.clearingAccountName ?? ""}|${savedConfig.accrualDefault}`
    : null;
  const [seeded, setSeeded] = useState<string | null>(null);
  if (seedKey !== null && seedKey !== seeded) {
    setSeeded(seedKey);
    setForm(formFromConfig(savedConfig as PayrollGlConfigDTO));
  }

  const save = useMutation({
    mutationFn: (values: GlConfigForm) =>
      api.put<PayrollGlConfigDTO>("/api/v1/tenant/payroll/gl-config", {
        clearingAccountCode: values.clearingAccountCode.trim(),
        // Blank name is stored as null server-side (chart default then applies).
        clearingAccountName: values.clearingAccountName.trim() || undefined,
        accrualDefault: values.accrualDefault,
      }),
    onSuccess: (res) => {
      qc.setQueryData(GL_CONFIG_QUERY_KEY, normalizeGlConfig(res));
      toast.success("GL configuration saved.");
    },
    // Backend 400s (blank code) carry the copy.
    onError: (err: Error) => toast.error(err.message),
  });

  const set = <K extends keyof GlConfigForm>(key: K, value: GlConfigForm[K]) =>
    setForm((f) => ({ ...f, [key]: value }));

  const valid = validateForm(form);
  const dirty = savedConfig
    ? form.clearingAccountCode !== savedConfig.clearingAccountCode ||
      form.clearingAccountName !== (savedConfig.clearingAccountName ?? "") ||
      form.accrualDefault !== savedConfig.accrualDefault
    : false;
  const formDisabled = !canProcess || save.isPending;

  return (
    <div className="space-y-4">
      <p className="text-sm text-muted-foreground">
        Tenant GL settings used when a journal is generated: the clearing account that receives the
        net-pay credit, and whether journals post on the accrual basis by default.
      </p>

      {configQ.isLoading ? (
        <div className="h-48 animate-pulse rounded-lg border bg-muted/30" />
      ) : configQ.error ? (
        <InlineErrorMessage
          message={`Couldn't load the GL configuration. (${configQ.error.message})`}
          error={configQ.error} onRetry={() => void configQ.refetch()}
        />
      ) : (
        <section className="max-w-2xl space-y-5 rounded-lg border bg-card p-5 shadow-xs" aria-label="GL configuration">
          <div className="grid gap-4 sm:grid-cols-2">
            <Field
              label="Clearing account code"
              controlId="gl-clearing-account-code"
              required
              hint="Receives the net-pay credit on every generated journal. Leave as SALARY_PAYABLE_NET for the default chart."
            >
              <Input
                id="gl-clearing-account-code"
                value={form.clearingAccountCode}
                disabled={formDisabled}
                onChange={(e) => set("clearingAccountCode", e.target.value)}
                placeholder="SALARY_PAYABLE_NET"
                autoComplete="off"
              />
            </Field>
            <Field
              label="Clearing account name"
              controlId="gl-clearing-account-name"
              hint="Display name for the clearing line. Blank uses the chart default for the code."
            >
              <Input
                id="gl-clearing-account-name"
                value={form.clearingAccountName}
                disabled={formDisabled}
                onChange={(e) => set("clearingAccountName", e.target.value)}
                placeholder="Salary payable (net)"
                autoComplete="off"
              />
            </Field>
          </div>

          <div className="flex items-center justify-between gap-3 rounded-lg border p-3">
            <div>
              <p className="text-sm font-medium">Accrual by default</p>
              <p className="text-xs text-muted-foreground">
                Journals generated without an explicit timing post on the accrual basis (period-end
                dated) instead of the cash basis (payment dated).
              </p>
            </div>
            <Switch
              id="gl-accrual-default"
              checked={form.accrualDefault}
              disabled={formDisabled}
              onCheckedChange={(v) => set("accrualDefault", v)}
              aria-label="Accrual by default"
            />
          </div>

          {!valid && (
            <p className="text-xs text-muted-foreground">
              Clearing account code is required.
            </p>
          )}
          {!canProcess && (
            <p className="text-xs text-muted-foreground">
              Saving needs the payroll:process permission.
            </p>
          )}

          <div className="flex flex-wrap items-center gap-3">
            <MutButton
              loading={save.isPending}
              disabled={!canProcess || !valid || !dirty}
              onClick={() => save.mutate(form)}
            >
              Save GL configuration
            </MutButton>
            {dirty && canProcess && (
              <span className="text-xs text-muted-foreground">Unsaved changes</span>
            )}
          </div>
        </section>
      )}
    </div>
  );
}
