"use client";

// Signup step 2 — Your account (provisioning submit): extracted verbatim
// from `SignupPage.tsx`.
import type { Dispatch, SetStateAction } from "react";
import type { SubmitHandler, UseFormReturn } from "react-hook-form";
import { CircleAlert, Eye, EyeOff, Sparkles } from "lucide-react";
import { cn } from "@/shared/utils/cn";
import { MutButton } from "@/components/shared/MutButton";
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { FormControl, FormField, FormItem, FormLabel, FormMessage } from "@/components/ui/form";
import { Input } from "@/components/ui/input";
import type { SignupValues } from "./signup-schema";

export function AccountStep({
  form,
  submitting,
  stepError,
  showPassword,
  setShowPassword,
  passwordStrong,
  requestedPlan,
  onBack,
  onSubmit,
}: {
  form: UseFormReturn<SignupValues>;
  submitting: boolean;
  stepError: string | null;
  showPassword: boolean;
  setShowPassword: Dispatch<SetStateAction<boolean>>;
  passwordStrong: boolean;
  /** ?plan= deep link from the pricing page, when one was requested. */
  requestedPlan?: string;
  onBack: () => void;
  onSubmit: SubmitHandler<SignupValues>;
}) {
  return (
    <form onSubmit={form.handleSubmit(onSubmit)} className="space-y-6" noValidate>
      <div className="space-y-1">
        <h2 id="signup-step-heading" tabIndex={-1} className="rounded-sm text-lg font-semibold tracking-tight focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring focus-visible:ring-offset-4">Create your account</h2>
        <p className="text-sm text-muted-foreground">
          You&apos;ll be the workspace owner with full administrative access.
        </p>
      </div>

      <p className="flex items-start gap-2 rounded-md border bg-muted/40 px-3 py-2 text-xs text-muted-foreground">
        <Sparkles className="mt-0.5 h-3.5 w-3.5 shrink-0 text-primary-strong" aria-hidden="true" />
        <span>
          You start on the free Starter plan.
          {requestedPlan && requestedPlan !== "starter"
            ? " The paid plan you picked on the pricing page needs a payment step, so it isn't charged here — switch plans under Billing once your workspace is ready."
            : " Upgrade to a paid plan from Billing whenever you're ready."}
        </span>
      </p>

      {stepError && (
        <Alert variant="destructive" role="alert" aria-live="polite">
          <CircleAlert aria-hidden="true" />
          <AlertTitle>Couldn&apos;t create your workspace</AlertTitle>
          <AlertDescription>{stepError}</AlertDescription>
        </Alert>
      )}

      <fieldset disabled={submitting} className="space-y-5">
        <div className="grid gap-5 sm:grid-cols-2">
          <FormField
            control={form.control}
            name="name"
            render={({ field }) => (
              <FormItem>
                <FormLabel>Full name</FormLabel>
                <FormControl>
                  <Input placeholder="Priya Sharma" autoComplete="name" className="h-10" {...field} />
                </FormControl>
                <FormMessage />
              </FormItem>
            )}
          />
          <FormField
            control={form.control}
            name="email"
            render={({ field }) => (
              <FormItem>
                <FormLabel>Work email</FormLabel>
                <FormControl>
                  <Input
                    type="email"
                    placeholder="priya@company.com"
                    autoComplete="email"
                    autoCapitalize="none"
                    autoCorrect="off"
                    spellCheck={false}
                    className="h-10"
                    {...field}
                  />
                </FormControl>
                <FormMessage />
              </FormItem>
            )}
          />
        </div>

        <div className="grid gap-5 sm:grid-cols-2">
          <FormField
            control={form.control}
            name="password"
            render={({ field }) => (
              <FormItem>
                <FormLabel>Password</FormLabel>
                <FormControl>
                  <div className="relative">
                    <Input
                      type={showPassword ? "text" : "password"}
                      placeholder="Create a password"
                      autoComplete="new-password"
                      aria-describedby="signup-password-strength"
                      className="h-10 pr-10"
                      {...field}
                    />
                    <button
                      type="button"
                      data-compact=""
                      onClick={() => setShowPassword((v) => !v)}
                      aria-label={showPassword ? "Hide password" : "Show password"}
                      aria-pressed={showPassword}
                      className="absolute inset-y-0 right-0 flex w-10 items-center justify-center rounded-r-md text-muted-foreground transition-colors hover:text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
                    >
                      {showPassword ? <EyeOff className="h-4 w-4" aria-hidden="true" /> : <Eye className="h-4 w-4" aria-hidden="true" />}
                    </button>
                  </div>
                </FormControl>
                <p
                  id="signup-password-strength"
                  className={cn("text-xs", passwordStrong ? "text-primary-strong" : "text-muted-foreground")}
                >
                  {passwordStrong
                    ? "Good — 8+ characters with letters and numbers."
                    : "Use at least 8 characters with a mix of letters and numbers."}
                </p>
                <FormMessage />
              </FormItem>
            )}
          />
          <FormField
            control={form.control}
            name="confirm"
            render={({ field }) => (
              <FormItem>
                <FormLabel>Confirm password</FormLabel>
                <FormControl>
                  <div className="relative">
                    <Input
                      type={showPassword ? "text" : "password"}
                      placeholder="Repeat your password"
                      autoComplete="new-password"
                      className="h-10 pr-10"
                      {...field}
                    />
                    <button
                      type="button"
                      data-compact=""
                      onClick={() => setShowPassword((v) => !v)}
                      aria-label={showPassword ? "Hide password" : "Show password"}
                      aria-pressed={showPassword}
                      className="absolute inset-y-0 right-0 flex w-10 items-center justify-center rounded-r-md text-muted-foreground transition-colors hover:text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
                    >
                      {showPassword ? <EyeOff className="h-4 w-4" aria-hidden="true" /> : <Eye className="h-4 w-4" aria-hidden="true" />}
                    </button>
                  </div>
                </FormControl>
                <FormMessage />
              </FormItem>
            )}
          />
        </div>
      </fieldset>

      <div className="flex items-center justify-between gap-3 border-t pt-5">
        <Button type="button" variant="outline" onClick={onBack} disabled={submitting}>
          Back
        </Button>
        <MutButton type="submit" loading={submitting}>
          {submitting ? "Provisioning your workspace…" : "Create workspace"}
        </MutButton>
      </div>
    </form>
  );
}
