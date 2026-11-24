"use client"

import { CreditCard, Loader2 } from "lucide-react"
import { Button } from "@/components/ui/button"
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog"

export interface MockOrder {
  orderId?: string
  amount?: number
  amountInr?: number
  seats?: number
  planName: string
}

export function MockCheckoutDialog({ order, confirming, onCancel, onConfirm }: {
  order: MockOrder | null
  confirming: boolean
  onCancel: () => void
  onConfirm: () => void
}) {
  const inr = (n: number) => `₹${n.toLocaleString("en-IN")}`
  return (
    <Dialog open={order !== null} onOpenChange={(o) => !o && onCancel()}>
      <DialogContent className="sm:max-w-md">
        <DialogHeader>
          <DialogTitle className="flex items-center gap-2 text-base"><CreditCard className="h-4 w-4 text-emerald-700" aria-hidden /> Simulated checkout</DialogTitle>
          <DialogDescription className="text-xs text-stone-500">
            Razorpay keys are not configured, so this environment runs in explicit mock mode. No real money moves.
          </DialogDescription>
        </DialogHeader>
        <div className="rounded-md bg-stone-50 p-3 text-sm text-stone-700 ring-1 ring-inset ring-stone-200">
          <p><strong>{order?.planName}</strong> — {order?.seats} seat(s)</p>
          <p className="mt-1 text-lg font-bold">{inr(order?.amountInr ?? Math.round((order?.amount || 0) / 100))}</p>
        </div>
        <DialogFooter>
          <Button variant="outline" onClick={onCancel}>Cancel</Button>
          <Button onClick={onConfirm} disabled={confirming} className="bg-emerald-700 text-white hover:bg-emerald-800">
            {confirming ? <Loader2 className="mr-1.5 h-4 w-4 animate-spin" aria-hidden /> : null}Confirm simulated payment
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
