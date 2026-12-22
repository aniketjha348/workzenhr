"use client";

// WorkZen HR — self-service "forgot password" request (issue #32).
// The backend always answers with the same neutral acknowledgement, so this
// page shows the same confirmation for every submitted email (no account
// enumeration). Unknown, disabled and ambiguous accounts look identical.
import { useState } from "react";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { ArrowLeft, CircleAlert, MailCheck } from "lucide-react";
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Form, FormControl, FormField, FormItem, FormLabel, FormMessage } from "@/components/ui/form";
import { Input } from "@/components/ui/input";
import { MutButton } from "@/components/shared/MutButton";
import { Link } from "@/components/layout/router.client";
import { api } from "@/shared/middleware/client-api.client";
import { authErrorMessage } from "@/modules/auth/services/auth-error-copy";
import { PasswordResetShell, passwordResetPaths, type AuthSurface } from "./PasswordResetShell";

const forgotSchema = z.object({
  email: z.email("Enter a valid email address."),
});
type ForgotValues = z.infer<typeof forgotSchema>;

export default function ForgotPasswordPage({ surface = "tenant" }: { surface?: AuthSurface }) {
  const [submitting, setSubmitting] = useState(false);
  const [serverError, setServerError] = useState<string | null>(null);
  const [sentTo, setSentTo] = useState<string | null>(null);
  const paths = passwordResetPaths(surface);

  const form = useForm<ForgotValues>({
    resolver: zodResolver(forgotSchema),
    defaultValues: { email: "" },
  });

  const onSubmit = async (values: ForgotValues) => {
    const email = values.email.trim();
    setServerError(null);
    setSubmitting(true);
    try {
      // 202 + neutral body for every input; the page never learns whether the
      // account exists.
      await api.post("/api/v1/auth/forgot-password", { email });
      setSentTo(email);
    } catch (err) {
      // Only transport/rate-limit failures surface here; a real account is
      // indistinguishable from a missing one by design.
      setServerError(authErrorMessage(err, "reset"));
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <PasswordResetShell
      surface={surface}
      title="Reset your password"
      description="Enter the email tied to your account and we'll send you a reset link."
    >
      {sentTo ? (
        <div className="space-y-4">
          <div
            role="status"
            aria-live="polite"
            className="flex items-start gap-3 rounded-md border bg-muted/30 px-3 py-3"
          >
            <MailCheck className="mt-0.5 h-4 w-4 shrink-0 text-success" aria-hidden="true" />
            <div className="space-y-1 text-sm">
              <p className="font-medium">Check your email</p>
              <p className="text-muted-foreground">
                If an account exists for <span className="font-medium text-foreground">{sentTo}</span>, we&apos;ve
                sent password reset instructions. The link expires in 30 minutes and can be used once.
              </p>
            </div>
          </div>
          <MutButton type="button" variant="outline" className="w-full" onClick={() => setSentTo(null)}>
            Use a different email
          </MutButton>
          <Link
            to={paths.login}
            className="mx-auto flex w-fit items-center gap-1 rounded-sm px-1 py-0.5 text-xs text-muted-foreground transition-colors hover:text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
          >
            <ArrowLeft className="h-3.5 w-3.5" aria-hidden="true" /> Back to sign in
          </Link>
        </div>
      ) : (
        <div className="space-y-4">
          {serverError && (
            <Alert variant="destructive" aria-live="polite">
              <CircleAlert aria-hidden="true" />
              <AlertTitle>Couldn&apos;t send the link</AlertTitle>
              <AlertDescription>{serverError}</AlertDescription>
            </Alert>
          )}

          <Form {...form}>
            <form onSubmit={form.handleSubmit(onSubmit)} className="space-y-4" noValidate>
              <FormField
                control={form.control}
                name="email"
                render={({ field }) => (
                  <FormItem>
                    <FormLabel>{surface === "platform" ? "Email" : "Work email"}</FormLabel>
                    <FormControl>
                      <Input
                        type="email"
                        placeholder="you@company.com"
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
              <MutButton type="submit" size="lg" className="w-full" loading={submitting}>
                Send reset link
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
      )}
    </PasswordResetShell>
  );
}
