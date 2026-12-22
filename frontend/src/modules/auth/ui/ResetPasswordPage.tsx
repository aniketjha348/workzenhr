"use client";

// WorkZen HR — self-service password reset completion (issue #32).
// Opened from the emailed single-use link (`?token=...`). Validates the token
// server-side, enforces the same strength rule as change-password, then sends
// the user back to sign in. An expired, used or foreign-tenant token shows a
// friendly "request a new link" state instead of a dead form.
import { useState } from "react";
import { useForm, useWatch } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { ArrowLeft, CircleAlert, Eye, EyeOff, KeyRound } from "lucide-react";
import { toast } from "sonner";
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Form, FormControl, FormField, FormItem, FormLabel, FormMessage } from "@/components/ui/form";
import { Input } from "@/components/ui/input";
import { Progress } from "@/components/ui/progress";
import { MutButton } from "@/components/shared/MutButton";
import { Link, navigate } from "@/components/layout/router.client";
import { api, ApiClientError } from "@/shared/middleware/client-api.client";
import { authErrorMessage } from "@/modules/auth/services/auth-error-copy";
import { evaluatePasswordStrength } from "@/modules/auth/services/password-strength";
import { PasswordResetShell, passwordResetPaths, type AuthSurface } from "./PasswordResetShell";

const resetSchema = z
  .object({
    newPassword: z
      .string()
      .min(8, "Use at least 8 characters.")
      .max(72, "Use at most 72 characters.")
      .regex(/[A-Za-z]/, "Include at least one letter.")
      .regex(/\d/, "Include at least one number."),
    confirmPassword: z.string().min(1, "Re-enter the new password."),
  })
  .refine((values) => values.newPassword === values.confirmPassword, {
    path: ["confirmPassword"],
    message: "Passwords do not match.",
  });
type ResetValues = z.infer<typeof resetSchema>;

export default function ResetPasswordPage({
  surface = "tenant",
  token = "",
}: {
  surface?: AuthSurface;
  token?: string;
}) {
  const [submitting, setSubmitting] = useState(false);
  const [serverError, setServerError] = useState<string | null>(null);
  const [showPasswords, setShowPasswords] = useState(false);
  // A missing token can never be redeemed; show the recovery state directly.
  const [invalidLink, setInvalidLink] = useState(() => token.trim().length === 0);
  const paths = passwordResetPaths(surface);

  const form = useForm<ResetValues>({
    resolver: zodResolver(resetSchema),
    defaultValues: { newPassword: "", confirmPassword: "" },
  });
  const password = useWatch({ control: form.control, name: "newPassword" }) ?? "";
  const strength = evaluatePasswordStrength(password);
  const strengthTone =
    strength.label === "Strong"
      ? "text-success"
      : strength.label === "Good"
        ? "text-info"
        : "text-destructive";

  const onSubmit = async (values: ResetValues) => {
    setServerError(null);
    setSubmitting(true);
    try {
      await api.post("/api/v1/auth/reset-password", {
        token,
        newPassword: values.newPassword,
      });
      toast.success("Password reset. Sign in with your new password.");
      navigate(paths.login, { replace: true });
    } catch (err) {
      // 400 = unknown/expired/used token (the backend's only 400 on this
      // route); 422 = password rule (e.g. same as current) stays retryable.
      if (err instanceof ApiClientError && err.status === 400) {
        setInvalidLink(true);
      } else {
        setServerError(authErrorMessage(err, "reset"));
      }
    } finally {
      setSubmitting(false);
    }
  };

  if (invalidLink) {
    return (
      <PasswordResetShell
        surface={surface}
        title="Reset link invalid or expired"
        description="Reset links are single-use and expire 30 minutes after they are sent."
      >
        <div className="space-y-4">
          <Alert variant="destructive" aria-live="polite">
            <CircleAlert aria-hidden="true" />
            <AlertTitle>We couldn&apos;t verify this link</AlertTitle>
            <AlertDescription>
              This password reset link is invalid or has expired. Request a new link to continue.
            </AlertDescription>
          </Alert>
          <MutButton type="button" size="lg" className="w-full" onClick={() => navigate(paths.forgot)}>
            Request a new link
          </MutButton>
          <Link
            to={paths.login}
            className="mx-auto flex w-fit items-center gap-1 rounded-sm px-1 py-0.5 text-xs text-muted-foreground transition-colors hover:text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
          >
            <ArrowLeft className="h-3.5 w-3.5" aria-hidden="true" /> Back to sign in
          </Link>
        </div>
      </PasswordResetShell>
    );
  }

  return (
    <PasswordResetShell
      surface={surface}
      title="Choose a new password"
      description="Pick a password you haven't used before. You'll be signed out everywhere after it changes."
    >
      <div className="space-y-4">
        {serverError && (
          <Alert variant="destructive" aria-live="polite">
            <CircleAlert aria-hidden="true" />
            <AlertTitle>Couldn&apos;t reset the password</AlertTitle>
            <AlertDescription>{serverError}</AlertDescription>
          </Alert>
        )}

        <Form {...form}>
          <form onSubmit={form.handleSubmit(onSubmit)} className="space-y-4" noValidate>
            <FormField
              control={form.control}
              name="newPassword"
              render={({ field }) => (
                <FormItem>
                  <div className="flex items-center justify-between gap-2">
                    <FormLabel>New password</FormLabel>
                    <button
                      type="button"
                      data-compact=""
                      onClick={() => setShowPasswords((value) => !value)}
                      aria-pressed={showPasswords}
                      className="inline-flex items-center gap-1 rounded-sm text-xs text-muted-foreground transition-colors hover:text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
                    >
                      {showPasswords ? (
                        <>
                          <EyeOff className="h-3.5 w-3.5" aria-hidden="true" /> Hide passwords
                        </>
                      ) : (
                        <>
                          <Eye className="h-3.5 w-3.5" aria-hidden="true" /> Show passwords
                        </>
                      )}
                    </button>
                  </div>
                  <FormControl>
                    <Input
                      type={showPasswords ? "text" : "password"}
                      autoComplete="new-password"
                      className="h-10"
                      {...field}
                    />
                  </FormControl>
                  {password.length > 0 && (
                    <div className="space-y-1.5">
                      <div className="flex items-center justify-between gap-2 text-xs">
                        <span className="text-muted-foreground">Password strength</span>
                        <span className={strengthTone} aria-live="polite">
                          {strength.label}
                        </span>
                      </div>
                      <Progress
                        value={strength.score}
                        max={4}
                        aria-label={`Password strength: ${strength.label}`}
                        className="h-1.5"
                      />
                    </div>
                  )}
                  <p className="text-xs text-muted-foreground">
                    At least 8 characters, with letters and numbers.
                  </p>
                  <FormMessage />
                </FormItem>
              )}
            />

            <FormField
              control={form.control}
              name="confirmPassword"
              render={({ field }) => (
                <FormItem>
                  <FormLabel>Confirm new password</FormLabel>
                  <FormControl>
                    <Input
                      type={showPasswords ? "text" : "password"}
                      autoComplete="new-password"
                      className="h-10"
                      {...field}
                    />
                  </FormControl>
                  <FormMessage />
                </FormItem>
              )}
            />

            <MutButton type="submit" size="lg" className="w-full" loading={submitting}>
              <KeyRound className="h-4 w-4" aria-hidden="true" /> Reset password
            </MutButton>
          </form>
        </Form>

        <Link
          to={paths.login}
          className="mx-auto flex w-fit items-center gap-1 rounded-sm px-1 py-0.5 text-xs text-muted-foreground transition-colors hover:text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
        >
          <ArrowLeft className="h-3.5 w-3.5" aria-hidden="true" /> Back to sign in
        </Link>
      </div>
    </PasswordResetShell>
  );
}
