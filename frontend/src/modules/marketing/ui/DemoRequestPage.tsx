"use client";

// Demo request page (#/demo) — a centered card with a validated form.
// On success the card swaps to a confirmation state; on failure the form
// stays filled and the error is surfaced as a toast.
import { useState, type ReactNode } from "react";
import * as React from "react";
import { Controller, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { ArrowLeft, CircleCheck, Loader2 } from "lucide-react";
import { toast } from "sonner";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { Textarea } from "@/components/ui/textarea";
import { api } from "@/shared/middleware/client-api.client";
import { publicErrorMessage } from "@/shared/utils/public-error-copy";
import { Link, navigate } from "@/components/layout/router.client";
import { Logo } from "@/components/shared/Logo";

const COMPANY_SIZES = [
  { value: "1-10", label: "1 – 10 employees" },
  { value: "11-50", label: "11 – 50 employees" },
  { value: "51-200", label: "51 – 200 employees" },
  { value: "201-1000", label: "201 – 1,000 employees" },
  { value: "1000+", label: "1,000+ employees" },
];

const demoSchema = z.object({
  name: z.string().trim().min(2, "Please enter your full name.").max(80, "Name is too long."),
  email: z.email("Enter a valid work email address."),
  company: z.string().trim().min(2, "Please enter your company name.").max(120, "Company name is too long."),
  companySize: z.string().min(1, "Select your company size."),
  message: z
    .string()
    .trim()
    .max(1000, "Please keep the message under 1,000 characters.")
    .optional(),
  // Honeypot — hidden from people; filled copies are dropped server-side.
  website: z.string().optional(),
});

type DemoFormValues = z.infer<typeof demoSchema>;

export function DemoRequestPage() {
  const [submitting, setSubmitting] = useState(false);
  const [submitted, setSubmitted] = useState(false);
  const successRef = React.useRef<HTMLHeadingElement>(null);
  // The form is replaced by the confirmation card; move focus so keyboard and
  // screen-reader users are not left on a removed submit button.
  React.useEffect(() => {
    if (submitted) successRef.current?.focus();
  }, [submitted]);

  const form = useForm<DemoFormValues>({
    resolver: zodResolver(demoSchema),
    defaultValues: { name: "", email: "", company: "", companySize: "", message: "", website: "" },
  });
  const errors = form.formState.errors;

  const onSubmit = async (values: DemoFormValues) => {
    setSubmitting(true);
    try {
      await api.post("/api/v1/public/demo-request", values);
      setSubmitted(true);
    } catch (err) {
      toast.error(
        publicErrorMessage(err, "We couldn't send your request. Please try again in a moment."),
      );
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="flex min-h-screen flex-col bg-muted/30">
      <header className="mx-auto flex h-16 w-full max-w-5xl items-center px-4 sm:px-6">
        <button
          type="button"
          onClick={() => navigate("/")}
          className="inline-flex items-center gap-2 rounded-md text-sm font-medium text-muted-foreground outline-none transition-colors hover:text-foreground focus-visible:ring-2 focus-visible:ring-ring"
        >
          <ArrowLeft className="h-4 w-4" aria-hidden="true" />
          Back to home
        </button>
      </header>

      <main className="flex flex-1 items-center justify-center px-4 py-10 sm:py-14">
        <div className="w-full max-w-lg">
          {submitted ? (
            <SuccessCard headingRef={successRef} />
          ) : (
            <Card className="shadow-lg shadow-primary/5 dark:shadow-black/40">
              <CardHeader className="flex flex-col items-center text-center">
                <div className="flex justify-center">
                  <Logo />
                </div>
                <h1 className="mt-4 text-2xl font-semibold tracking-tight">Book a demo</h1>
                <p className="text-sm leading-relaxed text-muted-foreground">
                  Tell us a little about your organization and our team will reach out to schedule
                  a personalized walkthrough.
                </p>
              </CardHeader>
              <CardContent>
                <form onSubmit={form.handleSubmit(onSubmit)} className="space-y-5" noValidate>
                  {/* Honeypot — hidden from people; filled copies are dropped server-side. */}
                  <div aria-hidden="true" className="absolute h-0 w-0 overflow-hidden opacity-0">
                    <label htmlFor="demo-website">Website</label>
                    <input
                      id="demo-website"
                      type="text"
                      tabIndex={-1}
                      autoComplete="off"
                      {...form.register("website")}
                    />
                  </div>

                  <div className="grid gap-5 sm:grid-cols-2">
                    <Field label="Full name" htmlFor="demo-name" error={errors.name?.message}>
                      <Input
                        id="demo-name"
                        placeholder="Priya Sharma"
                        autoComplete="name"
                        aria-invalid={!!errors.name}
                        {...form.register("name")}
                      />
                    </Field>
                    <Field label="Work email" htmlFor="demo-email" error={errors.email?.message}>
                      <Input
                        id="demo-email"
                        type="email"
                        placeholder="priya@company.com"
                        autoComplete="email"
                        autoCapitalize="none"
                        autoCorrect="off"
                        spellCheck={false}
                        aria-invalid={!!errors.email}
                        {...form.register("email")}
                      />
                    </Field>
                  </div>

                  <div className="grid gap-5 sm:grid-cols-2">
                    <Field label="Company" htmlFor="demo-company" error={errors.company?.message}>
                      <Input
                        id="demo-company"
                        placeholder="Acme Pvt Ltd"
                        autoComplete="organization"
                        aria-invalid={!!errors.company}
                        {...form.register("company")}
                      />
                    </Field>
                    <Field
                      label="Company size"
                      htmlFor="demo-size"
                      error={errors.companySize?.message}
                    >
                      <Controller
                        control={form.control}
                        name="companySize"
                        render={({ field }) => (
                          <Select value={field.value} onValueChange={field.onChange}>
                            <SelectTrigger
                              id="demo-size"
                              aria-invalid={!!errors.companySize}
                              // Controller does not forward Field's cloned
                              // aria-describedby, so wire the error id here.
                              aria-describedby={errors.companySize ? "demo-size-error" : undefined}
                              aria-required="true"
                              className="w-full"
                            >
                              <SelectValue placeholder="Select headcount" />
                            </SelectTrigger>
                            <SelectContent>
                              {COMPANY_SIZES.map((size) => (
                                <SelectItem key={size.value} value={size.value}>
                                  {size.label}
                                </SelectItem>
                              ))}
                            </SelectContent>
                          </Select>
                        )}
                      />
                    </Field>
                  </div>

                  <Field
                    label="Anything we should prepare? (optional)"
                    htmlFor="demo-message"
                    error={errors.message?.message}
                  >
                    <Textarea
                      id="demo-message"
                      rows={4}
                      placeholder="Current HR tools, team structure, what you'd like to see…"
                      aria-invalid={!!errors.message}
                      {...form.register("message")}
                    />
                  </Field>

                  <Button type="submit" size="lg" className="w-full" disabled={submitting}>
                    {submitting && <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />}
                    {submitting ? "Sending…" : "Request demo"}
                  </Button>

                  <p className="text-center text-xs leading-relaxed text-muted-foreground">
                    We reply within one business day. No sales spam — promised.
                  </p>
                </form>
              </CardContent>
            </Card>
          )}
        </div>
      </main>

      <footer className="py-6 text-center">
        <p className="text-xs text-muted-foreground">© {new Date().getFullYear()} WorkZen HR</p>
      </footer>
    </div>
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
  const childWithAria = error && React.isValidElement(children)
    ? React.cloneElement(children as React.ReactElement<{ 'aria-describedby'?: string }>, { 'aria-describedby': errorId })
    : children;
  return (
    <div className="space-y-2">
      <Label htmlFor={htmlFor}>{label}</Label>
      {childWithAria}
      {error && <p id={errorId} className="text-xs font-medium text-destructive">{error}</p>}
    </div>
  );
}

function SuccessCard({ headingRef }: { headingRef?: React.RefObject<HTMLHeadingElement | null> }) {
  return (
    <Card className="p-0 shadow-lg shadow-primary/5 dark:shadow-black/40">
      <CardContent className="flex flex-col items-center gap-4 px-6 py-12 text-center sm:px-10">
        <span className="flex h-12 w-12 items-center justify-center rounded-full bg-primary/10 text-primary-strong">
          <CircleCheck className="h-6 w-6" aria-hidden="true" />
        </span>
        <h1 ref={headingRef} tabIndex={-1} className="text-xl font-semibold tracking-tight outline-none">
          Thanks — our team will reach out within one business day.
        </h1>
        <p className="max-w-sm text-sm leading-relaxed text-muted-foreground">
          Keep an eye on your inbox. We'll schedule a walkthrough of WorkZen at a time that suits
          your team.
        </p>
        <Button asChild variant="outline" className="mt-2">
          <Link to="/">Back to home</Link>
        </Button>
      </CardContent>
    </Card>
  );
}
