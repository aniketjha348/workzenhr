"use client";

// WorkZen HR — Onboarding & Exit: HR-recorded preboarding submission (V14).
// Records what the candidate submitted through their invite link (the
// public token endpoint is a separate slice). Backend stores only
// non-null fields; bank account / PAN full values are accepted here and
// only last-4s ever leave the API, so those inputs start blank — enter a
// value only to set/replace it. On a resubmit after HR flagged fields,
// updatedFields + candidateResponse land on the matching OPEN reviews.

import { useState } from "react";
import { MutButton } from "@/components/shared/MutButton";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { Textarea } from "@/components/ui/textarea";
import {
  BGV_STATUS_OPTIONS,
  EMPLOYMENT_TYPE_OPTIONS,
  flagableFieldLabel,
  maskLast4,
  type FieldReviewDto,
  type PreboardingDto,
} from "./lifecycle-v14-types";

export interface PreboardingSubmitForm {
  firstName: string;
  lastName: string;
  email: string;
  phone: string;
  dateOfBirth: string;
  gender: string;
  address: string;
  city: string;
  state: string;
  pincode: string;
  emergencyContactName: string;
  emergencyContactPhone: string;
  departmentId: string;
  designationId: string;
  managerId: string;
  locationId: string;
  employmentType: string;
  joiningDate: string;
  salaryMonthly: string;
  bankName: string;
  bankAccountNumber: string;
  ifscCode: string;
  pan: string;
  uan: string;
  esiNumber: string;
  pfNumber: string;
  bgvStatus: string;
  inviteToken: string;
  updatedFields: string[];
  candidateResponse: string;
}

function seedFrom(record: PreboardingDto): PreboardingSubmitForm {
  return {
    firstName: record.firstName ?? "",
    lastName: record.lastName ?? "",
    email: record.email ?? "",
    phone: record.phone ?? "",
    dateOfBirth: record.dateOfBirth ?? "",
    gender: record.gender ?? "",
    address: record.address ?? "",
    city: record.city ?? "",
    state: record.state ?? "",
    pincode: record.pincode ?? "",
    emergencyContactName: record.emergencyContactName ?? "",
    emergencyContactPhone: record.emergencyContactPhone ?? "",
    departmentId: record.departmentId ?? "",
    designationId: record.designationId ?? "",
    managerId: "",
    locationId: record.locationId ?? "",
    employmentType: record.employmentType ?? "FULL_TIME",
    joiningDate: record.joiningDate ?? "",
    salaryMonthly: record.salaryMonthly != null ? String(record.salaryMonthly) : "",
    bankName: record.bankName ?? "",
    bankAccountNumber: "",
    ifscCode: record.ifscCode ?? "",
    pan: "",
    uan: "",
    esiNumber: "",
    pfNumber: "",
    bgvStatus: record.bgvStatus ?? "NOT_STARTED",
    inviteToken: "",
    updatedFields: [],
    candidateResponse: "",
  };
}

const EMPTY_SEED: PreboardingSubmitForm = {
  firstName: "",
  lastName: "",
  email: "",
  phone: "",
  dateOfBirth: "",
  gender: "",
  address: "",
  city: "",
  state: "",
  pincode: "",
  emergencyContactName: "",
  emergencyContactPhone: "",
  departmentId: "",
  designationId: "",
  managerId: "",
  locationId: "",
  employmentType: "FULL_TIME",
  joiningDate: "",
  salaryMonthly: "",
  bankName: "",
  bankAccountNumber: "",
  ifscCode: "",
  pan: "",
  uan: "",
  esiNumber: "",
  pfNumber: "",
  bgvStatus: "NOT_STARTED",
  inviteToken: "",
  updatedFields: [],
  candidateResponse: "",
};

function SectionTitle({ children }: { children: string }) {
  return (
    <p className="text-xs font-medium uppercase tracking-wide text-muted-foreground">{children}</p>
  );
}

export function PreboardingSubmitDialog({
  record,
  openReviews,
  open,
  onOpenChange,
  loading,
  onSubmit,
}: {
  record: PreboardingDto | null;
  openReviews: FieldReviewDto[];
  open: boolean;
  onOpenChange: (open: boolean) => void;
  loading: boolean;
  onSubmit: (form: PreboardingSubmitForm) => void;
}) {
  const [form, setForm] = useState<PreboardingSubmitForm>(EMPTY_SEED);

  const seedKey = open ? (record?.id ?? null) : null;
  const [seeded, setSeeded] = useState<string | null>(null);
  if (seedKey !== seeded) {
    setSeeded(seedKey);
    if (seedKey !== null && record) setForm(seedFrom(record));
  }

  const set = (patch: Partial<PreboardingSubmitForm>) => setForm((f) => ({ ...f, ...patch }));
  const toggleField = (field: string) =>
    setForm((f) => ({
      ...f,
      updatedFields: f.updatedFields.includes(field)
        ? f.updatedFields.filter((x) => x !== field)
        : [...f.updatedFields, field],
    }));

  const recordName = record ? `${record.firstName ?? ""} ${record.lastName ?? ""}`.trim() : "";

  return (
    <Dialog open={open} onOpenChange={(o) => !loading && onOpenChange(o)}>
      <DialogContent className="sm:max-w-2xl">
        <DialogHeader>
          <DialogTitle>Record candidate submission</DialogTitle>
          <DialogDescription>
            {recordName ? `What ${recordName} submitted through the invite link. ` : ""}
            Blank bank/PAN fields keep the values already on file — full numbers are never shown back.
          </DialogDescription>
        </DialogHeader>
        <div className="max-h-[70vh] space-y-5 overflow-y-auto pr-1">
          <div className="space-y-3">
            <SectionTitle>Personal</SectionTitle>
            <div className="grid gap-3 sm:grid-cols-2">
              <div className="space-y-1.5">
                <Label htmlFor="pb-first">First name</Label>
                <Input id="pb-first" value={form.firstName} onChange={(e) => set({ firstName: e.target.value })} />
              </div>
              <div className="space-y-1.5">
                <Label htmlFor="pb-last">Last name</Label>
                <Input id="pb-last" value={form.lastName} onChange={(e) => set({ lastName: e.target.value })} />
              </div>
              <div className="space-y-1.5">
                <Label htmlFor="pb-email">Email</Label>
                <Input id="pb-email" type="email" value={form.email} onChange={(e) => set({ email: e.target.value })} />
              </div>
              <div className="space-y-1.5">
                <Label htmlFor="pb-phone">Phone</Label>
                <Input id="pb-phone" value={form.phone} onChange={(e) => set({ phone: e.target.value })} />
              </div>
              <div className="space-y-1.5">
                <Label htmlFor="pb-dob">Date of birth</Label>
                <Input id="pb-dob" type="date" value={form.dateOfBirth} onChange={(e) => set({ dateOfBirth: e.target.value })} />
              </div>
              <div className="space-y-1.5">
                <Label htmlFor="pb-gender">Gender</Label>
                <Input id="pb-gender" value={form.gender} onChange={(e) => set({ gender: e.target.value })} />
              </div>
            </div>
            <div className="space-y-1.5">
              <Label htmlFor="pb-address">Address</Label>
              <Input id="pb-address" value={form.address} onChange={(e) => set({ address: e.target.value })} />
            </div>
            <div className="grid gap-3 sm:grid-cols-3">
              <div className="space-y-1.5">
                <Label htmlFor="pb-city">City</Label>
                <Input id="pb-city" value={form.city} onChange={(e) => set({ city: e.target.value })} />
              </div>
              <div className="space-y-1.5">
                <Label htmlFor="pb-state">State</Label>
                <Input id="pb-state" value={form.state} onChange={(e) => set({ state: e.target.value })} />
              </div>
              <div className="space-y-1.5">
                <Label htmlFor="pb-pincode">PIN code</Label>
                <Input id="pb-pincode" value={form.pincode} onChange={(e) => set({ pincode: e.target.value })} />
              </div>
            </div>
            <div className="grid gap-3 sm:grid-cols-2">
              <div className="space-y-1.5">
                <Label htmlFor="pb-emg-name">Emergency contact name</Label>
                <Input id="pb-emg-name" value={form.emergencyContactName} onChange={(e) => set({ emergencyContactName: e.target.value })} />
              </div>
              <div className="space-y-1.5">
                <Label htmlFor="pb-emg-phone">Emergency contact phone</Label>
                <Input id="pb-emg-phone" value={form.emergencyContactPhone} onChange={(e) => set({ emergencyContactPhone: e.target.value })} />
              </div>
            </div>
          </div>

          <div className="space-y-3">
            <SectionTitle>Role &amp; joining</SectionTitle>
            <div className="grid gap-3 sm:grid-cols-2">
              <div className="space-y-1.5">
                <Label htmlFor="pb-dept">Department ID</Label>
                <Input id="pb-dept" value={form.departmentId} onChange={(e) => set({ departmentId: e.target.value })} placeholder="Optional" />
              </div>
              <div className="space-y-1.5">
                <Label htmlFor="pb-desig">Designation ID</Label>
                <Input id="pb-desig" value={form.designationId} onChange={(e) => set({ designationId: e.target.value })} placeholder="Optional" />
              </div>
              <div className="space-y-1.5">
                <Label htmlFor="pb-manager">Manager ID</Label>
                <Input id="pb-manager" value={form.managerId} onChange={(e) => set({ managerId: e.target.value })} placeholder="Optional" />
              </div>
              <div className="space-y-1.5">
                <Label htmlFor="pb-location">Location ID</Label>
                <Input id="pb-location" value={form.locationId} onChange={(e) => set({ locationId: e.target.value })} placeholder="Optional" />
              </div>
              <div className="space-y-1.5">
                <Label htmlFor="pb-emptype">Employment type</Label>
                <Select value={form.employmentType} onValueChange={(v) => set({ employmentType: v })}>
                  <SelectTrigger id="pb-emptype" className="w-full">
                    <SelectValue placeholder="Pick a type" />
                  </SelectTrigger>
                  <SelectContent>
                    {EMPLOYMENT_TYPE_OPTIONS.map((o) => (
                      <SelectItem key={o.value} value={o.value}>
                        {o.label}
                      </SelectItem>
                    ))}
                  </SelectContent>
                </Select>
              </div>
              <div className="space-y-1.5">
                <Label htmlFor="pb-joining">Joining date</Label>
                <Input id="pb-joining" type="date" value={form.joiningDate} onChange={(e) => set({ joiningDate: e.target.value })} />
              </div>
              <div className="space-y-1.5">
                <Label htmlFor="pb-salary">Monthly salary</Label>
                <Input id="pb-salary" type="number" min="0" step="any" className="tabular-nums" value={form.salaryMonthly} onChange={(e) => set({ salaryMonthly: e.target.value })} />
              </div>
              <div className="space-y-1.5">
                <Label htmlFor="pb-bgv">BGV status</Label>
                <Select value={form.bgvStatus} onValueChange={(v) => set({ bgvStatus: v })}>
                  <SelectTrigger id="pb-bgv" className="w-full">
                    <SelectValue placeholder="Pick a status" />
                  </SelectTrigger>
                  <SelectContent>
                    {BGV_STATUS_OPTIONS.map((o) => (
                      <SelectItem key={o.value} value={o.value}>
                        {o.label}
                      </SelectItem>
                    ))}
                  </SelectContent>
                </Select>
              </div>
            </div>
          </div>

          <div className="space-y-3">
            <SectionTitle>Bank &amp; tax identifiers</SectionTitle>
            <div className="grid gap-3 sm:grid-cols-2">
              <div className="space-y-1.5">
                <Label htmlFor="pb-bank">Bank name</Label>
                <Input id="pb-bank" value={form.bankName} onChange={(e) => set({ bankName: e.target.value })} />
              </div>
              <div className="space-y-1.5">
                <Label htmlFor="pb-acc">Bank account number</Label>
                <Input
                  id="pb-acc"
                  value={form.bankAccountNumber}
                  onChange={(e) => set({ bankAccountNumber: e.target.value })}
                  placeholder={record?.bankAccountLast4 ? `On file ${maskLast4(record.bankAccountLast4)} — enter to replace` : "Full account number"}
                />
              </div>
              <div className="space-y-1.5">
                <Label htmlFor="pb-ifsc">IFSC code</Label>
                <Input id="pb-ifsc" value={form.ifscCode} onChange={(e) => set({ ifscCode: e.target.value })} />
              </div>
              <div className="space-y-1.5">
                <Label htmlFor="pb-pan">PAN</Label>
                <Input
                  id="pb-pan"
                  value={form.pan}
                  onChange={(e) => set({ pan: e.target.value })}
                  placeholder={record?.panLast4 ? `On file ${maskLast4(record.panLast4)} — enter to replace` : "Full PAN"}
                />
              </div>
              <div className="space-y-1.5">
                <Label htmlFor="pb-uan">UAN</Label>
                <Input id="pb-uan" value={form.uan} onChange={(e) => set({ uan: e.target.value })} placeholder="Enter only to set/replace" />
              </div>
              <div className="space-y-1.5">
                <Label htmlFor="pb-esi">ESI number</Label>
                <Input id="pb-esi" value={form.esiNumber} onChange={(e) => set({ esiNumber: e.target.value })} placeholder="Enter only to set/replace" />
              </div>
              <div className="space-y-1.5 sm:col-span-2">
                <Label htmlFor="pb-pf">PF number</Label>
                <Input id="pb-pf" value={form.pfNumber} onChange={(e) => set({ pfNumber: e.target.value })} placeholder="Enter only to set/replace" />
              </div>
            </div>
          </div>

          {openReviews.length > 0 && (
            <div className="space-y-3 rounded-md border px-3 py-3">
              <SectionTitle>Corrected fields (resubmission)</SectionTitle>
              <p className="text-xs text-muted-foreground">
                Tick the fields HR flagged that the candidate has now corrected, and add their response note — it is
                stored on each matching open review.
              </p>
              <div className="flex flex-wrap gap-2">
                {openReviews.map((r) => (
                  <label
                    key={r.id}
                    className="flex min-h-11 cursor-pointer items-center gap-2 rounded-md border px-2.5 py-1.5 text-sm has-[:checked]:border-primary has-[:checked]:bg-primary/5 has-[:focus-visible]:ring-2 has-[:focus-visible]:ring-ring"
                  >
                    <input
                      type="checkbox"
                      className="h-4 w-4 accent-primary"
                      checked={form.updatedFields.includes(r.fieldName)}
                      onChange={() => toggleField(r.fieldName)}
                    />
                    {flagableFieldLabel(r.fieldName)}
                  </label>
                ))}
              </div>
              <div className="space-y-1.5">
                <Label htmlFor="pb-candresp">Candidate response</Label>
                <Textarea
                  id="pb-candresp"
                  rows={2}
                  maxLength={1000}
                  value={form.candidateResponse}
                  onChange={(e) => set({ candidateResponse: e.target.value })}
                  placeholder="What the candidate said about the correction…"
                />
              </div>
            </div>
          )}

          <div className="space-y-1.5">
            <Label htmlFor="pb-token">Invite token (optional)</Label>
            <Input
              id="pb-token"
              value={form.inviteToken}
              onChange={(e) => set({ inviteToken: e.target.value })}
              placeholder="Only needed to prove possession of the invite link"
            />
            <p className="text-xs text-muted-foreground">
              When supplied it must match this record&apos;s invite token (403 otherwise). Leave blank for a plain
              HR-recorded submission.
            </p>
          </div>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)}>
            Cancel
          </Button>
          <MutButton loading={loading} onClick={() => onSubmit(form)}>
            Save submission
          </MutButton>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
