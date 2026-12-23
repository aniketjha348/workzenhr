"use client";

// Platform plan editor: basic info, pricing (canonical paise fields), employee
// limits, module selection and marketing copy. One dialog, clearly sectioned.
import { useState, type ReactNode } from "react";
import { useMutation } from "@tanstack/react-query";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
import { ALWAYS_ON_MODULES } from "@/modules/billing/services/module-catalog";
import type { PlanDTO } from "@/modules/billing/types";
import { MutButton } from "@/components/shared/MutButton";
import { Button } from "@/components/ui/button";
import {
  Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Switch } from "@/components/ui/switch";
import { Textarea } from "@/components/ui/textarea";
import { PlanModulePicker } from "./PlanModulePicker";

const KEY_PATTERN = /^[a-z0-9][a-z0-9-]{1,28}[a-z0-9]$/;

export function PlanEditorDialog({
  plan,
  canEdit,
  onClose,
  onSaved,
}: {
  plan: PlanDTO | "new" | null;
  canEdit: boolean;
  onClose: () => void;
  onSaved: () => void;
}) {
  const isNew = plan === "new";
  const editing = plan && plan !== "new" ? plan : null;

  const [key, setKey] = useState(editing?.key ?? "");
  const [name, setName] = useState(editing?.name ?? "");
  const [description, setDescription] = useState(editing?.description ?? "");
  const [sortOrder, setSortOrder] = useState(String(editing?.sortOrder ?? 0));
  const [isActive, setIsActive] = useState(editing?.isActive ?? true);
  const [isPopular, setIsPopular] = useState(editing?.isPopular ?? false);

  const [pricingModel, setPricingModel] = useState(editing?.pricingModel ?? "FIXED_PER_SEAT");
  const [priceMonthly, setPriceMonthly] = useState(String((editing?.perSeatMonthlyPaise ?? (editing?.priceMonthly ?? 0) * 100) / 100));
  const [priceYearly, setPriceYearly] = useState(String((editing?.perSeatYearlyPaise ?? (editing?.priceYearly ?? 0) * 100) / 100));
  const [annualPolicy, setAnnualPolicy] = useState(editing?.annualPolicy ?? "TWELVE_MONTHS");
  const [tiersText, setTiersText] = useState(JSON.stringify(editing?.tiers ?? [], null, 2));
  const [includedSeats, setIncludedSeats] = useState(String(editing?.includedSeats ?? 0));
  const [maxSeats, setMaxSeats] = useState(String(editing?.maxSeats ?? editing?.maxEmployees ?? 10));

  // null = untouched NULL in the DB (unrelated edits must not replace it).
  const [modules, setModules] = useState<string[] | null>(
    editing ? (editing.modulesInitialized ? (editing.modules ?? []) : null) : [...ALWAYS_ON_MODULES]
  );
  const [featuresText, setFeaturesText] = useState(editing?.features.join("\n") ?? "");

  const monthly = Number(priceMonthly);
  const yearly = Number(priceYearly);
  const seats = Number(maxSeats);
  const included = Number(includedSeats);

  let tiers: unknown[] = [];
  let tiersError: string | null = null;
  if (pricingModel === "GRADUATED_TIERS") {
    try {
      const parsed: unknown = JSON.parse(tiersText || "[]");
      if (!Array.isArray(parsed)) tiersError = "Tiers must be a JSON array.";
      else if (parsed.length === 0) tiersError = "Graduated pricing needs at least one tier.";
      else tiers = parsed;
    } catch {
      tiersError = "Tiers are not valid JSON.";
    }
  }

  const priceValid = Number.isInteger(monthly) && monthly >= 0 && Number.isInteger(yearly) && yearly >= 0;
  const seatsValid = Number.isInteger(seats) && seats >= 1 && Number.isInteger(included) && included >= 0 && included <= seats;
  const features = featuresText.split("\n").map((f) => f.trim()).filter(Boolean).slice(0, 20);
  const valid =
    name.trim().length >= 2 &&
    (isNew ? KEY_PATTERN.test(key.trim()) : true) &&
    priceValid && seatsValid && !tiersError && features.length > 0;

  const saveMutation = useMutation({
    mutationFn: () => {
      const body: Record<string, unknown> = {
        name: name.trim(),
        description: description.trim(),
        pricingModel,
        perSeatMonthlyPaise: Math.round(monthly * 100),
        perSeatYearlyPaise: Math.round(yearly * 100),
        annualPolicy,
        includedSeats: included,
        maxSeats: seats,
        tiers,
        features,
        isPopular,
        sortOrder: Math.max(0, Number(sortOrder) || 0),
        ...(modules !== null ? { modules } : {}),
      };
      if (isNew) return api.post("/api/v1/platform/plans", { ...body, key: key.trim().toLowerCase() });
      body.isActive = isActive;
      return api.patch(`/api/v1/platform/plans/${(editing as PlanDTO).id}`, body);
    },
    onSuccess: () => {
      toast.success(isNew ? "Plan created." : "Plan updated.");
      onSaved();
      onClose();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  return (
    <Dialog open={!!plan} onOpenChange={(o) => !o && onClose()}>
      <DialogContent className="max-h-[90vh] max-w-2xl overflow-y-auto rounded-lg">
        <DialogHeader>
          <DialogTitle>{isNew ? "New plan" : `Edit ${name || "plan"}`}</DialogTitle>
          <DialogDescription>
            {isNew ? "Define a pricing tier for new subscriptions." : "Plan key is immutable; everything else can change."}
          </DialogDescription>
        </DialogHeader>

        {!canEdit && (
          <p className="rounded-lg border border-border bg-muted/30 px-3 py-2 text-xs text-muted-foreground">
            Plan editing requires a Super Admin platform session. Fields are read-only.
          </p>
        )}

        <div className="space-y-6">
          <section className="space-y-3">
            <h3 className="text-xs font-semibold uppercase tracking-wide text-muted-foreground">1 · Basic information</h3>
            {isNew && (
              <Field label="Plan key" id="plan-key" hint="Lowercase letters, numbers and hyphens.">
                <Input id="plan-key" value={key} onChange={(e) => setKey(e.target.value.trim().toLowerCase())} placeholder="professional" className="font-mono" disabled={!canEdit} />
              </Field>
            )}
            <div className="grid gap-3 sm:grid-cols-2">
              <Field label="Name" id="plan-name">
                <Input id="plan-name" value={name} onChange={(e) => setName(e.target.value)} placeholder="Professional" disabled={!canEdit} />
              </Field>
              <Field label="Sort order" id="plan-sort">
                <Input id="plan-sort" type="number" min={0} value={sortOrder} onChange={(e) => setSortOrder(e.target.value)} disabled={!canEdit} />
              </Field>
            </div>
            <Field label="Description" id="plan-description">
              <Input id="plan-description" value={description} onChange={(e) => setDescription(e.target.value)} placeholder="For growing companies" maxLength={200} disabled={!canEdit} />
            </Field>
          </section>

          <section className="space-y-3 border-t pt-4">
            <h3 className="text-xs font-semibold uppercase tracking-wide text-muted-foreground">2 · Pricing configuration</h3>
            <div className="grid gap-3 sm:grid-cols-2">
              <Field label="Pricing model" id="plan-model">
                <Select value={pricingModel} onValueChange={setPricingModel} disabled={!canEdit}>
                  <SelectTrigger id="plan-model"><SelectValue /></SelectTrigger>
                  <SelectContent>
                    <SelectItem value="FIXED_PER_SEAT">Fixed per seat</SelectItem>
                    <SelectItem value="GRADUATED_TIERS">Graduated tiers</SelectItem>
                  </SelectContent>
                </Select>
              </Field>
              <Field label="Annual billing policy" id="plan-annual-policy">
                <Select value={annualPolicy} onValueChange={setAnnualPolicy} disabled={!canEdit}>
                  <SelectTrigger id="plan-annual-policy"><SelectValue /></SelectTrigger>
                  <SelectContent>
                    <SelectItem value="TWELVE_MONTHS">12 × monthly</SelectItem>
                    <SelectItem value="TWO_MONTHS_FREE">2 months free</SelectItem>
                    <SelectItem value="CUSTOM">Custom yearly rate</SelectItem>
                  </SelectContent>
                </Select>
              </Field>
              <Field label="₹ per employee / month" id="plan-monthly">
                <Input id="plan-monthly" type="number" min={0} step={1} value={priceMonthly} onChange={(e) => setPriceMonthly(e.target.value)} disabled={!canEdit} />
              </Field>
              <Field label="₹ per employee / year" id="plan-yearly" hint="Used by the CUSTOM annual policy.">
                <Input id="plan-yearly" type="number" min={0} step={1} value={priceYearly} onChange={(e) => setPriceYearly(e.target.value)} disabled={!canEdit} />
              </Field>
            </div>
            {pricingModel === "GRADUATED_TIERS" && (
              <Field label="Pricing tiers (JSON)" id="plan-tiers" hint='e.g. [{"fromSeats":1,"toSeats":50,"perSeatMonthlyPaise":14900},{"fromSeats":51,"toSeats":null,"perSeatMonthlyPaise":12900}]'>
                <Textarea id="plan-tiers" value={tiersText} onChange={(e) => setTiersText(e.target.value)} rows={5} className="font-mono text-xs" disabled={!canEdit} />
              </Field>
            )}
            {tiersError && <p className="text-xs text-destructive">{tiersError}</p>}
            {!priceValid && <p className="text-xs text-destructive">Prices must be whole, non-negative rupees.</p>}
          </section>

          <section className="space-y-3 border-t pt-4">
            <h3 className="text-xs font-semibold uppercase tracking-wide text-muted-foreground">3 · Employee limits</h3>
            <div className="grid gap-3 sm:grid-cols-2">
              <Field label="Included seats" id="plan-included" hint="Free seats before per-seat billing starts.">
                <Input id="plan-included" type="number" min={0} value={includedSeats} onChange={(e) => setIncludedSeats(e.target.value)} disabled={!canEdit} />
              </Field>
              <Field label="Maximum seats" id="plan-max">
                <Input id="plan-max" type="number" min={1} value={maxSeats} onChange={(e) => setMaxSeats(e.target.value)} disabled={!canEdit} />
              </Field>
            </div>
            {!seatsValid && <p className="text-xs text-destructive">Maximum seats must be at least 1 and not below included seats.</p>}
          </section>

          <section className="space-y-3 border-t pt-4">
            <h3 className="text-xs font-semibold uppercase tracking-wide text-muted-foreground">4 · Module selection</h3>
            {modules === null && (
              <p className="rounded-md border border-dashed p-2 text-xs text-muted-foreground">
                Modules are not configured for this plan yet. Changing the selection will set them (core modules are always included).
              </p>
            )}
            <PlanModulePicker selected={modules ?? [...ALWAYS_ON_MODULES]} onChange={setModules} disabled={!canEdit} />
          </section>

          <section className="space-y-3 border-t pt-4">
            <h3 className="text-xs font-semibold uppercase tracking-wide text-muted-foreground">5 · Marketing description</h3>
            <Field label="Features (one per line)" id="plan-features" hint="Shown on the public pricing page; not a permission source.">
              <Textarea id="plan-features" value={featuresText} onChange={(e) => setFeaturesText(e.target.value)} rows={5} placeholder={"Employee management\nAttendance & leave\nPayroll & payslips"} disabled={!canEdit} />
            </Field>
          </section>

          <section className="space-y-3 border-t pt-4">
            <h3 className="text-xs font-semibold uppercase tracking-wide text-muted-foreground">6 · Plan status</h3>
            <div className="grid gap-3 sm:grid-cols-2">
              <ToggleRow label="Active" hint="Offered for new subscriptions." checked={isActive} onChange={setIsActive} disabled={!canEdit || isNew} id="plan-active" />
              <ToggleRow label="Most popular" hint="Highlighted during signup." checked={isPopular} onChange={setIsPopular} disabled={!canEdit} id="plan-popular" />
            </div>
          </section>
        </div>

        <DialogFooter>
          <Button variant="outline" onClick={onClose} disabled={saveMutation.isPending}>Cancel</Button>
          <MutButton loading={saveMutation.isPending} disabled={!valid || !canEdit} onClick={() => saveMutation.mutate()}>
            {isNew ? "Create plan" : "Save changes"}
          </MutButton>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}

function Field({ label, id, hint, children }: { label: string; id: string; hint?: string; children: ReactNode }) {
  return (
    <div className="grid gap-1.5">
      <Label htmlFor={id}>{label}</Label>
      {children}
      {hint && <p className="text-xs text-muted-foreground">{hint}</p>}
    </div>
  );
}

function ToggleRow({ label, hint, checked, onChange, disabled, id }: { label: string; hint: string; checked: boolean; onChange: (v: boolean) => void; disabled?: boolean; id: string }) {
  return (
    <div className="flex items-center justify-between gap-3 rounded-md border p-3">
      <div>
        <Label htmlFor={id} className="text-sm font-medium">{label}</Label>
        <p className="text-xs text-muted-foreground">{hint}</p>
      </div>
      <Switch id={id} checked={checked} onCheckedChange={onChange} disabled={disabled} />
    </div>
  );
}
