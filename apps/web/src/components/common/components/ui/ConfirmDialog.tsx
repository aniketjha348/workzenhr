"use client";

import React from "react";
import { Modal } from "./Modal";
import { Button } from "./Button";

export function ConfirmDialog({
  open,
  onOpenChange,
  title,
  description,
  confirmLabel = "Confirm",
  destructive,
  onConfirm,
  loading,
}: {
  open: boolean;
  onOpenChange: (v: boolean) => void;
  title: string;
  description?: string;
  confirmLabel?: string;
  destructive?: boolean;
  onConfirm: () => void;
  loading?: boolean;
}) {
  return (
    <Modal open={open} onClose={() => onOpenChange(false)} title={title} description={description} size="sm" showCloseButton={false}>
      <div className="flex justify-end gap-2">
        <Button variant="outline" onClick={() => onOpenChange(false)} disabled={loading}>Cancel</Button>
        <Button variant={destructive ? "danger" : "primary"} onClick={onConfirm} disabled={loading} isLoading={loading}>
          {confirmLabel}
        </Button>
      </div>
    </Modal>
  );
}
