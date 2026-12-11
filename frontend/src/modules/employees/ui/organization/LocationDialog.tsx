"use client";

// Organization — location create/edit dialog.
// Extracted verbatim from `OrganizationPage.tsx` (behavior-preserving split).

import { useState } from "react";
import { Input } from "@/components/ui/input";
import { Switch } from "@/components/ui/switch";
import { Textarea } from "@/components/ui/textarea";
import { Field } from "@/components/shared/Field";
import { FormDialog } from "@/components/shared/FormDialog";
import type { LocationDTO } from "@/modules/employees/types";
import { useOrgMutation } from "./organization-bits";


export function LocationDialog({
  open, onOpenChange, initial,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  initial: LocationDTO | null;
}) {
  const [name, setName] = useState("");
  const [city, setCity] = useState("");
  const [address, setAddress] = useState("");
  const [isHQ, setIsHQ] = useState(false);
  const [syncKey, setSyncKey] = useState("");
  const [nameError, setNameError] = useState<string | undefined>(undefined);

  const nextKey = `${open}-${initial?.id ?? "new"}`;
  if (nextKey !== syncKey) {
    setSyncKey(nextKey);
    if (open) {
      setNameError(undefined);
      setName(initial?.name ?? "");
      setCity(initial?.city ?? "");
      setAddress(initial?.address ?? "");
      setIsHQ(initial?.isHQ ?? false);
    }
  }

  const mutation = useOrgMutation("locations", initial, () => onOpenChange(false));

  function submit() {
    if (!name.trim()) {
      setNameError("Location name is required.");
      document.getElementById("loc-name")?.focus();
      return;
    }
    mutation.mutate({
      name: name.trim(),
      city: city.trim() || null,
      address: address.trim() || null,
      isHQ,
    });
  }

  return (
    <FormDialog
      open={open}
      onOpenChange={onOpenChange}
      submitting={mutation.isPending}
      onSubmit={submit}
      title={initial ? `Edit ${initial.name}` : "Add location"}
      description="Office locations power attendance and org profiles."
      submitLabel={initial ? "Save changes" : "Create location"}
      className="rounded-lg"
    >
        <div className="grid gap-3 sm:grid-cols-2">
          <Field label="Name" required error={nameError} controlId="loc-name">
            <Input id="loc-name" aria-required value={name} onChange={(e) => { setName(e.target.value); setNameError(undefined); }} placeholder="e.g. Andheri HQ" />
          </Field>
          <Field label="City" controlId="loc-city">
            <Input id="loc-city" value={city} onChange={(e) => setCity(e.target.value)} placeholder="e.g. Mumbai" />
          </Field>
          <Field label="Address" className="sm:col-span-2" controlId="loc-address">
            <Textarea id="loc-address" className="min-h-16" value={address} onChange={(e) => setAddress(e.target.value)} />
          </Field>
          <div className="flex items-center justify-between rounded-lg border p-3 sm:col-span-2">
            <div>
              <p className="text-sm font-medium">Headquarters</p>
              <p className="text-xs text-muted-foreground">Mark this location as your main office.</p>
            </div>
            <Switch checked={isHQ} onCheckedChange={setIsHQ} aria-label="Headquarters" />
          </div>
        </div>
    </FormDialog>
  );
}
