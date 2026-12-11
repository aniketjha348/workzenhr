"use client";

// WorkZen HR — platform administration login (#/admin/login).
// Deliberately distinct from the tenant experience: a dark, internal console.
import { useState } from "react";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { ArrowLeft, CircleAlert, KeyRound, ShieldCheck } from "lucide-react";
import { toast } from "sonner";
import { MutButton } from "@/components/shared/MutButton";
import { api, ApiClientError } from "@/shared/middleware/client-api.client";
import { navigate } from "@/components/layout/router.client";
import { useSessionStore } from "@/modules/auth/services/session-store.client";
import { APP_NAME } from "@/config/app";
import type { PlatformSessionPayload } from "@/modules/auth/types";

const platformSchema = z.object({
  email: z.email("Enter a valid email address."),
  password: z.string().min(1, "Enter your password."),
});
type PlatformLoginValues = z.infer<typeof platformSchema>;

const inputClassName =
  "h-10 w-full rounded-md border border-border/80 bg-neutral-subtle px-3 text-sm text-neutral-foreground outline-none transition-colors placeholder:text-muted-foreground focus-visible:border-success/25 focus-visible:ring-2 focus-visible:ring-success";

export default function PlatformLoginPage() {
  const [serverError, setServerError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);

  const form = useForm<PlatformLoginValues>({
    resolver: zodResolver(platformSchema),
    defaultValues: { email: "", password: "" },
  });
  const errors = form.formState.errors;

  const onSubmit = async (values: PlatformLoginValues) => {
    setServerError(null);
    setSubmitting(true);
    try {
      await api.post<PlatformSessionPayload>("/api/v1/auth/platform-login", {
        email: values.email.trim().toLowerCase(),
        password: values.password,
      });
      // Re-fetch /auth/me so both authorization domains are in the store.
      await useSessionStore.getState().refresh();
      toast.success("Signed in");
      // Navigate straight to the dashboard: on the platform host "/admin"
      // externalises to "/login" (the current URL), so the router would no-op
      // and the post-login redirect could stall on the login splash.
      navigate("/admin/dashboard");
    } catch (err) {
      setServerError(err instanceof ApiClientError ? err.message : "Something went wrong. Please try again.");
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="flex min-h-screen items-center justify-center bg-neutral-subtle px-4 py-10">
      <div className="w-full max-w-sm space-y-5">
        <div className="rounded-lg border border-border bg-neutral-subtle p-6 shadow-xl shadow-black/40 sm:p-8">
          <div className="flex items-center gap-3.5">
            <span className="flex h-11 w-11 shrink-0 items-center justify-center rounded-lg bg-success text-white">
              <ShieldCheck className="h-5 w-5" />
            </span>
            <div>
              <h1 className="text-lg font-semibold tracking-tight text-neutral-foreground">{APP_NAME} Platform</h1>
              <p className="text-xs text-muted-foreground">Internal administration console</p>
            </div>
          </div>

          {serverError && (
            <div
              role="alert"
              className="mt-6 flex items-start gap-2.5 rounded-md border border-danger/25 bg-danger-subtle px-3 py-2.5 text-sm text-danger"
            >
              <CircleAlert className="mt-0.5 h-4 w-4 shrink-0" />
              <p>{serverError}</p>
            </div>
          )}

          <form onSubmit={form.handleSubmit(onSubmit)} className="mt-6 space-y-4" noValidate>
            <div className="space-y-2">
              <label htmlFor="platform-email" className="text-xs font-medium text-muted-foreground">
                Email
              </label>
              <input
                id="platform-email"
                type="email"
                placeholder="you@company.com"
                autoComplete="email"
                aria-invalid={!!errors.email}
                aria-describedby={errors.email ? "platform-email-error" : undefined}
                className={inputClassName}
                {...form.register("email")}
              />
              {errors.email && <p id="platform-email-error" className="text-xs text-danger">{errors.email.message}</p>}
            </div>

            <div className="space-y-2">
              <label htmlFor="platform-password" className="text-xs font-medium text-muted-foreground">
                Password
              </label>
              <input
                id="platform-password"
                type="password"
                placeholder="••••••••••"
                autoComplete="current-password"
                aria-invalid={!!errors.password}
                aria-describedby={errors.password ? "platform-password-error" : undefined}
                className={inputClassName}
                {...form.register("password")}
              />
              {errors.password && <p id="platform-password-error" className="text-xs text-danger">{errors.password.message}</p>}
            </div>

            <MutButton
              type="submit"
              loading={submitting}
              className="h-10 w-full bg-success text-white hover:bg-success"
            >
              Sign in
            </MutButton>
          </form>
        </div>

        {process.env.NODE_ENV !== "production" && (
          <div className="rounded-lg border border-border bg-neutral-subtle p-4 text-xs leading-relaxed text-muted-foreground">
            <p className="flex items-center gap-1.5 font-medium text-muted-foreground">
              <KeyRound className="h-3.5 w-3.5" /> Demo credentials
            </p>
            <p className="mt-1.5">
              <span className="font-mono text-neutral-foreground">admin@workzenhr.example</span> /{" "}
              <span className="font-mono text-neutral-foreground">Platform@1234</span>
            </p>
          </div>
        )}

        <button
          type="button"
          onClick={() => navigate("/")}
          className="mx-auto flex items-center gap-1 text-xs text-muted-foreground transition-colors hover:text-neutral-foreground"
        >
          <ArrowLeft className="h-3.5 w-3.5" /> Back to website
        </button>
      </div>
    </div>
  );
}
