import { afterEach, describe, expect, spyOn, test } from "bun:test";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";

import SignupPage from "@/modules/auth/ui/SignupPage";
import { api, ApiClientError } from "@/shared/middleware/client-api.client";
import type { RouteInfo } from "@/components/layout/router.client";

// Issue #107 deferred-decision pattern: signup no longer asks for a plan or
// for industry/company size before the user has seen the product. The plan
// question moves to Billing after signup, the other two to Settings.

type Restore = () => void;
const restores: Restore[] = [];
afterEach(() => {
  while (restores.length) restores.pop()!();
  try {
    window.history.pushState(null, "", "/");
  } catch {
    // A test may have navigated the shared window cross-origin; leave it be.
  }
});

function mockPost(handler: (url: string, body: unknown) => unknown) {
  const spy = spyOn(api, "post").mockImplementation((async (url: string, body: unknown) => handler(url, body)) as never);
  restores.push(() => spy.mockRestore());
  return spy;
}

const route = (query: Record<string, string> = {}): RouteInfo => ({
  path: "/signup",
  segments: ["signup"],
  query,
});

function fillWorkspaceStep(orgName = "Acme Industries", slug = "acme-industries") {
  fireEvent.change(screen.getByLabelText("Organization name"), { target: { value: orgName } });
  fireEvent.change(screen.getByLabelText("Workspace address"), { target: { value: slug } });
}

function fillAccountStep() {
  fireEvent.change(screen.getByLabelText("Full name"), { target: { value: "Priya Sharma" } });
  fireEvent.change(screen.getByLabelText("Work email"), { target: { value: "Priya@Acme.test" } });
  // The password fields wrap the input in a relative div, so FormControl puts
  // the label id on that div - query by placeholder instead.
  fireEvent.change(screen.getByPlaceholderText("Create a password"), { target: { value: "secret123" } });
  fireEvent.change(screen.getByPlaceholderText("Repeat your password"), { target: { value: "secret123" } });
}

/** Team-size step sits between the workspace and the owner account. */
async function passTeamSizeStep() {
  await screen.findByRole("heading", { name: /How many employees will use WorkZen HR/i });
  fireEvent.click(screen.getByRole("button", { name: /Continue/ }));
}

describe("SignupPage — deferred decisions", () => {
  test("asks only for the workspace and the owner account, then submits the free plan", async () => {
    const signupBodies: unknown[] = [];
    mockPost((url, body) => {
      if (url === "/api/v1/auth/slug-check") return { available: true };
      if (url === "/api/v1/auth/signup") {
        signupBodies.push(body);
        // Stop before the post-signup subdomain redirect (it would navigate
        // the shared happy-dom window to another origin for later tests).
        throw new ApiClientError(429, "RATE_LIMITED", "Too many attempts.");
      }
      throw new Error(`unexpected POST ${url}`);
    });

    render(<SignupPage route={route()} />);

    // No plan step and no industry/size questions before value is shown.
    expect(screen.queryByText("Choose your plan")).toBeNull();
    expect(screen.queryByLabelText(/Industry/)).toBeNull();
    expect(screen.queryByLabelText(/Company size/)).toBeNull();

    fillWorkspaceStep();
    await screen.findByText(/Available at/);
    fireEvent.click(screen.getByRole("button", { name: /Continue/ }));
    await passTeamSizeStep();

    // Step transition is async (slug re-validation before advancing).
    await screen.findByRole("button", { name: "Create workspace" });
    const accountHeading = screen.getByRole("heading", { name: "Create your account" });
    await waitFor(() => expect(document.activeElement).toBe(accountHeading));
    fillAccountStep();
    fireEvent.click(screen.getByRole("button", { name: "Create workspace" }));
    await waitFor(() => expect(signupBodies.length).toBe(1));

    expect(signupBodies[0]).toEqual({
      orgName: "Acme Industries",
      slug: "acme-industries",
      name: "Priya Sharma",
      email: "priya@acme.test",
      password: "secret123",
      planKey: "starter",
    });
  });

  test("a paid-plan deep link is explained, not silently dropped", async () => {
    mockPost((url) => {
      if (url === "/api/v1/auth/slug-check") return { available: true };
      return {};
    });

    render(<SignupPage route={route({ plan: "professional" })} />);
    fillWorkspaceStep();
    await screen.findByText(/Available at/);
    fireEvent.click(screen.getByRole("button", { name: /Continue/ }));
    await passTeamSizeStep();

    expect(await screen.findByText(/paid plan you picked on the pricing page/i)).not.toBeNull();
    expect(screen.getByText(/free Starter plan/i)).not.toBeNull();
  });

  test("a signup conflict hides backend details that could confirm an email", async () => {
    const backendMessage = "An account with priya@acme.test already exists.";
    mockPost((url) => {
      if (url === "/api/v1/auth/slug-check") return { available: true };
      throw new ApiClientError(409, "EMAIL_TAKEN", backendMessage);
    });

    render(<SignupPage route={route()} />);
    fillWorkspaceStep();
    await screen.findByText(/Available at/);
    fireEvent.click(screen.getByRole("button", { name: /Continue/ }));
    await passTeamSizeStep();
    await screen.findByRole("button", { name: "Create workspace" });
    fillAccountStep();
    fireEvent.click(screen.getByRole("button", { name: "Create workspace" }));

    expect(
      await screen.findByText(
        "We couldn't create the workspace with those details. Check the values and try again.",
      ),
    ).not.toBeNull();
    expect(screen.queryByText(backendMessage)).toBeNull();
    expect(screen.queryByText(/already exists/i)).toBeNull();
  });

  test("team size step defaults to one employee and estimates the monthly total", async () => {
    mockPost((url) => {
      if (url === "/api/v1/auth/slug-check") return { available: true };
      return {};
    });

    render(<SignupPage route={route()} />);
    fillWorkspaceStep();
    await screen.findByText(/Available at/);
    fireEvent.click(screen.getByRole("button", { name: /Continue/ }));

    const seats = await screen.findByLabelText("Employees");
    expect((seats as HTMLInputElement).value).toBe("1");
    expect(screen.getByText(/Estimated monthly price for 1 employee/)).not.toBeNull();

    fireEvent.change(seats, { target: { value: "12" } });

    expect(screen.getByText(/Estimated monthly price for 12 employees/)).not.toBeNull();
    // Professional: 12 seats x ₹149; Business: 12 x ₹249.
    expect(screen.getByText("₹1,788/mo")).not.toBeNull();
    expect(screen.getByText("₹2,988/mo")).not.toBeNull();
  });
});
