"use client";

// Organization — grade/band create/edit dialog (kind `grades`, V15).
import { useState } from "react";
import { Input } from "@/components/ui/input";
import { Textarea } from "@/components/ui/textarea";
import { Field } from "@/components/shared/Field";
import { FormDialog } from "@/components/shared/FormDialog";
import type { GradeDTO } from "@/modules/employees/types";
import { useOrgMutation } from "./organization-bits";

export function GradeDialog({
  open, onOpenChange, initial,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  initial: GradeDTO | null;
}) {
  const [name, setName] = useState("");
  const [level, setLevel] = useState("");
  const [description, setDescription] = useState("");
  const [syncKey, setSyncKey] = useState("");
  const [errors, setErrors] = useState<Record<string, string>>({});
  const fail = (key: string, message: string, controlId: string) => {
    setErrors((prev) => ({ ...prev, [key]: message }));
    document.getElementById(controlId)?.focus();
  };
  const clearError = (key: string) =>
    setErrors((prev) => {
      if (!prev[key]) return prev;
      const next = { ...prev };
      delete next[key];
      return next;
    });

  const nextKey = `${open}-${initial?.id ?? "new"}`;
  if (nextKey !== syncKey) {
    setSyncKey(nextKey);
    if (open) {
      setName(initial?.name ?? "");
      setLevel(initial?.level != null ? String(initial.level) : "");
      setDescription(initial?.description ?? "");
      setErrors({});
    }
  }

  const mutation = useOrgMutation("grades", initial, () => onOpenChange(false));

  function submit() {
    if (!name.trim()) {
      fail("name", "Grade name is required.", "grade-name");
      return;
    }
    let levelValue: number | null = null;
    if (level.trim() !== "") {
      levelValue = Number(level);
      if (!Number.isInteger(levelValue) || levelValue < 0) {
        fail("level", "Grade level must be a whole number, 0 or more.", "grade-level");
        return;
      }
    }
    mutation.mutate({
      name: name.trim(),
      gradeLevel: levelValue,
      description: description.trim() || null,
    });
  }

  return (
    <FormDialog
      open={open}
      onOpenChange={onOpenChange}
      submitting={mutation.isPending}
      onSubmit={submit}
      title={initial ? `Edit ${initial.name}` : "Add grade"}
      description="Grades and bands linked to designations (for example G1–G5)."
      submitLabel={initial ? "Save changes" : "Create grade"}
      className="rounded-lg"
    >
      <div className="grid gap-3 sm:grid-cols-2">
        <Field label="Name" required error={errors.name} controlId="grade-name">
          <Input id="grade-name" aria-required maxLength={80} value={name} onChange={(e) => { setName(e.target.value); clearError("name"); }} placeholder="e.g. G3" />
        </Field>
        <Field label="Level" hint="Ordering number, 0 or more" error={errors.level} controlId="grade-level">
          <Input id="grade-level" type="number" min={0} step={1} inputMode="numeric" value={level} onChange={(e) => { setLevel(e.target.value); clearError("level"); }} placeholder="e.g. 3" />
        </Field>
        <Field label="Description" className="sm:col-span-2" controlId="grade-description">
          <Textarea id="grade-description" className="min-h-16" maxLength={400} value={description} onChange={(e) => setDescription(e.target.value)} placeholder="What does this grade cover?" />
        </Field>
      </div>
    </FormDialog>
  );
}
