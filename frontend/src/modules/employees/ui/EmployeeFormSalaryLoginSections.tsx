"use client";

// Employee form — Salary & bank and Workspace login field sections.
// Split from EmployeeFormDialog.tsx (behavior-preserving).
import { Sparkles } from "lucide-react";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Switch } from "@/components/ui/switch";
import {
  Select, SelectContent, SelectItem, SelectTrigger, SelectValue,
} from "@/components/ui/select";
import { Field } from "@/components/shared/Field";
import { Section } from "./EmployeeFormSections";
import { LOGIN_ROLES, generatePassword } from "./employee-form-utils";
import type { FormFieldSetter, FormState } from "./employee-form-types";


export function SalaryBankSection({ form, set }: { form: FormState; set: FormFieldSetter }) {
  return (
    <Section title="Salary & bank" description="Visible only to roles with salary permission.">
      <div className="grid gap-3 sm:grid-cols-2">
        <Field label="Monthly salary (₹)" controlId="emp-salary-monthly">
          <Input
            id="emp-salary-monthly"
            type="number"
            inputMode="decimal"
            min={0}
            value={form.salaryMonthly}
            onChange={(e) => set("salaryMonthly", e.target.value)}
            placeholder="50000"
          />
        </Field>
        <Field label="Bank name" controlId="emp-bank-name">
          <Input id="emp-bank-name" value={form.bankName} onChange={(e) => set("bankName", e.target.value)} placeholder="HDFC Bank" />
        </Field>
        <Field label="Bank account number" controlId="emp-bank-account-number">
          <Input id="emp-bank-account-number" maxLength={18} spellCheck={false} autoComplete="off" inputMode="numeric" value={form.bankAccountNumber} onChange={(e) => set("bankAccountNumber", e.target.value)} placeholder="50100234567890" />
        </Field>
        <Field label="IFSC" controlId="emp-ifsc-code">
          <Input id="emp-ifsc-code" maxLength={11} spellCheck={false} autoComplete="off" autoCapitalize="characters" value={form.ifscCode} onChange={(e) => set("ifscCode", e.target.value.toUpperCase())} placeholder="HDFC0001234" />
        </Field>
        <Field label="Bank account (last 4)" controlId="emp-bank-account-last4">
          <Input id="emp-bank-account-last4" maxLength={4} value={form.bankAccountLast4} onChange={(e) => set("bankAccountLast4", e.target.value)} placeholder="4821" />
        </Field>
        <Field label="PAN" controlId="emp-pan">
          <Input id="emp-pan" maxLength={10} spellCheck={false} autoComplete="off" autoCapitalize="characters" value={form.pan} onChange={(e) => set("pan", e.target.value.toUpperCase())} placeholder="ABCDE1234F" />
        </Field>
        <Field label="UAN (PF)" controlId="emp-uan">
          <Input id="emp-uan" maxLength={20} spellCheck={false} autoComplete="off" inputMode="numeric" value={form.uan} onChange={(e) => set("uan", e.target.value)} placeholder="101234567890" />
        </Field>
        <Field label="ESI number" controlId="emp-esi-number">
          <Input id="emp-esi-number" maxLength={20} spellCheck={false} autoComplete="off" inputMode="numeric" value={form.esiNumber} onChange={(e) => set("esiNumber", e.target.value)} placeholder="3100123456" />
        </Field>
        <Field label="PF number" controlId="emp-pf-number">
          <Input id="emp-pf-number" maxLength={30} spellCheck={false} autoComplete="off" value={form.pfNumber} onChange={(e) => set("pfNumber", e.target.value)} placeholder="MH/BAN/12345/000/0000123" />
        </Field>
        <div className="flex items-center gap-2 pt-1 sm:col-span-2">
          <Switch id="emp-eps" checked={form.epsEligible} onCheckedChange={(v) => set("epsEligible", v)} aria-label="EPS member (pension share of employer PF)" />
          <Label htmlFor="emp-eps">EPS member (pension share of employer PF)</Label>
        </div>
        <div className="flex items-center gap-2 pt-1 sm:col-span-2">
          <Switch id="emp-pf-exempt" checked={form.pfExempt} onCheckedChange={(v) => set("pfExempt", v)} aria-label="PF exempt (trust) — excluded from ECR" />
          <Label htmlFor="emp-pf-exempt">PF exempt (trust) — excluded from ECR</Label>
        </div>
        <Field label="Emergency contact name" controlId="emp-emergency-contact-name">
          <Input id="emp-emergency-contact-name" value={form.emergencyContactName} onChange={(e) => set("emergencyContactName", e.target.value)} />
        </Field>
        <Field label="Emergency contact phone" controlId="emp-emergency-contact-phone">
          <Input id="emp-emergency-contact-phone" type="tel" autoComplete="tel" inputMode="tel" value={form.emergencyContactPhone} onChange={(e) => set("emergencyContactPhone", e.target.value)} />
        </Field>
      </div>
    </Section>
  );
}

export function LoginSection({ form, set, errors }: { form: FormState; set: FormFieldSetter; errors?: Record<string, string> }) {
  return (
    <Section title="Workspace login" description="Optionally give this person access to the workspace.">
      <div className="space-y-3 rounded-lg border p-3">
        <div className="flex items-center justify-between gap-3">
          <div>
            <p className="text-sm font-medium">Create login account</p>
            <p className="text-xs text-muted-foreground">
              {form.email.trim() ? `Sign-in email: ${form.email.trim()}` : "Add an email above to enable logins."}
            </p>
          </div>
          <Switch checked={form.createLogin} onCheckedChange={(v) => set("createLogin", v)} disabled={!form.email.trim()} aria-label="Create login account" />
        </div>
        {form.createLogin && form.email.trim() && (
          <div className="grid gap-3 sm:grid-cols-2">
            <Field label="Role" labelMode="labelledBy" labelId="emp-login-role-label">
              {(ids) => (
                <Select value={form.loginRole} onValueChange={(v) => set("loginRole", v)}>
                  <SelectTrigger id="emp-login-role" aria-labelledby={ids.labelId} className="w-full"><SelectValue /></SelectTrigger>
                  <SelectContent>
                    {LOGIN_ROLES.map((r) => (
                      <SelectItem key={r} value={r}>{r.replace("_", " ")}</SelectItem>
                    ))}
                  </SelectContent>
                </Select>
              )}
            </Field>
            <div className="flex items-start gap-2">
              <Field label="Password" error={errors?.loginPassword} controlId="emp-login-password" className="min-w-0 flex-1">
                <Input id="emp-login-password" type="password" autoComplete="new-password" spellCheck={false} value={form.loginPassword} onChange={(e) => set("loginPassword", e.target.value)} placeholder="Min 8 chars, letters + numbers" />
              </Field>
              <button
                type="button"
                onClick={() => set("loginPassword", generatePassword())}
                className="mt-6 inline-flex h-9 shrink-0 items-center gap-1 rounded-md border px-2.5 text-xs font-medium hover:bg-muted"
                title="Auto-generate a strong password"
              >
                <Sparkles className="h-3.5 w-3.5" /> Generate
              </button>
            </div>
          </div>
        )}
      </div>
    </Section>
  );
}
