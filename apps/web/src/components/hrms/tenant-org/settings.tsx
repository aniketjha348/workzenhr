"use client"
import { useState } from "react"
import { toast } from "sonner"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select"
import { useApi, mutate, ApiClientError } from "@/lib/client/api"
import { PageHeader, LoadingRows, EmptyState } from "@/components/hrms/primitives"
import { Network, Loader2 } from "lucide-react"
import type { SettingsData } from "./types"

export function SettingsPage() {
  const { data, loading, error, refresh } = useApi<SettingsData>("/api/v1/tenant/settings")
  const [form, setForm] = useState<{
    orgName: string; workHoursPerDay: number; fiscalYearStart: string; address: string; employeeCodePrefix: string
    gstin: string; gstState: string; allowHolidayPunch: boolean; requireSelfiePunch: boolean
    geoLat: string; geoLng: string; geoRadius: string
    branches: Array<{ name: string; lat: string; lng: string; radius: string }>
  } | null>(null)
  const [saving, setSaving] = useState(false)
  if (data && !form) {
    const geo = data.settings.geofence || undefined
    const legacy = geo && !Array.isArray(geo) ? geo : undefined
    const list = Array.isArray(geo) ? geo : []
    setForm({
      orgName: data.tenant.name, workHoursPerDay: data.settings.workHoursPerDay || 8, fiscalYearStart: data.settings.fiscalYearStart || "APRIL",
      address: data.settings.address || "", employeeCodePrefix: data.settings.employeeCodePrefix || "",
      gstin: data.settings.gstin || "", gstState: data.settings.gstState || "", allowHolidayPunch: data.settings.allowHolidayPunch !== false, requireSelfiePunch: data.settings.requireSelfiePunch === true,
      geoLat: legacy?.latitude != null ? String(legacy.latitude) : "", geoLng: legacy?.longitude != null ? String(legacy.longitude) : "", geoRadius: legacy?.radiusMeters != null ? String(legacy.radiusMeters) : "",
      branches: list.map((b) => ({ name: b.name || "", lat: String(b.latitude), lng: String(b.longitude), radius: String(b.radiusMeters) })),
    })
  }
  if (loading && !form) return <LoadingRows rows={6} />
  if (error || !form || !data) return <div className="p-6"><EmptyState title={error || "Failed to load"} /></div>

  const hours = Number(form.workHoursPerDay)
  const lat = form.geoLat ? Number(form.geoLat) : null
  const lng = form.geoLng ? Number(form.geoLng) : null
  const radius = form.geoRadius ? Number(form.geoRadius) : null
  const invalid =
    !Number.isFinite(hours) || hours <= 0 || hours > 24 ||
    (lat !== null && (!Number.isFinite(lat) || lat < -90 || lat > 90)) ||
    (lng !== null && (!Number.isFinite(lng) || lng < -180 || lng > 180)) ||
    (radius !== null && (!Number.isFinite(radius) || radius <= 0))

  const save = async () => {
    if (invalid) return
    setSaving(true)
    try {
      const legacy = form.geoLat && form.geoLng && form.geoRadius
        ? [{ latitude: Number(form.geoLat), longitude: Number(form.geoLng), radiusMeters: Number(form.geoRadius) }]
        : []
      const branches = form.branches
        .filter((b) => b.lat && b.lng && b.radius)
        .map((b) => ({ ...(b.name ? { name: b.name } : {}), latitude: Number(b.lat), longitude: Number(b.lng), radiusMeters: Number(b.radius) }))
      const geofence = branches.length > 0 ? branches : legacy.length > 0 ? legacy : null
      await mutate("/api/v1/tenant/settings", "PATCH", {
        orgName: form.orgName, workHoursPerDay: form.workHoursPerDay, fiscalYearStart: form.fiscalYearStart,
        address: form.address, employeeCodePrefix: form.employeeCodePrefix,
        gstin: form.gstin || null, gstState: form.gstState || null, allowHolidayPunch: form.allowHolidayPunch, requireSelfiePunch: form.requireSelfiePunch, geofence,
      })
      toast.success("Settings saved")
      refresh()
    } catch (e) {
      toast.error(e instanceof ApiClientError ? e.message : "Failed")
    } finally {
      setSaving(false)
    }
  }

  return (
    <div className="max-w-2xl space-y-5">
      <PageHeader title="Organization settings" description="Company profile and workspace defaults." breadcrumbs={["Admin", "Settings"]} />
      <div className="space-y-4 rounded-lg border border-stone-200 bg-white p-5">
        <div className="space-y-1"><Label htmlFor="org-name">Organization name</Label><Input id="org-name" value={form.orgName} onChange={(e) => setForm({ ...form, orgName: e.target.value })} className="border-stone-200" /></div>
        <div className="grid grid-cols-2 gap-3">
          <div className="space-y-1"><Label htmlFor="emp-code-prefix">Employee code prefix</Label><Input id="emp-code-prefix" value={form.employeeCodePrefix} onChange={(e) => setForm({ ...form, employeeCodePrefix: e.target.value.toUpperCase() })} className="border-stone-200" /></div>
          <div className="space-y-1"><Label htmlFor="work-hours">Work hours / day</Label><Input id="work-hours" type="number" min={1} max={24} aria-invalid={!Number.isFinite(hours) || hours <= 0 || hours > 24} value={form.workHoursPerDay} onChange={(e) => setForm({ ...form, workHoursPerDay: +e.target.value })} className="border-stone-200" /></div>
        </div>
        <div className="space-y-1">
          <Label>Fiscal year starts</Label>
          <Select value={form.fiscalYearStart} onValueChange={(v) => setForm({ ...form, fiscalYearStart: v })}>
            <SelectTrigger className="border-stone-200"><SelectValue /></SelectTrigger>
            <SelectContent><SelectItem value="APRIL">April (India)</SelectItem><SelectItem value="JANUARY">January</SelectItem></SelectContent>
          </Select>
        </div>
        <div className="space-y-1"><Label>Registered address</Label><Input value={form.address} onChange={(e) => setForm({ ...form, address: e.target.value })} className="border-stone-200" /></div>

        <p className="border-t border-stone-100 pt-3 text-xs font-semibold uppercase tracking-wider text-stone-500">GST &amp; billing</p>
        <div className="grid grid-cols-2 gap-3">
          <div className="space-y-1"><Label>GSTIN</Label><Input value={form.gstin} onChange={(e) => setForm({ ...form, gstin: e.target.value.toUpperCase() })} className="border-stone-200" placeholder="22AAAAA0000A1Z5" maxLength={15} /></div>
          <div className="space-y-1"><Label>GST state code</Label><Input value={form.gstState} onChange={(e) => setForm({ ...form, gstState: e.target.value.toUpperCase() })} className="border-stone-200" placeholder="KA / MH / WB" maxLength={2} /></div>
        </div>
        <p className="text-xs text-stone-500">Used on subscription invoices. CGST + SGST apply inside your state; IGST applies outside it.</p>

        <p className="border-t border-stone-100 pt-3 text-xs font-semibold uppercase tracking-wider text-stone-500">Attendance controls</p>
        <label className="flex items-center justify-between rounded-md bg-stone-50 px-3 py-2.5 text-sm ring-1 ring-inset ring-stone-200">
          <span className="text-stone-600">Allow attendance punches on public holidays</span>
          <input type="checkbox" checked={form.allowHolidayPunch} onChange={(e) => setForm({ ...form, allowHolidayPunch: e.target.checked })} className="h-4 w-4 accent-emerald-700" />
        </label>
        <label className="flex items-center justify-between rounded-md bg-stone-50 px-3 py-2.5 text-sm ring-1 ring-inset ring-stone-200">
          <span className="text-stone-600">Require a selfie with every punch</span>
          <input type="checkbox" checked={form.requireSelfiePunch} onChange={(e) => setForm({ ...form, requireSelfiePunch: e.target.checked })} className="h-4 w-4 accent-emerald-700" />
        </label>
        <p className="text-xs text-stone-500">Selfies are stored with the attendance record and visible to the employee and their managers.</p>
        {invalid && <p role="alert" className="text-xs font-medium text-rose-600">Enter valid work hours (1–24) and geofence values (latitude −90..90, longitude −180..180, radius &gt; 0).</p>}
        <div className="grid grid-cols-3 gap-3">
          <div className="space-y-1"><Label htmlFor="geo-lat">Office latitude</Label><Input id="geo-lat" value={form.geoLat} onChange={(e) => setForm({ ...form, geoLat: e.target.value })} className="border-stone-200" placeholder="12.9716" inputMode="decimal" /></div>
          <div className="space-y-1"><Label htmlFor="geo-lng">Office longitude</Label><Input id="geo-lng" value={form.geoLng} onChange={(e) => setForm({ ...form, geoLng: e.target.value })} className="border-stone-200" placeholder="77.5946" inputMode="decimal" /></div>
          <div className="space-y-1"><Label htmlFor="geo-radius">Radius (metres)</Label><Input id="geo-radius" value={form.geoRadius} onChange={(e) => setForm({ ...form, geoRadius: e.target.value })} className="border-stone-200" placeholder="200" inputMode="numeric" /></div>
        </div>
        <p className="text-xs text-stone-500">Main office geofence. When set, mobile punches are rejected outside this radius. Leave all three blank to disable geofencing.</p>

        <p className="border-t border-stone-100 pt-3 text-xs font-semibold uppercase tracking-wider text-stone-500">Other office locations (multi-branch)</p>
        {form.branches.map((b, i) => (
          <div key={i} className="grid grid-cols-[1fr_1fr_1fr_80px_36px] items-end gap-2">
            <div className="space-y-1"><Label>Name</Label><Input value={b.name} onChange={(e) => setForm((f) => (f ? { ...f, branches: f.branches.map((x, j) => (j === i ? { ...x, name: e.target.value } : x)) } : f))} className="border-stone-200" placeholder="Branch office" /></div>
            <div className="space-y-1"><Label>Latitude</Label><Input value={b.lat} onChange={(e) => setForm((f) => (f ? { ...f, branches: f.branches.map((x, j) => (j === i ? { ...x, lat: e.target.value } : x)) } : f))} className="border-stone-200" inputMode="decimal" /></div>
            <div className="space-y-1"><Label>Longitude</Label><Input value={b.lng} onChange={(e) => setForm((f) => (f ? { ...f, branches: f.branches.map((x, j) => (j === i ? { ...x, lng: e.target.value } : x)) } : f))} className="border-stone-200" inputMode="decimal" /></div>
            <div className="space-y-1"><Label>Radius</Label><Input value={b.radius} onChange={(e) => setForm((f) => (f ? { ...f, branches: f.branches.map((x, j) => (j === i ? { ...x, radius: e.target.value } : x)) } : f))} className="border-stone-200" inputMode="numeric" /></div>
            <Button variant="outline" size="sm" className="h-9 border-stone-200 px-2 text-rose-600" onClick={() => setForm((f) => (f ? { ...f, branches: f.branches.filter((_, j) => j !== i) } : f))} aria-label={`Remove branch ${b.name || i + 1}`}>×</Button>
          </div>
        ))}
        <Button variant="outline" size="sm" className="border-stone-200" onClick={() => setForm((f) => (f ? { ...f, branches: [...f.branches, { name: "", lat: "", lng: "", radius: "" }] } : f))}>+ Add office location</Button>
        <p className="text-xs text-stone-500">Punch counts as inside if it falls within ANY office's radius — up to 20 locations.</p>
        <div className="flex items-center justify-between rounded-md bg-stone-50 px-3 py-2.5 text-sm ring-1 ring-inset ring-stone-200">
          <span className="flex items-center gap-2 text-stone-600"><Network className="h-4 w-4" />Workspace address</span>
          <code className="text-xs text-stone-500">{data.tenant.slug}.workzenhr.in</code>
        </div>
        <div className="flex justify-end">
          <Button onClick={save} disabled={saving || invalid}>{saving ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}Save settings</Button>
        </div>
      </div>
    </div>
  )
}
