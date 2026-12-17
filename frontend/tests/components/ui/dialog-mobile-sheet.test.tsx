import { describe, expect, test } from "bun:test";
import { render, screen } from "@testing-library/react";

import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";

describe("Dialog — mobile bottom sheet", () => {
  test("content is a bottom sheet below sm and centered from sm up", () => {
    render(
      <Dialog open onOpenChange={() => {}}>
        <DialogContent>
          <DialogHeader>
            <DialogTitle>Sheet title</DialogTitle>
          </DialogHeader>
          <p>Body</p>
          <DialogFooter>
            <Button>Save</Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>,
    );

    const content = document.querySelector('[data-slot="dialog-content"]') as HTMLElement;
    expect(content).not.toBeNull();
    for (const cls of ["inset-x-0", "bottom-0", "rounded-t-xl", "max-h-[90dvh]", "w-full"]) {
      expect(content.className).toContain(cls);
    }
    for (const cls of [
      "sm:left-1/2",
      "sm:top-1/2",
      "sm:-translate-x-1/2",
      "sm:-translate-y-1/2",
      "sm:rounded-lg",
      "sm:max-w-lg",
    ]) {
      expect(content.className).toContain(cls);
    }
    expect(content.className).not.toContain("top-[50%]");
    expect(screen.getByRole("dialog", { name: "Sheet title" })).not.toBeNull();
  });

  test("footer is a sticky action bar on mobile and resets on desktop", () => {
    render(
      <Dialog open onOpenChange={() => {}}>
        <DialogContent>
          <DialogHeader>
            <DialogTitle>Sheet title</DialogTitle>
          </DialogHeader>
          <DialogFooter>
            <Button>Save</Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>,
    );

    const footer = document.querySelector('[data-slot="dialog-footer"]') as HTMLElement;
    expect(footer).not.toBeNull();
    for (const cls of ["sticky", "bottom-0", "bg-popover", "sm:static"]) {
      expect(footer.className).toContain(cls);
    }
  });

  test("a caller's sm:max-w-* still overrides the default width", () => {
    render(
      <Dialog open onOpenChange={() => {}}>
        <DialogContent className="sm:max-w-2xl">
          <DialogHeader>
            <DialogTitle>Wide sheet</DialogTitle>
          </DialogHeader>
        </DialogContent>
      </Dialog>,
    );

    const content = document.querySelector('[data-slot="dialog-content"]') as HTMLElement;
    expect(content.className).toContain("sm:max-w-2xl");
    expect(content.className).not.toContain("sm:max-w-lg");
  });
});
