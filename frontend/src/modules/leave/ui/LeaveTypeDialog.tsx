"use client";

import { useState } from "react";
import { EMPLOYMENT_TYPES } from "@/shared/constants/app-constants";
import { useOrganizationOptions } from "@/modules/leave/services/leave-queries";
import { Button } from "@/components/ui/button";
import { FormDialog } from "@/components/shared/FormDialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select, SelectContent, SelectItem, SelectTrigger, SelectValue,
} from "@/components/ui/select";
import { Switch } from "@/components/ui/switch";
import { ColorDot } from "@/components/shared/ColorDot";
import { LEAVE_COLOR_KEYS, leaveColor } from "./leave-colors";
import type { LeaveEligibilityPolicy } from "@/modules/leave/types";
import {
  ACCRUAL_MODEL_OPTIONS, EMPTY_TYPE_FORM, SANDWICH_POLICY_OPTIONS, accrualModelOf,
  isBlankOrIntInRange, isBlankOrNonNegative, parseEligibilityJson, sandwichPolicyOf,
  serializeEligibilityJson, type AccrualLeaveTypeRow, type EligibilityForm, type TypeForm,
} from "./leave-type-form";

// Accrual fields (Task 5a) ride on the API row; `LeaveTypeRow` in
// ../types does not declare them yet, so extend it locally in this file.
export function TypeDialog({
  open,
  onOpenChange,
  type,
  loading,
  onSave,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  type: AccrualLeaveTypeRow | null;
  loading: boolean;
  onSave: (form: TypeForm) => void;
}) {
  const [form, setForm] = useState<TypeForm>(EMPTY_TYPE_FORM);
  // Dirty baseline for the discard guard: the form as seeded on open.
  const [baseline, setBaseline] = useState(() => JSON.stringify(EMPTY_TYPE_FORM));

  // Organisation options for the eligibility builder (same cache key as the
  // organisation page). The endpoint is gated on org:read; when it is
  // unavailable (no permission / empty), the builder falls back to
  // comma-separated ID text inputs so restrictions can still be entered.
  const orgQuery = useOrganizationOptions({ enabled: open });
  const orgDepartments = orgQuery.data?.departments ?? [];
  const orgDesignations = orgQuery.data?.designations ?? [];
  const orgLocations = orgQuery.data?.locations ?? [];

  // Re-seed the form whenever the dialog opens on a (different) type —
  // guarded render-phase reset (React docs pattern), not an effect.
  const seedKey = open ? (type?.id ?? "new") : null;
  const [seeded, setSeeded] = useState<string | null>(null);
  if (seedKey !== seeded) {
    setSeeded(seedKey);
    if (seedKey !== null) {
      const next: TypeForm = type
          ? {
              name: type.name,
              code: type.code ?? "",
              annualQuota: String(type.annualQuota),
              isPaid: type.isPaid,
              requiresApproval: type.requiresApproval,
              carryForward: type.carryForward,
              accrualModel: accrualModelOf(type),
              accrualAmount: String(type.accrualAmount ?? 0),
              accrualCeiling: type.accrualCeiling == null ? "" : String(type.accrualCeiling),
              colorKey: type.colorKey,
              eligibility: parseEligibilityJson(type.eligibilityJson),
              sandwichPolicy: sandwichPolicyOf(type),
              sandwichMaxDays: type.sandwichMaxDays == null ? "" : String(type.sandwichMaxDays),
              encashmentEligible: type.encashmentEligible ?? false,
              encashmentMinBalanceDays:
                type.encashmentMinBalanceDays == null ? "" : String(type.encashmentMinBalanceDays),
              encashmentMaxDays: type.encashmentMaxDays == null ? "" : String(type.encashmentMaxDays),
              carryForwardExpiryMonths:
                type.carryForwardExpiryMonths == null ? "" : String(type.carryForwardExpiryMonths),
              allowNegativeBalance: type.allowNegativeBalance ?? false,
              documentRequiredAfterDays:
                type.documentRequiredAfterDays == null ? "" : String(type.documentRequiredAfterDays),
            }
          : EMPTY_TYPE_FORM;
      setForm(next);
      setBaseline(JSON.stringify(next));
    }
  }
  const dirty = JSON.stringify(form) !== baseline;

  const valid =
    form.name.trim().length > 0 &&
    isBlankOrIntInRange(form.eligibility.minTenureMonths, 0, 600) &&
    isBlankOrIntInRange(form.sandwichMaxDays, 0, 366) &&
    isBlankOrIntInRange(form.carryForwardExpiryMonths, 0, 120) &&
    isBlankOrIntInRange(form.documentRequiredAfterDays, 0, 366) &&
    isBlankOrNonNegative(form.encashmentMinBalanceDays) &&
    isBlankOrNonNegative(form.encashmentMaxDays);

  const setEligibility = (patch: Partial<EligibilityForm>) =>
    setForm({ ...form, eligibility: { ...form.eligibility, ...patch } });
  const toggleEligibilityId = (field: "departmentIds" | "designationIds" | "locationIds" | "employmentTypes", id: string) =>
    setEligibility({
      [field]: form.eligibility[field].includes(id)
        ? form.eligibility[field].filter((x) => x !== id)
        : [...form.eligibility[field], id],
    });

  const sandwichOn = form.sandwichPolicy !== "NONE";
  // Selected IDs with no matching organisation row (e.g. since removed) are
  // merged in as raw-ID options so saving an unrelated edit never drops them.
  const withUnknownSelected = (
    options: { id: string; label: string }[],
    selected: string[]
  ): { id: string; label: string }[] => [
    ...options,
    ...selected.filter((id) => !options.some((o) => o.id === id)).map((id) => ({ id, label: id })),
  ];
  const departmentOptions = withUnknownSelected(
    orgDepartments.map((d) => ({ id: d.id, label: d.name })),
    form.eligibility.departmentIds
  );
  const designationOptions = withUnknownSelected(
    orgDesignations.map((d) => ({ id: d.id, label: d.title })),
    form.eligibility.designationIds
  );
  const locationOptions = withUnknownSelected(
    orgLocations.map((l) => ({ id: l.id, label: l.name })),
    form.eligibility.locationIds
  );
  const employmentTypeOptions = withUnknownSelected(
    EMPLOYMENT_TYPES.map((t) => ({ id: t, label: t.replace(/_/g, " ") })),
    form.eligibility.employmentTypes
  );

  return (
    <FormDialog
      open={open}
      onOpenChange={onOpenChange}
      title={type ? `Edit ${type.name}` : "Add leave type"}
      description="Quota is per year, in days. Unpaid leave feeds loss-of-pay in payroll."
      maxWidth="lg"
      className="max-h-[90vh] overflow-y-auto"
      dirty={dirty}
      submitting={loading}
      footer={null}
      onSubmit={() => {
        if (valid) onSave(form);
      }}
    >
        <div className="space-y-4">
          <div className="grid grid-cols-1 gap-4 sm:grid-cols-3">
            <div className="space-y-1.5 sm:col-span-2">
              <Label htmlFor="lt-name">Name</Label>
              <Input id="lt-name" value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} placeholder="e.g. Casual Leave" />
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="lt-code">Code</Label>
              <Input id="lt-code" value={form.code} maxLength={8} onChange={(e) => setForm({ ...form, code: e.target.value })} placeholder="CL" />
            </div>
          </div>
          <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
            <div className="space-y-1.5">
              <Label htmlFor="lt-quota">Annual quota (days)</Label>
              <Input id="lt-quota" type="number" min={0} max={365} value={form.annualQuota} onChange={(e) => setForm({ ...form, annualQuota: e.target.value })} />
            </div>
            <div className="space-y-1.5">
              <Label id="lt-color-label">Color</Label>
              <div role="group" aria-labelledby="lt-color-label" className="flex min-h-9 flex-wrap items-center gap-2">
                {LEAVE_COLOR_KEYS.map((key) => (
                  <button
                    key={key}
                    type="button"
                    data-compact=""
                    aria-label={`Color ${key}`}
                    aria-pressed={form.colorKey === key}
                    onClick={() => setForm({ ...form, colorKey: key })}
                    className={
                      "flex h-7 w-7 items-center justify-center rounded-full border-2 transition " +
                      (form.colorKey === key ? "border-foreground" : "border-transparent")
                    }
                  >
                    <ColorDot color={leaveColor(key)} className="h-4 w-4" />
                  </button>
                ))}
              </div>
            </div>
          </div>
          <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
            <div className="space-y-1.5">
              <Label htmlFor="lt-accrual-model">Accrual model</Label>
              <Select value={form.accrualModel} onValueChange={(v) => setForm({ ...form, accrualModel: v })}>
                <SelectTrigger id="lt-accrual-model" className="w-full">
                  <SelectValue placeholder="Pick a model" />
                </SelectTrigger>
                <SelectContent>
                  {ACCRUAL_MODEL_OPTIONS.map((o) => (
                    <SelectItem key={o.value} value={o.value}>{o.label}</SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="lt-accrual-amount">Accrual per period (days)</Label>
              <Input
                id="lt-accrual-amount"
                type="number"
                min={0}
                step="0.25"
                value={form.accrualAmount}
                onChange={(e) => setForm({ ...form, accrualAmount: e.target.value })}
              />
            </div>
          </div>
          <div className="space-y-1.5">
            <Label htmlFor="lt-accrual-ceiling">Accrual ceiling (days)</Label>
            <Input
              id="lt-accrual-ceiling"
              type="number"
              min={0}
              step="0.25"
              value={form.accrualCeiling}
              onChange={(e) => setForm({ ...form, accrualCeiling: e.target.value })}
              placeholder="No cap"
            />
            <p className="text-xs text-muted-foreground">
              Maximum accrued balance in a cycle. Leave blank for no cap; Upfront is the default model.
            </p>
          </div>
          <div className="grid gap-2 sm:grid-cols-3">
            {(
              [
                ["isPaid", "Paid leave"],
                ["requiresApproval", "Approval required"],
                ["carryForward", "Carry forward"],
              ] as const
            ).map(([field, label]) => (
              <label key={field} className="flex items-center justify-between gap-2 rounded-md border bg-card px-3 py-2.5">
                <span className="text-sm">{label}</span>
                <Switch checked={form[field]} aria-label={label} onCheckedChange={(v) => setForm({ ...form, [field]: v })} />
              </label>
            ))}
          </div>

          <div className="space-y-3 border-t pt-4">
            <div>
              <h3 className="text-sm font-semibold">Eligibility</h3>
              <p className="text-xs text-muted-foreground">
                Restrict who can use this type. Leave a group unselected for no restriction on it;
                with nothing set at all, every employee is eligible.
              </p>
            </div>
            <EligibilityMultiSelect
              label="Departments"
              inputId="lt-elig-departments"
              options={departmentOptions}
              selected={form.eligibility.departmentIds}
              loading={orgQuery.isLoading}
              onToggle={(id) => toggleEligibilityId("departmentIds", id)}
              onIdsChange={(ids) => setEligibility({ departmentIds: ids })}
            />
            <EligibilityMultiSelect
              label="Designations"
              inputId="lt-elig-designations"
              options={designationOptions}
              selected={form.eligibility.designationIds}
              loading={orgQuery.isLoading}
              onToggle={(id) => toggleEligibilityId("designationIds", id)}
              onIdsChange={(ids) => setEligibility({ designationIds: ids })}
            />
            <EligibilityMultiSelect
              label="Locations"
              inputId="lt-elig-locations"
              options={locationOptions}
              selected={form.eligibility.locationIds}
              loading={orgQuery.isLoading}
              onToggle={(id) => toggleEligibilityId("locationIds", id)}
              onIdsChange={(ids) => setEligibility({ locationIds: ids })}
            />
            <EligibilityMultiSelect
              label="Employment types"
              inputId="lt-elig-employment-types"
              options={employmentTypeOptions}
              selected={form.eligibility.employmentTypes}
              loading={false}
              onToggle={(id) => toggleEligibilityId("employmentTypes", id)}
              onIdsChange={(ids) => setEligibility({ employmentTypes: ids })}
            />
            <div className="grid grid-cols-2 gap-4">
              <div className="space-y-1.5">
                <Label htmlFor="lt-elig-tenure">Minimum tenure (months)</Label>
                <Input
                  id="lt-elig-tenure"
                  type="number"
                  min={0}
                  max={600}
                  value={form.eligibility.minTenureMonths}
                  onChange={(e) => setEligibility({ minTenureMonths: e.target.value })}
                  placeholder="No minimum"
                />
              </div>
              <div className="space-y-1.5">
                <Label htmlFor="lt-elig-effective">Effective from</Label>
                <Input
                  id="lt-elig-effective"
                  type="date"
                  value={form.eligibility.effectiveFrom}
                  onChange={(e) => setEligibility({ effectiveFrom: e.target.value })}
                />
              </div>
            </div>
            <label className="flex items-center justify-between gap-2 rounded-md border bg-card px-3 py-2.5">
              <span className="text-sm">Probationers eligible</span>
              <Switch
                checked={form.eligibility.probationEligible}
                aria-label="Probationers eligible"
                onCheckedChange={(v) => setEligibility({ probationEligible: v })}
              />
            </label>
            <p className="text-xs text-muted-foreground">
              Off blocks employees still on probation. The policy applies from “Effective from”;
              before that date everyone remains eligible.
            </p>
          </div>

          <div className="space-y-3 border-t pt-4">
            <div>
              <h3 className="text-sm font-semibold">Sandwich rule</h3>
              <p className="text-xs text-muted-foreground">
                Whether weekly off days and holidays falling between leave days count as leave.
              </p>
            </div>
            <div className="grid grid-cols-2 gap-4">
              <div className="space-y-1.5">
                <Label htmlFor="lt-sandwich-policy">Sandwich policy</Label>
                <Select value={form.sandwichPolicy} onValueChange={(v) => setForm({ ...form, sandwichPolicy: v })}>
                  <SelectTrigger id="lt-sandwich-policy" className="w-full">
                    <SelectValue placeholder="Pick a policy" />
                  </SelectTrigger>
                  <SelectContent>
                    {SANDWICH_POLICY_OPTIONS.map((o) => (
                      <SelectItem key={o.value} value={o.value}>{o.label}</SelectItem>
                    ))}
                  </SelectContent>
                </Select>
              </div>
              <div className="space-y-1.5">
                <Label htmlFor="lt-sandwich-max">Max sandwich days</Label>
                <Input
                  id="lt-sandwich-max"
                  type="number"
                  min={0}
                  max={366}
                  value={form.sandwichMaxDays}
                  disabled={!sandwichOn}
                  onChange={(e) => setForm({ ...form, sandwichMaxDays: e.target.value })}
                  placeholder="No limit"
                />
              </div>
            </div>
            <p className="text-xs text-muted-foreground">
              Up to this many intervening days are counted when a sandwich policy is on. Leave blank for no limit.
            </p>
          </div>

          <div className="space-y-3 border-t pt-4">
            <div>
              <h3 className="text-sm font-semibold">Encashment &amp; carry-forward</h3>
            </div>
            <label className="flex items-center justify-between gap-2 rounded-md border bg-card px-3 py-2.5">
              <span className="text-sm">Encashment eligible</span>
              <Switch checked={form.encashmentEligible} aria-label="Encashment eligible" onCheckedChange={(v) => setForm({ ...form, encashmentEligible: v })} />
            </label>
            <div className="grid grid-cols-2 gap-4">
              <div className="space-y-1.5">
                <Label htmlFor="lt-encash-min">Minimum balance retained (days)</Label>
                <Input
                  id="lt-encash-min"
                  type="number"
                  min={0}
                  step="0.5"
                  value={form.encashmentMinBalanceDays}
                  disabled={!form.encashmentEligible}
                  onChange={(e) => setForm({ ...form, encashmentMinBalanceDays: e.target.value })}
                  placeholder="0"
                />
              </div>
              <div className="space-y-1.5">
                <Label htmlFor="lt-encash-max">Max encashable (days)</Label>
                <Input
                  id="lt-encash-max"
                  type="number"
                  min={0}
                  step="0.5"
                  value={form.encashmentMaxDays}
                  disabled={!form.encashmentEligible}
                  onChange={(e) => setForm({ ...form, encashmentMaxDays: e.target.value })}
                  placeholder="No cap"
                />
              </div>
            </div>
            <p className="text-xs text-muted-foreground">
              Only balance above the retained minimum can be encashed, up to the cap. Blank cap = no limit.
            </p>
            <div className="grid grid-cols-2 gap-4">
              <div className="space-y-1.5">
                <Label htmlFor="lt-cf-expiry">Carry-forward expiry (months)</Label>
                <Input
                  id="lt-cf-expiry"
                  type="number"
                  min={0}
                  max={120}
                  value={form.carryForwardExpiryMonths}
                  onChange={(e) => setForm({ ...form, carryForwardExpiryMonths: e.target.value })}
                  placeholder="No expiry"
                />
                <p className="text-xs text-muted-foreground">Months carried-forward balance stays usable. Blank = no expiry.</p>
              </div>
              <label className="flex items-center justify-between gap-2 self-start rounded-md border bg-card px-3 py-2.5">
                <span className="text-sm">Allow negative balance</span>
                <Switch checked={form.allowNegativeBalance} aria-label="Allow negative balance" onCheckedChange={(v) => setForm({ ...form, allowNegativeBalance: v })} />
              </label>
            </div>
          </div>
          <div className="space-y-3 border-t pt-4">
            <div>
              <h3 className="text-sm font-semibold">Supporting document</h3>
              <p className="text-xs text-muted-foreground">
                Longer requests can be required to carry a document reference. Blank = never.
              </p>
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="lt-document-after">Required after (days)</Label>
              <Input
                id="lt-document-after"
                type="number"
                min={0}
                max={366}
                value={form.documentRequiredAfterDays}
                onChange={(e) => setForm({ ...form, documentRequiredAfterDays: e.target.value })}
                placeholder="No document rule"
              />
            </div>
          </div>
        </div>
        <FormDialog.Footer>
          <FormDialog.Cancel />
          <FormDialog.Submit disabled={!valid}>
            {type ? "Save changes" : "Create type"}
          </FormDialog.Submit>
        </FormDialog.Footer>
    </FormDialog>
  );
}

/**
 * Eligibility picker: checkbox list when organisation options exist, else a
 * comma-separated ID text input (organisation endpoint needs org:read, which
 * a leave-type admin may not hold). Nothing selected = no restriction.
 */
function EligibilityMultiSelect({
  label,
  inputId,
  options,
  selected,
  loading,
  onToggle,
  onIdsChange,
}: {
  label: string;
  inputId: string;
  options: { id: string; label: string }[];
  selected: string[];
  loading: boolean;
  onToggle: (id: string) => void;
  onIdsChange: (ids: string[]) => void;
}) {
  const groupId = `${inputId}-group`;
  if (options.length === 0 && !loading) {
    return (
      <div className="space-y-1.5">
        <Label htmlFor={inputId}>{label}</Label>
        <Input
          id={inputId}
          value={selected.join(", ")}
          onChange={(e) =>
            onIdsChange(e.target.value.split(",").map((x) => x.trim()).filter(Boolean))
          }
          placeholder="Comma-separated IDs"
        />
        <p className="text-xs text-muted-foreground">
          Organisation lists are unavailable — enter comma-separated IDs, or leave blank for everyone.
        </p>
      </div>
    );
  }
  return (
    <div className="space-y-1.5">
      <span id={groupId} className="text-sm font-medium">{label}</span>
      <div role="group" aria-labelledby={groupId} className="max-h-36 space-y-1 overflow-y-auto rounded-md border bg-card p-2">
        {loading && options.length === 0 ? (
          <p className="px-1 py-1 text-xs text-muted-foreground">Loading organisation…</p>
        ) : (
          options.map((o) => (
            <label key={o.id} className="flex items-center gap-2 rounded px-1 py-1 text-sm hover:bg-muted/50">
              <input
                type="checkbox"
                className="h-4 w-4 accent-primary focus-visible:outline-2 focus-visible:outline-offset-2"
                checked={selected.includes(o.id)}
                onChange={() => onToggle(o.id)}
              />
              <span className="min-w-0 truncate">{o.label}</span>
            </label>
          ))
        )}
      </div>
    </div>
  );
}
