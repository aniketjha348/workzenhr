import type { Metadata } from "next";
import AppRoot from "@/components/layout/AppRoot";

// Internal destination for the path-based product SPA rewrite. The browser
// URL remains the original application path (for example /app or /login),
// which the client router reads after hydration. This route is not a public
// landing page and must never be indexed.
export const metadata: Metadata = {
  title: "WorkZen HR Workspace",
  robots: { index: false, follow: false },
};

export const instant = false;

export default function SpaEntry() {
  return (
    <>
      <noscript>
        <div className="mx-auto flex min-h-screen max-w-xl flex-col items-center justify-center gap-4 px-6 text-center">
          <h1 className="text-2xl font-semibold tracking-tight">
            JavaScript is required for the WorkZen HR workspace
          </h1>
          <p className="text-sm leading-relaxed text-muted-foreground">
            Signing in, the employee workspace and the demo request form need JavaScript. You can
            still explore WorkZen HR and read our legal and trust pages:
          </p>
          <nav aria-label="Public pages" className="flex flex-wrap justify-center gap-x-4 gap-y-2 text-sm">
            <a className="underline underline-offset-4" href="/">
              Home
            </a>
            <a className="underline underline-offset-4" href="/hrms-software">
              HRMS features
            </a>
            <a className="underline underline-offset-4" href="/payroll-software-india">
              Payroll software
            </a>
            <a className="underline underline-offset-4" href="/pricing">
              Pricing
            </a>
            <a className="underline underline-offset-4" href="/privacy">
              Privacy
            </a>
            <a className="underline underline-offset-4" href="/terms">
              Terms
            </a>
            <a className="underline underline-offset-4" href="/security">
              Security
            </a>
            <a className="underline underline-offset-4" href="/dpa">
              DPA
            </a>
          </nav>
          <p className="text-sm text-muted-foreground">
            Need help? Email{" "}
            <a className="underline underline-offset-4" href="mailto:support@workzenhr.in">
              support@workzenhr.in
            </a>
            .
          </p>
        </div>
      </noscript>
      <AppRoot />
    </>
  );
}
