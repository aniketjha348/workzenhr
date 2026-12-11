import { useState } from "react";
import { describe, expect, test } from "bun:test";
import {
  act,
  fireEvent,
  render,
  screen,
  waitFor,
} from "@testing-library/react";
import { Controller, useForm } from "react-hook-form";

import { DatePicker } from "@/components/forms/date-picker";
import { MultiSelect, type MultiSelectOption } from "@/components/forms/multi-select";
import {
  FileUpload,
  formatFileSize,
  matchesAccept,
} from "@/components/forms/file-upload";
import { FieldArray } from "@/components/forms/field-array";
import { Form, FormField } from "@/components/ui/form";
import type { DateRange } from "react-day-picker";

// Distinct fixed dates so the calendar always opens on January 2026
// (the initial month is derived from the selected value).
const JAN_15 = new Date(2026, 0, 15);
const JAN_20 = new Date(2026, 0, 20);

function dayButton(text: string): HTMLButtonElement {
  const el = screen.getByText(text, { exact: true });
  const btn = el.closest("button");
  if (!btn) throw new Error(`no button wrapping day ${text}`);
  return btn as HTMLButtonElement;
}

function openPopover(trigger: HTMLElement) {
  fireEvent.click(trigger);
}

// ---------------------------------------------------------------- DatePicker

function SingleDateHarness({ initial }: { initial?: Date }) {
  const [value, setValue] = useState<Date | undefined>(initial);
  return <DatePicker value={value} onChange={setValue} placeholder="Pick a date" />;
}

describe("DatePicker single (A4)", () => {
  test("shows the formatted value, placeholder when empty", () => {
    const { unmount } = render(<SingleDateHarness initial={JAN_15} />);
    expect(screen.getByRole("button", { name: /15 Jan 2026/ })).not.toBeNull();
    unmount();

    render(<SingleDateHarness initial={undefined} />);
    expect(screen.getByRole("button", { name: /pick a date/i })).not.toBeNull();
  });

  test("selecting a day calls onChange and updates the trigger (RHF-style controlled)", () => {
    render(<SingleDateHarness initial={JAN_15} />);
    openPopover(screen.getByRole("button", { name: /15 Jan 2026/ }));
    fireEvent.click(dayButton("20"));
    expect(screen.getByRole("button", { name: /20 Jan 2026/ })).not.toBeNull();
    // Single mode closes the popover after selection.
    expect(screen.queryByLabelText(/year/i)).toBeNull();
  });

  test("clear button is visible with an aria-label only when a date is set, and clears", () => {
    const { rerender } = render(<SingleDateHarness initial={JAN_15} />);
    fireEvent.click(screen.getByRole("button", { name: /clear date/i }));
    expect(screen.getByRole("button", { name: /pick a date/i })).not.toBeNull();

    rerender(<SingleDateHarness initial={undefined} />);
    expect(screen.queryByRole("button", { name: /clear date/i })).toBeNull();
  });

  test("clearing moves focus to the trigger when the clear button unmounts (I4)", () => {
    render(<SingleDateHarness initial={JAN_15} />);
    const trigger = screen.getByRole("button", { name: /15 Jan 2026/ });
    const clear = screen.getByRole("button", { name: /clear date/i });
    act(() => {
      (clear as HTMLElement).focus();
    });
    fireEvent.click(clear);
    expect(document.activeElement).toBe(trigger);
  });

  test("selecting a day closes the popover and returns focus to the trigger (I4)", async () => {
    render(<SingleDateHarness initial={JAN_15} />);
    const trigger = screen.getByRole("button", { name: /15 Jan 2026/ });
    openPopover(trigger);
    fireEvent.click(dayButton("20"));
    expect(screen.queryByLabelText(/year/i)).toBeNull();
    // Assert via textContent first so a failure prints a small string, not
    // the whole happy-dom document graph.
    await waitFor(() => {
      expect(document.activeElement?.textContent).toContain("20 Jan 2026");
    });
    expect(document.activeElement).toBe(trigger);
  });

  test("disabled disables trigger and clear", () => {
    render(<DatePicker value={JAN_15} onChange={() => {}} disabled />);
    const trigger = screen.getByRole("button", { name: /15 Jan 2026/ }) as HTMLButtonElement;
    expect(trigger.disabled).toBe(true);
    const clear = screen.getByRole("button", { name: /clear date/i }) as HTMLButtonElement;
    expect(clear.disabled).toBe(true);
  });

  test("year entry input uses inputmode=numeric and navigates the calendar", () => {
    render(<SingleDateHarness initial={JAN_15} />);
    openPopover(screen.getByRole("button", { name: /15 Jan 2026/ }));
    const yearInput = screen.getByLabelText(/year/i) as HTMLInputElement;
    expect(yearInput.getAttribute("inputmode")).toBe("numeric");
    fireEvent.change(yearInput, { target: { value: "2028" } });
    fireEvent.keyDown(yearInput, { key: "Enter" });
    expect(screen.getByText(/January 2028/)).not.toBeNull();
    // Close before test end: an open Radix popover emits async positioning
    // updates during cleanup that React reports as act() warnings.
    fireEvent.click(screen.getByRole("button", { name: /15 Jan 2026/ }));
  });

  test("invalid year entry resets without navigating", () => {
    render(<SingleDateHarness initial={JAN_15} />);
    openPopover(screen.getByRole("button", { name: /15 Jan 2026/ }));
    const yearInput = screen.getByLabelText(/year/i) as HTMLInputElement;
    fireEvent.change(yearInput, { target: { value: "999" } });
    fireEvent.keyDown(yearInput, { key: "Enter" });
    expect(screen.getByText(/January 2026/)).not.toBeNull();
    expect(yearInput.value).toBe("2026");
    fireEvent.click(screen.getByRole("button", { name: /15 Jan 2026/ }));
  });

  test("month navigation syncs the year field; blur does not snap back (I1)", () => {
    render(<SingleDateHarness initial={new Date(2026, 11, 15)} />);
    openPopover(screen.getByRole("button", { name: /15 Dec 2026/ }));
    const yearInput = screen.getByLabelText(/year/i) as HTMLInputElement;
    expect(yearInput.value).toBe("2026");

    fireEvent.click(screen.getByRole("button", { name: /next month/i }));
    expect(screen.getByText(/January 2027/)).not.toBeNull();
    expect(yearInput.value).toBe("2027");

    // Blur must not re-apply the stale 2026 year and snap back.
    fireEvent.focusOut(yearInput);
    expect(screen.getByText(/January 2027/)).not.toBeNull();
    expect(yearInput.value).toBe("2027");

    fireEvent.click(screen.getByRole("button", { name: /15 Dec 2026/ }));
  });

  test("keyboard: ArrowRight on a day moves focus to the next day (DayPicker nav)", () => {
    render(<SingleDateHarness initial={JAN_15} />);
    openPopover(screen.getByRole("button", { name: /15 Jan 2026/ }));
    const day15 = dayButton("15");
    act(() => {
      day15.focus();
    });
    // happy-dom's .focus() may not dispatch the focusin React listens for,
    // so fire it explicitly for DayPicker's focused-day state.
    fireEvent.focusIn(day15);
    fireEvent.keyDown(day15, { key: "ArrowRight" });
    expect(document.activeElement?.textContent).toBe("16");
    // Close via selection (single mode auto-closes) rather than the trigger
    // while focus is inside the popover — that path is warning-free.
    fireEvent.click(dayButton("16"));
  });
});

function RangeDateHarness({ initial }: { initial?: DateRange }) {
  const [value, setValue] = useState<DateRange | undefined>(initial);
  return (
    <DatePicker
      mode="range"
      value={value}
      onChange={setValue}
      placeholder="Pick dates"
      defaultMonth={JAN_15}
    />
  );
}

describe("DatePicker range (A4)", () => {
  test("trigger shows both ends of the range", () => {
    render(<RangeDateHarness initial={{ from: JAN_15, to: JAN_20 }} />);
    expect(
      screen.getByRole("button", { name: /15 Jan 2026.*20 Jan 2026/ }),
    ).not.toBeNull();
  });

  test("clicking two days sets a new range and closes the popover", () => {
    render(<RangeDateHarness initial={undefined} />);
    openPopover(screen.getByRole("button", { name: /pick dates/i }));
    fireEvent.click(dayButton("16"));
    fireEvent.click(dayButton("18"));
    expect(screen.getByRole("button", { name: /16 Jan 2026.*18 Jan 2026/ })).not.toBeNull();
    expect(screen.queryByLabelText(/year/i)).toBeNull();
  });

  test("clear button uses the plural aria-label and clears the range", () => {
    render(<RangeDateHarness initial={{ from: JAN_15, to: JAN_20 }} />);
    fireEvent.click(screen.getByRole("button", { name: /clear dates/i }));
    expect(screen.getByRole("button", { name: /pick dates/i })).not.toBeNull();
  });
});

describe("DatePicker with react-hook-form Controller (A4)", () => {
  type FormValues = { dob: Date | undefined };

  test("selected date flows into submitted form data", async () => {
    function Harness() {
      const form = useForm<FormValues>({ defaultValues: { dob: JAN_15 } });
      const [submitted, setSubmitted] = useState<FormValues | undefined>(undefined);
      return (
        <Form {...form}>
          <form onSubmit={form.handleSubmit((data) => setSubmitted(data))}>
            <FormField
              control={form.control}
              name="dob"
              render={({ field }) => (
                <DatePicker value={field.value} onChange={(d) => field.onChange(d)} />
              )}
            />
            <button type="submit">Submit</button>
            {submitted && <p>{`dob-day:${submitted.dob?.getDate()} month:${submitted.dob?.getMonth()}`}</p>}
          </form>
        </Form>
      );
    }
    render(<Harness />);
    openPopover(screen.getByRole("button", { name: /15 Jan 2026/ }));
    fireEvent.click(dayButton("22"));
    fireEvent.click(screen.getByRole("button", { name: /submit/i }));
    // handleSubmit is async — wait for the submitted marker to render.
    expect(await screen.findByText("dob-day:22 month:0")).not.toBeNull();
  });
});

// --------------------------------------------------------------- MultiSelect

const OPTIONS: MultiSelectOption[] = [
  { value: "alice", label: "Alice" },
  { value: "bob", label: "Bob" },
  { value: "carol", label: "Carol", disabled: true },
];

function MultiSelectHarness({
  initial = ["alice"],
  searchable,
}: {
  initial?: string[];
  searchable?: boolean;
}) {
  const [value, setValue] = useState<string[]>(initial);
  return (
    <MultiSelect
      options={OPTIONS}
      value={value}
      onChange={setValue}
      placeholder="Select people"
      searchable={searchable}
    />
  );
}

describe("MultiSelect (A4)", () => {
  test("trigger shows placeholder when empty and a count when selected; chips carry labels", () => {
    const { unmount } = render(<MultiSelectHarness initial={[]} />);
    expect(screen.getByRole("button", { name: /select people/i })).not.toBeNull();
    unmount();

    render(<MultiSelectHarness initial={["alice", "bob"]} />);
    expect(screen.getByRole("button", { name: /2 selected/i })).not.toBeNull();
    expect(screen.getByText("Alice")).not.toBeNull();
    expect(screen.getByText("Bob")).not.toBeNull();
  });

  test("chip remove buttons have aria-labels and remove the value", () => {
    render(<MultiSelectHarness initial={["alice", "bob"]} />);
    fireEvent.click(screen.getByRole("button", { name: /remove alice/i }));
    expect(screen.queryByText("Alice")).toBeNull();
    expect(screen.getByText("Bob")).not.toBeNull();
  });

  test("options container is a labelled group, not a listbox (I2)", () => {
    render(<MultiSelectHarness initial={["alice"]} />);
    openPopover(screen.getByRole("button", { name: /1 selected/i }));
    expect(screen.getByRole("group", { name: /options/i })).not.toBeNull();
    expect(screen.queryByRole("listbox")).toBeNull();
    // Checkbox children (not role=option) keep their accessible names.
    expect(screen.getByRole("checkbox", { name: /alice/i })).not.toBeNull();
    fireEvent.click(screen.getByRole("button", { name: /1 selected/i }));
  });

  test("removing a chip moves focus to the trigger (I4)", () => {
    render(<MultiSelectHarness initial={["alice", "bob"]} />);
    const remove = screen.getByRole("button", { name: /remove alice/i });
    act(() => {
      (remove as HTMLElement).focus();
    });
    fireEvent.click(remove);
    expect(document.activeElement).toBe(
      screen.getByRole("button", { name: /1 selected/i }),
    );
  });

  test("toggling options in the popover updates selection via checkboxes", () => {
    render(<MultiSelectHarness initial={["alice"]} />);
    openPopover(screen.getByRole("button", { name: /1 selected/i }));

    const bob = screen.getByRole("checkbox", { name: /bob/i }) as HTMLInputElement;
    expect(bob.checked).toBe(false);
    fireEvent.click(bob);
    expect(bob.checked).toBe(true);

    const alice = screen.getByRole("checkbox", { name: /alice/i }) as HTMLInputElement;
    expect(alice.checked).toBe(true);
    fireEvent.click(alice);
    expect(alice.checked).toBe(false);

    // Close the popover so chip labels are unambiguous (option labels are
    // in the DOM only while open).
    fireEvent.click(screen.getByRole("button", { name: /1 selected/i }));
    expect(screen.getByText("Bob")).not.toBeNull();
    expect(screen.queryByText("Alice")).toBeNull();
  });

  test("clicking an option label toggles its checkbox", () => {
    render(<MultiSelectHarness initial={[]} />);
    openPopover(screen.getByRole("button", { name: /select people/i }));
    fireEvent.click(screen.getByText("Bob"));
    const bob = screen.getByRole("checkbox", { name: /bob/i }) as HTMLInputElement;
    expect(bob.checked).toBe(true);
    fireEvent.click(screen.getByRole("button", { name: /1 selected/i }));
  });

  test("search filters options; clearing restores them", () => {
    render(<MultiSelectHarness initial={[]} />);
    openPopover(screen.getByRole("button", { name: /select people/i }));
    const search = screen.getByLabelText(/search options/i);
    fireEvent.change(search, { target: { value: "ali" } });
    expect(screen.getByRole("checkbox", { name: /alice/i })).not.toBeNull();
    expect(screen.queryByRole("checkbox", { name: /bob/i })).toBeNull();

    fireEvent.change(search, { target: { value: "" } });
    expect(screen.getByRole("checkbox", { name: /bob/i })).not.toBeNull();
    fireEvent.click(screen.getByRole("button", { name: /select people/i }));
  });

  test("searchable={false} hides the search input", () => {
    render(<MultiSelectHarness initial={[]} searchable={false} />);
    openPopover(screen.getByRole("button", { name: /select people/i }));
    expect(screen.queryByLabelText(/search options/i)).toBeNull();
    expect(screen.getByRole("checkbox", { name: /alice/i })).not.toBeNull();
    fireEvent.click(screen.getByRole("button", { name: /select people/i }));
  });

  test("disabled options render disabled checkboxes; no-match search shows a message", () => {
    render(<MultiSelectHarness initial={[]} />);
    openPopover(screen.getByRole("button", { name: /select people/i }));
    const carol = screen.getByRole("checkbox", { name: /carol/i }) as HTMLInputElement;
    expect(carol.disabled).toBe(true);

    fireEvent.change(screen.getByLabelText(/search options/i), {
      target: { value: "zzz" },
    });
    expect(screen.getByText(/no options match/i)).not.toBeNull();
    fireEvent.click(screen.getByRole("button", { name: /select people/i }));
  });

  test("disabled component disables trigger and chip remove buttons", () => {
    render(
      <MultiSelect
        options={OPTIONS}
        value={["alice"]}
        onChange={() => {}}
        disabled
      />,
    );
    const trigger = screen.getByRole("button", { name: /1 selected/i }) as HTMLButtonElement;
    expect(trigger.disabled).toBe(true);
    const remove = screen.getByRole("button", { name: /remove alice/i }) as HTMLButtonElement;
    expect(remove.disabled).toBe(true);
  });
});

describe("MultiSelect with react-hook-form Controller (A4)", () => {
  type FormValues = { tags: string[] };

  test("selection flows into submitted form data", async () => {
    function Harness() {
      const form = useForm<FormValues>({ defaultValues: { tags: ["alice"] } });
      const [submitted, setSubmitted] = useState<FormValues | undefined>(undefined);
      return (
        <Form {...form}>
          <form onSubmit={form.handleSubmit((data) => setSubmitted(data))}>
            <Controller
              control={form.control}
              name="tags"
              render={({ field }) => (
                <MultiSelect options={OPTIONS} value={field.value} onChange={field.onChange} />
              )}
            />
            <button type="submit">Submit</button>
            {submitted && <p>{`tags:${submitted.tags.join(",")}`}</p>}
          </form>
        </Form>
      );
    }
    render(<Harness />);
    openPopover(screen.getByRole("button", { name: /1 selected/i }));
    fireEvent.click(screen.getByRole("checkbox", { name: /bob/i }));
    fireEvent.click(screen.getByRole("button", { name: /submit/i }));
    expect(await screen.findByText("tags:alice,bob")).not.toBeNull();
  });
});

// --------------------------------------------------------------- FileUpload

function pdf(name = "report.pdf", body = "pdf-content") {
  return new File([body], name, { type: "application/pdf" });
}
function png(name = "photo.png") {
  return new File(["png"], name, { type: "image/png" });
}

function FileUploadHarness(props: Partial<Parameters<typeof FileUpload>[0]>) {
  const [value, setValue] = useState<File[]>([]);
  return <FileUpload value={value} onChange={setValue} {...props} />;
}

function fileInput(container: HTMLElement): HTMLInputElement {
  const input = container.querySelector<HTMLInputElement>('input[type="file"]');
  if (!input) throw new Error("file input not found");
  return input;
}
function dropzone(container: HTMLElement): HTMLElement {
  const el = container.querySelector<HTMLElement>('[data-slot="file-upload-dropzone"]');
  if (!el) throw new Error("dropzone not found");
  return el;
}

describe("FileUpload (A4)", () => {
  test("renders a dropzone, browse button and native file input carrying accept", () => {
    const { container } = render(<FileUploadHarness accept=".pdf,image/*" />);
    expect(screen.getByText(/drag and drop files here/i)).not.toBeNull();
    expect(screen.getByRole("button", { name: /browse files/i })).not.toBeNull();
    expect(fileInput(container).getAttribute("accept")).toBe(".pdf,image/*");
    expect(screen.queryByRole("alert")).toBeNull();
  });

  test("no invisible tab stops: dropzone unfocusable, sr-only input tabindex=-1 (I3)", () => {
    const { container } = render(<FileUploadHarness />);
    expect(dropzone(container).getAttribute("tabindex")).toBeNull();
    expect(fileInput(container).getAttribute("tabindex")).toBe("-1");
    // The Browse button remains the (only) keyboard path into the picker.
    const browse = screen.getByRole("button", { name: /browse files/i });
    expect(browse.getAttribute("tabindex")).not.toBe("-1");
  });

  test("selecting a valid file lists it and reports it via onChange", () => {
    const { container } = render(<FileUploadHarness />);
    fireEvent.change(fileInput(container), { target: { files: [pdf()] } });
    expect(screen.getByText("report.pdf")).not.toBeNull();
    expect(screen.queryByRole("alert")).toBeNull();
  });

  test("accept validation rejects other types with an inline role=alert error", () => {
    const { container } = render(<FileUploadHarness accept=".pdf" />);
    fireEvent.change(fileInput(container), { target: { files: [png()] } });
    const alert = screen.getByRole("alert");
    expect(alert.textContent).toContain("photo.png");
    expect(screen.queryByText("photo.png", { exact: true })).toBeNull();
  });

  test("maxSizeBytes validation rejects oversized files with a size message", () => {
    const { container } = render(<FileUploadHarness maxSizeBytes={1024} />);
    const big = new File(["x".repeat(4096)], "big.pdf", { type: "application/pdf" });
    fireEvent.change(fileInput(container), { target: { files: [big] } });
    const alert = screen.getByRole("alert");
    expect(alert.textContent).toContain("big.pdf");
    expect(alert.textContent).toContain("1 KB");
    expect(screen.queryByText("big.pdf")).toBeNull();
  });

  test("maxFiles keeps only the first files and errors on the excess", () => {
    const { container } = render(<FileUploadHarness maxFiles={2} />);
    fireEvent.change(fileInput(container), {
      target: { files: [pdf("a.pdf"), pdf("b.pdf"), pdf("c.pdf")] },
    });
    expect(screen.getByText("a.pdf")).not.toBeNull();
    expect(screen.getByText("b.pdf")).not.toBeNull();
    expect(screen.queryByText("c.pdf")).toBeNull();
    expect(screen.getByRole("alert").textContent).toContain("c.pdf");
  });

  test("multiple={false} replaces the previous selection", () => {
    const { container } = render(<FileUploadHarness multiple={false} />);
    const input = fileInput(container);
    expect(input.multiple).toBe(false);
    fireEvent.change(input, { target: { files: [pdf("first.pdf")] } });
    fireEvent.change(input, { target: { files: [pdf("second.pdf")] } });
    expect(screen.queryByText("first.pdf")).toBeNull();
    expect(screen.getByText("second.pdf")).not.toBeNull();
  });

  test("drag-drop adds files", () => {
    const { container } = render(<FileUploadHarness />);
    const zone = dropzone(container);
    fireEvent.dragOver(zone, { dataTransfer: { files: [pdf("dropped.pdf")] } });
    fireEvent.drop(zone, { dataTransfer: { files: [pdf("dropped.pdf")] } });
    expect(screen.getByText("dropped.pdf")).not.toBeNull();
  });

  test("paste adds files (via focus-within: event bubbles from the Browse button)", () => {
    render(<FileUploadHarness />);
    fireEvent.paste(screen.getByRole("button", { name: /browse files/i }), {
      clipboardData: { files: [pdf("pasted.pdf")] },
    });
    expect(screen.getByText("pasted.pdf")).not.toBeNull();
  });

  test("remove button (aria-label) removes the file", () => {
    const { container } = render(<FileUploadHarness />);
    fireEvent.change(fileInput(container), { target: { files: [pdf()] } });
    fireEvent.click(screen.getByRole("button", { name: /remove report\.pdf/i }));
    expect(screen.queryByText("report.pdf")).toBeNull();
  });

  test("removing a file moves focus to the Browse button (I4)", () => {
    const { container } = render(<FileUploadHarness />);
    fireEvent.change(fileInput(container), { target: { files: [pdf()] } });
    const remove = screen.getByRole("button", { name: /remove report\.pdf/i });
    act(() => {
      (remove as HTMLElement).focus();
    });
    fireEvent.click(remove);
    expect(document.activeElement).toBe(
      screen.getByRole("button", { name: /browse files/i }),
    );
  });

  test("no progress element unless the caller supplies progress; then it is a real progressbar", () => {
    const { rerender } = render(<FileUploadHarness />);
    expect(screen.queryByRole("progressbar")).toBeNull();

    rerender(<FileUploadHarness progress={40} />);
    const bar = screen.getByRole("progressbar");
    expect(bar.getAttribute("aria-valuenow")).toBe("40");
  });

  test("disabled disables browse button and file input", () => {
    const { container } = render(<FileUploadHarness disabled />);
    expect(
      (screen.getByRole("button", { name: /browse files/i }) as HTMLButtonElement).disabled,
    ).toBe(true);
    expect(fileInput(container).disabled).toBe(true);
  });
});

describe("FileUpload helpers (A4)", () => {
  test("matchesAccept handles extensions, exact mime and wildcards", () => {
    expect(matchesAccept(pdf(), ".pdf")).toBe(true);
    expect(matchesAccept(pdf(), ".PDF")).toBe(true);
    expect(matchesAccept(png(), ".pdf")).toBe(false);
    expect(matchesAccept(png(), "image/*")).toBe(true);
    expect(matchesAccept(pdf(), "image/*")).toBe(false);
    expect(matchesAccept(png(), "image/png")).toBe(true);
    expect(matchesAccept(png(), "image/jpeg")).toBe(false);
    expect(matchesAccept(png(), undefined)).toBe(true);
    expect(matchesAccept(png(), "")).toBe(true);
  });

  test("formatFileSize renders B/KB/MB", () => {
    expect(formatFileSize(512)).toBe("512 B");
    expect(formatFileSize(1024)).toBe("1 KB");
    expect(formatFileSize(1536)).toBe("1.5 KB");
    expect(formatFileSize(2 * 1024 * 1024)).toBe("2 MB");
  });
});

// ---------------------------------------------------------------- FieldArray

type EmailsForm = { emails: { value: string }[] };

function FieldArrayHarness() {
  const form = useForm<EmailsForm>({
    defaultValues: { emails: [{ value: "a@example.com" }, { value: "b@example.com" }] },
  });
  const [submitted, setSubmitted] = useState<EmailsForm | undefined>(undefined);
  return (
    <Form {...form}>
      <form
        onSubmit={form.handleSubmit((data) => setSubmitted(data))}
      >
        <FieldArray name="emails" min={1} max={3}>
          {({ fields, append, remove, move, canAppend, canRemove }) => (
            <div data-can-append={canAppend} data-can-remove={canRemove}>
              {fields.map((field, index) => (
                <div key={field.id}>
                  <input
                    aria-label={`Email ${index + 1}`}
                    {...form.register(`emails.${index}.value` as `emails.${number}.value`)}
                  />
                  <button
                    type="button"
                    aria-label={`Remove email ${index + 1}`}
                    onClick={() => remove(index)}
                  >
                    Remove
                  </button>
                  <button
                    type="button"
                    aria-label={`Move email ${index + 1} down`}
                    onClick={() => move(index, index + 1)}
                  >
                    Move down
                  </button>
                </div>
              ))}
              <button type="button" onClick={() => append({ value: "" })}>
                Add email
              </button>
            </div>
          )}
        </FieldArray>
        <button type="submit">Submit</button>
        {submitted && <p>{submitted.emails.map((e) => e.value).join(",")}</p>}
      </form>
    </Form>
  );
}

describe("FieldArray (A4)", () => {
  test("renders one row per field in the form array", () => {
    render(<FieldArrayHarness />);
    expect((screen.getByLabelText("Email 1") as HTMLInputElement).value).toBe("a@example.com");
    expect((screen.getByLabelText("Email 2") as HTMLInputElement).value).toBe("b@example.com");
  });

  test("append adds a row until max, then the guard no-ops (canAppend=false)", () => {
    render(<FieldArrayHarness />);
    const add = screen.getByRole("button", { name: /add email/i });
    fireEvent.click(add);
    expect(screen.getByLabelText("Email 3")).not.toBeNull();
    expect(screen.getByLabelText("Email 3").closest("div")?.parentElement?.getAttribute("data-can-append")).toBe("false");
    // Guard: clicking again at max must not add a fourth row.
    fireEvent.click(add);
    expect(screen.queryByLabelText("Email 4")).toBeNull();
  });

  test("remove respects min: at one row canRemove=false and remove no-ops", () => {
    render(<FieldArrayHarness />);
    fireEvent.click(screen.getByRole("button", { name: /remove email 2/i }));
    expect(screen.queryByLabelText("Email 2")).toBeNull();
    expect(screen.getByLabelText("Email 1")).not.toBeNull();

    fireEvent.click(screen.getByRole("button", { name: /remove email 1/i }));
    // Still one row: min=1 guard blocked the removal.
    expect(screen.getByLabelText("Email 1")).not.toBeNull();
  });

  test("move swaps row order in form state", () => {
    render(<FieldArrayHarness />);
    fireEvent.click(screen.getByRole("button", { name: /move email 1 down/i }));
    const inputs = screen.getAllByRole("textbox", {
      name: /email \d/i,
    }) as HTMLInputElement[];
    expect(inputs.map((i) => i.value)).toEqual(["b@example.com", "a@example.com"]);
  });

  test("appended + edited values reach submit data", async () => {
    render(<FieldArrayHarness />);
    fireEvent.click(screen.getByRole("button", { name: /add email/i }));
    fireEvent.change(screen.getByLabelText("Email 3"), {
      target: { value: "c@example.com" },
    });
    fireEvent.click(screen.getByRole("button", { name: /submit/i }));
    expect(
      await screen.findByText("a@example.com,b@example.com,c@example.com"),
    ).not.toBeNull();
  });
});
