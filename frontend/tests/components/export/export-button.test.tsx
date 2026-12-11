import { describe, expect, test } from "bun:test";
import { act, fireEvent, render, screen, waitFor } from "@testing-library/react";

import { ExportButton, type ExportButtonProps } from "@/components/export/export-button";
import type { ExportColumn } from "@/lib/export/export-service";

// Task E12 (brief, ledger P13): ExportButton menu — CSV / Excel /
// Print-Save-as-PDF for already-loaded rows. No scheduling UI (P13).
// Downloader + Excel factory are injected stubs; print defaults to
// window.print() (caller wraps printable content in .print-root).

interface Row {
  name: string;
  salary: number;
}

const COLUMNS: ExportColumn<Row>[] = [
  { key: "name", label: "Name" },
  { key: "salary", label: "Salary" },
];

const ROWS: Row[] = [
  { name: 'Doe, "JD" J.', salary: 12345 },
  { name: "Anaïs", salary: 7 },
];

type DownloadCall = { blob: Blob; filename: string };

function renderButton(overrides: Partial<ExportButtonProps<Row>> = {}) {
  const downloads: DownloadCall[] = [];
  const downloader =
    overrides.downloader ??
    ((blob: Blob, filename: string) => {
      downloads.push({ blob, filename });
    });
  const { downloader: _ignored, ...rest } = overrides;
  const utils = render(
    <ExportButton rows={ROWS} columns={COLUMNS} filename="employees" downloader={downloader} {...rest} />,
  );
  return { ...utils, downloads };
}

async function openMenu() {
  fireEvent.pointerDown(screen.getByRole("button", { name: /export/i }));
  return screen.findByRole("menuitem", { name: /csv/i });
}

describe("ExportButton — rendering", () => {
  test("shows the Export trigger with Download affordance handling; no schedule item exists (P13)", async () => {
    renderButton();
    const trigger = screen.getByRole("button", { name: /export/i });
    expect(trigger.getAttribute("aria-busy")).not.toBe("true");
    await openMenu();
    expect(screen.getByRole("menuitem", { name: /csv/i })).not.toBeNull();
    expect(screen.getByRole("menuitem", { name: /excel/i })).not.toBeNull();
    expect(screen.getByRole("menuitem", { name: /print \/ save as pdf/i })).not.toBeNull();
    expect(screen.queryByText(/schedule/i)).toBeNull();
  });

  test("custom label replaces 'Export'", () => {
    renderButton({ label: "Download data" });
    expect(screen.getByRole("button", { name: /download data/i })).not.toBeNull();
    expect(screen.queryByRole("button", { name: /^export$/i })).toBeNull();
  });

  test("disabled prop disables the trigger", () => {
    renderButton({ disabled: true });
    const trigger = screen.getByRole("button", { name: /export/i }) as HTMLButtonElement;
    expect(trigger.disabled).toBe(true);
  });

  test("formats filter limits the menu items", async () => {
    renderButton({ formats: ["csv"] });
    await openMenu();
    expect(screen.getByRole("menuitem", { name: /csv/i })).not.toBeNull();
    expect(screen.queryByRole("menuitem", { name: /excel/i })).toBeNull();
    expect(screen.queryByRole("menuitem", { name: /print/i })).toBeNull();
  });
});

describe("ExportButton — CSV", () => {
  test("CSV click downloads a text/csv blob named from filename prop with escaped content", async () => {
    const { downloads } = renderButton({ filename: "employees.csv" });
    await openMenu();
    fireEvent.click(screen.getByRole("menuitem", { name: /csv/i }));

    expect(downloads.length).toBe(1);
    expect(downloads[0].filename).toBe("employees.csv");
    expect(downloads[0].blob.type).toContain("text/csv");
    const text = (await downloads[0].blob.text()).replace(/^\uFEFF/, "");
    expect(text.split("\r\n")[0]).toBe("Name,Salary");
    expect(text).toContain('"Doe, ""JD"" J."');
    expect(text).toContain("Anaïs");
  });

  test("filename without extension gains .csv", async () => {
    const { downloads } = renderButton({ filename: "people-list" });
    await openMenu();
    fireEvent.click(screen.getByRole("menuitem", { name: /csv/i }));
    expect(downloads[0].filename).toBe("people-list.csv");
  });

  test("a throwing downloader surfaces an inline role=alert, never silent", async () => {
    renderButton({
      downloader: () => {
        throw new Error("disk full");
      },
    });
    await openMenu();
    fireEvent.click(screen.getByRole("menuitem", { name: /csv/i }));
    const alert = await screen.findByRole("alert");
    expect(alert.textContent).toContain("disk full");
  });
});

describe("ExportButton — Excel", () => {
  test("Excel click is busy (aria-busy + disabled trigger) while generating, then downloads .xlsx", async () => {
    let resolve!: (blob: Blob) => void;
    const pending = new Promise<Blob>((res) => {
      resolve = res;
    });
    const fakeBlob = new Blob(["xlsx-stub"], {
      type: "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    });
    const { downloads } = renderButton({ createExcelBlob: () => pending });
    await openMenu();
    fireEvent.click(screen.getByRole("menuitem", { name: /excel/i }));

    const trigger = screen.getByRole("button", { name: /export/i }) as HTMLButtonElement;
    await waitFor(() => expect(trigger.getAttribute("aria-busy")).toBe("true"));
    expect(trigger.disabled).toBe(true);
    expect(downloads.length).toBe(0);

    await act(async () => {
      resolve(fakeBlob);
    });
    await waitFor(() => expect(downloads.length).toBe(1));
    expect(downloads[0].filename).toBe("employees.xlsx");
    expect(downloads[0].blob).toBe(fakeBlob);
    await waitFor(() => expect(trigger.getAttribute("aria-busy")).not.toBe("true"));
  });

  test("Excel generation failure surfaces role=alert and downloads nothing", async () => {
    const { downloads } = renderButton({
      createExcelBlob: async () => {
        throw new Error("excel blew up");
      },
    });
    await openMenu();
    fireEvent.click(screen.getByRole("menuitem", { name: /excel/i }));
    const alert = await screen.findByRole("alert");
    expect(alert.textContent).toContain("excel blew up");
    expect(downloads.length).toBe(0);
  });
});

describe("ExportButton — Print / Save as PDF", () => {
  test("calls onPrintPdf when provided and does not download", async () => {
    let printed = 0;
    const { downloads } = renderButton({
      onPrintPdf: () => {
        printed += 1;
      },
    });
    await openMenu();
    fireEvent.click(screen.getByRole("menuitem", { name: /print \/ save as pdf/i }));
    expect(printed).toBe(1);
    expect(downloads.length).toBe(0);
  });

  test("defaults to window.print() when onPrintPdf is omitted", async () => {
    const win = window as unknown as Record<string, unknown>;
    const originalPrint = win.print;
    let printed = 0;
    win.print = () => {
      printed += 1;
    };
    try {
      renderButton();
      await openMenu();
      fireEvent.click(screen.getByRole("menuitem", { name: /print \/ save as pdf/i }));
      expect(printed).toBe(1);
    } finally {
      win.print = originalPrint;
    }
  });

  test("a throwing onPrintPdf surfaces role=alert instead of crashing", async () => {
    renderButton({
      onPrintPdf: () => {
        throw new Error("print blocked");
      },
    });
    await openMenu();
    fireEvent.click(screen.getByRole("menuitem", { name: /print \/ save as pdf/i }));
    const alert = await screen.findByRole("alert");
    expect(alert.textContent).toContain("print blocked");
  });
});

// Fix round 1 (complete-rows contract): optional expectedTotal gives a dev
// console.warn when rows is a partial (e.g. current-page) slice. Export
// still proceeds — the guard warns, it does not block.
describe("ExportButton — expectedTotal dev guard (fix round 1)", () => {
  function captureWarns(): { messages: string[]; restore: () => void } {
    const messages: string[] = [];
    const original = console.warn;
    console.warn = (...args: unknown[]) => {
      messages.push(args.map(String).join(" "));
    };
    return { messages, restore: () => {
      console.warn = original;
    } };
  }

  test("warns when rows.length !== expectedTotal on CSV export, but still downloads", async () => {
    const { messages, restore } = captureWarns();
    try {
      const { downloads } = renderButton({ expectedTotal: 500 });
      await openMenu();
      fireEvent.click(screen.getByRole("menuitem", { name: /csv/i }));
      expect(downloads.length).toBe(1);
      expect(messages.some((m) => /expectedTotal|partial/i.test(m))).toBe(true);
    } finally {
      restore();
    }
  });

  test("does not warn when rows.length === expectedTotal", async () => {
    const { messages, restore } = captureWarns();
    try {
      renderButton({ expectedTotal: ROWS.length });
      await openMenu();
      fireEvent.click(screen.getByRole("menuitem", { name: /csv/i }));
      expect(messages).toEqual([]);
    } finally {
      restore();
    }
  });
});
