import { describe, expect, test } from "bun:test";
import { fireEvent, render, screen } from "@testing-library/react";
import { readFileSync } from "node:fs";
import { join } from "node:path";
import { fileURLToPath } from "node:url";

import { Button } from "@/components/ui/button";
import { Badge, badgeVariants } from "@/components/ui/badge";
import { Card, CardContent } from "@/components/ui/card";
import { Checkbox } from "@/components/ui/checkbox";
import { Input } from "@/components/ui/input";
import { SearchableSelect } from "@/components/ui/searchable-select";
import {
  Dialog,
  DialogContent,
  DialogTitle,
} from "@/components/ui/dialog";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs";
import {
  Accordion,
  AccordionContent,
  AccordionItem,
  AccordionTrigger,
} from "@/components/ui/accordion";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu";

// This file lives in frontend/tests/components/ui/, so three levels up is
// frontend/.
const frontendRoot = join(
  fileURLToPath(new URL(".", import.meta.url)),
  "..",
  "..",
  "..",
);
const globalsCss = readFileSync(
  join(frontendRoot, "src", "app", "globals.css"),
  "utf-8",
);

describe("Button (A2)", () => {
  test("loading: aria-busy, disabled, spinner, sr-only text, label kept for width stability", () => {
    const { container } = render(<Button loading>Save</Button>);
    const btn = screen.getByRole("button");
    expect(btn.getAttribute("aria-busy")).toBe("true");
    expect(btn.hasAttribute("disabled")).toBe(true);

    const spinner = container.querySelector("svg.animate-spin");
    expect(spinner).not.toBeNull();
    // Spinner is absolutely positioned so inserting it cannot change the
    // button's layout width; the (visually hidden) label reserves the width.
    expect(spinner?.parentElement?.className).toContain("absolute");
    const reservedLabel = btn.querySelector("span.invisible");
    expect(reservedLabel?.textContent).toBe("Save");
    // The visually-hidden layout copy is excluded from the accessible name,
    // so the label is repeated in an sr-only span after "Loading…" (I2).
    expect(reservedLabel?.getAttribute("aria-hidden")).toBe("true");
    expect(screen.getByText(/loading/i)).not.toBeNull();
    expect(
      screen.getByRole("button", { name: /loading.*save/i }),
    ).not.toBeNull();
  });

  test("loading wins over an explicit disabled={false}", () => {
    render(
      <Button loading disabled={false}>
        Save
      </Button>,
    );
    expect(screen.getByRole("button").hasAttribute("disabled")).toBe(true);
  });

  test("not loading: no spinner, no aria-busy, not disabled", () => {
    const { container } = render(<Button>Save</Button>);
    const btn = screen.getByRole("button");
    expect(btn.getAttribute("aria-busy")).toBeNull();
    expect(btn.hasAttribute("disabled")).toBe(false);
    expect(container.querySelector("svg.animate-spin")).toBeNull();
    expect(btn.textContent).toBe("Save");
  });

  test("asChild + loading renders a real <button>, not the Slot child (binding decision)", () => {
    render(
      <Button asChild loading>
        <a href="/elsewhere">Save</a>
      </Button>,
    );
    const btn = screen.getByRole("button");
    expect(btn.tagName).toBe("BUTTON");
    expect(btn.getAttribute("href")).toBeNull();
    expect(btn.getAttribute("aria-busy")).toBe("true");
    expect(btn.hasAttribute("disabled")).toBe(true);
    // The interactive Slot child itself must not survive inside the button:
    // only its content is rendered, so no link/focusable descendant remains
    // inside this disabled control (I1), and the label text is preserved.
    expect(btn.querySelector("a")).toBeNull();
    expect(
      btn.querySelector(
        "a, button, input, select, textarea, [tabindex]:not([tabindex='-1'])",
      ),
    ).toBeNull();
    expect(btn.textContent).toContain("Save");
    expect(
      screen.getByRole("button", { name: /loading.*save/i }),
    ).not.toBeNull();
  });

  test("asChild without loading still renders through Slot", () => {
    render(
      <Button asChild>
        <a href="/elsewhere">Go</a>
      </Button>,
    );
    const link = screen.getByRole("link");
    expect(link.tagName).toBe("A");
    expect(link.getAttribute("href")).toBe("/elsewhere");
    expect(link.className).toContain("bg-primary");
  });

  test("focus-visible ring uses the ring token; variants/sizes intact", () => {
    render(<Button>Save</Button>);
    const btn = screen.getByRole("button");
    expect(btn.className).toContain("focus-visible:ring-ring/50");
    expect(btn.className).toContain("focus-visible:border-ring");
  });

  test("destructive variant overrides ring colour with the danger token; icon size intact", () => {
    // tailwind-merge resolves focus-visible:ring-ring/50 vs
    // focus-visible:ring-danger/25 to the latter for destructive — intended.
    render(
      <Button variant="destructive" size="icon" aria-label="Delete">
        X
      </Button>,
    );
    const btn = screen.getByRole("button", { name: "Delete" });
    expect(btn.className).toContain("focus-visible:ring-danger/25");
    expect(btn.className).toContain("focus-visible:border-ring");
    expect(btn.className).toContain("bg-danger");
    expect(btn.className).toContain("size-8.5");
  });
});

describe("Badge semantic status variants (A2, verify-only per brief)", () => {
  test("success/warning/info/neutral map to *-subtle status tokens", () => {
    expect(badgeVariants({ variant: "success" })).toContain("bg-success-subtle");
    expect(badgeVariants({ variant: "success" })).toContain("text-success");
    expect(badgeVariants({ variant: "warning" })).toContain("bg-warning-subtle");
    expect(badgeVariants({ variant: "warning" })).toContain("text-warning");
    expect(badgeVariants({ variant: "info" })).toContain("bg-info-subtle");
    expect(badgeVariants({ variant: "info" })).toContain("text-info");
    expect(badgeVariants({ variant: "neutral" })).toContain("bg-neutral-subtle");
    expect(badgeVariants({ variant: "neutral" })).toContain("border-border");
  });

  test("renders the variant classes in the DOM", () => {
    render(<Badge variant="success">Active</Badge>);
    const badge = screen.getByText("Active");
    expect(badge.className).toContain("bg-success-subtle");
    expect(badge.className).toContain("text-success");
  });
});

describe("Card (A2, verify-only per brief)", () => {
  test("uses card surface token, rounded-lg and shadow-card elevation", () => {
    const { container } = render(
      <Card>
        <CardContent>Content</CardContent>
      </Card>,
    );
    const card = container.querySelector('[data-slot="card"]');
    expect(card?.className).toContain("bg-card");
    expect(card?.className).toContain("rounded-lg");
    expect(card?.className).toContain("shadow-card");
    expect(screen.getByText("Content")).not.toBeNull();
  });
});

describe("Input (A2 audit)", () => {
  test("focus-visible ring uses the ring token", () => {
    render(<Input aria-label="Name" />);
    const input = screen.getByLabelText("Name");
    expect(input.className).toContain("focus-visible:ring-ring/50");
    expect(input.className).toContain("focus-visible:border-ring");
  });
});

describe("Dialog (A2 audit)", () => {
  test("open dialog exposes role/state, close button is named, icon is decorative, ring uses token", () => {
    render(
      <Dialog open>
        <DialogContent>
          <DialogTitle>Confirm</DialogTitle>
          <p>Body</p>
        </DialogContent>
      </Dialog>,
    );
    const dialog = screen.getByRole("dialog");
    // This Radix version does not emit an aria-modal attribute; modal
    // behaviour comes from the focus trap + dismissable layer instead.
    expect(dialog.getAttribute("data-state")).toBe("open");

    const close = screen.getByRole("button", { name: /close/i });
    expect(close.className).toContain("focus-visible:ring-ring");
    const icon = close.querySelector("svg");
    expect(icon).not.toBeNull();
    expect(icon?.getAttribute("aria-hidden")).toBe("true");
  });
});

describe("Tabs (A2 audit)", () => {
  test("triggers expose tab semantics, ring token, and activation", () => {
    render(
      <Tabs defaultValue="a">
        <TabsList>
          <TabsTrigger value="a">Alpha</TabsTrigger>
          <TabsTrigger value="b">Beta</TabsTrigger>
        </TabsList>
        <TabsContent value="a">Panel A</TabsContent>
        <TabsContent value="b">Panel B</TabsContent>
      </Tabs>,
    );
    const alpha = screen.getByRole("tab", { name: "Alpha" });
    const beta = screen.getByRole("tab", { name: "Beta" });
    expect(alpha.getAttribute("aria-selected")).toBe("true");
    expect(alpha.className).toContain("focus-visible:ring-ring/50");

    // Radix Tabs activates on mouse-down (automatic activation), not click.
    fireEvent.mouseDown(beta);
    expect(beta.getAttribute("aria-selected")).toBe("true");
    expect(screen.getByText("Panel B")).not.toBeNull();
  });
});

describe("Accordion (A2 audit)", () => {
  test("trigger has ring token, decorative chevron, aria-expanded toggles", () => {
    render(
      <Accordion type="single" collapsible>
        <AccordionItem value="one">
          <AccordionTrigger>Section</AccordionTrigger>
          <AccordionContent>Details</AccordionContent>
        </AccordionItem>
      </Accordion>,
    );
    const trigger = screen.getByRole("button", { name: /section/i });
    expect(trigger.getAttribute("aria-expanded")).toBe("false");
    expect(trigger.className).toContain("focus-visible:ring-ring/50");

    const chevron = trigger.querySelector("svg");
    expect(chevron).not.toBeNull();
    expect(chevron?.getAttribute("aria-hidden")).toBe("true");

    fireEvent.click(trigger);
    expect(trigger.getAttribute("aria-expanded")).toBe("true");
  });
});

describe("DropdownMenu (A2 audit)", () => {
  test("opens on trigger interaction and exposes menuitem semantics", async () => {
    render(
      <DropdownMenu>
        <DropdownMenuTrigger asChild>
          <button type="button">Menu</button>
        </DropdownMenuTrigger>
        <DropdownMenuContent>
          <DropdownMenuItem>Profile</DropdownMenuItem>
        </DropdownMenuContent>
      </DropdownMenu>,
    );
    // Radix DropdownMenu opens on pointer-down, not click.
    fireEvent.pointerDown(screen.getByRole("button", { name: "Menu" }));
    const item = await screen.findByRole("menuitem", { name: "Profile" });
    expect(item.className).toContain("focus:bg-accent");
  });
});

describe("Reduced-motion safety (A2 audit)", () => {
  test("globals.css collapses animation/transition under prefers-reduced-motion", () => {
    // Dialog/Tooltip/Accordion animations inherit this global kill-switch;
    // there is no per-component motion to disable in the ui/ primitives.
    expect(globalsCss).toContain("@media (prefers-reduced-motion: reduce)");
    expect(globalsCss).toContain("animation-duration: 0.01ms");
    expect(globalsCss).toContain("transition-duration: 0.01ms");
  });
});

describe("Checkbox & SearchableSelect (UI audit fixes)", () => {
  test("Checkbox exposes native checkbox semantics and invokes onCheckedChange", () => {
    let checked = false;
    render(
      <Checkbox
        aria-label="Accept terms"
        checked={checked}
        onCheckedChange={(next) => {
          checked = next;
        }}
      />,
    );
    const box = screen.getByRole("checkbox", { name: "Accept terms" });
    fireEvent.click(box);
    expect(checked).toBe(true);
  });

  test("Badge danger variant uses subtle danger surface", () => {
    expect(badgeVariants({ variant: "danger" })).toContain("bg-danger-subtle");
    expect(badgeVariants({ variant: "danger" })).toContain("text-danger");
  });

  test("SearchableSelect wires aria-activedescendant and selects via keyboard", () => {
    let selected: string | number | (string | number)[] = "";
    render(
      <SearchableSelect
        label="Department"
        options={[
          { value: "eng", label: "Engineering" },
          { value: "ops", label: "People Ops" },
        ]}
        value={selected}
        onChange={(v) => {
          selected = v;
        }}
      />,
    );
    const combobox = screen.getByRole("combobox", { name: "Department" });
    fireEvent.click(combobox);
    expect(combobox.getAttribute("aria-expanded")).toBe("true");
    expect(combobox.getAttribute("aria-activedescendant")).toBeTruthy();
    fireEvent.keyDown(combobox, { key: "ArrowDown" });
    fireEvent.keyDown(combobox, { key: "Enter" });
    expect(selected).toBe("ops");
  });
});
