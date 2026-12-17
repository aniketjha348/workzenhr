import { afterEach, describe, expect, test } from "bun:test";
import { act, fireEvent, render, screen } from "@testing-library/react";

import { PullToRefresh, resistPull } from "@/components/shared/PullToRefresh";

type Restore = () => void;
const restores: Restore[] = [];
afterEach(() => {
  while (restores.length) restores.pop()!();
});

function setScrollY(value: number) {
  Object.defineProperty(window, "scrollY", { value, configurable: true, writable: true });
  restores.push(() => {
    Object.defineProperty(window, "scrollY", { value: 0, configurable: true, writable: true });
  });
}

function touch(clientY: number) {
  return { touches: [{ clientY }] };
}

describe("resistPull", () => {
  test("ignores upward pulls and resists/caps downward pulls", () => {
    expect(resistPull(-20)).toBe(0);
    expect(resistPull(0)).toBe(0);
    expect(resistPull(100)).toBe(50);
    expect(resistPull(400)).toBe(96);
  });
});

describe("PullToRefresh", () => {
  test("a pull past the threshold arms, refreshes and shows the busy status", async () => {
    let finish!: () => void;
    let calls = 0;
    const onRefresh = () => {
      calls += 1;
      return new Promise<void>((resolve) => { finish = resolve; });
    };
    const { container } = render(
      <PullToRefresh onRefresh={onRefresh}>
        <p>Content</p>
      </PullToRefresh>,
    );
    const root = container.firstElementChild as HTMLElement;

    fireEvent.touchStart(root, touch(100));
    fireEvent.touchMove(root, touch(300));
    expect(screen.getByText("Release to refresh")).not.toBeNull();

    fireEvent.touchEnd(root);
    expect(calls).toBe(1);
    expect(screen.getByText("Refreshing…")).not.toBeNull();

    await act(async () => {
      finish();
    });
    expect(screen.queryByText("Refreshing…")).toBeNull();
    expect(screen.queryByRole("status")).toBeNull();
  });

  test("a short pull does not refresh and resets the indicator", () => {
    let calls = 0;
    const { container } = render(
      <PullToRefresh onRefresh={() => { calls += 1; }}>
        <p>Content</p>
      </PullToRefresh>,
    );
    const root = container.firstElementChild as HTMLElement;

    fireEvent.touchStart(root, touch(100));
    fireEvent.touchMove(root, touch(150));
    expect(screen.getByText("Pull to refresh")).not.toBeNull();

    fireEvent.touchEnd(root);
    expect(calls).toBe(0);
    expect(screen.queryByRole("status")).toBeNull();
  });

  test("does not start when the page is scrolled down", () => {
    setScrollY(120);
    let calls = 0;
    const { container } = render(
      <PullToRefresh onRefresh={() => { calls += 1; }}>
        <p>Content</p>
      </PullToRefresh>,
    );
    const root = container.firstElementChild as HTMLElement;

    fireEvent.touchStart(root, touch(100));
    fireEvent.touchMove(root, touch(320));
    fireEvent.touchEnd(root);

    expect(calls).toBe(0);
    expect(screen.queryByRole("status")).toBeNull();
  });

  test("multi-touch gestures are ignored", () => {
    let calls = 0;
    const { container } = render(
      <PullToRefresh onRefresh={() => { calls += 1; }}>
        <p>Content</p>
      </PullToRefresh>,
    );
    const root = container.firstElementChild as HTMLElement;

    fireEvent.touchStart(root, { touches: [{ clientY: 100 }, { clientY: 120 }] });
    fireEvent.touchMove(root, touch(320));
    fireEvent.touchEnd(root);

    expect(calls).toBe(0);
  });
});
