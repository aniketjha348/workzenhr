import { render, screen } from "@testing-library/react";
import { describe, expect, test } from "bun:test";
import { EmailVerificationBanner } from "@/modules/tenant-workspace/ui/EmailVerificationBanner";

// Delivery-aware honesty: an unverified owner whose workspace stays usable
// (no verification mail was delivered) gets a non-blocking prompt, never the
// verify-page gate. The banner must be announced politely and link there.
describe("EmailVerificationBanner", () => {
  test("prompts the owner to verify with a link to the verify page", () => {
    render(<EmailVerificationBanner />);
    expect(screen.getByRole("status")).toBeTruthy();
    expect(screen.getByRole("link", { name: /verify/i }).getAttribute("href")).toBe("/verify-email");
  });
});
