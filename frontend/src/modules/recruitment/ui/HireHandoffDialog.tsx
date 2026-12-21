"use client";

// Recruitment hire handoff. Reaching HIRED used to jump straight to an
// employee row ("Also create employee record"), skipping the offer and the
// preboarding record the lifecycle module already models. This dialog makes
// the handoff explicit:
//   - preboarding (default): creates the lifecycle preboarding record and
//     carries the job opening's placement (department, employment type) plus
//     the department head as manager, so the candidate does not re-enter what
//     HR already knows; converting the record later seeds the onboarding
//     checklist from active templates.
//   - direct employee: the legacy CandidateHirePort path, kept for tenants
//     that do not use preboarding.
// The candidate is moved to HIRED only after the chosen handoff succeeds.

import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Check, Copy, UserCheck } from "lucide-react";
import { Link } from "@/components/layout/router.client";
import { api } from "@/shared/middleware/client-api.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import { useEmployeeOptions } from "@/modules/employees/ui/use-employee-options";
import type { DepartmentDTO } from "@/modules/employees/types";
import type { CandidateDTO, JobOpeningDTO } from "@/modules/recruitment/types";
import { MutButton } from "@/components/shared/MutButton";
import { RestrictedState } from "@/components/shared/RestrictedState";
import { Button } from "@/components/ui/button";
import {
  Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { EMPLOYMENT_TYPES } from "./recruitment-constants";

export interface PreboardingInviteResult {
  record: { id: string; status: string };
  inviteToken: string;
}

/** Name split mirrors the backend hire notice: first token + remainder. */
export function splitCandidateName(name: string): { firstName: string; lastName: string } {
  const trimmed = name.trim();
  const space = trimmed.search(/\s/);
  if (space < 0) return { firstName: trimmed, lastName: "" };
  return { firstName: trimmed.slice(0, space), lastName: trimmed.slice(space).trim() };
}

interface HandoffForm {
  firstName: string;
  lastName: string;
  email: string;
  phone: string;
  departmentId: string;
  managerId: string;
  joiningDate: string;
  employmentType: string;
  salaryMonthly: string;
  expiresInDays: string;
}

function initialForm(candidate: CandidateDTO, job: JobOpeningDTO | null, joiningDate: string): HandoffForm {
  const { firstName, lastName } = splitCandidateName(candidate.name);
  return {
    firstName,
    lastName,
    email: candidate.email,
    phone: candidate.phone ?? "",
    departmentId: job?.departmentId ?? "",
    managerId: "",
    joiningDate,
    employmentType: job?.employmentType ?? "FULL_TIME",
    salaryMonthly: "",
    expiresInDays: "7",
  };
}

export function HireHandoffDialog({
  candidate,
  job,
  joiningDate = "",
  open,
  onOpenChange,
  onDone,
  initialMode = "preboarding",
}: {
  candidate: CandidateDTO;
  job: JobOpeningDTO | null;
  /** Latest offer joining date, prefilled when present. */
  joiningDate?: string;
  open: boolean;
  onOpenChange: (open: boolean) => void;
  onDone?: () => void;
  initialMode?: "preboarding" | "employee";
}) {
  const qc = useQueryClient();
  const permissions = usePermissions();
  const canPreboard = hasPerm(permissions, "lifecycle:manage");
  const canCreateEmployee = hasPerm(permissions, "employees:write");
  const canReadOrg = hasPerm(permissions, "org:read");

  const [mode, setMode] = useState<"preboarding" | "employee">(
    initialMode === "employee" && canCreateEmployee ? "employee" : canPreboard ? "preboarding" : "employee"
  );
  const [form, setForm] = useState<HandoffForm>(() => initialForm(candidate, job, joiningDate));
  const [issued, setIssued] = useState<PreboardingInviteResult | null>(null);
  const [copied, setCopied] = useState(false);

  // Guarded render-phase reset (repo pattern, no set-state-in-effect).
  const seedKey = open ? `${candidate.id}:${job?.id ?? ""}:${joiningDate}` : null;
  const [seeded, setSeeded] = useState<string | null>(null);
  if (seedKey !== seeded) {
    setSeeded(seedKey);
    if (seedKey !== null) {
      setForm(initialForm(candidate, job, joiningDate));
      setIssued(null);
      setCopied(false);
      setMode(initialMode === "employee" && canCreateEmployee ? "employee" : canPreboard ? "preboarding" : "employee");
    }
  }

  const orgQ = useQuery({
    queryKey: ["departments"],
    queryFn: () => api.get<{ departments: DepartmentDTO[] }>("/api/v1/tenant/organization"),
    enabled: open && canPreboard && canReadOrg,
  });
  const departments = orgQ.data?.departments ?? [];
  const employeesQ = useEmployeeOptions({ enabled: open && canPreboard && mode === "preboarding" });

  // Manager prefill from the department head once the org list arrives.
  const managerSeedKey = open && departments.length > 0 ? seedKey : null;
  const [managerSeeded, setManagerSeeded] = useState<string | null>(null);
  if (managerSeedKey !== null && managerSeedKey !== managerSeeded) {
    setManagerSeeded(managerSeedKey);
    const department = departments.find((d) => d.id === form.departmentId);
    if (department?.headEmployeeId) {
      setForm((f) => ({ ...f, managerId: department.headEmployeeId ?? "" }));
    }
  }

  const invalidate = async () => {
    await qc.invalidateQueries({ queryKey: ["recruitment-candidates"] });
    await qc.invalidateQueries({ queryKey: ["recruitment-jobs"] });
    await qc.invalidateQueries({ queryKey: ["recruitment-analytics"] });
    await qc.invalidateQueries({ queryKey: ["lifecycle", "preboarding"] });
  };

  const preboard = useMutation({
    mutationFn: async () => {
      const result = await api.post<PreboardingInviteResult>(
        "/api/v1/tenant/lifecycle/preboarding/invite",
        {
          candidateRef: candidate.id,
          firstName: form.firstName.trim(),
          lastName: form.lastName.trim() || null,
          email: form.email.trim() || null,
          phone: form.phone.trim() || null,
          expiresInDays: Number(form.expiresInDays) || 7,
          departmentId: form.departmentId || null,
          managerId: form.managerId || null,
          employmentType: form.employmentType,
          joiningDate: form.joiningDate || null,
          salaryMonthly: form.salaryMonthly ? Number(form.salaryMonthly) : null,
        }
      );
      // Move the candidate only after the preboarding record exists.
      await api.patch(`/api/v1/tenant/recruitment/candidates/${candidate.id}`, { stage: "HIRED" });
      return result;
    },
    onSuccess: async (result) => {
      setIssued(result);
      toast.success(`Preboarding started for ${candidate.name}.`);
      await invalidate();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const hireDirect = useMutation({
    mutationFn: () =>
      api.patch<{ candidate: CandidateDTO; employeeId?: string }>(
        `/api/v1/tenant/recruitment/candidates/${candidate.id}`,
        { stage: "HIRED", createEmployee: true }
      ),
    onSuccess: async () => {
      toast.success(`Employee record created for ${candidate.name}.`);
      await invalidate();
      onOpenChange(false);
      onDone?.();
    },
    onError: (err: Error) => toast.error(err.message),
  });

  const inviteLink = issued
    ? `/preboarding/${issued.record.id}#t=${issued.inviteToken}`
    : "";

  const copyInvite = async () => {
    try {
      await navigator.clipboard.writeText(`${window.location.origin}${inviteLink}`);
      setCopied(true);
      toast.success("Invite link copied.");
    } catch {
      toast.error("Could not copy the invite link.");
    }
  };

  const noHandoffPermission = !canPreboard && !canCreateEmployee;
  const busy = preboard.isPending || hireDirect.isPending;

  return (
    <Dialog open={open} onOpenChange={(next) => !busy && onOpenChange(next)}>
      <DialogContent className="max-h-[85vh] overflow-y-auto sm:max-w-lg">
        <DialogHeader>
          <DialogTitle className="flex items-center gap-2">
            <UserCheck className="h-4 w-4" /> Hire {candidate.name}
          </DialogTitle>
          <DialogDescription>
            {candidate.jobTitle} · choose how this candidate becomes a joiner.
          </DialogDescription>
        </DialogHeader>

        {issued ? (
          <div className="space-y-3">
            <p className="rounded-md border border-success/25 bg-success-subtle p-3 text-sm">
              Preboarding record created and the candidate is now HIRED. Share the one-time invite with the
              candidate; the raw token is shown only once.
            </p>
            <div className="space-y-1.5">
              <Label htmlFor="handoff-invite-link" className="text-xs text-muted-foreground">Invite link</Label>
              <div className="flex gap-2">
                <Input id="handoff-invite-link" readOnly value={inviteLink} className="font-mono text-xs" />
                <Button variant="outline" size="icon" onClick={() => void copyInvite()} aria-label="Copy invite link">
                  {copied ? <Check className="h-4 w-4" /> : <Copy className="h-4 w-4" />}
                </Button>
              </div>
              <p className="text-xs text-muted-foreground">
                Expires in {form.expiresInDays} day(s). After the candidate submits, verify the record under{" "}
                <Link
                  to="/app/lifecycle?tab=preboarding"
                  className="font-medium text-primary-strong underline underline-offset-2"
                >
                  Onboarding &amp; Exit → Preboarding
                </Link>
                ; converting it seeds the onboarding checklist from active templates.
              </p>
            </div>
            <DialogFooter>
              <Button onClick={() => { onOpenChange(false); onDone?.(); }}>Done</Button>
            </DialogFooter>
          </div>
        ) : noHandoffPermission ? (
          <RestrictedState what="hire this candidate — you need lifecycle-manage (preboarding) or employees-write (direct employee)" />
        ) : (
          <>
            <div className="flex gap-2 text-sm">
              {canPreboard && (
                <label className={`flex-1 cursor-pointer rounded-md border p-2.5 ${mode === "preboarding" ? "border-primary bg-primary/5" : ""}`}>
                  <input
                    type="radio"
                    name="handoff-mode"
                    className="mr-2 accent-primary"
                    checked={mode === "preboarding"}
                    onChange={() => setMode("preboarding")}
                  />
                  <span className="font-medium">Start preboarding</span>
                  <span className="mt-0.5 block text-xs text-muted-foreground">
                    Creates a preboarding record; the employee is created after verification.
                  </span>
                </label>
              )}
              {canCreateEmployee && (
                <label className={`flex-1 cursor-pointer rounded-md border p-2.5 ${mode === "employee" ? "border-primary bg-primary/5" : ""}`}>
                  <input
                    type="radio"
                    name="handoff-mode"
                    className="mr-2 accent-primary"
                    checked={mode === "employee"}
                    onChange={() => setMode("employee")}
                  />
                  <span className="font-medium">Create employee directly</span>
                  <span className="mt-0.5 block text-xs text-muted-foreground">
                    Legacy path: adds the employee now with the next employee code.
                  </span>
                </label>
              )}
            </div>

            {mode === "preboarding" && (
              <div className="grid gap-3 sm:grid-cols-2">
                <div className="space-y-1.5">
                  <Label htmlFor="handoff-first" className="text-xs text-muted-foreground">First name</Label>
                  <Input id="handoff-first" value={form.firstName} onChange={(e) => setForm({ ...form, firstName: e.target.value })} />
                </div>
                <div className="space-y-1.5">
                  <Label htmlFor="handoff-last" className="text-xs text-muted-foreground">Last name</Label>
                  <Input id="handoff-last" value={form.lastName} onChange={(e) => setForm({ ...form, lastName: e.target.value })} />
                </div>
                <div className="space-y-1.5">
                  <Label htmlFor="handoff-email" className="text-xs text-muted-foreground">Email</Label>
                  <Input id="handoff-email" type="email" value={form.email} onChange={(e) => setForm({ ...form, email: e.target.value })} />
                </div>
                <div className="space-y-1.5">
                  <Label htmlFor="handoff-phone" className="text-xs text-muted-foreground">Phone</Label>
                  <Input id="handoff-phone" value={form.phone} onChange={(e) => setForm({ ...form, phone: e.target.value })} />
                </div>
                <div className="space-y-1.5">
                  <Label id="handoff-dept-label" className="text-xs text-muted-foreground">Department</Label>
                  <Select
                    value={form.departmentId || "NONE"}
                    onValueChange={(value) => setForm({ ...form, departmentId: value === "NONE" ? "" : value })}
                  >
                    <SelectTrigger aria-labelledby="handoff-dept-label" className="w-full">
                      <SelectValue placeholder={canReadOrg ? "Prefilled from the opening" : "Requires org:read"} />
                    </SelectTrigger>
                    <SelectContent>
                      <SelectItem value="NONE">No department</SelectItem>
                      {departments.map((d) => (
                        <SelectItem key={d.id} value={d.id}>{d.name}</SelectItem>
                      ))}
                    </SelectContent>
                  </Select>
                  {job?.departmentName && <p className="text-xs text-muted-foreground">Opening: {job.departmentName}</p>}
                </div>
                <div className="space-y-1.5">
                  <Label id="handoff-manager-label" className="text-xs text-muted-foreground">Manager</Label>
                  <Select
                    value={form.managerId || "NONE"}
                    onValueChange={(value) => setForm({ ...form, managerId: value === "NONE" ? "" : value })}
                  >
                    <SelectTrigger aria-labelledby="handoff-manager-label" className="w-full">
                      <SelectValue placeholder="Department head by default" />
                    </SelectTrigger>
                    <SelectContent>
                      <SelectItem value="NONE">No manager</SelectItem>
                      {(employeesQ.data ?? []).map((e) => (
                        <SelectItem key={e.id} value={e.id}>{e.name || e.employeeCode || e.id}</SelectItem>
                      ))}
                    </SelectContent>
                  </Select>
                </div>
                <div className="space-y-1.5">
                  <Label htmlFor="handoff-joining" className="text-xs text-muted-foreground">Joining date</Label>
                  <Input id="handoff-joining" type="date" value={form.joiningDate} onChange={(e) => setForm({ ...form, joiningDate: e.target.value })} />
                </div>
                <div className="space-y-1.5">
                  <Label id="handoff-type-label" className="text-xs text-muted-foreground">Employment type</Label>
                  <Select value={form.employmentType} onValueChange={(value) => setForm({ ...form, employmentType: value })}>
                    <SelectTrigger aria-labelledby="handoff-type-label" className="w-full"><SelectValue /></SelectTrigger>
                    <SelectContent>
                      {EMPLOYMENT_TYPES.map((type) => (
                        <SelectItem key={type} value={type}>{type.replace(/_/g, " ")}</SelectItem>
                      ))}
                    </SelectContent>
                  </Select>
                </div>
                <div className="space-y-1.5">
                  <Label htmlFor="handoff-salary" className="text-xs text-muted-foreground">Monthly salary (optional)</Label>
                  <Input id="handoff-salary" type="number" min={0} step="any" className="tabular-nums" value={form.salaryMonthly} onChange={(e) => setForm({ ...form, salaryMonthly: e.target.value })} />
                </div>
                <div className="space-y-1.5">
                  <Label htmlFor="handoff-expiry" className="text-xs text-muted-foreground">Invite valid (days)</Label>
                  <Input id="handoff-expiry" type="number" min={1} max={30} value={form.expiresInDays} onChange={(e) => setForm({ ...form, expiresInDays: e.target.value })} />
                </div>
              </div>
            )}

            {mode === "employee" && (
              <p className="rounded-md border p-3 text-sm text-muted-foreground">
                Creates the employee record immediately using the candidate&apos;s name, email and phone, and moves
                the candidate to HIRED. Department and manager are chosen later on the employee profile.
              </p>
            )}

            <DialogFooter>
              <Button variant="outline" onClick={() => onOpenChange(false)} disabled={busy}>Cancel</Button>
              {mode === "preboarding" ? (
                <MutButton
                  loading={preboard.isPending}
                  disabled={!form.firstName.trim()}
                  onClick={() => preboard.mutate()}
                >
                  Start preboarding
                </MutButton>
              ) : (
                <MutButton
                  loading={hireDirect.isPending}
                  onClick={() => hireDirect.mutate()}
                >
                  Hire as employee
                </MutButton>
              )}
            </DialogFooter>
          </>
        )}
      </DialogContent>
    </Dialog>
  );
}
