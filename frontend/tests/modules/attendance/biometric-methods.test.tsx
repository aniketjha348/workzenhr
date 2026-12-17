import { describe, expect, test } from "bun:test";
import { fireEvent, render, screen } from "@testing-library/react";

import {
  filterEventsByMethod,
  MethodBadge,
  MethodChips,
  methodLabel,
  normalizeMethod,
  splitSupportedMethods,
} from "@/modules/attendance/ui/biometric-methods";
import { BiometricDeviceDialog } from "@/modules/attendance/ui/BiometricDeviceDialog";

describe("biometric method helpers", () => {
  test("normalizes vendor aliases and maps friendly labels", () => {
    expect(normalizeMethod("fp")).toBe("FINGERPRINT");
    expect(normalizeMethod("RFID")).toBe("CARD");
    expect(normalizeMethod("face_recognition")).toBe("FACE");
    expect(normalizeMethod("MULTI")).toBe("FACE_OR_CARD");
    expect(normalizeMethod(null)).toBe("UNKNOWN");
    expect(methodLabel("FINGERPRINT")).toBe("Fingerprint");
    expect(methodLabel("FACE")).toBe("Face");
    expect(methodLabel("CARD")).toBe("Card");
    expect(methodLabel("FACE_OR_CARD")).toBe("Face or card");
    expect(methodLabel("PIN")).toBe("PIN");
    expect(methodLabel("weird")).toBe("Unknown");
  });

  test("splits supported methods into unique uppercase values", () => {
    expect(splitSupportedMethods("FINGERPRINT, FACE , card, FACE")).toEqual([
      "FINGERPRINT",
      "FACE",
      "CARD",
    ]);
    expect(splitSupportedMethods(null)).toEqual([]);
  });

  test("filters event rows by method, UNKNOWN included, all bypasses", () => {
    const rows = [
      { id: "1", verificationMethod: "FACE" },
      { id: "2", verificationMethod: "CARD" },
      { id: "3", verificationMethod: null },
    ];
    expect(filterEventsByMethod(rows, "__all__")).toHaveLength(3);
    expect(filterEventsByMethod(rows, "face").map((r) => r.id)).toEqual(["1"]);
    expect(filterEventsByMethod(rows, "CARD").map((r) => r.id)).toEqual(["2"]);
    expect(filterEventsByMethod(rows, "UNKNOWN").map((r) => r.id)).toEqual(["3"]);
  });
});

describe("biometric method badges", () => {
  test("MethodChips renders face and card badges from a model's supported methods", () => {
    render(<MethodChips methods="FINGERPRINT,FACE,CARD" />);
    expect(screen.getByText("Fingerprint")).not.toBeNull();
    expect(screen.getByText("Face")).not.toBeNull();
    expect(screen.getByText("Card")).not.toBeNull();
  });

  test("MethodChips shows the empty fallback and MethodBadge handles null", () => {
    const { rerender } = render(<MethodChips methods={null} />);
    expect(screen.getByText("—")).not.toBeNull();
    rerender(<MethodChips methods={[]} emptyText="Not documented yet" />);
    expect(screen.getByText("Not documented yet")).not.toBeNull();
    rerender(<MethodBadge method={null} />);
    expect(screen.getByText("Unknown")).not.toBeNull();
  });
});

describe("BiometricDeviceDialog — supported methods", () => {
  test("selecting a face/card terminal lists its supported methods", async () => {
    render(
      <BiometricDeviceDialog
        open
        onOpenChange={() => {}}
        models={[
          {
            id: "m1",
            vendor: "Hikvision",
            model: "DS-K1T",
            protocol: "HTTP_API",
            supportedMethods: "FACE,CARD",
            firmwareSupport: null,
            verificationStatus: "PENDING",
            notes: null,
          },
        ]}
        connectors={[]}
        loading={false}
        onSave={() => {}}
      />,
    );

    const trigger = screen.getByRole("combobox", { name: "Device model" });
    fireEvent.pointerDown(trigger);
    fireEvent.click(trigger);
    const option = await screen.findByRole("option", { name: /Hikvision/ });
    fireEvent.pointerUp(option);
    fireEvent.click(option);

    expect(await screen.findByText("Supported methods:")).not.toBeNull();
    expect(screen.getByText("Face")).not.toBeNull();
    expect(screen.getByText("Card")).not.toBeNull();
  });
});
