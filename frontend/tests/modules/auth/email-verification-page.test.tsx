import { afterEach, describe, expect, spyOn, test } from "bun:test";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";

import VerifyEmailPage from "@/modules/auth/ui/VerifyEmailPage";
import { useSessionStore } from "@/modules/auth/services/session-store.client";
import type { MePayload } from "@/modules/auth/types";
import { api, ApiClientError } from "@/shared/middleware/client-api.client";

const restores: Array<() => void> = [];

afterEach(() => {
  while (restores.length) restores.pop()!();
  useSessionStore.setState({ me: null, status: "loading" });
  window.history.pushState(null, "", "/");
});

function mockPost(impl: (...args: unknown[]) => Promise<unknown>) {
  const spy = spyOn(api, "post").mockImplementation(impl as never);
  restores.push(() => spy.mockRestore());
  return spy;
}

function mockGet(impl: (...args: unknown[]) => Promise<unknown>) {
  const spy = spyOn(api, "get").mockImplementation(impl as never);
  restores.push(() => spy.mockRestore());
  return spy;
}

function setSession(user: { emailVerified?: boolean; emailVerificationDelivered?: boolean }) {
  const me: MePayload = {
    userType: "tenant",
    platform: null,
    tenant: {
      userType: "tenant",
      user: {
        id: "u1",
        name: "Owner",
        email: "owner@acme.test",
        role: "OWNER",
        status: "ACTIVE",
        employeeId: null,
        mustChangePassword: false,
        ...user,
      },
      tenant: {
        id: "t1",
        name: "Acme Corp",
        slug: "acme",
        logoText: null,
        brandColor: "#2563EB",
        status: "ACTIVE",
        planName: "Growth",
        planKey: "growth",
        trialEndsAt: null,
        features: {},
        maintenance: null,
      },
      permissions: ["*"],
      planModules: [],
    },
  };
  useSessionStore.setState({ me, status: "ready" });
  return me;
}

describe("VerifyEmailPage", () => {
  test("redeems the token once, removes it from the address bar and confirms the email", async () => {
    const spy = mockPost(async () => ({
      verified: true,
      email: "owner@acme.test",
      token: null,
      emailSent: false,
    }));
    window.history.pushState(null, "", "/verify-email?token=raw-verification-token");

    render(<VerifyEmailPage token="raw-verification-token" />);

    expect(await screen.findByRole("heading", { name: "Email verified" })).not.toBeNull();
    expect(screen.getByText("owner@acme.test")).not.toBeNull();
    expect(spy).toHaveBeenCalledWith("/api/v1/auth/verify-email", {
      token: "raw-verification-token",
    });
    await waitFor(() => {
      expect(window.location.pathname).toBe("/verify-email");
      expect(window.location.search).toBe("");
    });
  });

  test("shows a safe recovery message for an expired or used token", async () => {
    mockPost(async () => {
      throw new ApiClientError(
        400,
        "VALIDATION_FAILED",
        "This verification link is invalid or has expired.",
      );
    });

    render(<VerifyEmailPage token="expired-token" />);

    expect(await screen.findByRole("heading", {
      name: "Verification link invalid or expired",
    })).not.toBeNull();
    expect(screen.getByText("This link may have expired, already been used, or be incomplete.")).not.toBeNull();
  });

  test("allows a transport failure to be retried without restoring the URL token", async () => {
    let calls = 0;
    const spy = mockPost(async () => {
      calls += 1;
      if (calls === 1) throw new Error("network unavailable");
      return { verified: true, email: "owner@acme.test", token: null, emailSent: false };
    });
    window.history.pushState(null, "", "/verify-email?token=retry-token");

    render(<VerifyEmailPage token="retry-token" />);

    const retry = await screen.findByRole("button", { name: "Try again" });
    fireEvent.click(retry);

    expect(await screen.findByRole("heading", { name: "Email verified" })).not.toBeNull();
    expect(spy).toHaveBeenCalledTimes(2);
    expect(window.location.search).toBe("");
  });

  test("shows a resend action for an unverified signed-in workspace owner", async () => {
    setSession({ emailVerified: false, emailVerificationDelivered: true });
    const post = mockPost(async () => ({
      verified: false,
      email: "owner@acme.test",
      token: null,
      emailSent: true,
    }));
    const get = mockGet(async () => useSessionStore.getState().me);

    render(<VerifyEmailPage token="" email="owner@acme.test" />);

    expect(screen.getByRole("heading", {
      name: "Verify your email to unlock your workspace",
    })).not.toBeNull();
    fireEvent.click(screen.getByRole("button", { name: "Resend verification email" }));

    expect(await screen.findByRole("heading", { name: "Verification email sent" })).not.toBeNull();
    expect(post).toHaveBeenCalledWith("/api/v1/auth/resend-verification", {});
    // The resend arms the server gate, so the cached session is refreshed.
    expect(get).toHaveBeenCalledWith("/api/v1/auth/me");
  });

  test("uses non-blocking copy when no verification mail was delivered", () => {
    setSession({ emailVerified: false, emailVerificationDelivered: false });

    render(<VerifyEmailPage token="" email="owner@acme.test" />);

    expect(screen.getByRole("heading", {
      name: "Verify your email to keep full access",
    })).not.toBeNull();
    expect(
      screen.getByText("Your workspace is usable, but some account actions need a verified email."),
    ).not.toBeNull();
  });

  test("does not expose a token when email delivery is unavailable", async () => {
    const spy = mockPost(async () => ({
      verified: false,
      email: "owner@acme.test",
      token: null,
      emailSent: false,
    }));

    render(<VerifyEmailPage token="" email="owner@acme.test" />);
    fireEvent.click(screen.getByRole("button", { name: "Resend verification email" }));

    expect(await screen.findByRole("heading", { name: "Verification temporarily unavailable" })).not.toBeNull();
    expect(screen.getByText(/Email delivery is not configured/)).not.toBeNull();
    expect(spy).toHaveBeenCalledTimes(1);
  });

  test("does not call the API when no token is supplied", async () => {
    const spy = mockPost(async () => ({ verified: true, email: "owner@acme.test" }));
    render(<VerifyEmailPage token="" />);

    expect(screen.getByRole("heading", {
      name: "Verification link invalid or expired",
    })).not.toBeNull();
    expect(spy).not.toHaveBeenCalled();
  });
});
