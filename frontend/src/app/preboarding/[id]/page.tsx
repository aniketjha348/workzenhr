"use client";

// Public candidate preboarding page (/preboarding/{id}#t={token}) — B10.
// Real App Router segment (filesystem routes resolve before the SPA
// catch-all rewrite in next.config.ts): the candidate arrives from the HR
// invite link, the token is read from the URL fragment (#t=) — never sent to
// the server in the HTTP request or Referer — into state (sent only as the
// X-Preboarding-Token header) and the minimal masked view pre-fills the
// form via a direct fetch. Legacy ?t= links still work and are scrubbed.
// Bank/PAN are shown last-4 only (same masking as the backend DTO); leaving
// them blank keeps the stored value, entering a full value replaces it.

import { use, useEffect, useState, type FormEvent, type ReactNode } from "react";
import { readPublicToken, scrubPublicToken } from "@/shared/utils/public-token";

interface PublicPreboardingView {
  firstName: string | null;
  lastName: string | null;
  email: string | null;
  phone: string | null;
  dateOfBirth: string | null;
  gender: string | null;
  address: string | null;
  city: string | null;
  state: string | null;
  country: string | null;
  pincode: string | null;
  emergencyContactName: string | null;
  emergencyContactPhone: string | null;
  employmentType: string | null;
  joiningDate: string | null;
  salaryMonthly: number | null;
  bankName: string | null;
  bankAccountLast4: string | null;
  ifscCode: string | null;
  panLast4: string | null;
  status: string | null;
  inviteExpiresAt: string | null;
  submittedAt: string | null;
  /** HR field-review correction requests — OPEN first (B10 correction loop). */
  reviews?: PublicPreboardingReview[] | null;
}

interface PublicPreboardingReview {
  fieldName: string;
  /** HR's correction instruction — candidate-facing by design. */
  comment: string;
  /** OPEN | RESOLVED */
  status: string;
}

interface ApiEnvelope<T> {
  success?: boolean;
  data?: T;
  error?: string | null;
  errorCode?: string | null;
}

async function publicFetch<T>(path: string, init: RequestInit): Promise<T> {
  const res = await fetch(path, init);
  const json = (await res.json().catch(() => null)) as ApiEnvelope<T> | null;
  if (!res.ok || !json || json.success === false) {
    throw new Error(json?.error ?? `Request failed (${res.status}). Please try again in a moment.`);
  }
  return json.data as T;
}

// Only editable fields are submitted; blanks are omitted so the backend
// keeps the stored value (important for the masked bank/PAN fields).
type FormValues = Record<string, string>;

const TEXT_FIELDS: { key: string; label: string; type?: string; autoComplete?: string }[] = [
  { key: "firstName", label: "First name", autoComplete: "given-name" },
  { key: "lastName", label: "Last name", autoComplete: "family-name" },
  { key: "email", label: "Email", type: "email", autoComplete: "email" },
  { key: "phone", label: "Phone", type: "tel", autoComplete: "tel" },
  { key: "dateOfBirth", label: "Date of birth", type: "date" },
  { key: "gender", label: "Gender" },
  { key: "pincode", label: "PIN code", autoComplete: "postal-code" },
  { key: "emergencyContactName", label: "Emergency contact name" },
  { key: "emergencyContactPhone", label: "Emergency contact phone", type: "tel" },
  { key: "bankName", label: "Bank name" },
  { key: "ifscCode", label: "IFSC code" },
];

const FIELD_LABELS: Record<string, string> = {
  firstName: "First name", lastName: "Last name", email: "Email", phone: "Phone",
  dateOfBirth: "Date of birth", gender: "Gender", address: "Address", city: "City",
  state: "State", pincode: "PIN code", emergencyContactName: "Emergency contact name",
  emergencyContactPhone: "Emergency contact phone", employmentType: "Employment type",
  joiningDate: "Joining date", salaryMonthly: "Salary (monthly)", departmentId: "Department",
  designationId: "Designation", managerId: "Manager", locationId: "Work location",
  bankName: "Bank name", bankAccountNumber: "Bank account number", ifscCode: "IFSC code",
  pan: "PAN", uan: "UAN", esiNumber: "ESI number", pfNumber: "PF number",
  bgvStatus: "Background verification",
};

export default function PublicPreboardingPage({ params }: { params: Promise<{ id: string }> }) {
  const { id } = use(params);
  const [token, setToken] = useState("");
  const [tokenReady, setTokenReady] = useState(false);
  const [view, setView] = useState<PublicPreboardingView | null>(null);
  const [values, setValues] = useState<FormValues>({});
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [submitted, setSubmitted] = useState(false);
  const [hrNote, setHrNote] = useState("");
  // B10 correction loop: HR-flagged fields surface here; the candidate's
  // edits + note ride the submit payload as updatedFields/candidateResponse.
  const openReviews = (view?.reviews ?? []).filter((r) => r.status === "OPEN");
  const originalValue = (fieldName: string): string => {
    if (!view) return "";
    const raw = (view as unknown as Record<string, unknown>)[fieldName];
    return raw == null ? "" : String(raw);
  };

  useEffect(() => {
    // The token lives in the URL, which only exists in the browser. Reading it
    // in an effect (rather than a state initializer) keeps SSR/hydration safe.
    // Scrub it from the address bar/history once captured in memory.
    const fromUrl = readPublicToken();
    // eslint-disable-next-line react-hooks/set-state-in-effect
    setToken(fromUrl);
    setTokenReady(true);
    if (fromUrl) {
      scrubPublicToken();
    }
  }, []);

  const applyView = (next: PublicPreboardingView) => {
    setView(next);
    setValues({
      firstName: next.firstName ?? "",
      lastName: next.lastName ?? "",
      email: next.email ?? "",
      phone: next.phone ?? "",
      dateOfBirth: next.dateOfBirth ?? "",
      gender: next.gender ?? "",
      address: next.address ?? "",
      city: next.city ?? "",
      state: next.state ?? "",
      pincode: next.pincode ?? "",
      emergencyContactName: next.emergencyContactName ?? "",
      emergencyContactPhone: next.emergencyContactPhone ?? "",
      bankName: next.bankName ?? "",
      bankAccountNumber: "",
      ifscCode: next.ifscCode ?? "",
      pan: "",
      uan: "",
      esiNumber: "",
      pfNumber: "",
    });
    if (next.status === "SUBMITTED" || next.status === "VERIFIED" || next.status === "CONVERTED") {
      setSubmitted(true);
    }
  };

  const load = async (rawToken: string) => {
    setLoading(true);
    setError(null);
    try {
      const data = await publicFetch<PublicPreboardingView>(
        `/api/v1/public/preboarding/${encodeURIComponent(id)}`,
        { headers: { "X-Preboarding-Token": rawToken } }
      );
      applyView(data);
    } catch (err) {
      setView(null);
      setError(err instanceof Error ? err.message : "Something went wrong. Please try again in a moment.");
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    // eslint-disable-next-line react-hooks/set-state-in-effect
    if (tokenReady && token) void load(token);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [tokenReady]);

  const onPasteToken = (e: FormEvent) => {
    e.preventDefault();
    if (token.trim()) void load(token.trim());
  };

  const submit = async (e: FormEvent) => {
    e.preventDefault();
    setSubmitting(true);
    setError(null);
    const payload: Record<string, unknown> = {};
    for (const [key, value] of Object.entries(values)) {
      const trimmed = value.trim();
      if (trimmed) payload[key] = trimmed;
    }
    // Name the HR-flagged fields the candidate actually changed so the
    // backend resolves those OPEN reviews; the note rides along.
    const correctedFields = openReviews
      .filter((review) => review.fieldName in values)
      .filter((review) => (values[review.fieldName] ?? "") !== originalValue(review.fieldName))
      .map((review) => review.fieldName);
    if (correctedFields.length > 0) payload.updatedFields = correctedFields;
    if (hrNote.trim() !== "") payload.candidateResponse = hrNote.trim();
    try {
      const data = await publicFetch<PublicPreboardingView>(
        `/api/v1/public/preboarding/${encodeURIComponent(id)}/submit`,
        {
          method: "POST",
          headers: { "Content-Type": "application/json", "X-Preboarding-Token": token },
          body: JSON.stringify(payload),
        }
      );
      applyView(data);
      setHrNote("");
      setSubmitted(true);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Something went wrong. Please try again in a moment.");
    } finally {
      setSubmitting(false);
    }
  };

  const setField = (key: string, value: string) =>
    setValues((current) => ({ ...current, [key]: value }));

  const closed =
    view?.status === "VERIFIED" || view?.status === "CONVERTED" || view?.status === "EXPIRED";

  return (
    <div className="flex min-h-screen flex-col bg-muted/30">
      <main className="mx-auto w-full max-w-2xl flex-1 px-4 py-10 sm:px-6">
        <h1 className="text-2xl font-semibold">Preboarding details</h1>
        <p className="mt-1 text-sm text-muted-foreground">
          Please confirm your personal, bank and tax details before your joining date. HR has already
          filled what they know — correct anything that is off.
        </p>

        {error && (
          <p
            role="alert"
            className="mt-6 rounded-md border border-destructive/40 bg-destructive/10 px-4 py-3 text-sm text-destructive"
          >
            {error}
          </p>
        )}

        {submitted && view && (
          <p role="status" aria-live="polite" className="mt-6 rounded-md border border-success/25 bg-success/10 px-4 py-3 text-sm">
            Thank you — your details were submitted (status: {view.status}). HR will review them and
            reach out if anything needs correction.
          </p>
        )}

        {loading && <p className="mt-8 text-sm text-muted-foreground">Loading your details…</p>}

        {tokenReady && !token && !view && (
          <form onSubmit={onPasteToken} className="mt-8 space-y-3 rounded-lg border bg-background p-5">
            <label htmlFor="preboarding-token" className="block text-sm font-medium">
              Access token
            </label>
            <p className="text-xs text-muted-foreground">
              This link needs the token from your invitation. Paste it here if the link did not carry it.
            </p>
            <input
              id="preboarding-token"
              type="text"
              value={token}
              onChange={(e) => setToken(e.target.value)}
              autoCapitalize="none"
              autoCorrect="off"
              spellCheck={false}
              className="w-full rounded-md border bg-transparent px-3 py-2 font-mono text-sm outline-none focus-visible:ring-2 focus-visible:ring-ring"
              autoComplete="off"
            />
            <button
              type="submit"
              disabled={!token.trim()}
              className="rounded-md bg-primary px-4 py-2 text-sm font-medium text-primary-foreground outline-none transition-colors hover:bg-primary/90 focus-visible:ring-2 focus-visible:ring-ring disabled:opacity-60"
            >
              View details
            </button>
          </form>
        )}

        {view && (
          <form onSubmit={submit} className="mt-8 space-y-6 rounded-lg border bg-background p-5 sm:p-6">
            {(view.joiningDate || view.employmentType || view.inviteExpiresAt) && (
              <p className="text-sm text-muted-foreground">
                {[
                  view.joiningDate ? `Joining date: ${view.joiningDate}` : null,
                  view.employmentType ? `Type: ${view.employmentType.replace("_", " ")}` : null,
                ]
                  .filter(Boolean)
                  .join(" · ")}
              </p>
            )}

            {openReviews.length > 0 && (
              <section aria-labelledby="pb-corrections" className="space-y-3 rounded-lg border border-warning/40 bg-warning-subtle p-4">
                <h2 id="pb-corrections" className="text-sm font-semibold">
                  HR requested {openReviews.length === 1 ? "a correction" : "corrections"} ({openReviews.length})
                </h2>
                <ul className="list-disc space-y-1.5 pl-5 text-sm">
                  {openReviews.map((review, index) => (
                    <li key={`${review.fieldName}-${index}`}>
                      <span className="font-medium">{FIELD_LABELS[review.fieldName] ?? review.fieldName}</span>
                      {review.comment ? ` — ${review.comment}` : ""}
                      {!(review.fieldName in values) && (
                        <span className="text-muted-foreground"> — not editable here, reply to HR</span>
                      )}
                    </li>
                  ))}
                </ul>
                <Field label="Note for HR (optional)" htmlFor="pb-hr-note">
                  <textarea
                    id="pb-hr-note"
                    rows={2}
                    disabled={closed}
                    value={hrNote}
                    onChange={(e) => setHrNote(e.target.value)}
                    placeholder="Tell HR what you changed, or ask a question…"
                    className={inputClass}
                  />
                </Field>
              </section>
            )}

            <section className="space-y-4">
              <h2 className="text-base font-semibold">Personal details</h2>
              <div className="grid gap-4 sm:grid-cols-2">
                {TEXT_FIELDS.slice(0, 9).map((field) => (
                  <Field key={field.key} label={field.label} htmlFor={`pb-${field.key}`}>
                    <input
                      id={`pb-${field.key}`}
                      type={field.type ?? "text"}
                      autoComplete={field.autoComplete}
                      disabled={closed}
                      value={values[field.key] ?? ""}
                      onChange={(e) => setField(field.key, e.target.value)}
                      className={inputClass}
                    />
                  </Field>
                ))}
              </div>
              <Field label="Address" htmlFor="pb-address">
                <textarea
                  id="pb-address"
                  rows={2}
                  disabled={closed}
                  value={values.address ?? ""}
                  onChange={(e) => setField("address", e.target.value)}
                  className={inputClass}
                />
              </Field>
              <div className="grid gap-4 sm:grid-cols-2">
                <Field label="City" htmlFor="pb-city">
                  <input
                    id="pb-city"
                    type="text"
                    autoComplete="address-level2"
                    disabled={closed}
                    value={values.city ?? ""}
                    onChange={(e) => setField("city", e.target.value)}
                    className={inputClass}
                  />
                </Field>
                <Field label="State" htmlFor="pb-state">
                  <input
                    id="pb-state"
                    type="text"
                    autoComplete="address-level1"
                    disabled={closed}
                    value={values.state ?? ""}
                    onChange={(e) => setField("state", e.target.value)}
                    className={inputClass}
                  />
                </Field>
              </div>
            </section>

            <section className="space-y-4">
              <h2 className="text-base font-semibold">Bank &amp; tax details</h2>
              <div className="grid gap-4 sm:grid-cols-2">
                {TEXT_FIELDS.slice(9).map((field) => (
                  <Field key={field.key} label={field.label} htmlFor={`pb-${field.key}`}>
                    <input
                      id={`pb-${field.key}`}
                      type="text"
                      disabled={closed}
                      value={values[field.key] ?? ""}
                      onChange={(e) => setField(field.key, e.target.value)}
                      className={inputClass}
                    />
                  </Field>
                ))}
                <Field
                  label={
                    view.bankAccountLast4
                      ? `Bank account number (on file ending ${view.bankAccountLast4})`
                      : "Bank account number"
                  }
                  htmlFor="pb-bankAccountNumber"
                >
                  <input
                    id="pb-bankAccountNumber"
                    type="text"
                    inputMode="numeric"
                    autoComplete="off"
                    disabled={closed}
                    placeholder={view.bankAccountLast4 ? "Leave blank to keep the saved number" : ""}
                    value={values.bankAccountNumber ?? ""}
                    onChange={(e) => setField("bankAccountNumber", e.target.value)}
                    className={inputClass}
                  />
                </Field>
                <Field
                  label={view.panLast4 ? `PAN (on file ending ${view.panLast4})` : "PAN"}
                  htmlFor="pb-pan"
                >
                  <input
                    id="pb-pan"
                    type="text"
                    autoComplete="off"
                    disabled={closed}
                    placeholder={view.panLast4 ? "Leave blank to keep the saved PAN" : ""}
                    value={values.pan ?? ""}
                    onChange={(e) => setField("pan", e.target.value)}
                    className={inputClass}
                  />
                </Field>
                <Field label="UAN (optional)" htmlFor="pb-uan">
                  <input
                    id="pb-uan"
                    type="text"
                    autoComplete="off"
                    disabled={closed}
                    placeholder="Leave blank if not applicable"
                    value={values.uan ?? ""}
                    onChange={(e) => setField("uan", e.target.value)}
                    className={inputClass}
                  />
                </Field>
                <Field label="ESI number (optional)" htmlFor="pb-esiNumber">
                  <input
                    id="pb-esiNumber"
                    type="text"
                    autoComplete="off"
                    disabled={closed}
                    value={values.esiNumber ?? ""}
                    onChange={(e) => setField("esiNumber", e.target.value)}
                    className={inputClass}
                  />
                </Field>
                <Field label="PF number (optional)" htmlFor="pb-pfNumber">
                  <input
                    id="pb-pfNumber"
                    type="text"
                    autoComplete="off"
                    disabled={closed}
                    value={values.pfNumber ?? ""}
                    onChange={(e) => setField("pfNumber", e.target.value)}
                    className={inputClass}
                  />
                </Field>
              </div>
            </section>

            {!closed && (
              <button
                type="submit"
                disabled={submitting}
                className="rounded-md bg-primary px-4 py-2 text-sm font-medium text-primary-foreground outline-none transition-colors hover:bg-primary/90 focus-visible:ring-2 focus-visible:ring-ring disabled:opacity-60"
              >
                {submitting ? "Submitting…" : submitted ? "Update submission" : "Submit details"}
              </button>
            )}
            {closed && (
              <p className="text-sm text-muted-foreground">
                This record is {view.status?.toLowerCase()} and can no longer be edited here. Please
                contact HR if something needs changing.
              </p>
            )}
          </form>
        )}
      </main>
      <footer className="py-6 text-center">
        <p className="text-xs text-muted-foreground">© {new Date().getFullYear()} WorkZen HR</p>
      </footer>
    </div>
  );
}

const inputClass =
  "w-full rounded-md border bg-transparent px-3 py-2 text-sm outline-none focus-visible:ring-2 focus-visible:ring-ring disabled:opacity-60";

function Field({
  label,
  htmlFor,
  children,
}: {
  label: string;
  htmlFor: string;
  children: ReactNode;
}) {
  return (
    <div className="space-y-2">
      <label htmlFor={htmlFor} className="block text-sm font-medium">
        {label}
      </label>
      {children}
    </div>
  );
}
