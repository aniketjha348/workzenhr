"use client";

// Employee profile sections (V15) — create/edit dialogs for education,
// experience, skills, certifications and dependants. Follows the existing
// FormDialog + render-phase seed pattern (see organization dialogs).
// Payload notes (backend patch semantics): null = no change, "" clears an
// optional text field; empty dates are sent as null (an empty string would
// fail the backend's real-date check), so a cleared date keeps its old
// value server-side.
import { useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select, SelectContent, SelectItem, SelectTrigger, SelectValue,
} from "@/components/ui/select";
import { Switch } from "@/components/ui/switch";
import { Textarea } from "@/components/ui/textarea";
import { Field } from "@/components/shared/Field";
import { FormDialog } from "@/components/shared/FormDialog";
import { api } from "@/shared/middleware/client-api.client";
import { NONE } from "./employee-form-utils";
import {
  SKILL_PROFICIENCIES,
  profileSectionKey,
  profileSectionUrl,
  type CertificationDTO,
  type DependantDTO,
  type EducationDTO,
  type ExperienceDTO,
  type ProfileSectionSegment,
  type SkillDTO,
} from "./employee-profile-types";

/** True only for real calendar dates in YYYY-MM-DD form (mirrors backend). */
export function isRealDateString(value: string): boolean {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(value)) return false;
  const [y, m, d] = value.split("-").map(Number);
  const date = new Date(Date.UTC(y, m - 1, d));
  return (
    date.getUTCFullYear() === y &&
    date.getUTCMonth() === m - 1 &&
    date.getUTCDate() === d
  );
}

function dateError(value: string, label: string): string | null {
  return value && !isRealDateString(value)
    ? `${label} must be a real calendar date (YYYY-MM-DD).`
    : null;
}

function rangeError(start: string, end: string, startLabel: string, endLabel: string): string | null {
  if (start && end && end < start) return `${endLabel} must not be before ${startLabel.toLowerCase()}.`;
  return null;
}

function useProfileMutation(
  employeeId: string,
  segment: ProfileSectionSegment,
  existingId: string | undefined,
  savedMessage: string,
  createdMessage: string,
  close: () => void,
) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (payload: Record<string, unknown>) =>
      existingId
        ? api.patch(`${profileSectionUrl(employeeId, segment)}/${existingId}`, payload)
        : api.post(profileSectionUrl(employeeId, segment), payload),
    onSuccess: () => {
      toast.success(existingId ? savedMessage : createdMessage);
      void qc.invalidateQueries({ queryKey: profileSectionKey(employeeId, segment) });
      close();
    },
    onError: (err: Error) => toast.error(err.message),
  });
}

const dialogClassName = "rounded-lg";

export function EducationDialog({
  employeeId, open, onOpenChange, initial,
}: {
  employeeId: string;
  open: boolean;
  onOpenChange: (open: boolean) => void;
  initial: EducationDTO | null;
}) {
  const [institution, setInstitution] = useState("");
  const [degree, setDegree] = useState("");
  const [fieldOfStudy, setFieldOfStudy] = useState("");
  const [startDate, setStartDate] = useState("");
  const [endDate, setEndDate] = useState("");
  const [syncKey, setSyncKey] = useState("");

  const nextKey = `${open}-${initial?.id ?? "new"}`;
  if (nextKey !== syncKey) {
    setSyncKey(nextKey);
    if (open) {
      setInstitution(initial?.institution ?? "");
      setDegree(initial?.degree ?? "");
      setFieldOfStudy(initial?.fieldOfStudy ?? "");
      setStartDate(initial?.startDate ?? "");
      setEndDate(initial?.endDate ?? "");
    }
  }

  const mutation = useProfileMutation(employeeId, "education", initial?.id, "Education updated", "Education added", () => onOpenChange(false));

  function submit() {
    if (!institution.trim()) return toast.error("Institution is required.");
    if (!degree.trim()) return toast.error("Degree is required.");
    const startErr = dateError(startDate, "Start date");
    if (startErr) return toast.error(startErr);
    const endErr = dateError(endDate, "End date");
    if (endErr) return toast.error(endErr);
    const rangeErr = rangeError(startDate, endDate, "Start date", "End date");
    if (rangeErr) return toast.error(rangeErr);
    mutation.mutate({
      institution: institution.trim(),
      degree: degree.trim(),
      fieldOfStudy: fieldOfStudy.trim(),
      startDate: startDate || null,
      endDate: endDate || null,
    });
  }

  return (
    <FormDialog
      open={open}
      onOpenChange={onOpenChange}
      submitting={mutation.isPending}
      onSubmit={() => { submit(); }}
      title={initial ? "Edit education" : "Add education"}
      description="Schools, universities and qualifications for this employee."
      submitLabel={initial ? "Save changes" : "Add education"}
      className={dialogClassName}
    >
      <div className="grid gap-3 sm:grid-cols-2">
        <Field label="Institution" required controlId="edu-institution">
          <Input id="edu-institution" aria-required maxLength={120} value={institution} onChange={(e) => setInstitution(e.target.value)} placeholder="e.g. IIT Bombay" />
        </Field>
        <Field label="Degree" required controlId="edu-degree">
          <Input id="edu-degree" aria-required maxLength={120} value={degree} onChange={(e) => setDegree(e.target.value)} placeholder="e.g. B.Tech" />
        </Field>
        <Field label="Field of study" className="sm:col-span-2" controlId="edu-field">
          <Input id="edu-field" maxLength={120} value={fieldOfStudy} onChange={(e) => setFieldOfStudy(e.target.value)} placeholder="e.g. Computer Science" />
        </Field>
        <Field label="Start date" controlId="edu-start">
          <Input id="edu-start" type="date" value={startDate} onChange={(e) => setStartDate(e.target.value)} />
        </Field>
        <Field label="End date" controlId="edu-end">
          <Input id="edu-end" type="date" value={endDate} onChange={(e) => setEndDate(e.target.value)} />
        </Field>
      </div>
    </FormDialog>
  );
}

export function ExperienceDialog({
  employeeId, open, onOpenChange, initial,
}: {
  employeeId: string;
  open: boolean;
  onOpenChange: (open: boolean) => void;
  initial: ExperienceDTO | null;
}) {
  const [employer, setEmployer] = useState("");
  const [jobTitle, setJobTitle] = useState("");
  const [startDate, setStartDate] = useState("");
  const [endDate, setEndDate] = useState("");
  const [description, setDescription] = useState("");
  const [syncKey, setSyncKey] = useState("");

  const nextKey = `${open}-${initial?.id ?? "new"}`;
  if (nextKey !== syncKey) {
    setSyncKey(nextKey);
    if (open) {
      setEmployer(initial?.employer ?? "");
      setJobTitle(initial?.jobTitle ?? "");
      setStartDate(initial?.startDate ?? "");
      setEndDate(initial?.endDate ?? "");
      setDescription(initial?.description ?? "");
    }
  }

  const mutation = useProfileMutation(employeeId, "experience", initial?.id, "Experience updated", "Experience added", () => onOpenChange(false));

  function submit() {
    if (!employer.trim()) return toast.error("Employer is required.");
    if (!jobTitle.trim()) return toast.error("Job title is required.");
    const startErr = dateError(startDate, "Start date");
    if (startErr) return toast.error(startErr);
    const endErr = dateError(endDate, "End date");
    if (endErr) return toast.error(endErr);
    const rangeErr = rangeError(startDate, endDate, "Start date", "End date");
    if (rangeErr) return toast.error(rangeErr);
    mutation.mutate({
      employer: employer.trim(),
      jobTitle: jobTitle.trim(),
      startDate: startDate || null,
      endDate: endDate || null,
      description: description.trim(),
    });
  }

  return (
    <FormDialog
      open={open}
      onOpenChange={onOpenChange}
      submitting={mutation.isPending}
      onSubmit={() => { submit(); }}
      title={initial ? "Edit experience" : "Add experience"}
      description="Previous employers and roles. Leave the end date empty for the current role."
      submitLabel={initial ? "Save changes" : "Add experience"}
      className={dialogClassName}
    >
      <div className="grid gap-3 sm:grid-cols-2">
        <Field label="Employer" required controlId="exp-employer">
          <Input id="exp-employer" aria-required maxLength={120} value={employer} onChange={(e) => setEmployer(e.target.value)} placeholder="e.g. Acme Ltd" />
        </Field>
        <Field label="Job title" required controlId="exp-title">
          <Input id="exp-title" aria-required maxLength={120} value={jobTitle} onChange={(e) => setJobTitle(e.target.value)} placeholder="e.g. Software Engineer" />
        </Field>
        <Field label="Start date" controlId="exp-start">
          <Input id="exp-start" type="date" value={startDate} onChange={(e) => setStartDate(e.target.value)} />
        </Field>
        <Field label="End date" hint="Leave empty for the current role" controlId="exp-end">
          <Input id="exp-end" type="date" value={endDate} onChange={(e) => setEndDate(e.target.value)} />
        </Field>
        <Field label="Description" className="sm:col-span-2" controlId="exp-description">
          <Textarea id="exp-description" className="min-h-16" maxLength={400} value={description} onChange={(e) => setDescription(e.target.value)} placeholder="What did this role involve?" />
        </Field>
      </div>
    </FormDialog>
  );
}

export function SkillDialog({
  employeeId, open, onOpenChange, initial,
}: {
  employeeId: string;
  open: boolean;
  onOpenChange: (open: boolean) => void;
  initial: SkillDTO | null;
}) {
  const [skillName, setSkillName] = useState("");
  const [proficiency, setProficiency] = useState(NONE);
  const [syncKey, setSyncKey] = useState("");

  const nextKey = `${open}-${initial?.id ?? "new"}`;
  if (nextKey !== syncKey) {
    setSyncKey(nextKey);
    if (open) {
      setSkillName(initial?.skillName ?? "");
      setProficiency(initial?.proficiency ?? NONE);
    }
  }

  const mutation = useProfileMutation(employeeId, "skills", initial?.id, "Skill updated", "Skill added", () => onOpenChange(false));

  function submit() {
    if (!skillName.trim()) return toast.error("Skill name is required.");
    // On edit "" clears the proficiency server-side; on create send null.
    const proficiencyPayload = proficiency === NONE ? (initial ? "" : null) : proficiency;
    mutation.mutate({ skillName: skillName.trim(), proficiency: proficiencyPayload });
  }

  return (
    <FormDialog
      open={open}
      onOpenChange={onOpenChange}
      submitting={mutation.isPending}
      onSubmit={() => { submit(); }}
      title={initial ? "Edit skill" : "Add skill"}
      description="Skills and certifications of expertise for this employee."
      submitLabel={initial ? "Save changes" : "Add skill"}
      className={dialogClassName}
    >
      <div className="grid gap-3 sm:grid-cols-2">
        <Field label="Skill name" required controlId="skill-name">
          <Input id="skill-name" aria-required maxLength={80} value={skillName} onChange={(e) => setSkillName(e.target.value)} placeholder="e.g. React" />
        </Field>
        <Field label="Proficiency" labelMode="labelledBy" labelId="skill-proficiency-label">
          {(ids) => (
            <Select value={proficiency} onValueChange={setProficiency}>
              <SelectTrigger id="skill-proficiency" aria-labelledby={ids.labelId} className="w-full"><SelectValue placeholder="Select proficiency" /></SelectTrigger>
              <SelectContent>
                <SelectItem value={NONE}>Not specified</SelectItem>
                {SKILL_PROFICIENCIES.map((p) => (
                  <SelectItem key={p} value={p}>{p.charAt(0) + p.slice(1).toLowerCase()}</SelectItem>
                ))}
              </SelectContent>
            </Select>
          )}
        </Field>
      </div>
    </FormDialog>
  );
}

export function CertificationDialog({
  employeeId, open, onOpenChange, initial,
}: {
  employeeId: string;
  open: boolean;
  onOpenChange: (open: boolean) => void;
  initial: CertificationDTO | null;
}) {
  const [name, setName] = useState("");
  const [issuer, setIssuer] = useState("");
  const [issuedDate, setIssuedDate] = useState("");
  const [expiryDate, setExpiryDate] = useState("");
  const [syncKey, setSyncKey] = useState("");

  const nextKey = `${open}-${initial?.id ?? "new"}`;
  if (nextKey !== syncKey) {
    setSyncKey(nextKey);
    if (open) {
      setName(initial?.name ?? "");
      setIssuer(initial?.issuer ?? "");
      setIssuedDate(initial?.issuedDate ?? "");
      setExpiryDate(initial?.expiryDate ?? "");
    }
  }

  const mutation = useProfileMutation(employeeId, "certifications", initial?.id, "Certification updated", "Certification added", () => onOpenChange(false));

  function submit() {
    if (!name.trim()) return toast.error("Certification name is required.");
    const issuedErr = dateError(issuedDate, "Issued date");
    if (issuedErr) return toast.error(issuedErr);
    const expiryErr = dateError(expiryDate, "Expiry date");
    if (expiryErr) return toast.error(expiryErr);
    const rangeErr = rangeError(issuedDate, expiryDate, "Issued date", "Expiry date");
    if (rangeErr) return toast.error(rangeErr);
    mutation.mutate({
      name: name.trim(),
      issuer: issuer.trim(),
      issuedDate: issuedDate || null,
      expiryDate: expiryDate || null,
    });
  }

  return (
    <FormDialog
      open={open}
      onOpenChange={onOpenChange}
      submitting={mutation.isPending}
      onSubmit={() => { submit(); }}
      title={initial ? "Edit certification" : "Add certification"}
      description="Professional certifications held by this employee."
      submitLabel={initial ? "Save changes" : "Add certification"}
      className={dialogClassName}
    >
      <div className="grid gap-3 sm:grid-cols-2">
        <Field label="Certification name" required className="sm:col-span-2" controlId="cert-name">
          <Input id="cert-name" aria-required maxLength={120} value={name} onChange={(e) => setName(e.target.value)} placeholder="e.g. AWS Solutions Architect" />
        </Field>
        <Field label="Issuer" className="sm:col-span-2" controlId="cert-issuer">
          <Input id="cert-issuer" maxLength={120} value={issuer} onChange={(e) => setIssuer(e.target.value)} placeholder="e.g. Amazon Web Services" />
        </Field>
        <Field label="Issued date" controlId="cert-issued">
          <Input id="cert-issued" type="date" value={issuedDate} onChange={(e) => setIssuedDate(e.target.value)} />
        </Field>
        <Field label="Expiry date" controlId="cert-expiry">
          <Input id="cert-expiry" type="date" value={expiryDate} onChange={(e) => setExpiryDate(e.target.value)} />
        </Field>
      </div>
    </FormDialog>
  );
}

export function DependantDialog({
  employeeId, open, onOpenChange, initial,
}: {
  employeeId: string;
  open: boolean;
  onOpenChange: (open: boolean) => void;
  initial: DependantDTO | null;
}) {
  const [name, setName] = useState("");
  const [relation, setRelation] = useState("");
  const [dateOfBirth, setDateOfBirth] = useState("");
  const [nominee, setNominee] = useState(false);
  const [nomineePct, setNomineePct] = useState("");
  const [syncKey, setSyncKey] = useState("");

  const nextKey = `${open}-${initial?.id ?? "new"}`;
  if (nextKey !== syncKey) {
    setSyncKey(nextKey);
    if (open) {
      setName(initial?.name ?? "");
      setRelation(initial?.relation ?? "");
      setDateOfBirth(initial?.dateOfBirth ?? "");
      setNominee(initial?.nominee ?? false);
      setNomineePct(initial?.nomineePct != null ? String(initial.nomineePct) : "");
    }
  }

  const mutation = useProfileMutation(employeeId, "dependants", initial?.id, "Dependant updated", "Dependant added", () => onOpenChange(false));

  function submit() {
    if (!name.trim()) return toast.error("Dependant name is required.");
    const dobErr = dateError(dateOfBirth, "Date of birth");
    if (dobErr) return toast.error(dobErr);
    let pct: number | null = null;
    if (nomineePct.trim() !== "") {
      pct = Number(nomineePct);
      if (!Number.isInteger(pct) || pct < 0 || pct > 100) {
        return toast.error("Nominee percentage must be a whole number between 0 and 100.");
      }
    }
    mutation.mutate({
      name: name.trim(),
      relation: relation.trim(),
      dateOfBirth: dateOfBirth || null,
      nominee,
      nomineePct: pct,
    });
  }

  return (
    <FormDialog
      open={open}
      onOpenChange={onOpenChange}
      submitting={mutation.isPending}
      onSubmit={() => { submit(); }}
      title={initial ? "Edit dependant" : "Add dependant"}
      description="Family members and benefit nominees for this employee."
      submitLabel={initial ? "Save changes" : "Add dependant"}
      className={dialogClassName}
    >
      <div className="grid gap-3 sm:grid-cols-2">
        <Field label="Name" required controlId="dep-name">
          <Input id="dep-name" aria-required maxLength={120} value={name} onChange={(e) => setName(e.target.value)} placeholder="e.g. Priya Rao" />
        </Field>
        <Field label="Relation" controlId="dep-relation">
          <Input id="dep-relation" maxLength={64} value={relation} onChange={(e) => setRelation(e.target.value)} placeholder="e.g. Spouse" />
        </Field>
        <Field label="Date of birth" controlId="dep-dob">
          <Input id="dep-dob" type="date" value={dateOfBirth} onChange={(e) => setDateOfBirth(e.target.value)} />
        </Field>
        <Field label="Nominee share (%)" hint="0–100, when this dependant is a nominee" controlId="dep-pct">
          <Input
            id="dep-pct" type="number" min={0} max={100} step={1} inputMode="numeric"
            value={nomineePct} onChange={(e) => setNomineePct(e.target.value)} placeholder="e.g. 50"
          />
        </Field>
        <div className="flex items-center justify-between rounded-lg border p-3 sm:col-span-2">
          <div>
            <Label htmlFor="dep-nominee" className="text-sm font-medium">Nominee</Label>
            <p className="text-xs text-muted-foreground">Designate this dependant to receive benefits.</p>
          </div>
          <Switch id="dep-nominee" checked={nominee} onCheckedChange={setNominee} aria-label="Nominee" />
        </div>
      </div>
    </FormDialog>
  );
}
