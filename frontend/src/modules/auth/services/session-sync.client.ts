"use client";

const CHANNEL_NAME = "workzenhr:session-sync";
const STORAGE_KEY = "workzenhr:session-sync";

/**
 * Synchronize session state between tabs on the same origin. Messages carry
 * only a versioned refresh signal — never cookies, tokens, user IDs or HR data.
 */
interface SessionSyncMessage {
  version: 1;
  type: "refresh";
  nonce: string;
}

function isSessionSyncMessage(value: unknown): value is SessionSyncMessage {
  if (!value || typeof value !== "object") return false;
  const message = value as Partial<SessionSyncMessage>;
  return message.version === 1 && message.type === "refresh"
    && typeof message.nonce === "string";
}

function createMessage(): SessionSyncMessage {
  return {
    version: 1,
    type: "refresh",
    nonce: `${Date.now()}-${Math.random().toString(36).slice(2)}`,
  };
}

export function publishSessionSync(): void {
  if (typeof window === "undefined") return;
  const message = createMessage();

  if (typeof BroadcastChannel !== "undefined") {
    try {
      const channel = new BroadcastChannel(CHANNEL_NAME);
      channel.postMessage(message);
      channel.close();
      return;
    } catch {
      // Fall through to the storage-event transport when BroadcastChannel is
      // unavailable or blocked by the browser's privacy settings.
    }
  }

  try {
    window.localStorage.setItem(STORAGE_KEY, JSON.stringify(message));
    window.localStorage.removeItem(STORAGE_KEY);
  } catch {
    // Storage can be disabled (e.g. private mode). The server-side session
    // remains authoritative and the next API request still enforces logout.
  }
}

export function subscribeToSessionSync(onSync: () => void): () => void {
  if (typeof window === "undefined") return () => undefined;

  let channel: BroadcastChannel | null = null;
  const handleMessage = (value: unknown) => {
    if (isSessionSyncMessage(value)) onSync();
  };

  if (typeof BroadcastChannel !== "undefined") {
    try {
      channel = new BroadcastChannel(CHANNEL_NAME);
      channel.addEventListener("message", (event: MessageEvent<unknown>) => {
        handleMessage(event.data);
      });
    } catch {
      channel = null;
    }
  }

  const handleStorage = (event: StorageEvent) => {
    if (event.key !== STORAGE_KEY || !event.newValue) return;
    try {
      handleMessage(JSON.parse(event.newValue));
    } catch {
      // Ignore malformed or unrelated storage values.
    }
  };

  if (!channel) window.addEventListener("storage", handleStorage);

  return () => {
    channel?.close();
    if (!channel) window.removeEventListener("storage", handleStorage);
  };
}
