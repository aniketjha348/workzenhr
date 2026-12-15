"use client";

// Careers application dialog (public apply form, honeypot included) — moved
// verbatim from CareersPage.tsx (behaviour-preserving UI refactor).
import { cloneElement, isValidElement, useState, type FormEvent, type ReactElement, type ReactNode } from "react";
import { z } from "zod";
import { CircleCheck, Loader2 } from "lucide-react";
import { toast } from "sonner";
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
import { Textarea } from "@/components/ui/textarea";
import { api, ApiClientError } from "@/shared/middleware/client-api.client";
import type { CareersJob } from "../careers-types";

interface ApplyApiResult {
  ok?: boolean;
  applicationId?: unknown;
}

type ApplyValues = { name: string; email: string; phone: string; coverNote: string; website: string };

const applyFormSchema = z.object({
  name: z.string().trim().min(2, "Please enter your full name.").max(120, "Name is too long."),
  email: z.email("Enter a valid email address."),
  phone: z.string().trim().max(24, "Phone number is too long.").optional(),
  coverNote: z.string().trim().max(2000, "Please keep your note under 2,000 characters.").optional(),
});

const EMPTY_APPLY: ApplyValues = { name: "", email: "", phone: "", coverNote: "", website: "" };

// ---- Application dialog --------------------------------------------------

export function ApplyDialog({
  job,
  company,
  slug,
  onClose,
}: {
  job: CareersJob | null;
  company: string | null;
  slug: string | null;
  onClose: () => void;
}) {
  // Name/email/phone persist across dialogs so applying to a second role is
  // quick for the same candidate; per-application state resets on open.
  const [values, setValues] = useState<ApplyValues>(EMPTY_APPLY);
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [submitting, setSubmitting] = useState(false);
  const [applied, setApplied] = useState(false);
  const [reference, setReference] = useState<string | null>(null);

  const jobId = job?.id ?? null;
  // Per-application state resets whenever a different role's dialog opens
  // ("adjust state when a prop changes" render pattern — reopening the same
  // role after applying still shows its confirmation + reference).
  const [prevJobId, setPrevJobId] = useState(jobId);
  if (jobId !== prevJobId) {
    setPrevJobId(jobId);
    setApplied(false);
    setReference(null);
    setErrors({});
  }

  const setField = (key: keyof ApplyValues, value: string) => {
    setValues((v) => ({ ...v, [key]: value }));
    setErrors((e) => (e[key] ? { ...e, [key]: "" } : e));
  };

  const onSubmit = async (e: FormEvent<HTMLFormElement>) => {
    e.preventDefault();
    if (!job || !slug) return;

    const parsed = applyFormSchema.safeParse({
      name: values.name,
      email: values.email,
      phone: values.phone || undefined,
      coverNote: values.coverNote || undefined,
    });
    if (!parsed.success) {
      const next: Record<string, string> = {};
      for (const issue of parsed.error.issues) {
        const key = String(issue.path[0] ?? "");
        if (key && !next[key]) next[key] = issue.message;
      }
      setErrors(next);
      return;
    }

    setSubmitting(true);
    try {
      const res = await api.post<ApplyApiResult>("/api/v1/public/careers/apply", {
        tenant: slug,
        jobId: job.id,
        name: values.name,
        email: values.email,
        phone: values.phone || undefined,
        coverNote: values.coverNote || undefined,
        // Honeypot — humans never see this field.
        website: values.website,
      });
      setApplied(true);
      setReference(typeof res.applicationId === "string" ? res.applicationId : null);
    } catch (err) {
      toast.error(
        err instanceof ApiClientError
          ? err.message
          : "Something went wrong. Please try again in a moment."
      );
    } finally {
      setSubmitting(false);
    }
  };

  const meta = [company, job?.location].filter(Boolean).join(" · ");

  return (
    <Dialog
      open={!!job}
      onOpenChange={(open) => {
        if (!open) onClose();
      }}
    >
      <DialogContent className="sm:max-w-lg">
        {job && applied ? (
          <div className="flex flex-col items-center gap-4 py-4 text-center">
            <span className="flex h-12 w-12 items-center justify-center rounded-full bg-emerald-100 text-emerald-700 dark:bg-emerald-950 dark:text-emerald-400">
              <CircleCheck className="h-6 w-6" aria-hidden="true" />
            </span>
            <div className="space-y-1.5">
              <DialogTitle>Application received</DialogTitle>
              <DialogDescription>
                Your application for {job.title}
                {company ? ` at ${company}` : ""} has been sent to the hiring team. They will
                reach out by email.
              </DialogDescription>
            </div>
            {reference && (
              <p className="text-xs text-muted-foreground">
                Reference{" "}
                <code className="rounded-md border bg-muted px-1.5 py-0.5 font-mono text-xs text-foreground">
                  {reference}
                </code>
              </p>
            )}
            <DialogFooter className="mt-2">
              <Button variant="outline" onClick={onClose}>
                Close
              </Button>
            </DialogFooter>
          </div>
        ) : job ? (
          <>
            <DialogHeader>
              <DialogTitle>Apply for {job.title}</DialogTitle>
              <DialogDescription>{meta}</DialogDescription>
            </DialogHeader>

            {job.description && (
              <p className="max-h-36 overflow-y-auto rounded-md border bg-muted/40 p-3 text-sm leading-relaxed text-muted-foreground">
                {job.description}
              </p>
            )}

            <form onSubmit={onSubmit} className="space-y-4" noValidate>
              {/* Honeypot — hidden from people; filled copies are dropped server-side. */}
              <div aria-hidden="true" className="absolute h-0 w-0 overflow-hidden opacity-0">
                <label htmlFor="apply-website">Website</label>
                <input
                  id="apply-website"
                  name="website"
                  type="text"
                  tabIndex={-1}
                  autoComplete="off"
                  value={values.website}
                  onChange={(e) => setField("website", e.target.value)}
                />
              </div>

              <div className="grid gap-4 sm:grid-cols-2">
                <Field label="Full name" htmlFor="apply-name" error={errors.name}>
                  <Input
                    id="apply-name"
                    placeholder="Priya Sharma"
                    autoComplete="name"
                    aria-invalid={!!errors.name}
                    value={values.name}
                    onChange={(e) => setField("name", e.target.value)}
                  />
                </Field>
                <Field label="Email" htmlFor="apply-email" error={errors.email}>
                  <Input
                    id="apply-email"
                    type="email"
                    placeholder="priya@example.com"
                    autoComplete="email"
                    autoCapitalize="none"
                    autoCorrect="off"
                    spellCheck={false}
                    aria-invalid={!!errors.email}
                    value={values.email}
                    onChange={(e) => setField("email", e.target.value)}
                  />
                </Field>
              </div>

              <Field label="Phone (optional)" htmlFor="apply-phone" error={errors.phone}>
                <Input
                  id="apply-phone"
                  type="tel"
                  placeholder="+91 98XXXXXXXX"
                  autoComplete="tel"
                  aria-invalid={!!errors.phone}
                  value={values.phone}
                  onChange={(e) => setField("phone", e.target.value)}
                />
              </Field>

              <Field
                label="Cover note (optional)"
                htmlFor="apply-note"
                error={errors.coverNote}
              >
                <Textarea
                  id="apply-note"
                  rows={4}
                  placeholder="Why you're a great fit for this role…"
                  aria-invalid={!!errors.coverNote}
                  value={values.coverNote}
                  onChange={(e) => setField("coverNote", e.target.value)}
                />
              </Field>

              <DialogFooter className="items-center gap-3 sm:justify-between">
                <p className="text-xs leading-relaxed text-muted-foreground">
                  Your application goes directly to the hiring team
                  {company ? ` at ${company}` : ""}.
                </p>
                <Button type="submit" disabled={submitting}>
                  {submitting && <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />}
                  {submitting ? "Submitting…" : "Submit application"}
                </Button>
              </DialogFooter>
            </form>
          </>
        ) : null}
      </DialogContent>
    </Dialog>
  );
}

function Field({
  label,
  htmlFor,
  error,
  children,
}: {
  label: string;
  htmlFor: string;
  error?: string;
  children: ReactNode;
}) {
  const errorId = error ? `${htmlFor}-error` : undefined;
  const childWithAria =
    error && isValidElement(children)
      ? cloneElement(children as ReactElement<{ "aria-describedby"?: string }>, {
          "aria-describedby": errorId,
        })
      : children;
  return (
    <div className="space-y-2">
      <Label htmlFor={htmlFor}>{label}</Label>
      {childWithAria}
      {error && (
        <p id={errorId} className="text-xs font-medium text-destructive">
          {error}
        </p>
      )}
    </div>
  );
}
