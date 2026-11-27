"use client"
// Confirm dialog — backed by Radix AlertDialog for destructive safety and focus management.
import { useState } from "react"
import { Button } from "@/components/ui/button"
import {
  AlertDialog,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from "@/components/ui/alert-dialog"

export function ConfirmDialog({ open, onOpenChange, title, description, confirmLabel = "Confirm", destructive, onConfirm, loading }: {
  open: boolean; onOpenChange: (v: boolean) => void; title: string; description?: string
  confirmLabel?: string; destructive?: boolean; onConfirm: () => void | Promise<void>; loading?: boolean
}) {
  const [busy, setBusy] = useState(false)
  const working = busy || Boolean(loading)
  const confirm = async () => {
    if (working) return
    setBusy(true)
    try {
      await Promise.resolve(onConfirm())
    } finally {
      setBusy(false)
    }
  }
  return (
    <AlertDialog open={open} onOpenChange={(next) => { if (!working) onOpenChange(next) }}>
      <AlertDialogContent className="sm:max-w-md">
        <AlertDialogHeader>
          <AlertDialogTitle>{title}</AlertDialogTitle>
          {description
            ? <AlertDialogDescription>{description}</AlertDialogDescription>
            : <AlertDialogDescription className="sr-only">{title}</AlertDialogDescription>}
        </AlertDialogHeader>
        <AlertDialogFooter>
          <AlertDialogCancel disabled={working}>Cancel</AlertDialogCancel>
          <Button variant={destructive ? "destructive" : "default"} onClick={() => void confirm()} loading={working} disabled={working}>
            {working ? "Working…" : confirmLabel}
          </Button>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  )
}
