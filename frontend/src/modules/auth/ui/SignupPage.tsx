"use client";

// WorkZen HR — self-serve signup (#/signup): a 4-step wizard
// (Plan → Workspace → Your account → Done) that provisions a new tenant.
import { useEffect, useState } from "react";
import { useForm, useWatch } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { useQuery } from "@tanstack/react-query";
import { ArrowLeft } from "lucide-react";
import { toast } from "sonner";
import { Logo } from "@/components/shared/Logo";
import { Card, CardContent } from "@/components/ui/card";
import { Form } from "@/components/ui/form";
import { SLUG_REGEX } from "@/shared/constants/app-constants";
import { api, ApiClientError } from "@/shared/middleware/client-api.client";
import { navigate, Link, type RouteInfo } from "@/components/layout/router.client";
import { useSessionStore } from "@/modules/auth/services/session-store.client";
import type { PlanDTO } from "@/modules/billing/types";
import type { TenantSessionPayload } from "@/modules/auth/types";
import { AccountStep } from "./signup/AccountStep";
import { PlanStep } from "./signup/PlanStep";
import { StepIndicator } from "./signup/StepIndicator";
import { WorkspaceStep } from "./signup/WorkspaceStep";
import {
  FALLBACK_PLANS,
  signupSchema,
  type SignupPlan,
  type SignupValues,
  type SlugCheck,
  type ValidationIssue,
} from "./signup/signup-schema";
import { tenantSubdomainLoginUrl } from "./signup/tenant-subdomain";

export default function SignupPage({ route }: { route: RouteInfo }) {
  const [step, setStep] = useState(0); // 0 Plan · 1 Workspace · 2 Your account
  const [submitting, setSubmitting] = useState(false);
  const [stepError, setStepError] = useState<string | null>(null);
  const [showPassword, setShowPassword] = useState(false);
  const [slugEdited, setSlugEdited] = useState(false);
  const [slugCheck, setSlugCheck] = useState<SlugCheck>({ state: "idle" });

  const form = useForm<SignupValues>({
    resolver: zodResolver(signupSchema),
    mode: "onTouched",
    defaultValues: { orgName: "", slug: "", industry: "", companySize: "", name: "", email: "", password: "", confirm: "" },
  });

  // Live plans (public endpoint) with a constant fallback so the wizard never blocks.
  const { data: plansData } = useQuery({
    queryKey: ["public-plans"],
    queryFn: () => api.get<{ rows: PlanDTO[] }>("/api/v1/public/plans"),
  });
  const plans: SignupPlan[] = plansData?.rows?.length ? plansData.rows : FALLBACK_PLANS;

  // ?plan=<key> preselects a plan, but self-serve signup can only provision
  // the free plan (paid plans require verified payment — the API rejects
  // them), so the default selection is the free plan, never a paid one.
  const [planKey, setPlanKey] = useState<string>(() => {
    const requested = route.query.plan?.trim().toLowerCase() ?? "";
    return FALLBACK_PLANS.some((p) => p.key === requested && p.priceMonthly === 0) ? requested : "starter";
  });

  // Keep the selection valid once the live plan list arrives by deriving the
  // effective key during render instead of syncing state in an effect.
  const effectivePlanKey = plans.some((p) => p.key === planKey)
    ? planKey
    : (plans.find((p) => p.priceMonthly === 0)?.key ?? plans.find((p) => p.isPopular)?.key ?? plans[0]?.key ?? planKey);
  const effectivePlan = plans.find((p) => p.key === effectivePlanKey);
  const paidPlanSelected = !!effectivePlan && effectivePlan.priceMonthly > 0;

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
        if (!cancelled) setSlugCheck({ state: "idle" }); // transient — the server re-checks on submit
      }
    }, 450);
    return () => {
      cancelled = true;
      clearTimeout(timer);
    };
  }, [slug]);

  const goToAccount = async () => {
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
    setStep(2);
  };

  const onSubmit = async (values: SignupValues) => {
    setStepError(null);
    // Paid plans cannot be provisioned without verified payment (the API
    // enforces this too); send the user back to pick the free plan instead
    // of failing after a provisioning attempt.
    if (paidPlanSelected) {
      setStepError("Paid plans require payment before activation. Go back and choose the free Starter plan to create your workspace now.");
      return;
    }
    setSubmitting(true);
    const slug = values.slug.trim().toLowerCase();
    try {
      await api.post<TenantSessionPayload>("/api/v1/auth/signup", {
        orgName: values.orgName.trim(),
        slug,
        name: values.name.trim(),
        email: values.email.trim().toLowerCase(),
        password: values.password,
        planKey: effectivePlanKey,
        industry: values.industry || undefined,
        companySize: values.companySize || undefined,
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
        if (err.status === 409 && err.code === "SLUG_TAKEN") {
          setSlugCheck({ state: "unavailable", message: err.message });
          setStepError(err.message);
          setStep(1);
        } else if (err.status === 422) {
          const issues = (err.details as { issues?: ValidationIssue[] } | undefined)?.issues;
          setStepError(issues?.length ? issues.map((i) => i.message).join(" ") : err.message);
          if (issues?.some((i) => i.path === "slug" || i.path === "orgName")) setStep(1);
        } else {
          // 429 rate limited, or anything unexpected.
          setStepError(err.message);
          toast.error(err.message);
        }
      } else {
        setStepError("Something went wrong while provisioning your workspace. Please try again.");
      }
    } finally {
      setSubmitting(false);
    }
  };

  const activeStep = submitting ? 3 : step; // "Done" lights up while provisioning

  return (
    <div className="min-h-screen bg-muted/30">
      <main className="mx-auto flex w-full max-w-2xl flex-col px-4 pb-16 pt-8 sm:px-6 sm:pt-10">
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

        <Card className="shadow-xs">
          <CardContent className="p-5 sm:p-8">
            <Form {...form}>
              {step === 0 && (
                <PlanStep
                  plans={plans}
                  effectivePlanKey={effectivePlanKey}
                  onSelectPlan={setPlanKey}
                  onContinue={() => setStep(1)}
                />
              )}

              {step === 1 && (
                <WorkspaceStep
                  form={form}
                  slug={slug}
                  slugCheck={slugCheck}
                  stepError={stepError}
                  submitting={submitting}
                  onSlugEdited={() => setSlugEdited(true)}
                  onBack={() => setStep(0)}
                  onContinue={goToAccount}
                />
              )}

              {step === 2 && (
                <AccountStep
                  form={form}
                  submitting={submitting}
                  paidPlanSelected={paidPlanSelected}
                  stepError={stepError}
                  showPassword={showPassword}
                  setShowPassword={setShowPassword}
                  passwordStrong={passwordStrong}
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
