// WorkZen HR — PWA install prompt store.
//
// Captures the browser's `beforeinstallprompt` event (Chrome / Edge / Android)
// so the app can offer install at the right moment; falls back to an
// "Add to Home Screen" hint on iOS Safari where no such event exists. The
// dismissal is remembered in localStorage (try/catch for blocked storage).
//
// SSR-safe: nothing touches window/navigator until a client subscribes.

export interface BeforeInstallPromptEvent extends Event {
  prompt(): Promise<void>;
  userChoice: Promise<{ outcome: "accepted" | "dismissed"; platform?: string }>;
}

export type InstallPromptState = { kind: "hidden" } | { kind: "native" } | { kind: "ios" };

export const INSTALL_DISMISSED_KEY = "wzh-install-prompt:dismissed";

type Listener = () => void;

const HIDDEN: InstallPromptState = { kind: "hidden" };
const listeners = new Set<Listener>();

let deferredPrompt: BeforeInstallPromptEvent | null = null;
let installed = false;
let dismissed: boolean | null = null;
let bound = false;
let snapshot: InstallPromptState = HIDDEN;

function isStandalone(): boolean {
  if (typeof window === "undefined") return true;
  try {
    if (window.matchMedia?.("(display-mode: standalone)").matches) return true;
  } catch {
    // matchMedia unavailable — fall through to the iOS flag.
  }
  return (window.navigator as Navigator & { standalone?: boolean }).standalone === true;
}

function isIosSafari(): boolean {
  if (typeof navigator === "undefined") return false;
  const ua = navigator.userAgent || "";
  if (!/iphone|ipad|ipod/i.test(ua)) return false;
  // Chrome/Firefox/Edge on iOS cannot add to the home screen from their menu.
  return !/crios|fxios|edgios/i.test(ua);
}

function readDismissed(): boolean {
  if (dismissed !== null) return dismissed;
  try {
    dismissed =
      typeof window !== "undefined" && window.localStorage.getItem(INSTALL_DISMISSED_KEY) === "1";
  } catch {
    dismissed = false;
  }
  return dismissed;
}

function computeState(): InstallPromptState {
  if (installed || isStandalone() || readDismissed()) return HIDDEN;
  if (deferredPrompt) return { kind: "native" };
  if (isIosSafari()) return { kind: "ios" };
  return HIDDEN;
}

function refresh(): void {
  snapshot = computeState();
  for (const listener of listeners) {
    try {
      listener();
    } catch {
      // A broken subscriber must not block the others.
    }
  }
}

function handleBeforeInstallPrompt(event: Event): void {
  event.preventDefault();
  deferredPrompt = event as BeforeInstallPromptEvent;
  refresh();
}

function handleAppInstalled(): void {
  installed = true;
  deferredPrompt = null;
  refresh();
}

function bindWindowEvents(): void {
  if (bound || typeof window === "undefined") return;
  bound = true;
  window.addEventListener("beforeinstallprompt", handleBeforeInstallPrompt);
  window.addEventListener("appinstalled", handleAppInstalled);
}

/** Snapshot for useSyncExternalStore on the client. */
export function getInstallPromptState(): InstallPromptState {
  return snapshot;
}

/** Server / hydration snapshot: nothing is shown until the client subscribes. */
export function getServerInstallPromptSnapshot(): InstallPromptState {
  return HIDDEN;
}

export function subscribeInstallPrompt(listener: Listener): () => void {
  listeners.add(listener);
  bindWindowEvents();
  // Pick up state that changed between render and subscribe (React checks the
  // snapshot again after subscribing).
  snapshot = computeState();
  return () => {
    listeners.delete(listener);
  };
}

/** Show the browser's native install dialog. Returns the user's choice. */
export async function promptInstall(): Promise<"accepted" | "dismissed" | "unavailable"> {
  const event = deferredPrompt;
  if (!event) return "unavailable";
  // A beforeinstallprompt event can only be prompted once.
  deferredPrompt = null;
  try {
    await event.prompt();
    const choice = await event.userChoice;
    installed = choice?.outcome === "accepted";
    refresh();
    return choice?.outcome ?? "dismissed";
  } catch {
    refresh();
    return "unavailable";
  }
}

export function dismissInstallPrompt(): void {
  dismissed = true;
  try {
    if (typeof window !== "undefined") window.localStorage.setItem(INSTALL_DISMISSED_KEY, "1");
  } catch {
    // Storage blocked — dismissal still applies for this visit.
  }
  refresh();
}

/** Restore the initial store between tests. Window listeners stay bound once. */
export function resetInstallPromptForTests(): void {
  listeners.clear();
  deferredPrompt = null;
  installed = false;
  dismissed = null;
  snapshot = HIDDEN;
}
