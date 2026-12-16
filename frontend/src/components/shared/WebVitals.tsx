"use client";

// WorkZen HR — zero-dependency field Core Web Vitals (LCP/CLS/INP/FCP/TTFB).
// PerformanceObserver only (no web-vitals package). Samples are buffered
// in memory and beaconed once per flush (tab hidden / pagehide) to
// POST /api/v1/public/vitals; repeated flush triggers cannot re-send a
// sample that was already sent. Unsupported browsers fail silently.
import { useEffect } from "react";

type MetricName = "LCP" | "CLS" | "INP" | "FCP" | "TTFB";

interface MetricPayload {
  name: MetricName;
  value: number;
  id: string;
  route: string;
}

// Minimal structural views over PerformanceEntry subtypes (not every
// browser exposes them in lib.dom); access is guarded at runtime.
interface LcpEntry extends PerformanceEntry {
  id?: number | string;
  hadRecentInput?: boolean;
}
interface LayoutShiftEntry extends PerformanceEntry {
  id?: number | string;
  value: number;
  hadRecentInput: boolean;
}
interface EventTimingEntry extends PerformanceEntry {
  duration: number;
  processingStart?: number;
  processingEnd?: number;
  interactionId?: number;
}

const ENDPOINT = "/api/v1/public/vitals";

export default function WebVitals(): null {
  useEffect(() => {
    if (typeof window === "undefined" || typeof PerformanceObserver === "undefined") return;

    const pending = new Map<MetricName, MetricPayload>();
    const sent = new Set<string>();
    const seenEntries = new Set<string>();
    const observers: PerformanceObserver[] = [];
    let clsValue = 0;
    let inpValue = 0;

    let pageId = "page";
    try {
      pageId = Math.round(performance.timeOrigin).toString(36);
    } catch {
      // Keep the fallback id; synthetic ids only need <=64 chars.
    }

    const record = (name: MetricName, value: number, id: string) => {
      if (!Number.isFinite(value) || value < 0) return;
      const scale = name === "CLS" ? 10000 : 100;
      pending.set(name, {
        name,
        value: Math.round(value * scale) / scale,
        id: id ? id.slice(0, 64) : `${name.toLowerCase()}-${pageId}`,
        route: (window.location.pathname + window.location.hash).slice(0, 128),
      });
    };

    // Single send per flush: `pending` is drained here, so a hidden ->
    // pagehide sequence (or both firing together) only beacons once per
    // sample. `sent` additionally dedupes name+id+value across flushes.
    const flush = () => {
      if (pending.size === 0) return;
      const batch = [...pending.values()].filter(
        (p) => !sent.has(`${p.name}:${p.id}:${p.value}`)
      );
      pending.clear();
      for (const payload of batch) {
        sent.add(`${payload.name}:${payload.id}:${payload.value}`);
        const body = JSON.stringify(payload);
        let delivered = false;
        try {
          delivered =
            typeof navigator.sendBeacon === "function" &&
            navigator.sendBeacon(ENDPOINT, new Blob([body], { type: "application/json" }));
        } catch {
          delivered = false;
        }
        if (!delivered) {
          try {
            void fetch(ENDPOINT, {
              method: "POST",
              body,
              headers: { "Content-Type": "application/json" },
              keepalive: true,
            }).catch(() => undefined);
          } catch {
            // Telemetry must never surface an error to the page.
          }
        }
      }
    };

    // Dedupe exact observer redeliveries (buffered + live) per entry.
    const seenOnce = (key: string): boolean => {
      if (seenEntries.has(key)) return false;
      seenEntries.add(key);
      return true;
    };

    const observe = (type: string, callback: (entries: PerformanceEntry[]) => void) => {
      try {
        const supported = (
          PerformanceObserver as unknown as { supportedEntryTypes?: readonly string[] }
        ).supportedEntryTypes;
        if (supported && !supported.includes(type)) return;
        const observer = new PerformanceObserver((list) => {
          try {
            callback(list.getEntries() as PerformanceEntry[]);
          } catch {
            // One bad entry must not break measurement.
          }
        });
        observer.observe({ type, buffered: true });
        observers.push(observer);
      } catch {
        // Unsupported entry type/browser: stay silent.
      }
    };

    // TTFB: navigation timing responseStart (no entry.id -> synthetic id).
    try {
      const nav = performance.getEntriesByType("navigation")[0] as
        | PerformanceNavigationTiming
        | undefined;
      if (nav && nav.responseStart > 0) record("TTFB", nav.responseStart, `ttfb-${pageId}`);
    } catch {
      // Navigation timing unavailable: skip TTFB only.
    }

    // LCP: latest (largest) candidate wins; startTime is the metric value.
    observe("largest-contentful-paint", (entries) => {
      for (const raw of entries) {
        const entry = raw as LcpEntry;
        if (entry.hadRecentInput) continue;
        if (!seenOnce(`lcp:${entry.id ?? ""}:${entry.startTime}`)) continue;
        record("LCP", entry.startTime, entry.id ? String(entry.id) : `lcp-${pageId}`);
      }
    });

    // CLS (simplified): sum every non-input layout-shift value. No
    // session-window capping, so long sessions can overstate CLS.
    observe("layout-shift", (entries) => {
      for (const raw of entries) {
        const entry = raw as LayoutShiftEntry;
        if (entry.hadRecentInput || typeof entry.value !== "number") continue;
        if (!seenOnce(`cls:${entry.id ?? ""}:${entry.startTime}:${entry.value}`)) continue;
        clsValue += entry.value;
        record("CLS", clsValue, entry.id ? String(entry.id) : `cls-${pageId}`);
      }
    });

    // INP (approx): 'event' timing entries over 40ms, overall max.
    // `duration` already spans input -> processing/presentation; the
    // processingEnd-startTime term guards runtimes that under-report it.
    observe("event", (entries) => {
      for (const raw of entries) {
        const entry = raw as EventTimingEntry;
        if (!(entry.duration > 40)) continue;
        if (
          !seenOnce(`inp:${entry.interactionId ?? ""}:${entry.name}:${entry.startTime}:${entry.duration}`)
        ) {
          continue;
        }
        const processing =
          typeof entry.processingEnd === "number" ? entry.processingEnd - entry.startTime : 0;
        const candidate = Math.max(entry.duration, processing);
        if (candidate > inpValue) {
          inpValue = candidate;
          record("INP", candidate, entry.interactionId ? String(entry.interactionId) : `inp-${pageId}`);
        }
      }
    });

    // FCP: first-contentful-paint entries only (paint has no entry.id).
    observe("paint", (entries) => {
      for (const raw of entries) {
        if (raw.name !== "first-contentful-paint") continue;
        if (!seenOnce(`fcp:${raw.startTime}`)) continue;
        record("FCP", raw.startTime, `fcp-${pageId}`);
      }
    });

    const onVisibilityChange = () => {
      if (document.visibilityState === "hidden") flush();
    };
    const onPageHide = () => flush();
    document.addEventListener("visibilitychange", onVisibilityChange);
    window.addEventListener("pagehide", onPageHide);

    return () => {
      document.removeEventListener("visibilitychange", onVisibilityChange);
      window.removeEventListener("pagehide", onPageHide);
      for (const observer of observers) {
        try {
          observer.disconnect();
        } catch {
          // Already disconnected.
        }
      }
    };
  }, []);

  return null;
}
