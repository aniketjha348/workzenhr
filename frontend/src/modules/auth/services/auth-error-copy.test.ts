import { describe, expect, test } from "bun:test";
import { ApiClientError } from "@/shared/middleware/client-api.client";
import { authErrorMessage, secondFactorErrorMessage } from "./auth-error-copy";

const apiError = (status: number, code: string, message: string) =>
  new ApiClientError(status, code, message);

describe("authErrorMessage", () => {
  test("login collapses every credential rejection to one sentence", () => {
    expect(
      authErrorMessage(apiError(401, "UNAUTHORIZED", "No account for this email."), "login"),
    ).toBe("Email or password is incorrect.");
    expect(
      authErrorMessage(
        apiError(401, "UNAUTHORIZED", "Incorrect workspace, email or password."),
        "login",
      ),
    ).toBe("Email or password is incorrect.");
    expect(
      authErrorMessage(apiError(403, "FORBIDDEN", "This account has been deactivated."), "login"),
    ).toBe("Email or password is incorrect.");
  });

  test("signup and reset never confirm an account or echo backend text", () => {
    const backend = "An account with ghost@corp.test already exists.";
    expect(authErrorMessage(apiError(409, "EMAIL_TAKEN", backend), "signup")).toBe(
      "We couldn't create the workspace with those details. Check the values and try again.",
    );
    expect(authErrorMessage(apiError(422, "VALIDATION_FAILED", backend), "signup")).not.toContain(
      "ghost@corp.test",
    );
    expect(authErrorMessage(apiError(401, "UNAUTHORIZED", backend), "reset")).toBe(
      "That didn't work. Check your details and try again.",
    );
  });

  test("rate limit, lockout, outage and network failures get fixed copy", () => {
    expect(authErrorMessage(apiError(429, "RATE_LIMITED", "Too many reset requests."), "reset")).toBe(
      "Too many attempts. Wait a few minutes and try again.",
    );
    expect(
      authErrorMessage(apiError(423, "LOCKED", "Locked for user ghost@corp.test"), "login"),
    ).toBe(
      "This account is temporarily locked. Try again later or contact your workspace administrator.",
    );
    expect(
      authErrorMessage(apiError(503, "INTERNAL_ERROR", "Stack trace: database down"), "login"),
    ).toBe("The service is temporarily unavailable. Try again in a moment.");
    expect(
      authErrorMessage(apiError(0, "NETWORK_ERROR", "Network error — check your connection"), "signup"),
    ).toBe("We couldn't reach the server. Check your connection and try again.");
  });

  test("reset names the password rule without the backend wording", () => {
    expect(
      authErrorMessage(
        apiError(422, "VALIDATION_FAILED", "New password must differ from the current password."),
        "reset",
      ),
    ).toBe(
      "Choose a password you haven't used before. Use at least 8 characters with letters and numbers.",
    );
  });

  test("unknown errors are generic and no status echoes arbitrary messages", () => {
    expect(authErrorMessage(new Error("socket hang up"), "login")).toBe(
      "Something went wrong. Please try again.",
    );
    const secret = "user ghost@corp.test is disabled";
    for (const status of [0, 400, 401, 403, 404, 409, 422, 423, 429, 500, 503]) {
      for (const surface of ["login", "signup", "reset"] as const) {
        const copy = authErrorMessage(apiError(status, "ANY", secret), surface);
        expect(copy).not.toBe(secret);
        expect(copy).not.toContain("ghost@corp.test");
      }
    }
  });
});

describe("secondFactorErrorMessage", () => {
  test("names a rejected code as such on the second-factor step", () => {
    expect(
      secondFactorErrorMessage(
        apiError(401, "UNAUTHORIZED", "Incorrect workspace, email or password."),
      ),
    ).toBe("That code is incorrect. Try again.");
    expect(
      secondFactorErrorMessage(apiError(403, "FORBIDDEN", "This account is temporarily locked.")),
    ).toBe("That code is incorrect. Try again.");
  });

  test("keeps rate-limit, outage and unknown mappings", () => {
    expect(secondFactorErrorMessage(apiError(429, "RATE_LIMITED", "slow down"))).toBe(
      "Too many attempts. Wait a few minutes and try again.",
    );
    expect(
      secondFactorErrorMessage(apiError(503, "MFA_UNAVAILABLE", "Two-factor authentication is unavailable.")),
    ).toBe("The service is temporarily unavailable. Try again in a moment.");
    expect(secondFactorErrorMessage("boom")).toBe("Something went wrong. Please try again.");
  });
});
