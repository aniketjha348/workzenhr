import { afterEach, describe, expect, spyOn, test } from "bun:test";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";

import ForgotPasswordPage from "@/modules/auth/ui/ForgotPasswordPage";
import ResetPasswordPage from "@/modules/auth/ui/ResetPasswordPage";
import LoginPage from "@/modules/auth/ui/LoginPage";
import PlatformLoginPage from "@/modules/auth/ui/PlatformLoginPage";
import { api, ApiClientError } from "@/shared/middleware/client-api.client";

// Issue #32: self-service reset UI. The request page must show the same
// neutral confirmation for every email; the reset page must validate the
// strength rule, redeem the token once and fall back to a friendly recovery
// state for an expired/used link.

type Restore = () => void;
const restores: Restore[] = [];
afterEach(() => {
  while (restores.length) restores.pop()!();
  window.history.pushState(null, "", "/");
});

function mockPost(impl: (...args: unknown[]) => Promise<unknown>) {
  const spy = spyOn(api, "post").mockImplementation(impl as never);
  restores.push(() => spy.mockRestore());
  return spy;
}

describe("ForgotPasswordPage", () => {
  test("submits the email and shows the neutral confirmation", async () => {
    const spy = mockPost(async () => ({ accepted: true, message: "neutral" }));
    render(<ForgotPasswordPage surface="tenant" />);

    fireEvent.change(screen.getByLabelText("Work email"), {
      target: { value: "ghost@corp.test" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Send reset link" }));

    expect(await screen.findByText(/If an account exists for/i)).not.toBeNull();
    expect(screen.getByText("ghost@corp.test")).not.toBeNull();
    expect(spy).toHaveBeenCalledWith("/api/v1/auth/forgot-password", {
      email: "ghost@corp.test",
    });
  });

  test("surfaces transport/rate-limit errors instead of a fake success", async () => {
    mockPost(async () => {
      throw new ApiClientError(429, "RATE_LIMITED", "Too many reset requests. Try again later.");
    });
    render(<ForgotPasswordPage surface="platform" />);

    fireEvent.change(screen.getByLabelText("Email"), {
      target: { value: "op@workzenhr.test" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Send reset link" }));

    expect(await screen.findByText("Too many attempts. Wait a few minutes and try again.")).not.toBeNull();
    expect(screen.queryByText("Too many reset requests. Try again later.")).toBeNull();
    expect(screen.queryByText(/If an account exists for/i)).toBeNull();
  });
});

describe("ResetPasswordPage", () => {
  test("a missing token opens the recovery state instead of a dead form", () => {
    render(<ResetPasswordPage surface="tenant" token="" />);
    expect(screen.getByText(/invalid or has expired/i)).not.toBeNull();
    expect(screen.getByRole("button", { name: "Request a new link" })).not.toBeNull();
    expect(screen.queryByLabelText("New password")).toBeNull();
  });

  test("rejects a mismatched confirmation before calling the API", async () => {
    const spy = mockPost(async () => ({ reset: true }));
    render(<ResetPasswordPage surface="tenant" token="raw-token" />);

    fireEvent.change(screen.getByLabelText("New password"), {
      target: { value: "newPass123" },
    });
    fireEvent.change(screen.getByLabelText("Confirm new password"), {
      target: { value: "newPass124" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Reset password" }));

    expect(await screen.findByText("Passwords do not match.")).not.toBeNull();
    expect(spy).not.toHaveBeenCalled();
  });

  test("shows the strength meter and redeems the token once, then returns to sign in", async () => {
    const spy = mockPost(async () => ({ reset: true, message: "ok" }));
    window.history.pushState(null, "", "/reset-password?token=raw-token");
    render(<ResetPasswordPage surface="tenant" token="raw-token" />);

    fireEvent.change(screen.getByLabelText("New password"), {
      target: { value: "newPass123!" },
    });
    expect(screen.getByText("Strong")).not.toBeNull();
    fireEvent.change(screen.getByLabelText("Confirm new password"), {
      target: { value: "newPass123!" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Reset password" }));

    await waitFor(() =>
      expect(spy).toHaveBeenCalledWith("/api/v1/auth/reset-password", {
        token: "raw-token",
        newPassword: "newPass123!",
      }),
    );
    await waitFor(() => expect(window.location.pathname).toBe("/login"));
  });

  test("an expired or already-used token switches to the recovery state", async () => {
    mockPost(async () => {
      throw new ApiClientError(
        400,
        "VALIDATION_FAILED",
        "This password reset link is invalid or has expired.",
      );
    });
    render(<ResetPasswordPage surface="platform" token="used-token" />);

    fireEvent.change(screen.getByLabelText("New password"), {
      target: { value: "newPass123" },
    });
    fireEvent.change(screen.getByLabelText("Confirm new password"), {
      target: { value: "newPass123" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Reset password" }));

    expect(await screen.findByText(/Request a new link to continue/i)).not.toBeNull();
    expect(screen.queryByLabelText("New password")).toBeNull();
  });

  test("a rejected password rule shows fixed copy instead of backend wording", async () => {
    mockPost(async () => {
      throw new ApiClientError(
        422,
        "VALIDATION_FAILED",
        "New password must differ from the current password.",
      );
    });
    render(<ResetPasswordPage surface="tenant" token="raw-token" />);

    fireEvent.change(screen.getByLabelText("New password"), {
      target: { value: "newPass123" },
    });
    fireEvent.change(screen.getByLabelText("Confirm new password"), {
      target: { value: "newPass123" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Reset password" }));

    expect(await screen.findByText(/Choose a password you haven't used before/)).not.toBeNull();
    expect(screen.queryByText("New password must differ from the current password.")).toBeNull();
  });
});

describe("login entry points", () => {
  test("tenant sign-in links to the workspace forgot-password page", () => {
    render(<LoginPage />);
    const link = screen.getByRole("link", { name: "Forgot password?" });
    expect(link.getAttribute("href")).toBe("/forgot-password");
  });

  test("platform sign-in links to the console forgot-password page", () => {
    render(<PlatformLoginPage />);
    const link = screen.getByRole("link", { name: "Forgot password?" });
    expect(link.getAttribute("href")).toBe("/admin/forgot-password");
  });
});
