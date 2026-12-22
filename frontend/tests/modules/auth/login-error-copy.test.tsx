import { afterEach, describe, expect, spyOn, test } from "bun:test";
import { fireEvent, render, screen } from "@testing-library/react";

import LoginPage from "@/modules/auth/ui/LoginPage";
import PlatformLoginPage from "@/modules/auth/ui/PlatformLoginPage";
import { api, ApiClientError } from "@/shared/middleware/client-api.client";

// Auth error leakage: a login form must not become an account-existence
// oracle. Every credential rejection shows the same sentence, backend wording
// never reaches the page, and a rejected second-factor code is named as such.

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

function fillTenantCredentials() {
  fireEvent.change(screen.getByLabelText("Work email"), {
    target: { value: "ghost@acme.test" },
  });
  // The password field is wrapped by FormControl, so the label id lands on the
  // wrapper div; query the input by its placeholder instead.
  fireEvent.change(screen.getByPlaceholderText("••••••••"), {
    target: { value: "wrong-pass-1" },
  });
  fireEvent.click(screen.getByRole("button", { name: "Sign in" }));
}

describe("login error copy", () => {
  test("tenant login hides account state behind one credential sentence", async () => {
    const backendMessage = "This account has been deactivated. Contact your workspace admin.";
    mockPost(async () => {
      throw new ApiClientError(403, "FORBIDDEN", backendMessage);
    });
    render(<LoginPage />);

    fillTenantCredentials();

    expect(await screen.findByText("Email or password is incorrect.")).not.toBeNull();
    expect(screen.queryByText(backendMessage)).toBeNull();
    expect(screen.queryByText(/deactivated/i)).toBeNull();
  });

  test("a rejected authenticator code asks for the code again, not the password", async () => {
    let calls = 0;
    const spy = mockPost(async () => {
      calls += 1;
      if (calls === 1) {
        throw new ApiClientError(
          401,
          "MFA_REQUIRED",
          "Enter the 6-digit code from your authenticator app.",
        );
      }
      throw new ApiClientError(401, "UNAUTHORIZED", "Incorrect workspace, email or password.");
    });
    render(<LoginPage />);

    fillTenantCredentials();
    const codeInput = await screen.findByLabelText("Authenticator code");
    fireEvent.change(codeInput, { target: { value: "123456" } });
    fireEvent.click(screen.getByRole("button", { name: "Verify & sign in" }));

    expect(await screen.findByText("That code is incorrect. Try again.")).not.toBeNull();
    expect(screen.queryByText("Email or password is incorrect.")).toBeNull();
    expect(spy).toHaveBeenCalledTimes(2);
  });

  test("platform login hides a deactivated account behind the same sentence", async () => {
    const backendMessage = "This account has been deactivated.";
    mockPost(async () => {
      throw new ApiClientError(403, "FORBIDDEN", backendMessage);
    });
    render(<PlatformLoginPage />);

    fireEvent.change(screen.getByLabelText("Email"), {
      target: { value: "op@workzenhr.test" },
    });
    fireEvent.change(screen.getByLabelText("Password"), {
      target: { value: "wrong-pass-1" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Sign in" }));

    expect(await screen.findByText("Email or password is incorrect.")).not.toBeNull();
    expect(screen.queryByText(backendMessage)).toBeNull();
  });
});
