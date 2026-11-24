import { Receipt } from "lucide-react"

export function InvoiceHistory({ payments }: { payments: Array<{ id: string; invoiceNumber: string; amount: number; status: string; description: string | null; paidAt: string | null; createdAt: string }> }) {
  const fmtDate = (s: string | null) => (s ? new Date(s).toLocaleDateString("en-IN", { day: "numeric", month: "short", year: "numeric" }) : "—")
  const inr = (n: number) => `₹${n.toLocaleString("en-IN")}`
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
                  <td className="px-4 py-2.5 font-mono text-xs text-stone-700">{p.invoiceNumber}</td>
                  <td className="px-4 py-2.5 text-xs text-stone-500">{fmtDate(p.paidAt || p.createdAt)}</td>
                  <td className="max-w-[280px] truncate px-4 py-2.5 text-xs text-stone-500" title={p.description || ""}>{p.description || "—"}</td>
                  <td className="px-4 py-2.5 text-right text-xs font-semibold text-stone-800">{inr(p.amount)}</td>
                  <td className="px-4 py-2.5"><span className="rounded-full bg-emerald-50 px-2 py-0.5 text-[10px] font-semibold text-emerald-700 ring-1 ring-inset ring-emerald-200">{p.status}</span></td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </div>
  )
}
