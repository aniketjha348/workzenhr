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

const { cleanup } = await import("@testing-library/react");

afterEach(() => {
  cleanup();
});
