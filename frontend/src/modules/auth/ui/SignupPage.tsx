"use client";

// WorkZen HR — self-serve signup (#/signup): a 2-step wizard
// (Workspace → Your account → Done) that provisions a new tenant.
//
// Deferred-decision pattern (issue #107): the old first step asked for a plan
// before the user had seen the product; plan choice now happens after signup
// (Billing), and industry/company size moved to Settings → Organization.
import { useEffect, useRef, useState } from "react";
import { useForm, useWatch } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { ArrowLeft } from "lucide-react";
import { toast } from "sonner";
import { Logo } from "@/components/shared/Logo";
import { Card, CardContent } from "@/components/ui/card";
import { Form } from "@/components/ui/form";
import { SLUG_REGEX } from "@/shared/constants/app-constants";
import { api, ApiClientError } from "@/shared/middleware/client-api.client";
import { navigate, Link, type RouteInfo } from "@/components/layout/router.client";
import { useSessionStore } from "@/modules/auth/services/session-store.client";
import { authErrorMessage } from "@/modules/auth/services/auth-error-copy";
import type { TenantSessionPayload } from "@/modules/auth/types";
import { AccountStep } from "./signup/AccountStep";
import { StepIndicator } from "./signup/StepIndicator";
import { TeamSizeStep } from "./signup/TeamSizeStep";
import { WorkspaceStep } from "./signup/WorkspaceStep";
import {
  SELF_SERVE_PLAN_KEY,
  signupSchema,
  type SignupValues,
  type SlugCheck,
  type ValidationIssue,
} from "./signup/signup-schema";
import { tenantSubdomainLoginUrl } from "./signup/tenant-subdomain";

export default function SignupPage({ route }: { route: RouteInfo }) {
  const [step, setStep] = useState(0); // 0 Workspace -> 1 Team size -> 2 Your account
  const [seats, setSeats] = useState(1);
  const previousStep = useRef(step);

  // Move focus to the new step context after the previous step is replaced.
  // Skip the initial mount so entering signup does not steal focus.
  useEffect(() => {
    if (previousStep.current === step) return;
    previousStep.current = step;
    const frame = window.requestAnimationFrame(() => {
      document.getElementById("signup-step-heading")?.focus();
    });
    return () => window.cancelAnimationFrame(frame);
  }, [step]);
  const [submitting, setSubmitting] = useState(false);
  const [stepError, setStepError] = useState<string | null>(null);
  const [showPassword, setShowPassword] = useState(false);
  const [slugEdited, setSlugEdited] = useState(false);
  const [slugCheck, setSlugCheck] = useState<SlugCheck>({ state: "idle" });

  // A pricing-page deep link (?plan=…) can only start the free plan here;
  // the note is informational because plan changes happen after signup.
  const requestedPlan = route.query.plan?.trim().toLowerCase() ?? "";

  const form = useForm<SignupValues>({
    resolver: zodResolver(signupSchema),
    mode: "onTouched",
    defaultValues: { orgName: "", slug: "", name: "", email: "", password: "", confirm: "" },
  });

  const orgName = useWatch({ control: form.control, name: "orgName" });
  const slug = useWatch({ control: form.control, name: "slug" });
  const password = useWatch({ control: form.control, name: "password" });
  const passwordStrong = password.length >= 8 && /[A-Za-z]/.test(password) && /\d/.test(password);

  // Auto-suggest a slug from the organization name until the user edits it manually.
  useEffect(() => {
    if (slugEdited) return;
    const suggested = orgName
      .toLowerCase()
      .replace(/[^a-z0-9\s-]/g, "")
      .trim()
      .replace(/[\s-]+/g, "-")
      .replace(/^-+|-+$/g, "")
      .slice(0, 30)
      .replace(/-+$/g, "");
    form.setValue("slug", suggested, { shouldValidate: false });
  }, [orgName, slugEdited, form]);

  // Live slug availability (debounced) against POST /api/v1/auth/slug-check.
  // All state updates happen inside the timer callback (never synchronously in
  // the effect body), so a slug edit cannot cascade renders.
  useEffect(() => {
    const value = slug.trim().toLowerCase();
    let cancelled = false;
    const timer = setTimeout(async () => {
      if (!SLUG_REGEX.test(value)) {
        setSlugCheck({ state: "idle" });
        return;
      }
      setSlugCheck({ state: "checking" });
      try {
        const res = await api.post<{ available: boolean; error?: string }>("/api/v1/auth/slug-check", { slug: value });
        if (cancelled) return;
        setSlugCheck(
          res.available
            ? { state: "available" }
            : { state: "unavailable", message: res.error ?? `"${value}" is already in use.` }
        );
      } catch {
        // Surface the failure; goToAccount already allows continuing, and the
        // server re-checks the slug on submit.
        if (!cancelled) setSlugCheck({ state: "failed" });
      }
    }, 450);
    return () => {
      cancelled = true;
      clearTimeout(timer);
    };
  }, [slug]);

  const goToTeamSize = async () => {
    setStepError(null);
    const ok = await form.trigger(["orgName", "slug"]);
    if (!ok) return;
    // "failed" means the availability probe itself errored (network/5xx): let
    // the user continue and let the authoritative check run on submit.
    // "checking" and "unavailable" still block.
    if (slugCheck.state === "checking" || slugCheck.state === "unavailable") {
      form.setFocus("slug");
      return;
    }
    setStep(1);
  };

  const onSubmit = async (values: SignupValues) => {
    setStepError(null);
    setSubmitting(true);
    const slug = values.slug.trim().toLowerCase();
    try {
      await api.post<TenantSessionPayload>("/api/v1/auth/signup", {
        orgName: values.orgName.trim(),
        slug,
        name: values.name.trim(),
        email: values.email.trim().toLowerCase(),
        password: values.password,
        // Self-serve signup always starts on the free plan; the plan question
        // is deferred until the owner has seen the product (Billing).
        planKey: SELF_SERVE_PLAN_KEY,
      });
      // Canonical onboarding: the workspace lives ONLY on its own
      // subdomain ({slug}.<base> / {slug}.localhost). Send the browser
      // there for a fresh sign-in on the company's dedicated login page
      // instead of landing on the apex/localhost host (the auto-login
      // cookie set above is host-only to this host and won't carry over).
      // Foreign single-host sandboxes (no base domain, non-localhost host)
      // keep the in-place auto-login/workspace behavior.
      const target = tenantSubdomainLoginUrl(slug);
      if (target) {
        window.location.replace(target);
        return;
      }
      await useSessionStore.getState().refresh();
      toast.success("Your workspace is ready");
      navigate("/app");
    } catch (err) {
      if (err instanceof ApiClientError) {
        if (err.status === 409 && (err.code === "SLUG_TAKEN" || err.code === "CONFLICT")) {
          // Slug availability is public (the live probe asks the same question),
          // so naming the address is safe; the copy is ours, not the backend's.
          const message = `"${slug}" is already in use.`;
          setSlugCheck({ state: "unavailable", message });
          setStepError(message);
          setStep(0);
        } else if (err.status === 422) {
          // Field-level validation messages are safe to show: they describe
          // the submitted values, not whether an account already exists.
          const issues = (err.details as { issues?: ValidationIssue[] } | undefined)?.issues;
          setStepError(issues?.length ? issues.map((i) => i.message).join(" ") : authErrorMessage(err, "signup"));
          if (issues?.some((i) => i.path === "slug" || i.path === "orgName")) setStep(0);
        } else {
          // 409 (other than slug) and 429: neutral copy only. Echoing the
          // backend message here would confirm a registered email address.
          const message = authErrorMessage(err, "signup");
          setStepError(message);
          toast.error(message);
        }
      } else {
        setStepError("Something went wrong while provisioning your workspace. Please try again.");
      }
    } finally {
      setSubmitting(false);
    }
  };

  const activeStep = submitting ? 4 : step; // "Done" lights up while provisioning

  return (
    <div className="min-h-screen bg-muted/30">
      <main id="main-content" className="mx-auto flex w-full max-w-2xl flex-col px-4 pb-16 pt-8 sm:px-6 sm:pt-10">
        <div className="flex items-center justify-between">
          <button
            type="button"
            onClick={() => (step === 0 ? navigate("/") : setStep(step - 1))}
            disabled={submitting}
            className="inline-flex items-center gap-1 rounded-sm px-1 py-0.5 text-sm font-medium text-muted-foreground transition-colors hover:text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring disabled:opacity-50"
          >
            <ArrowLeft className="h-4 w-4" aria-hidden="true" />
            {step === 0 ? "Back to website" : "Back"}
          </button>
          <Logo />
        </div>

        <h1 className="sr-only">Create your WorkZen HR workspace</h1>

        <StepIndicator active={activeStep} />

        <Card className="p-0 shadow-xs">
          <CardContent className="p-5 sm:p-8">
            <Form {...form}>
              {step === 0 && (
                <WorkspaceStep
                  form={form}
                  slug={slug}
                  slugCheck={slugCheck}
                  stepError={stepError}
                  submitting={submitting}
                  onSlugEdited={() => setSlugEdited(true)}
                  onBack={() => navigate("/")}
                  onContinue={goToTeamSize}
                />
              )}

              {step === 1 && (
                <TeamSizeStep
                  seats={seats}
                  onSeatsChange={setSeats}
                  onBack={() => setStep(0)}
                  onContinue={() => setStep(2)}
                  submitting={submitting}
                />
              )}

              {step === 2 && (
                <AccountStep
                  form={form}
                  submitting={submitting}
                  stepError={stepError}
                  showPassword={showPassword}
                  setShowPassword={setShowPassword}
                  passwordStrong={passwordStrong}
                  requestedPlan={requestedPlan || undefined}
                  onBack={() => setStep(1)}
                  onSubmit={onSubmit}
                />
              )}
            </Form>
          </CardContent>
        </Card>

        <p className="mt-6 text-center text-xs text-muted-foreground">
          By continuing you agree to our{" "}
          <Link to="/terms" className="font-medium underline underline-offset-2 hover:text-foreground">
            terms
          </Link>
          .
        </p>
      </main>
    </div>
  );
}
