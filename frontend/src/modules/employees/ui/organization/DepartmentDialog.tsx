"use client";

// Organization — department create/edit dialog.
// Extracted verbatim from `OrganizationPage.tsx` (behavior-preserving split).

import { useState } from "react";
import { Input } from "@/components/ui/input";
import {
  Select, SelectContent, SelectItem, SelectTrigger, SelectValue,
} from "@/components/ui/select";
import { Textarea } from "@/components/ui/textarea";
import { Field } from "@/components/shared/Field";
import { FormDialog } from "@/components/shared/FormDialog";
import type { DepartmentDTO, DepartmentTreeNodeDTO, EmployeeOptionDTO } from "@/modules/employees/types";
import { NONE } from "./organization-types";
import { useOrgMutation } from "./organization-bits";
import { departmentParentOptions } from "./department-tree";


export function DepartmentDialog({
  open, onOpenChange, initial, departments, tree, employeeOptions, showEmployeePicker,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  initial: DepartmentDTO | null;
  /** Flat department list (fallback parent options). */
  departments: DepartmentDTO[];
  /** Nested tree endpoint data (preferred parent options); may be undefined. */
  tree: DepartmentTreeNodeDTO[] | undefined;
  employeeOptions: EmployeeOptionDTO[];
  showEmployeePicker: boolean;
}) {
  const [name, setName] = useState("");
  const [description, setDescription] = useState("");
  const [location, setLocation] = useState("");
  const [headEmployeeId, setHeadEmployeeId] = useState(NONE);
  const [parentId, setParentId] = useState(NONE);
  const [syncKey, setSyncKey] = useState("");
  const [nameError, setNameError] = useState<string | undefined>(undefined);

  const nextKey = `${open}-${initial?.id ?? "new"}`;
  if (nextKey !== syncKey) {
    setSyncKey(nextKey);
    if (open) {
      setNameError(undefined);
      setName(initial?.name ?? "");
      setDescription(initial?.description ?? "");
      setLocation(initial?.location ?? "");
      setHeadEmployeeId(initial?.headEmployeeId ?? NONE);
      setParentId(initial?.parentId ?? NONE);
    }
  }

  // Self + descendants excluded so a circular hierarchy cannot be picked.
  const parentOptions = departmentParentOptions({
    departments, tree, editingId: initial?.id,
  });

  const mutation = useOrgMutation("departments", initial, () => onOpenChange(false));

  function submit() {
    if (!name.trim()) {
      setNameError("Department name is required.");
      document.getElementById("dept-name")?.focus();
      return;
    }
    mutation.mutate({
      name: name.trim(),
      description: description.trim() || null,
      location: location.trim() || null,
      // Backend patch: null = no change, "" clears the field server-side.
      headEmployeeId: headEmployeeId === NONE ? (initial ? "" : null) : headEmployeeId,
      // Backend patch: null = no change, "" moves the department to the root.
      parentId: parentId === NONE ? (initial ? "" : null) : parentId,
    });
  }

  return (
    <FormDialog
      open={open}
      onOpenChange={onOpenChange}
      submitting={mutation.isPending}
      onSubmit={submit}
      title={initial ? `Edit ${initial.name}` : "Add department"}
      description="Departments structure your org chart, reports and approvals."
      submitLabel={initial ? "Save changes" : "Create department"}
      className="rounded-lg"
    >
        <div className="grid gap-3 sm:grid-cols-2">
          <Field label="Name" required error={nameError} controlId="dept-name">
            <Input id="dept-name" aria-required value={name} onChange={(e) => { setName(e.target.value); setNameError(undefined); }} placeholder="e.g. Engineering" />
          </Field>
          <Field label="Location" controlId="dept-location">
            <Input id="dept-location" value={location} onChange={(e) => setLocation(e.target.value)} placeholder="e.g. Mumbai" />
          </Field>
          <Field label="Parent department" className="sm:col-span-2" labelMode="labelledBy" labelId="dept-parent-label">
            {(ids) => (
              <Select value={parentId} onValueChange={setParentId}>
                <SelectTrigger id="dept-parent" aria-labelledby={ids.labelId} className="w-full"><SelectValue placeholder="Select a parent department" /></SelectTrigger>
                <SelectContent>
                  <SelectItem value={NONE}>No parent (top-level department)</SelectItem>
                  {parentOptions.map((d) => (
                    <SelectItem key={d.id} value={d.id}>{d.label}</SelectItem>
                  ))}
                </SelectContent>
              </Select>
            )}
          </Field>
          {showEmployeePicker && (
            <Field label="Department head" className="sm:col-span-2" labelMode="labelledBy" labelId="dept-head-label">
              {(ids) => (
                <Select value={headEmployeeId} onValueChange={setHeadEmployeeId}>
                  <SelectTrigger id="dept-head" aria-labelledby={ids.labelId} className="w-full"><SelectValue placeholder="Select an employee" /></SelectTrigger>
                  <SelectContent>
                    <SelectItem value={NONE}>No head appointed</SelectItem>
                    {employeeOptions.map((e) => (
                      <SelectItem key={e.id} value={e.id}>{e.name} · {e.employeeCode}</SelectItem>
                    ))}
                  </SelectContent>
                </Select>
              )}
            </Field>
          )}
          <Field label="Description" className="sm:col-span-2" controlId="dept-description">
            <Textarea id="dept-description" className="min-h-16" value={description} onChange={(e) => setDescription(e.target.value)} placeholder="What does this department own?" />
          </Field>
        </div>
    </FormDialog>
  );
}
