import { readJson } from "@/lib/server/json"
import { db } from "@/lib/db"
import { ApiError, requireTenant, route } from "@/lib/server/api"
import { GST_RATE, reverseGst } from "@/lib/server/gst"

function esc(value: unknown): string {
  return String(value ?? "")
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
}

function inr(n: number): string {
  return `₹${Math.round(n).toLocaleString("en-IN")}`
}

/**
 * Printable GST invoice (browser → Print to PDF). This is the tax document a
 * customer's finance team needs: supplier + buyer identity, GSTIN, place of
 * supply, taxable value, CGST/SGST or IGST and the invoice total.
 */
export const GET = route(async (req, { params }: { params: Promise<{ id: string }> }) => {
  const ctx = await requireTenant(req, "settings:manage")
  const { id } = await params
  const tid = ctx.tenant.id
  const payment = await db.payment.findFirst({ where: { id, tenantId: tid } })
  if (!payment) throw new ApiError(404, "Invoice not found")
  const tenant = await db.tenant.findFirst({ where: { id: tid } })
  if (!tenant) throw new ApiError(404, "Workspace not found")
  const settingsRow = await db.tenantSetting.findUnique({ where: { tenantId: tid } })
  const settings = settingsRow ? (readJson<Record<string, unknown>>(settingsRow?.data, {})) : {}

  // Legacy rows (pre-GST) have no breakup — derive it for display only.
  const legacy = !payment.baseAmount
  const breakup = legacy ? reverseGst(payment.amount, payment.placeOfSupply) : null
  const baseAmount = legacy ? breakup!.baseAmount : payment.baseAmount
  const cgst = legacy ? breakup!.cgst : payment.cgst
  const sgst = legacy ? breakup!.sgst : payment.sgst
  const igst = legacy ? breakup!.igst : payment.igst
  const taxTotal = cgst + sgst + igst
  const total = payment.amount

  const sellerName = process.env.SELLER_LEGAL_NAME || "WorkZenHR Technologies Pvt Ltd"
  const sellerGstin = process.env.SELLER_GSTIN || "GSTIN not configured"
  const sellerAddress = process.env.SELLER_ADDRESS || "Bengaluru, Karnataka, India"
  const buyerGstin = payment.buyerGstin || (typeof settings.gstin === "string" ? settings.gstin : null)
  const billingAddress = typeof settings.address === "string" ? settings.address : ""

  const html = `<!doctype html>
<html lang="en"><head><meta charset="utf-8" />
<title>${esc(payment.invoiceNumber)} — ${esc(tenant.name)}</title>
<style>
  :root { color-scheme: light; }
  body { font-family: ui-sans-serif, system-ui, -apple-system, "Segoe UI", Arial, sans-serif; color: #1c1917; margin: 0; padding: 32px; background: #fff; }
  .sheet { max-width: 760px; margin: 0 auto; }
  h1 { font-size: 20px; margin: 0 0 4px; letter-spacing: -0.01em; }
  .muted { color: #78716c; font-size: 12px; }
  .row { display: flex; justify-content: space-between; gap: 24px; }
  .box { border: 1px solid #e7e5e4; border-radius: 8px; padding: 14px 16px; margin-top: 20px; }
  table { width: 100%; border-collapse: collapse; margin-top: 20px; font-size: 13px; }
  th { text-align: left; background: #f5f5f4; padding: 9px 10px; font-weight: 600; border-bottom: 1px solid #e7e5e4; }
  td { padding: 9px 10px; border-bottom: 1px solid #f5f5f4; }
  .num { text-align: right; font-variant-numeric: tabular-nums; }
  .total { font-weight: 700; font-size: 15px; }
  .badge { display: inline-block; padding: 2px 8px; border-radius: 999px; background: #ecfdf5; color: #047857; font-size: 11px; font-weight: 600; border: 1px solid #a7f3d0; }
  .hint { margin-top: 22px; font-size: 11px; color: #78716c; line-height: 1.6; }
  @media print { body { padding: 0; } .noprint { display: none; } }
</style></head>
<body><div class="sheet">
  <div class="row">
    <div>
      <h1>${esc(sellerName)}</h1>
      <div class="muted">${esc(sellerAddress)}</div>
      <div class="muted">GSTIN: ${esc(sellerGstin)}</div>
    </div>
    <div style="text-align:right">
      <div class="badge">TAX INVOICE</div>
      <div style="margin-top:8px;font-size:13px"><strong>${esc(payment.invoiceNumber)}</strong></div>
      <div class="muted">${esc((payment.paidAt || payment.createdAt).toISOString().slice(0, 10))}</div>
    </div>
  </div>

  <div class="box row">
    <div>
      <div class="muted" style="text-transform:uppercase;letter-spacing:.06em">Billed to</div>
      <div style="font-weight:600;margin-top:4px">${esc(tenant.name)}</div>
      ${billingAddress ? `<div class="muted">${esc(billingAddress)}</div>` : ""}
      ${buyerGstin ? `<div class="muted">GSTIN: ${esc(buyerGstin)}</div>` : `<div class="muted">GSTIN: not provided</div>`}
    </div>
    <div style="text-align:right">
      <div class="muted">Place of supply</div>
      <div style="font-weight:600;margin-top:4px">${esc(payment.placeOfSupply || "—")}</div>
      <div class="muted" style="margin-top:6px">Status: ${esc(payment.status)}</div>
    </div>
  </div>

  <table>
    <thead><tr><th>Description</th><th class="num">HSN/SAC</th><th class="num">Taxable value</th></tr></thead>
    <tbody>
      <tr>
        <td>${esc(payment.description || "WorkZenHR subscription")}</td>
        <td class="num">998314</td>
        <td class="num">${inr(baseAmount)}</td>
      </tr>
    </tbody>
  </table>

  <table>
    <tbody>
      <tr><td>Taxable value</td><td class="num">${inr(baseAmount)}</td></tr>
      ${igst > 0
        ? `<tr><td>IGST @ ${GST_RATE}%</td><td class="num">${inr(igst)}</td></tr>`
        : `<tr><td>CGST @ ${GST_RATE / 2}%</td><td class="num">${inr(cgst)}</td></tr>
           <tr><td>SGST @ ${GST_RATE / 2}%</td><td class="num">${inr(sgst)}</td></tr>`}
      <tr><td>Total tax</td><td class="num">${inr(taxTotal)}</td></tr>
      <tr><td class="total">Invoice total (INR)</td><td class="num total">${inr(total)}</td></tr>
    </tbody>
  </table>

  <p class="hint">
    This is a computer-generated tax invoice. Amounts are in Indian Rupees.
    ${legacy ? "Tax breakup for this legacy invoice was derived from the settled total." : ""}
    Payment reference: ${esc(payment.reference || "—")} · Provider: ${esc(payment.provider)}.
  </p>
  <p class="noprint"><button onclick="window.print()">Print / Save as PDF</button></p>
</div></body></html>`

  return new Response(html, {
    headers: {
      "Content-Type": "text/html; charset=utf-8",
      "Cache-Control": "no-store",
      "X-Content-Type-Options": "nosniff",
      "Content-Disposition": `inline; filename="${payment.invoiceNumber.replace(/[^A-Za-z0-9-]/g, "")}.html"`,
    },
  })
})
