"use client";

// Organization — team create/edit dialog.
// Extracted verbatim from `OrganizationPage.tsx` (behavior-preserving split).

import { useState } from "react";
import { toast } from "sonner";
import { Input } from "@/components/ui/input";
import {
  Select, SelectContent, SelectItem, SelectTrigger, SelectValue,
} from "@/components/ui/select";
import { Textarea } from "@/components/ui/textarea";
import { Field } from "@/components/shared/Field";
import { FormDialog } from "@/components/shared/FormDialog";
import type { DepartmentDTO, EmployeeOptionDTO, TeamDTO } from "@/modules/employees/types";
import { NONE } from "./organization-types";
import { useOrgMutation } from "./organization-bits";


export function TeamDialog({
  open, onOpenChange, initial, departments, employeeOptions, showEmployeePicker,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  initial: TeamDTO | null;
  departments: DepartmentDTO[];
  employeeOptions: EmployeeOptionDTO[];
  showEmployeePicker: boolean;
}) {
  const [name, setName] = useState("");
  const [description, setDescription] = useState("");
  const [departmentId, setDepartmentId] = useState(NONE);
  const [leadEmployeeId, setLeadEmployeeId] = useState(NONE);
  const [syncKey, setSyncKey] = useState("");

  const nextKey = `${open}-${initial?.id ?? "new"}`;
  if (nextKey !== syncKey) {
    setSyncKey(nextKey);
    if (open) {
      setName(initial?.name ?? "");
      setDescription(initial?.description ?? "");
      setDepartmentId(initial?.departmentId ?? NONE);
      setLeadEmployeeId(initial?.leadEmployeeId ?? NONE);
    }
  }

  const mutation = useOrgMutation("teams", initial, () => onOpenChange(false));

  function submit() {
    if (!name.trim()) {
      toast.error("Team name is required.");
      return;
    }
    mutation.mutate({
      name: name.trim(),
      description: description.trim() || null,
      departmentId: departmentId === NONE ? null : departmentId,
      leadEmployeeId: leadEmployeeId === NONE ? null : leadEmployeeId,
    });
  }

  return (
    <FormDialog
      open={open}
      onOpenChange={onOpenChange}
      submitting={mutation.isPending}
      onSubmit={submit}
      title={initial ? `Edit ${initial.name}` : "Add team"}
      description="Teams group employees within a department under a lead."
      submitLabel={initial ? "Save changes" : "Create team"}
      className="rounded-lg"
    >
        <div className="grid gap-3 sm:grid-cols-2">
          <Field label="Name" required controlId="team-name">
            <Input id="team-name" aria-required value={name} onChange={(e) => setName(e.target.value)} placeholder="e.g. Platform Team" />
          </Field>
          <Field label="Department" labelMode="labelledBy" labelId="team-department-label">
            {(ids) => (
              <Select value={departmentId} onValueChange={setDepartmentId}>
                <SelectTrigger id="team-department" aria-labelledby={ids.labelId} className="w-full"><SelectValue placeholder="Select a department" /></SelectTrigger>
                <SelectContent>
                  <SelectItem value={NONE}>No department</SelectItem>
                  {departments.map((d) => (
                    <SelectItem key={d.id} value={d.id}>{d.name}</SelectItem>
                  ))}
                </SelectContent>
              </Select>
            )}
          </Field>
          {showEmployeePicker && (
            <Field label="Team lead" className="sm:col-span-2" labelMode="labelledBy" labelId="team-lead-label">
              {(ids) => (
                <Select value={leadEmployeeId} onValueChange={setLeadEmployeeId}>
                  <SelectTrigger id="team-lead" aria-labelledby={ids.labelId} className="w-full"><SelectValue placeholder="Select an employee" /></SelectTrigger>
                  <SelectContent>
                    <SelectItem value={NONE}>No lead appointed</SelectItem>
                    {employeeOptions.map((e) => (
                      <SelectItem key={e.id} value={e.id}>{e.name} · {e.employeeCode}</SelectItem>
                    ))}
                  </SelectContent>
                </Select>
              )}
            </Field>
          )}
          <Field label="Description" className="sm:col-span-2" controlId="team-description">
            <Textarea id="team-description" className="min-h-16" value={description} onChange={(e) => setDescription(e.target.value)} placeholder="What is this team responsible for?" />
          </Field>
        </div>
    </FormDialog>
  );
}
