"use client";

// Statutory profile editor (Settings → Organization): employer PAN/TAN,
// registered address, authorised signatory and PF/ESI/PT registrations used by
// every statutory export. Saves independently from the branding/profile form.
import { useState } from "react";
import { useMutation } from "@tanstack/react-query";
import { Building2, Landmark, ShieldCheck } from "lucide-react";
import { toast } from "sonner";
import { api } from "@/shared/middleware/client-api.client";
// `StatutoryProfileDTO` lives with the payroll DTOs (plan §4/§6, W13) —
// this section consumes the type from there and duplicates nothing.
import type { StatutoryProfileDTO } from "@/modules/payroll/types";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";

const EMPTY = {
  legalName: "", pan: "", tan: "", addressLine: "", city: "", state: "", pincode: "",
  phone: "", email: "", deductorCategory: "", responsiblePersonName: "",
  responsiblePersonDesignation: "", responsiblePersonPhone: "",
  pfEstablishmentCode: "", esiEmployerCode: "", ptRegistrationNumber: "",
};
type FormState = typeof EMPTY;

function fromDTO(dto: StatutoryProfileDTO | null): FormState {
  if (!dto) return { ...EMPTY };
  return Object.fromEntries(
    Object.keys(EMPTY).map((k) => [k, (dto as unknown as Record<string, string | null>)[k] ?? ""])
  ) as FormState;
}

export function StatutoryProfileSection({
  statutory,
  onSaved,
}: {
  statutory: StatutoryProfileDTO | null;
  onSaved: () => void;
}) {
  const [form, setForm] = useState<FormState>(() => fromDTO(statutory));
  const [seeded, setSeeded] = useState(false);
  // Render-phase seed (documented pattern): later refetches never clobber edits.
  if (!seeded && statutory) {
    setSeeded(true);
    setForm(fromDTO(statutory));
  }

  const set = (key: keyof FormState, value: string) => setForm((f) => ({ ...f, [key]: value }));

  const mutation = useMutation({
    mutationFn: () =>
      api.patch("/api/v1/tenant/settings", {
        statutory: Object.fromEntries(Object.entries(form).map(([k, v]) => [k, v.trim() || null])),
      }),
    onSuccess: () => {
      toast.success("Statutory profile saved");
      onSaved();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  return (
    <div className="space-y-4 rounded-lg border bg-card p-4">
      <div className="flex items-start gap-2">
        <ShieldCheck className="mt-0.5 h-4 w-4 text-primary" />
        <div>
          <p className="text-sm font-semibold">Statutory profile</p>
          <p className="text-xs text-muted-foreground">
            Used on PF ECR, ESIC, Professional Tax and TDS exports. A CA verifies these before the first live payroll.
          </p>
        </div>
      </div>

      <div className="space-y-3">
        <div className="flex items-center gap-2 text-xs font-semibold uppercase tracking-wide text-muted-foreground">
          <Building2 className="h-3.5 w-3.5" /> Employer identity
        </div>
        <div className="grid gap-3 sm:grid-cols-2">
          <Field label="Legal name" id="sp-legal-name" value={form.legalName} onChange={(v) => set("legalName", v)} span />
          <Field label="Employer PAN" id="sp-pan" value={form.pan} onChange={(v) => set("pan", v.toUpperCase())} placeholder="ABCDE1234F" maxLength={10} />
          <Field label="TAN (deductor)" id="sp-tan" value={form.tan} onChange={(v) => set("tan", v.toUpperCase())} placeholder="ABCD12345E" maxLength={10} />
          <Field label="Deductor category" id="sp-cat" value={form.deductorCategory} onChange={(v) => set("deductorCategory", v)} placeholder="Company" />
        </div>
      </div>

      <div className="space-y-3">
        <div className="flex items-center gap-2 text-xs font-semibold uppercase tracking-wide text-muted-foreground">
          <Landmark className="h-3.5 w-3.5" /> Registered address
        </div>
        <div className="grid gap-3 sm:grid-cols-2">
          <Field label="Address" id="sp-addr" value={form.addressLine} onChange={(v) => set("addressLine", v)} span />
          <Field label="City" id="sp-city" value={form.city} onChange={(v) => set("city", v)} />
          <Field label="State" id="sp-state" value={form.state} onChange={(v) => set("state", v)} />
          <Field label="PIN code" id="sp-pin" value={form.pincode} onChange={(v) => set("pincode", v)} maxLength={6} />
          <Field label="Phone" id="sp-phone" value={form.phone} onChange={(v) => set("phone", v)} />
          <Field label="Email" id="sp-email" value={form.email} onChange={(v) => set("email", v)} type="email" />
        </div>
      </div>

      <div className="space-y-3">
        <p className="text-xs font-semibold uppercase tracking-wide text-muted-foreground">Authorised signatory</p>
        <div className="grid gap-3 sm:grid-cols-2">
          <Field label="Name" id="sp-rp-name" value={form.responsiblePersonName} onChange={(v) => set("responsiblePersonName", v)} />
          <Field label="Designation" id="sp-rp-desig" value={form.responsiblePersonDesignation} onChange={(v) => set("responsiblePersonDesignation", v)} />
          <Field label="Phone" id="sp-rp-phone" value={form.responsiblePersonPhone} onChange={(v) => set("responsiblePersonPhone", v)} />
        </div>
      </div>

      <div className="space-y-3">
        <p className="text-xs font-semibold uppercase tracking-wide text-muted-foreground">Registrations</p>
        <div className="grid gap-3 sm:grid-cols-2">
          <Field label="PF establishment code" id="sp-pf" value={form.pfEstablishmentCode} onChange={(v) => set("pfEstablishmentCode", v)} />
          <Field label="ESI employer code" id="sp-esi" value={form.esiEmployerCode} onChange={(v) => set("esiEmployerCode", v)} />
          <Field label="PT registration number" id="sp-pt" value={form.ptRegistrationNumber} onChange={(v) => set("ptRegistrationNumber", v)} />
        </div>
      </div>

      <div className="flex justify-end">
        <Button onClick={() => mutation.mutate()} disabled={mutation.isPending}>
          {mutation.isPending ? "Saving…" : "Save statutory profile"}
        </Button>
      </div>
    </div>
  );
}

function Field({
  label, id, value, onChange, span, ...rest
}: {
  label: string;
  id: string;
  value: string;
  onChange: (v: string) => void;
  span?: boolean;
  placeholder?: string;
  maxLength?: number;
  type?: string;
}) {
  return (
    <div className={`space-y-1.5 ${span ? "sm:col-span-2" : ""}`}>
      <Label htmlFor={id}>{label}</Label>
      <Input id={id} value={value} onChange={(e) => onChange(e.target.value)} {...rest} />
    </div>
  );
}
