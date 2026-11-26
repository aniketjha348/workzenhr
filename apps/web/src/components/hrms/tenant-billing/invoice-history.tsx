"use client"
import { Receipt } from "lucide-react"
import { StatusBadge } from "@/components/hrms/primitives"
import { money, fmtDate } from "@/lib/client/format"
import { downloadViaApi, ApiClientError } from "@/lib/client/api"
import { toast } from "sonner"

export function InvoiceHistory({ payments }: { payments: Array<{ id: string; invoiceNumber: string; amount: number; status: string; description: string | null; paidAt: string | null; createdAt: string }> }) {
  const inr = money
  return (
    <div className="rounded-lg border border-stone-200 bg-white">
      <div className="flex items-center gap-2 border-b border-stone-100 px-4 py-3">
        <Receipt className="h-4 w-4 text-stone-400" aria-hidden />
        <h3 className="text-sm font-semibold text-stone-900">Invoice history</h3>
      </div>
      {payments.length === 0 ? (
        <p className="px-4 py-8 text-center text-sm text-stone-400">No payments yet.</p>
      ) : (
        <div className="overflow-x-auto">
          <table className="w-full text-left text-sm">
            <thead>
              <tr className="border-b border-stone-100 text-xs text-stone-400">
                <th className="px-4 py-2 font-medium">Invoice</th>
                <th className="px-4 py-2 font-medium">Date</th>
                <th className="px-4 py-2 font-medium">Description</th>
                <th className="px-4 py-2 text-right font-medium">Amount</th>
                <th className="px-4 py-2 font-medium">Status</th>
              </tr>
            </thead>
            <tbody>
              {payments.map((p) => (
                <tr key={p.id} className="border-b border-stone-50 last:border-0">
                  <td className="px-4 py-2.5 font-mono text-xs text-stone-700">
                    <button type="button" onClick={() => downloadViaApi(`/api/v1/tenant/payments/${p.id}/invoice`, `${p.invoiceNumber}.pdf`, true).catch((e) => toast.error(e instanceof ApiClientError ? e.message : "Could not open invoice"))} className="text-emerald-700 hover:underline">{p.invoiceNumber}</button>
                  </td>
                  <td className="px-4 py-2.5 text-xs text-stone-500">{fmtDate(p.paidAt || p.createdAt)}</td>
                  <td className="max-w-[280px] truncate px-4 py-2.5 text-xs text-stone-500" title={p.description || ""}>{p.description || "—"}</td>
                  <td className="px-4 py-2.5 text-right text-xs font-semibold text-stone-800">{inr(p.amount)}<span className="ml-1 font-normal text-stone-400">incl. GST</span></td>
                  <td className="px-4 py-2.5"><StatusBadge status={p.status} /></td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </div>
  )
}
