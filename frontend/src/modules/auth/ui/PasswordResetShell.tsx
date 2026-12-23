"use client";

// Shared frame for the self-service password reset pages (issue #32).
// The tenant surface reuses the split login screen (form left, brand panel
// right); the platform surface keeps the internal console card styling so a
// reset link opened from the operator email never looks like the tenant app.
import type { ReactNode } from "react";
import { ShieldCheck } from "lucide-react";
import { Logo } from "@/components/shared/Logo";
import { APP_NAME } from "@/config/app";
import { LoginBrandPanel } from "./LoginBrandPanel";

export type AuthSurface = "tenant" | "platform";

export function PasswordResetShell({
  surface,
  title,
  description,
  children,
}: {
  surface: AuthSurface;
  title: string;
  description: string;
  children: ReactNode;
}) {
  if (surface === "platform") {
    return (
      <div id="main-content" className="flex min-h-screen items-center justify-center bg-neutral-subtle px-4 py-10">
        <div className="w-full max-w-sm space-y-5">
          <div className="rounded-lg border border-border bg-card p-6 shadow-pop sm:p-8">
            <div className="flex items-center gap-3.5">
              <span className="flex h-11 w-11 shrink-0 items-center justify-center rounded-lg bg-primary text-primary-foreground">
                <ShieldCheck className="h-5 w-5" aria-hidden="true" />
              </span>
              <div>
                <p className="text-lg font-semibold tracking-tight text-foreground">{APP_NAME} Platform</p>
                <p className="text-xs text-muted-foreground">Internal administration console</p>
              </div>
            </div>
            <div className="mt-6 space-y-1.5">
              <h1 className="text-base font-semibold tracking-tight text-foreground">{title}</h1>
              <p className="text-sm text-muted-foreground">{description}</p>
            </div>
            <div className="mt-6">{children}</div>
          </div>
        </div>
      </div>
    );
  }

  return (
    <div id="main-content" className="flex min-h-screen bg-background">
      <div className="flex w-full flex-col lg:w-[480px] lg:shrink-0 lg:border-r">
        <div className="mx-auto flex w-full max-w-sm flex-1 flex-col justify-center gap-7 px-6 py-10 sm:px-8">
          <div className="space-y-3">
            <Logo />
            <div>
              <h1 className="text-xl font-semibold tracking-tight">{title}</h1>
              <p className="mt-1 text-sm text-muted-foreground">{description}</p>
            </div>
          </div>
          {children}
        </div>
      </div>
      <LoginBrandPanel />
    </div>
  );
}

/** Internal paths for the current surface (subdomain prefixes included). */
export function passwordResetPaths(surface: AuthSurface) {
  return surface === "platform"
    ? { login: "/admin/login", forgot: "/admin/forgot-password" }
    : { login: "/login", forgot: "/forgot-password" };
}
