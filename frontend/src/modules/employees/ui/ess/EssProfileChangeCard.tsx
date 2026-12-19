"use client";

// ESS "My profile details" (issue #108): the employee sees the personal
// fields they maintain and proposes edits. A submission creates a profile
// change request for HR approval — it never writes the employee record
// directly. The same card lists the employee's requests so a pending one can
// be withdrawn.

import { useState } from "react";
import { Pencil, ShieldCheck, X } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Textarea } from "@/components/ui/textarea";
import {
  Select, SelectContent, SelectItem, SelectTrigger, SelectValue,
} from "@/components/ui/select";
import { Field } from "@/components/shared/Field";
import { FormDialog } from "@/components/shared/FormDialog";
import {
  useCancelEssProfileChangeRequest,
  useCreateEssProfileChangeRequest,
  useEssProfileChangeRequests,
} from "@/modules/employees/services/employee-ess-queries";
import { fmtDate } from "@/shared/utils/format";
import type { EssSummaryDTO } from "@/modules/employees/services/employee-ess-api";
import {
  SELF_SERVICE_PROFILE_FIELDS,
  profileFieldLabel,
  type ProfileChangeRequestDTO,
} from "../employee-profile-types";

const STATUS_VARIANT: Record<string, "default" | "secondary" | "destructive" | "outline"> = {
  PENDING: "secondary",
  APPROVED: "default",
  REJECTED: "destructive",
  CANCELLED: "outline",
};

type Profile = NonNullable<EssSummaryDTO["profile"]>;
type FormValues = Record<string, string>;

function initialValues(profile: Profile): FormValues {
  const values: FormValues = {};
  for (const field of SELF_SERVICE_PROFILE_FIELDS) {
    values[field.key] = (profile[field.key as keyof Profile] as string | null) ?? "";
  }
  return values;
}

/** Only the fields whose trimmed value differs from the current profile. */
export function changedFields(profile: Profile, values: FormValues): FormValues {
  const changes: FormValues = {};
  for (const field of SELF_SERVICE_PROFILE_FIELDS) {
    const next = (values[field.key] ?? "").trim();
    const current = ((profile[field.key as keyof Profile] as string | null) ?? "").trim();
    if (next !== current) changes[field.key] = next;
  }
  return changes;
}

function RequestRow({
  request,
  onWithdraw,
  withdrawing,
}: {
  request: ProfileChangeRequestDTO;
  onWithdraw: (id: string) => void;
  withdrawing: boolean;
}) {
  return (
    <li className="rounded-lg border p-3">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <p className="text-sm font-medium">
          {Object.keys(request.changes).map(profileFieldLabel).join(", ")}
        </p>
        <div className="flex items-center gap-2">
          <Badge variant={STATUS_VARIANT[request.status] ?? "outline"} className="text-xs">
            {request.status}
          </Badge>
          {request.status === "PENDING" && (
            <Button
              size="sm"
              variant="ghost"
              className="h-7 px-2 text-xs"
              disabled={withdrawing}
              onClick={() => onWithdraw(request.id)}
            >
              <X className="mr-1 h-3 w-3" aria-hidden="true" /> Withdraw
            </Button>
          )}
        </div>
      </div>
      <p className="mt-1 text-xs text-muted-foreground">
        {request.createdAt ? fmtDate(request.createdAt) : ""}
        {request.decisionNote ? ` · HR: “${request.decisionNote}”` : ""}
      </p>
    </li>
  );
}

export function EssProfileChangeCard({ profile, enabled }: { profile: Profile | null; enabled: boolean }) {
  const requests = useEssProfileChangeRequests({ enabled: enabled && Boolean(profile) });
  const create = useCreateEssProfileChangeRequest({ onSuccess: () => setOpen(false) });
  const cancel = useCancelEssProfileChangeRequest();
  const [open, setOpen] = useState(false);
  const [values, setValues] = useState<FormValues>({});
  const [note, setNote] = useState("");
  const [syncKey, setSyncKey] = useState("");

  if (!profile) return null;

  const nextKey = `${open}-${profile.employeeId}`;
  if (nextKey !== syncKey) {
    setSyncKey(nextKey);
    if (open) {
      setValues(initialValues(profile));
      setNote("");
    }
  }

  const changes = changedFields(profile, values);
  const changeCount = Object.keys(changes).length;
  const currentRows = SELF_SERVICE_PROFILE_FIELDS
    .map((field) => ({ ...field, value: (profile[field.key as keyof Profile] as string | null) ?? "" }))
    .filter((field) => field.value);

  function submit() {
    if (changeCount === 0) return;
    const payload: Record<string, string | null> = {};
    for (const [key, value] of Object.entries(changes)) {
      payload[key] = value === "" ? null : value;
    }
    create.mutate({ changes: payload, note: note.trim() || undefined });
  }

  return (
    <Card className="shadow-xs">
      <CardHeader className="pb-2">
        <CardTitle as="h3" className="flex items-center justify-between gap-2 text-sm font-medium">
          <span className="flex items-center gap-2">
            <ShieldCheck className="h-4 w-4 text-muted-foreground" aria-hidden="true" />
            My profile details
          </span>
          <Button size="sm" variant="outline" onClick={() => setOpen(true)}>
            <Pencil className="mr-1.5 h-3.5 w-3.5" aria-hidden="true" /> Request a change
          </Button>
        </CardTitle>
      </CardHeader>
      <CardContent className="space-y-3 pt-0">
        {currentRows.length === 0 ? (
          <p className="text-sm text-muted-foreground">
            No personal details on file yet. Use “Request a change” to add them.
          </p>
        ) : (
          <dl className="grid gap-x-6 gap-y-1.5 text-sm sm:grid-cols-2">
            {currentRows.map((row) => (
              <div key={row.key} className="flex min-w-0 items-baseline justify-between gap-3 border-b py-1.5 last:border-0">
                <dt className="shrink-0 text-muted-foreground">{row.label}</dt>
                <dd className="truncate text-right font-medium">
                  {row.key === "dateOfBirth" ? fmtDate(row.value) : row.value}
                </dd>
              </div>
            ))}
          </dl>
        )}

        <p className="text-xs text-muted-foreground">
          Changes are reviewed by HR before they reach your record.
        </p>

        {(requests.data ?? []).length > 0 && (
          <ul className="space-y-2">
            {(requests.data ?? []).map((request) => (
              <RequestRow
                key={request.id}
                request={request}
                withdrawing={cancel.isPending}
                onWithdraw={(id) => cancel.mutate(id)}
              />
            ))}
          </ul>
        )}

        <FormDialog
          open={open}
          onOpenChange={setOpen}
          submitting={create.isPending}
          onSubmit={submit}
          title="Request a profile change"
          description="Edit the details you maintain. HR reviews and approves the change before it is applied."
          submitLabel={changeCount === 0 ? "No changes" : `Send ${changeCount} change${changeCount === 1 ? "" : "s"} for approval`}
          className="rounded-lg"
        >
          <div className="grid max-h-[55vh] gap-3 overflow-y-auto pr-1 sm:grid-cols-2">
            {SELF_SERVICE_PROFILE_FIELDS.map((field) => (
              <Field
                key={field.key}
                label={field.label}
                className={field.input === "textarea" ? "sm:col-span-2" : undefined}
                controlId={`ess-profile-${field.key}`}
              >
                {field.input === "select" ? (
                  <Select
                    value={values[field.key] || "UNSET"}
                    onValueChange={(value) =>
                      setValues((prev) => ({ ...prev, [field.key]: value === "UNSET" ? "" : value }))
                    }
                  >
                    <SelectTrigger id={`ess-profile-${field.key}`} className="w-full">
                      <SelectValue placeholder="Not specified" />
                    </SelectTrigger>
                    <SelectContent>
                      <SelectItem value="UNSET">Not specified</SelectItem>
                      {(field.options ?? []).map((option) => (
                        <SelectItem key={option} value={option}>
                          {option.charAt(0) + option.slice(1).toLowerCase()}
                        </SelectItem>
                      ))}
                    </SelectContent>
                  </Select>
                ) : field.input === "textarea" ? (
                  <Textarea
                    id={`ess-profile-${field.key}`}
                    className="min-h-16"
                    maxLength={field.maxLength}
                    value={values[field.key] ?? ""}
                    onChange={(event) =>
                      setValues((prev) => ({ ...prev, [field.key]: event.target.value }))
                    }
                  />
                ) : (
                  <Input
                    id={`ess-profile-${field.key}`}
                    type={field.input === "date" ? "date" : field.input === "tel" ? "tel" : "text"}
                    maxLength={field.maxLength}
                    value={values[field.key] ?? ""}
                    onChange={(event) =>
                      setValues((prev) => ({ ...prev, [field.key]: event.target.value }))
                    }
                  />
                )}
              </Field>
            ))}
            <Field label="Note for HR (optional)" className="sm:col-span-2" controlId="ess-profile-note">
              <Textarea
                id="ess-profile-note"
                className="min-h-16"
                maxLength={1000}
                value={note}
                onChange={(event) => setNote(event.target.value)}
                placeholder="Why is this change needed?"
              />
            </Field>
          </div>
        </FormDialog>
      </CardContent>
    </Card>
  );
}
