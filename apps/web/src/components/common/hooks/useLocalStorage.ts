"use client";

import { useEffect, useState } from "react";

export function useLocalStorage<T>(key: string, initialValue: T) {
  const [value, setValue] = useState<T>(initialValue);
  const [hydrated, setHydrated] = useState(false);

  useEffect(() => {
    try {
      const raw = window.localStorage.getItem(key);
      if (raw) queueMicrotask(() => setValue(JSON.parse(raw) as T));
    } catch {
      // ignore malformed storage
    }
    queueMicrotask(() => setHydrated(true));
  }, [key]);

  useEffect(() => {
    if (!hydrated) return;
    try {
      window.localStorage.setItem(key, JSON.stringify(value));
    } catch {
      // ignore quota/private-mode errors
    }
  }, [key, value, hydrated]);

  return [value, setValue, hydrated] as const;
}
