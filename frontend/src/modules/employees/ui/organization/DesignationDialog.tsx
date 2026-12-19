"use client";

// Organization — designation create/edit dialog.
// Extracted verbatim from `OrganizationPage.tsx` (behavior-preserving split).

import { useState } from "react";
import { Input } from "@/components/ui/input";
import {
  Select, SelectContent, SelectItem, SelectTrigger, SelectValue,
} from "@/components/ui/select";
import { Field } from "@/components/shared/Field";
import { FormDialog } from "@/components/shared/FormDialog";
import type { DepartmentDTO, DesignationDTO, GradeDTO } from "@/modules/employees/types";
import { NONE } from "./organization-types";
import { useOrgMutation } from "./organization-bits";


export function DesignationDialog({
  open, onOpenChange, initial, departments, grades,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  initial: DesignationDTO | null;
  departments: DepartmentDTO[];
  grades: GradeDTO[];
}) {
  const [title, setTitle] = useState("");
  const [level, setLevel] = useState("");
  const [departmentId, setDepartmentId] = useState(NONE);
  const [gradeId, setGradeId] = useState(NONE);
  const [syncKey, setSyncKey] = useState("");
  const [nameError, setNameError] = useState<string | undefined>(undefined);

  const nextKey = `${open}-${initial?.id ?? "new"}`;
  if (nextKey !== syncKey) {
    setSyncKey(nextKey);
    if (open) {
      setNameError(undefined);
      setTitle(initial?.title ?? "");
      setLevel(initial?.level ?? "");
      setDepartmentId(initial?.departmentId ?? NONE);
      setGradeId(initial?.gradeId ?? NONE);
    }
  }

  const mutation = useOrgMutation("designations", initial, () => onOpenChange(false));

  function submit() {
    if (!title.trim()) {
      setNameError("Title is required.");
      document.getElementById("desig-title")?.focus();
      return;
    }
    mutation.mutate({
      title: title.trim(),
      level: level.trim() || null,
      // Backend patch: "" clears the link server-side (null = no change).
      departmentId: departmentId === NONE ? (initial ? "" : null) : departmentId,
      gradeId: gradeId === NONE ? (initial ? "" : null) : gradeId,
    });
  }

  return (
    <FormDialog
      open={open}
      onOpenChange={onOpenChange}
      submitting={mutation.isPending}
      onSubmit={submit}
      title={initial ? `Edit ${initial.title}` : "Add designation"}
      description="Titles and levels used across employee profiles."
      submitLabel={initial ? "Save changes" : "Create designation"}
      className="rounded-lg"
    >
        <div className="grid gap-3 sm:grid-cols-2">
          <Field label="Title" required error={nameError} controlId="desig-title">
            <Input id="desig-title" aria-required value={title} onChange={(e) => { setTitle(e.target.value); setNameError(undefined); }} placeholder="e.g. Senior Engineer" />
          </Field>
          <Field label="Level" controlId="desig-level">
            <Input id="desig-level" value={level} onChange={(e) => setLevel(e.target.value)} placeholder="e.g. L4" />
          </Field>
          <Field label="Grade" className="sm:col-span-2" labelMode="labelledBy" labelId="desig-grade-label">
            {(ids) => (
              <Select value={gradeId} onValueChange={setGradeId}>
                <SelectTrigger id="desig-grade" aria-labelledby={ids.labelId} className="w-full"><SelectValue placeholder="Select a grade" /></SelectTrigger>
                <SelectContent>
                  <SelectItem value={NONE}>No grade</SelectItem>
                  {grades.map((g) => (
                    <SelectItem key={g.id} value={g.id}>{g.name}{g.level != null ? ` · Level ${g.level}` : ""}</SelectItem>
                  ))}
                </SelectContent>
              </Select>
            )}
          </Field>
          <Field label="Department" className="sm:col-span-2" labelMode="labelledBy" labelId="desig-department-label">
            {(ids) => (
              <Select value={departmentId} onValueChange={setDepartmentId}>
                <SelectTrigger id="desig-department" aria-labelledby={ids.labelId} className="w-full"><SelectValue placeholder="Select a department" /></SelectTrigger>
                <SelectContent>
                  <SelectItem value={NONE}>No department</SelectItem>
                  {departments.map((d) => (
                    <SelectItem key={d.id} value={d.id}>{d.name}</SelectItem>
                  ))}
                </SelectContent>
              </Select>
            )}
          </Field>
        </div>
    </FormDialog>
  );
}
