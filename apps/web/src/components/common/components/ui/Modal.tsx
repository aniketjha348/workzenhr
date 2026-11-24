"use client";

import React, { useEffect } from "react";
import { X } from "lucide-react";
import { cn } from "../../utils/cn";

export interface ModalProps {
  open: boolean;
  onClose: () => void;
  title?: string;
  description?: string;
  children: React.ReactNode;
  size?: "sm" | "md" | "lg";
  closeOnOutsideClick?: boolean;
  closeOnEscape?: boolean;
  showCloseButton?: boolean;
  className?: string;
}

const sizes = { sm: "max-w-md", md: "max-w-2xl", lg: "max-w-4xl" };

export function Modal({
  open,
  onClose,
  title,
  description,
  children,
  size = "md",
  closeOnOutsideClick = true,
  closeOnEscape = true,
  showCloseButton = true,
  className,
}: ModalProps) {
  useEffect(() => {
    if (!open || !closeOnEscape) return;
    const onKey = (e: KeyboardEvent) => { if (e.key === "Escape") onClose(); };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [open, closeOnEscape, onClose]);

  if (!open) return null;

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-stone-950/40 p-4"
      onMouseDown={(e) => { if (closeOnOutsideClick && e.target === e.currentTarget) onClose(); }}
    >
      <div
        role="dialog"
        aria-modal="true"
        aria-label={title}
        className={cn("w-full rounded-lg border border-stone-200 bg-white p-6 shadow-xl", sizes[size], className)}
      >
        {(title || showCloseButton) && (
          <div className="mb-4 flex items-start justify-between gap-4">
            <div>
              {title && <h2 className="text-lg font-semibold text-stone-900">{title}</h2>}
              {description && <p className="mt-1 text-sm text-stone-500">{description}</p>}
            </div>
            {showCloseButton && (
              <button type="button" onClick={onClose} aria-label="Close dialog" className="rounded-md p-1 text-stone-400 hover:bg-stone-100 hover:text-stone-700">
                <X className="h-4 w-4" aria-hidden />
              </button>
            )}
          </div>
        )}
        {children}
      </div>
    </div>
  );
}
