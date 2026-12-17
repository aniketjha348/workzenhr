import { afterEach, describe, expect, test } from "bun:test";
import {
  publishSessionSync,
  subscribeToSessionSync,
} from "@/modules/auth/services/session-sync.client";

type MessageListener = (event: { data: unknown }) => void;

class FakeBroadcastChannel {
  static instances: FakeBroadcastChannel[] = [];
  static lastMessage: unknown;

  readonly listeners = new Set<MessageListener>();
  closed = false;

  constructor(_name: string) {
    FakeBroadcastChannel.instances.push(this);
  }

  addEventListener(type: string, listener: MessageListener) {
    if (type === "message") this.listeners.add(listener);
  }

  postMessage(data: unknown) {
    FakeBroadcastChannel.lastMessage = data;
    for (const channel of FakeBroadcastChannel.instances) {
      if (channel === this || channel.closed) continue;
      for (const listener of channel.listeners) listener({ data });
    }
  }

  close() {
    this.closed = true;
    this.listeners.clear();
  }

  deliver(data: unknown) {
    for (const listener of this.listeners) listener({ data });
  }

  static reset() {
    FakeBroadcastChannel.instances = [];
    FakeBroadcastChannel.lastMessage = undefined;
  }
}

const originalBroadcastChannel = Object.getOwnPropertyDescriptor(
  globalThis,
  "BroadcastChannel",
);

function setBroadcastChannel(value: unknown) {
  Object.defineProperty(globalThis, "BroadcastChannel", {
    configurable: true,
    writable: true,
    value,
  });
}

afterEach(() => {
  if (originalBroadcastChannel) {
    Object.defineProperty(globalThis, "BroadcastChannel", originalBroadcastChannel);
  } else {
    Reflect.deleteProperty(globalThis, "BroadcastChannel");
  }
  FakeBroadcastChannel.reset();
  window.localStorage.removeItem("workzenhr:session-sync");
});

describe("cross-tab session synchronization", () => {
  test("publishes only a credential-free refresh signal via BroadcastChannel", () => {
    setBroadcastChannel(FakeBroadcastChannel);

    const onSync = () => {};
    const unsubscribe = subscribeToSessionSync(onSync);
    const listenerChannel = FakeBroadcastChannel.instances[0];
    const handler = () => {};
    const spy = { calls: 0 };
    const stop = subscribeToSessionSync(() => { spy.calls += 1; });

    publishSessionSync();

    expect(spy.calls).toBe(1);
    expect(FakeBroadcastChannel.lastMessage).toMatchObject({
      version: 1,
      type: "refresh",
    });
    expect(Object.keys(FakeBroadcastChannel.lastMessage as object).sort()).toEqual([
      "nonce",
      "type",
      "version",
    ]);
    expect(FakeBroadcastChannel.instances.some((channel) => channel.closed)).toBe(true);

    unsubscribe();
    stop();
    expect(listenerChannel.closed).toBe(true);
    void handler;
  });

  test("ignores malformed BroadcastChannel messages", () => {
    setBroadcastChannel(FakeBroadcastChannel);
    let calls = 0;
    const unsubscribe = subscribeToSessionSync(() => { calls += 1; });
    const channel = FakeBroadcastChannel.instances[0];

    channel.deliver({ version: 1, type: "logout", nonce: "x" });
    channel.deliver({ version: 1, type: "refresh", nonce: 4 });
    channel.deliver("not-a-message");

    expect(calls).toBe(0);
    channel.deliver({ version: 1, type: "refresh", nonce: "valid" });
    expect(calls).toBe(1);
    unsubscribe();
  });

  test("uses the storage-event fallback when BroadcastChannel is unavailable", () => {
    setBroadcastChannel(undefined);
    let calls = 0;
    const unsubscribe = subscribeToSessionSync(() => { calls += 1; });

    window.dispatchEvent(new StorageEvent("storage", {
      key: "workzenhr:session-sync",
      newValue: JSON.stringify({ version: 1, type: "refresh", nonce: "ok" }),
    }));
    window.dispatchEvent(new StorageEvent("storage", {
      key: "another-key",
      newValue: JSON.stringify({ version: 1, type: "refresh", nonce: "ignored" }),
    }));
    window.dispatchEvent(new StorageEvent("storage", {
      key: "workzenhr:session-sync",
      newValue: "{broken",
    }));

    expect(calls).toBe(1);
    unsubscribe();
  });
});
