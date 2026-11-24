"use client";

import React, { createContext, useCallback, useContext, useMemo, useState } from "react";
import { AlertCircle, CheckCircle2, Info, X, XCircle } from "lucide-react";
import type { AlertOptions, FeedbackContextType, ToastItem, ToastOptions } from "./types";
import { ConfirmDialog } from "../ui/ConfirmDialog";

const FeedbackCtx = createContext<FeedbackContextType | undefined>(undefined);

interface ActiveAlert extends AlertOptions {
  type: "alert" | "confirm" | "delete";
  open: boolean;
}

const icons = {
  success: <CheckCircle2 className="h-4 w-4 text-emerald-600" aria-hidden />,
  error: <XCircle className="h-4 w-4 text-rose-600" aria-hidden />,
  warning: <AlertCircle className="h-4 w-4 text-amber-600" aria-hidden />,
  info: <Info className="h-4 w-4 text-stone-500" aria-hidden />,
};

export function FeedbackProvider({ children, maxToasts = 5 }: { children: React.ReactNode; maxToasts?: number }) {
  const [toasts, setToasts] = useState<ToastItem[]>([]);
  const [alert, setAlert] = useState<ActiveAlert | null>(null);

  const showToast = useCallback((options: ToastOptions) => {
    const id = `t-${Date.now()}-${Math.random().toString(36).slice(2, 7)}`;
    setToasts((prev) => [...prev, { ...options, id }].slice(-maxToasts));
    const duration = options.duration ?? 4000;
    if (duration > 0) setTimeout(() => setToasts((prev) => prev.filter((t) => t.id !== id)), duration);
  }, [maxToasts]);

  const success = useCallback((m: string, d?: string) => showToast({ message: m, description: d, type: "success" }), [showToast]);
  const error = useCallback((m: string, d?: string) => showToast({ message: m, description: d, type: "error", duration: 6000 }), [showToast]);
  const warning = useCallback((m: string, d?: string) => showToast({ message: m, description: d, type: "warning" }), [showToast]);
  const info = useCallback((m: string, d?: string) => showToast({ message: m, description: d, type: "info" }), [showToast]);

  const openAlert = useCallback((type: ActiveAlert["type"], options: AlertOptions) => setAlert({ ...options, type, open: true }), []);

  const value = useMemo<FeedbackContextType>(() => ({
    showToast, success, error, warning, info,
    showAlert: (o) => openAlert("alert", o),
    showConfirm: (o) => openAlert("confirm", o),
    showDelete: (o) => openAlert("delete", o),
    hideToast: (id) => setToasts((prev) => prev.filter((t) => t.id !== id)),
    clearAllToasts: () => setToasts([]),
  }), [showToast, success, error, warning, info, openAlert]);

  return (
    <FeedbackCtx.Provider value={value}>
      {children}

      <div className="pointer-events-none fixed bottom-4 right-4 z-[9999] flex w-full max-w-sm flex-col gap-2" aria-live="polite">
        {toasts.map((t) => (
          <div key={t.id} className="pointer-events-auto flex items-start gap-3 rounded-lg border border-stone-200 bg-white p-3 shadow-lg">
            <span className="mt-0.5 shrink-0">{icons[t.type || "info"]}</span>
            <div className="min-w-0 flex-1">
              <p className="text-sm font-medium text-stone-900">{t.message}</p>
              {t.description && <p className="mt-0.5 text-xs text-stone-500">{t.description}</p>}
            </div>
            <button type="button" onClick={() => setToasts((prev) => prev.filter((x) => x.id !== t.id))} aria-label="Dismiss notification" className="rounded p-1 text-stone-400 hover:bg-stone-100">
              <X className="h-3.5 w-3.5" aria-hidden />
            </button>
          </div>
        ))}
      </div>

      <ConfirmDialog
        open={Boolean(alert?.open)}
        onOpenChange={(v) => setAlert((prev) => (prev ? { ...prev, open: v } : null))}
        title={alert?.title || ""}
        description={alert?.description}
        confirmLabel={alert?.confirmLabel}
        destructive={alert?.type === "delete"}
        loading={alert?.isLoading}
        onConfirm={() => { void alert?.onConfirm?.(); setAlert(null); }}
      />
    </FeedbackCtx.Provider>
  );
}

export function useFeedback(): FeedbackContextType {
  const ctx = useContext(FeedbackCtx);
  if (!ctx) throw new Error("useFeedback must be used within FeedbackProvider");
  return ctx;
}

export const useAlert = useFeedback;
