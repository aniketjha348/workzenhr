import { afterEach, beforeEach, describe, expect, test } from "bun:test";
import { act, fireEvent, render, screen, waitFor } from "@testing-library/react";

import { InstallPrompt } from "@/components/layout/InstallPrompt";
import {
  INSTALL_DISMISSED_KEY,
  resetInstallPromptForTests,
} from "@/shared/pwa/install-prompt";

// PWA install banner: native beforeinstallprompt flow, dismissal memory,
// appinstalled cleanup, and the iOS Safari Share → Add to Home Screen hint.

const REGION = "Install WorkZen HR";

function fireBeforeInstallPrompt(outcome: "accepted" | "dismissed" = "accepted") {
  const promptCalls: number[] = [];
  const event = new window.Event("beforeinstallprompt");
  Object.defineProperty(event, "prompt", {
    value: () => {
      promptCalls.push(1);
      return Promise.resolve();
    },
  });
  Object.defineProperty(event, "userChoice", { value: Promise.resolve({ outcome }) });
  act(() => {
    window.dispatchEvent(event);
  });
  return promptCalls;
}

beforeEach(() => {
  resetInstallPromptForTests();
  window.localStorage.clear();
});

afterEach(() => {
  resetInstallPromptForTests();
  window.localStorage.clear();
});

describe("InstallPrompt", () => {
  test("stays hidden when the browser has not offered an install", () => {
    render(<InstallPrompt />);
    expect(screen.queryByRole("region", { name: REGION })).toBeNull();
  });

  test("beforeinstallprompt shows the native banner and Install asks the browser", async () => {
    render(<InstallPrompt />);
    const promptCalls = fireBeforeInstallPrompt("accepted");
    expect(await screen.findByRole("region", { name: REGION })).not.toBeNull();

    fireEvent.click(screen.getByRole("button", { name: "Install" }));
    await waitFor(() => expect(promptCalls.length).toBe(1));
    await waitFor(() => expect(screen.queryByRole("region", { name: REGION })).toBeNull());
  });

  test("dismissal hides the banner and is remembered across mounts", async () => {
    const first = render(<InstallPrompt />);
    fireBeforeInstallPrompt("accepted");
    await screen.findByRole("region", { name: REGION });

    fireEvent.click(screen.getByRole("button", { name: "Dismiss install prompt" }));
    expect(screen.queryByRole("region", { name: REGION })).toBeNull();
    expect(window.localStorage.getItem(INSTALL_DISMISSED_KEY)).toBe("1");
    first.unmount();

    resetInstallPromptForTests();
    render(<InstallPrompt />);
    fireBeforeInstallPrompt("dismissed");
    expect(screen.queryByRole("region", { name: REGION })).toBeNull();
  });

  test("appinstalled hides the banner", async () => {
    render(<InstallPrompt />);
    fireBeforeInstallPrompt("accepted");
    await screen.findByRole("region", { name: REGION });

    act(() => {
      window.dispatchEvent(new window.Event("appinstalled"));
    });
    expect(screen.queryByRole("region", { name: REGION })).toBeNull();
  });

  test("iOS Safari shows the Add to Home Screen hint instead of Install", async () => {
    const original = navigator.userAgent;
    Object.defineProperty(navigator, "userAgent", {
      value:
        "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Mobile/15E148 Safari/604.1",
      configurable: true,
    });
    try {
      render(<InstallPrompt />);
      expect(await screen.findByText(/Add to Home Screen/)).not.toBeNull();
      expect(screen.queryByRole("button", { name: "Install" })).toBeNull();

      fireEvent.click(screen.getByRole("button", { name: "Got it" }));
      expect(screen.queryByRole("region", { name: REGION })).toBeNull();
    } finally {
      Object.defineProperty(navigator, "userAgent", { value: original, configurable: true });
    }
  });
});
