import { GlobalWindow } from "happy-dom";
import { afterEach } from "bun:test";
// NOTE: @testing-library/react is imported dynamically AFTER the globals
// below are registered. Its `screen` binds to document.body at import time,
// so a static import here would capture an undefined document.

// DOM environment for component tests (brief A2 allows adding happy-dom +
// @testing-library/react). Registered once via bunfig preload so every
// `bun test` file gets a document; pure-logic tests (tokens) are unaffected.
// happy-dom v21 dropped the GlobalRegistrator helper, so copy the window's
// properties onto globalThis the way the old registrator did.
const happyWindow = new GlobalWindow({ url: "http://localhost/" });
const globals = globalThis as unknown as Record<string, unknown>;
for (const key of Object.getOwnPropertyNames(happyWindow)) {
  if (!(key in globals)) {
    try {
      globals[key] = (happyWindow as unknown as Record<string, unknown>)[key];
    } catch {
      // Read-only on globalThis (e.g. navigator in Bun); the explicit
      // assignments below cover the properties tests actually rely on.
    }
  }
}
// Bun ships native Event/CustomEvent/etc. globals; leaving those in place
// breaks happy-dom (its EventTarget rejects non-happy-dom Event instances,
// which Radix dismissable-layer hits on mount). Force happy-dom's own
// event/DOM constructors over the natives.
for (const key of [
  "Event",
  "EventTarget",
  "CustomEvent",
  "MouseEvent",
  "KeyboardEvent",
  "FocusEvent",
  "UIEvent",
  "InputEvent",
  "PointerEvent",
  "TouchEvent",
  "DragEvent",
  "WheelEvent",
  "AnimationEvent",
  "TransitionEvent",
  "MessageEvent",
  "ErrorEvent",
  "HashChangeEvent",
  "PopStateEvent",
  "StorageEvent",
  "DOMException",
  "DOMParser",
  "XMLSerializer",
  "NodeFilter",
  "TreeWalker",
  "Range",
  "Selection",
  "getComputedStyle",
  "requestAnimationFrame",
  "cancelAnimationFrame",
]) {
  const value = (happyWindow as unknown as Record<string, unknown>)[key];
  if (value !== undefined) {
    globals[key] = value;
  }
}

globals.window = happyWindow;
globals.document = happyWindow.document;
globals.navigator = happyWindow.navigator;
globals.HTMLElement = happyWindow.HTMLElement;
globals.Element = happyWindow.Element;
globals.Node = happyWindow.Node;

// React 19 requires this flag for `act` outside a React test renderer.
globals.IS_REACT_ACT_ENVIRONMENT = true;

// framer-motion drives WAAPI animations that happy-dom cannot run
// ("AbortError: The animation was canceled" fails any component test that
// renders a motion element). Mock it to static pass-throughs: motion.div/
// button render the underlying element with animation props stripped, and
// useReducedMotion reports reduced so consumers skip motion entirely.
// Production code is unaffected (this mock lives only in tests).
const { mock: bunMockModule } = await import("bun:test");
import type React from "react";
const ReactMod = await import("react");
const motionTagCache = new Map<string, React.ComponentType<Record<string, unknown>>>();
function motionProxy(tag: string) {
  let C = motionTagCache.get(tag);
  if (!C) {
    C = (props: Record<string, unknown>) => {
      const { initial, animate, exit, transition, variants, whileHover, whileTap, ...rest } = props;
      void initial; void animate; void exit; void transition; void variants; void whileHover; void whileTap;
      return ReactMod.createElement(tag, rest);
    };
    motionTagCache.set(tag, C);
  }
  return C;
}
const motionHandler = new Proxy({} as Record<string, unknown>, {
  get: (_t, tag: string) => motionProxy(String(tag)),
});
bunMockModule.module("framer-motion", () => ({
  motion: motionHandler,
  AnimatePresence: ({ children }: { children?: unknown }) => children ?? null,
  useReducedMotion: () => true,
  useAnimation: () => ({ start: async () => undefined, stop: () => undefined }),
}));

const { cleanup } = await import("@testing-library/react");

afterEach(() => {
  cleanup();
});
