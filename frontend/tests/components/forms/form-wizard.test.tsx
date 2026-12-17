import { useState } from "react";
import { describe, expect, test } from "bun:test";
import { fireEvent, render, screen } from "@testing-library/react";

import { FormWizard, type FormWizardStep } from "@/components/shared/FormWizard";
import { FormDialogContext } from "@/components/shared/FormDialogFrame";

const CTX = {
  submitting: false,
  onSubmit: () => {},
  onOpenChange: () => {},
  cancelLabel: "Cancel",
  submitLabel: "Create employee",
};

function makeSteps(): FormWizardStep[] {
  return [
    { id: "a", title: "Personal", content: <div>step-one-body</div> },
    { id: "b", title: "Job", content: <div>step-two-body</div> },
    { id: "c", title: "Access", content: <div>step-three-body</div> },
  ];
}

function Harness({ validate }: { validate?: (index: number) => boolean }) {
  const [current, setCurrent] = useState(0);
  return (
    <FormDialogContext.Provider value={CTX}>
      <FormWizard steps={makeSteps()} current={current} onStepChange={setCurrent} validateStep={validate} />
    </FormDialogContext.Provider>
  );
}

describe("FormWizard", () => {
  test("renders stepper with the current step marked aria-current and the first body only", () => {
    render(<Harness />);
    const nav = screen.getByRole("navigation", { name: "Form steps" });
    expect(nav).not.toBeNull();
    const items = screen.getAllByRole("listitem");
    expect(items.length).toBe(3);
    expect(items[0].getAttribute("aria-current")).toBe("step");
    expect(items[1].getAttribute("aria-current")).toBeNull();
    expect(screen.getByText("step-one-body")).not.toBeNull();
    expect(screen.queryByText("step-two-body")).toBeNull();
    // No Back on the first step, Next present, submit absent.
    expect(screen.queryByRole("button", { name: /Back/ })).toBeNull();
    expect(screen.getByRole("button", { name: "Next" })).not.toBeNull();
    expect(screen.queryByRole("button", { name: "Create employee" })).toBeNull();
  });

  test("Next advances only when validateStep accepts the step", () => {
    let valid = false;
    const validate = (index: number) => (index === 0 ? valid : true);
    render(<Harness validate={validate} />);
    fireEvent.click(screen.getByRole("button", { name: "Next" }));
    expect(screen.getByText("step-one-body")).not.toBeNull();
    expect(screen.queryByText("step-two-body")).toBeNull();

    valid = true;
    fireEvent.click(screen.getByRole("button", { name: "Next" }));
    expect(screen.getByText("step-two-body")).not.toBeNull();
    expect(screen.queryByText("step-one-body")).toBeNull();
  });

  test("Back and step jump return to a previous step; forward jumps are disabled", () => {
    render(<Harness />);
    fireEvent.click(screen.getByRole("button", { name: "Next" }));
    expect(screen.getByText("step-two-body")).not.toBeNull();
    // Completed step (Personal) is clickable; future step (Access) is disabled.
    const personal = screen.getByRole("button", { name: /Personal/ }) as HTMLButtonElement;
    const access = screen.getByRole("button", { name: /Access/ }) as HTMLButtonElement;
    expect(personal.disabled).toBe(false);
    expect(access.disabled).toBe(true);

    fireEvent.click(screen.getByRole("button", { name: /Back/ }));
    expect(screen.getByText("step-one-body")).not.toBeNull();

    // Advance twice to the final step: submit button takes the dialog label.
    fireEvent.click(screen.getByRole("button", { name: "Next" }));
    fireEvent.click(screen.getByRole("button", { name: "Next" }));
    expect(screen.getByText("step-three-body")).not.toBeNull();
    expect(screen.queryByRole("button", { name: "Next" })).toBeNull();
    const submit = screen.getByRole("button", { name: "Create employee" });
    expect(submit.getAttribute("type")).toBe("submit");
  });
});
