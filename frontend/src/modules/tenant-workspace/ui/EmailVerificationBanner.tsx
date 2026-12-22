"use client";

// Delivery-aware honesty banner: the email is unverified but the workspace
// stays usable (no verification mail was ever delivered), so instead of
// gating the app we prompt the owner to verify and set expectations.

import { Link } from "@/components/layout/router.client";

export function EmailVerificationBanner() {
  return (
    <div
      role="status"
      className="rounded-lg border border-warning/30 bg-warning-subtle px-4 py-2 text-xs font-medium text-warning-foreground dark:text-warning"
    >
      Your email isn't verified yet. Some account actions may be limited.{" "}
      <Link to="/verify-email" className="font-semibold underline underline-offset-2">
        Verify email
      </Link>
    </div>
  );
}
