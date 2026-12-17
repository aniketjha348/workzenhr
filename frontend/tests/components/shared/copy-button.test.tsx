import { afterEach, describe, expect, spyOn, test } from "bun:test";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";

import { CopyButton } from "@/components/shared/CopyButton";
import { copyText } from "@/shared/utils/clipboard";

type Restore = () => void;
const restores: Restore[] = [];
afterEach(() => {
  while (restores.length) restores.pop()!();
});

function setClipboard(value: unknown) {
  const original = Object.getOwnPropertyDescriptor(navigator, "clipboard");
  Object.defineProperty(navigator, "clipboard", { value, configurable: true });
  restores.push(() => {
    if (original) Object.defineProperty(navigator, "clipboard", original);
    else Object.defineProperty(navigator, "clipboard", { value: undefined, configurable: true });
  });
}

describe("copyText", () => {
  test("uses the async Clipboard API when available", async () => {
    const writeText = spyOn({ writeText: async () => {} }, "writeText");
    setClipboard({ writeText });
    expect(await copyText("hello")).toBe(true);
    expect(writeText).toHaveBeenCalledWith("hello");
  });

  function setExecCommand(fn: (command: string) => boolean) {
    const original = Object.getOwnPropertyDescriptor(document, "execCommand");
    Object.defineProperty(document, "execCommand", { value: fn, configurable: true, writable: true });
    restores.push(() => {
      if (original) Object.defineProperty(document, "execCommand", original);
      else Object.defineProperty(document, "execCommand", { value: undefined, configurable: true, writable: true });
    });
  }

  test("falls back to execCommand when the Clipboard API rejects", async () => {
    setClipboard({ writeText: async () => { throw new Error("denied"); } });
    const calls: string[] = [];
    setExecCommand((command) => {
      calls.push(command);
      return true;
    });

    expect(await copyText("fallback value")).toBe(true);
    expect(calls).toEqual(["copy"]);
  });

  test("returns false when both paths fail", async () => {
    setClipboard({ writeText: async () => { throw new Error("denied"); } });
    setExecCommand(() => false);

    expect(await copyText("nope")).toBe(false);
  });
});

describe("CopyButton", () => {
  test("renders nothing when there is no value", () => {
    const { container } = render(<CopyButton text="  " label="email" />);
    expect(container.textContent).toBe("");
    expect(screen.queryByRole("button")).toBeNull();
  });

  test("copies the value and shows the Copied state", async () => {
    const writeText = spyOn({ writeText: async () => {} }, "writeText");
    setClipboard({ writeText });
    render(<CopyButton text="ada@example.com" label="email" />);

    const button = screen.getByRole("button", { name: "Copy email" });
    fireEvent.click(button);

    await waitFor(() => expect(button.getAttribute("title")).toBe("Copied"));
    expect(writeText).toHaveBeenCalledWith("ada@example.com");
    expect(button.getAttribute("aria-label")).toBe("Copy email");
  });

  test("does not claim success when the copy fails", async () => {
    setClipboard({ writeText: async () => { throw new Error("denied"); } });
    const original = Object.getOwnPropertyDescriptor(document, "execCommand");
    Object.defineProperty(document, "execCommand", { value: () => false, configurable: true, writable: true });
    restores.push(() => {
      if (original) Object.defineProperty(document, "execCommand", original);
      else Object.defineProperty(document, "execCommand", { value: undefined, configurable: true, writable: true });
    });

    render(<CopyButton text="ada@example.com" label="email" />);
    const button = screen.getByRole("button", { name: "Copy email" });
    fireEvent.click(button);

    await waitFor(() => expect(button.getAttribute("title")).toBe("Copy email"));
  });
});
