// WorkZen HR — browser connectivity store (online/offline + reconnect notice).
//
// A single module-level store shared by the global OfflineBanner and TanStack
// Query's onlineManager. Events come from window "online"/"offline" (which the
// browser also uses to drive navigator.onLine); the "reconnected" state keeps a
// short confirmation visible before settling back to "online".
//
// SSR-safe: nothing touches window/navigator until a client subscribes.

export type ConnectivityState = "online" | "offline" | "reconnected";

/** How long the "Back online" confirmation stays visible after reconnect. */
export const RECONNECTED_NOTICE_MS = 4000;

type Listener = () => void;

const listeners = new Set<Listener>();
let currentState: ConnectivityState | null = null;
let reconnectTimer: ReturnType<typeof setTimeout> | null = null;
let windowBound = false;

function navigatorOnline(): boolean {
  if (typeof navigator === "undefined") return true;
  return navigator.onLine !== false;
}

function emit(): void {
  for (const listener of listeners) {
    try {
      listener();
    } catch {
      // A broken subscriber must not block other listeners.
    }
  }
}

function clearReconnectTimer(): void {
  if (reconnectTimer !== null) {
    clearTimeout(reconnectTimer);
    reconnectTimer = null;
  }
}

function handleOffline(): void {
  clearReconnectTimer();
  if (currentState !== "offline") {
    currentState = "offline";
    emit();
  }
}

function handleOnline(): void {
  const wasOffline = currentState === "offline";
  clearReconnectTimer();
  if (wasOffline) {
    currentState = "reconnected";
    emit();
    reconnectTimer = setTimeout(() => {
      reconnectTimer = null;
      if (currentState === "reconnected") {
        currentState = "online";
        emit();
      }
    }, RECONNECTED_NOTICE_MS);
  } else if (currentState !== "online") {
    currentState = "online";
    emit();
  }
}

function bindWindowEvents(): void {
  if (windowBound || typeof window === "undefined") return;
  windowBound = true;
  window.addEventListener("offline", handleOffline);
  window.addEventListener("online", handleOnline);
}

/** Snapshot for useSyncExternalStore on the client. */
export function getConnectivityState(): ConnectivityState {
  if (currentState === null) {
    currentState = navigatorOnline() ? "online" : "offline";
  }
  return currentState;
}

/** Server / hydration snapshot: assume online so SSR emits no banner. */
export function getServerConnectivitySnapshot(): ConnectivityState {
  return "online";
}

export function subscribeConnectivity(listener: Listener): () => void {
  listeners.add(listener);
  bindWindowEvents();
  return () => {
    listeners.delete(listener);
  };
}

/**
 * Restore the initial state between tests. Window listeners stay bound once
 * (they are singleton handlers), so only the derived state is reset.
 */
export function resetConnectivityForTests(): void {
  clearReconnectTimer();
  currentState = null;
}
