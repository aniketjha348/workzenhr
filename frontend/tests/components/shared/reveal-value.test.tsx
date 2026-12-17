import { describe, expect, test } from "bun:test";
import { fireEvent, render, screen } from "@testing-library/react";

import { RevealValue, maskSecret } from "@/components/shared/RevealValue";

// Masked-by-default sensitive value: the hidden state must not put the real
// value in the DOM, and the toggle must reveal/hide with an explicit name.

describe("maskSecret", () => {
  test("keeps only the last two characters and caps the mask length", () => {
    expect(maskSecret("+91 98765 43210")).toBe("••••••••10");
    expect(maskSecret("12")).toBe("••");
    expect(maskSecret("1")).toBe("••");
  });
});

describe("RevealValue", () => {
  test("renders masked by default, never mounts the real value until revealed", () => {
    render(<RevealValue value="+91 98765 43210" label="phone number" />);

    expect(screen.getByText("••••••••10")).not.toBeNull();
    expect(screen.queryByText(/98765/)).toBeNull();

    const reveal = screen.getByRole("button", { name: "Reveal phone number" });
    expect(reveal.getAttribute("aria-pressed")).toBe("false");

    fireEvent.click(reveal);
    expect(screen.getByText("+91 98765 43210")).not.toBeNull();
    const hide = screen.getByRole("button", { name: "Hide phone number" });
    expect(hide.getAttribute("aria-pressed")).toBe("true");

    fireEvent.click(hide);
    expect(screen.queryByText(/98765/)).toBeNull();
    expect(screen.getByRole("button", { name: "Reveal phone number" })).not.toBeNull();
  });

  test("uses the format callback for the revealed value", () => {
    render(<RevealValue value="1990-05-12" label="date of birth" format={(v) => `Born ${v}`} />);
    expect(screen.queryByText(/Born/)).toBeNull();
    fireEvent.click(screen.getByRole("button", { name: "Reveal date of birth" }));
    expect(screen.getByText("Born 1990-05-12")).not.toBeNull();
  });

  test("empty values render the fallback with no toggle", () => {
    const { rerender } = render(<RevealValue value={null} label="phone number" />);
    expect(screen.getByText("—")).not.toBeNull();
    expect(screen.queryByRole("button")).toBeNull();

    rerender(<RevealValue value="   " label="phone number" emptyText="Not set" />);
    expect(screen.getByText("Not set")).not.toBeNull();
    expect(screen.queryByRole("button")).toBeNull();
  });
});
