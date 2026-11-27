"use client"
import { useEffect, useRef, useState } from "react"
import { toast } from "sonner"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select"
import { Dialog, DialogBody, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog"
import { useApi, mutate, upload, downloadViaApi, ApiClientError } from "@/lib/client/api"
import { EmployeePicker } from "@/components/hrms/employee-picker"
import { fmtDate } from "@/lib/client/format"
import { PageHeader, DataTable, EmptyState, ConfirmDialog, type Column } from "@/components/hrms/primitives"
import { FileText, Upload, Download, Trash2, Loader2 } from "lucide-react"

interface DocRow { id: string; name: string; category: string; fileName: string | null; sizeBytes: number | null; accessLevel: string; issuedOn: string | null; expiresOn: string | null; createdAt: string; employee: { firstName: string; lastName: string; employeeCode: string } | null }

const DOC_CATEGORIES = ["OFFER_LETTER", "CONTRACT", "ID_PROOF", "CERTIFICATE", "POLICY", "OTHER"]
const ACCESS_LEVELS = ["ADMIN_ONLY", "HR", "MANAGER", "SELF"]

// One page of the vault at a time — the API never streams the whole archive.
const DOC_PAGE_SIZE = 20

export function DocumentsPage({ role }: { role: string }) {
  const canManage = ["OWNER", "HR_ADMIN", "HR_MANAGER"].includes(role)
  const [page, setPage] = useState(1)
  const [searchInput, setSearchInput] = useState("")
  const [search, setSearch] = useState("")
  const [category, setCategory] = useState("ALL")

  useEffect(() => {
    const timer = setTimeout(() => { setSearch(searchInput.trim()); setPage(1) }, 300)
    return () => clearTimeout(timer)
  }, [searchInput])

  const params = new URLSearchParams({ page: String(page), pageSize: String(DOC_PAGE_SIZE) })
  if (search) params.set("q", search)
  if (category !== "ALL") params.set("category", category)
  const { data, loading, error, refresh } = useApi<{
    documents: DocRow[]
    expiringSoon: Array<{ id: string; name: string; expiresOn: string }>
    total: number
  }>(`/api/v1/tenant/documents?${params.toString()}`)
  const [uploadOpen, setUploadOpen] = useState(false)
  const [deleteTarget, setDeleteTarget] = useState<DocRow | null>(null)

  const columns: Column<DocRow>[] = [
    { key: "name", header: "Document", sortValue: (r) => r.name, render: (r) => (
      <div className="flex items-center gap-2.5">
        <span className="flex h-8 w-8 items-center justify-center rounded-md bg-stone-100 text-stone-500"><FileText className="h-4 w-4" /></span>
        <div><p className="font-medium">{r.name}</p><p className="text-xs text-stone-500">{r.category.replace(/_/g, " ").toLowerCase()}{r.employee ? ` · ${r.employee.firstName} ${r.employee.lastName}` : ""}</p></div>
      </div>
    ) },
    { key: "file", header: "File", hideOnMobile: true, render: (r) => r.fileName ? <span className="text-xs text-stone-500">{((r.sizeBytes ?? 0) / 1024).toFixed(1)} KB</span> : <span className="text-xs text-amber-600">no file</span> },
    { key: "access", header: "Access", hideOnMobile: true, render: (r) => <span className="text-xs text-stone-500">{r.accessLevel.replace(/_/g, " ").toLowerCase()}</span> },
    { key: "expires", header: "Expires", sortValue: (r) => r.expiresOn || "", render: (r) => r.expiresOn ? <span className={`text-xs ${new Date(r.expiresOn).getTime() - Date.now() < 30 * 86400000 ? "text-rose-600 font-medium" : "text-stone-500"}`}>{fmtDate(r.expiresOn)}</span> : <span className="text-stone-300">—</span> },
    { key: "actions", header: "", render: (r) => (
      <div className="flex justify-end gap-1.5">
        {r.fileName && <Button variant="outline" size="sm" className="h-7 text-xs" onClick={() => downloadViaApi(`/api/v1/tenant/documents/${r.id}`, r.fileName || r.name).catch((e) => toast.error(e instanceof ApiClientError ? e.message : "Download failed"))}><Download className="mr-1 h-3.5 w-3.5" />Download</Button>}
        {canManage && <Button variant="ghost" size="icon" className="h-7 w-7 text-stone-500 hover:text-rose-600" onClick={() => setDeleteTarget(r)} aria-label={`Delete ${r.name}`}><Trash2 className="h-3.5 w-3.5" /></Button>}
      </div>
    ), className: "text-right" },
  ]

  return (
    <div className="space-y-5">
      <PageHeader title="Documents" description="Secure document vault with role-based access control." breadcrumbs={["Communicate", "Documents"]}
        actions={canManage && <Button size="sm" className="bg-primary hover:bg-primary/90" onClick={() => setUploadOpen(true)}><Upload className="mr-1.5 h-4 w-4" />Add document</Button>} />

      {data && data.expiringSoon.length > 0 && (
        <div className="rounded-lg border border-amber-200 bg-amber-50/70 p-4">
          <p className="text-sm font-medium text-amber-900">{data.expiringSoon.length} document(s) expiring within 30 days</p>
          <ul className="mt-1.5 space-y-0.5">
            {data.expiringSoon.map((d) => <li key={d.id} className="text-xs text-amber-700">{d.name} — expires {fmtDate(d.expiresOn)}</li>)}
          </ul>
        </div>
      )}

      <DataTable columns={columns} rows={data?.documents || []} loading={loading} error={error} onRetry={refresh}
        server={{
          total: data?.total ?? 0,
          page,
          pageSize: DOC_PAGE_SIZE,
          search: searchInput,
          onSearchChange: (value) => { setSearchInput(value); setPage(1) },
          filterValues: { category },
          onFilterChange: (key, value) => { if (key === "category") { setCategory(value); setPage(1) } },
          onPageChange: setPage,
        }}
        filters={[{ key: "category", label: "category", options: DOC_CATEGORIES.map((c) => ({ value: c, label: c.replace(/_/g, " ").toLowerCase().replace(/^\w/, (x) => x.toUpperCase()) })) }]}
        emptyTitle="No documents" emptyDescription="Upload policies, offer letters and certificates." />

      <UploadDocDialog open={uploadOpen} onOpenChange={setUploadOpen} onDone={refresh} />
      <ConfirmDialog open={!!deleteTarget} onOpenChange={(v) => !v && setDeleteTarget(null)} title={`Delete "${deleteTarget?.name}"?`} confirmLabel="Delete" destructive
        onConfirm={async () => { if (deleteTarget) { try { await mutate(`/api/v1/tenant/documents/${deleteTarget.id}`, "DELETE"); toast.success("Deleted"); setDeleteTarget(null); refresh() } catch (e) { toast.error(e instanceof Error ? e.message : "Failed") } } }} />
    </div>
  )
}

export function UploadDocDialog({ open, onOpenChange, onDone }: { open: boolean; onOpenChange: (v: boolean) => void; onDone: () => void }) {
  const [form, setForm] = useState({ name: "", category: "POLICY", employeeId: "", accessLevel: "HR", issuedOn: "", expiresOn: "" })
  const [file, setFile] = useState<File | null>(null)
  const [working, setWorking] = useState(false)
  const fileRef = useRef<HTMLInputElement>(null)

  const allowedExt = /\.(pdf|png|jpe?g|gif|webp|txt|docx?)$/i
  const fileError = file && (!allowedExt.test(file.name) || file.size > 5 * 1024 * 1024)
    ? "Unsupported file type or file larger than 5 MB."
    : !file ? "Choose a file to upload." : null

  const submit = async () => {
    if (fileError) return
    setWorking(true)
    try {
      const fd = new FormData()
      fd.append("name", form.name)
      fd.append("category", form.category)
      fd.append("accessLevel", form.accessLevel)
      if (form.employeeId) fd.append("employeeId", form.employeeId)
      if (form.issuedOn) fd.append("issuedOn", form.issuedOn)
      if (form.expiresOn) fd.append("expiresOn", form.expiresOn)
      if (file) fd.append("file", file)
      const res = await upload<{ message: string }>("/api/v1/tenant/documents", fd)
      toast.success(res.message)
      onOpenChange(false)
      setForm({ name: "", category: "POLICY", employeeId: "", accessLevel: "HR", issuedOn: "", expiresOn: "" })
      setFile(null)
      onDone()
    } catch (e) {
      toast.error(e instanceof ApiClientError ? e.message : "Upload failed")
    } finally {
      setWorking(false)
    }
  }

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-md">
        <DialogHeader>
          <DialogTitle>Add document</DialogTitle>
          <DialogDescription>Upload a file to the secure document vault.</DialogDescription>
        </DialogHeader>
        <DialogBody className="grid gap-3.5 py-1">
          <div className="space-y-1"><Label htmlFor="doc-name">Name *</Label><Input id="doc-name" value={form.name} onChange={(e) => setForm((f) => ({ ...f, name: e.target.value }))} className="border-stone-200" /></div>
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1">
              <Label htmlFor="doc-category">Category</Label>
              <Select value={form.category} onValueChange={(v) => setForm((f) => ({ ...f, category: v }))}>
                <SelectTrigger id="doc-category" className="border-stone-200"><SelectValue /></SelectTrigger>
                <SelectContent>{DOC_CATEGORIES.map((c) => <SelectItem key={c} value={c}>{c.replace(/_/g, " ").toLowerCase().replace(/^\w/, (x) => x.toUpperCase())}</SelectItem>)}</SelectContent>
              </Select>
            </div>
            <div className="space-y-1">
              <Label htmlFor="doc-access">Access level</Label>
              <Select value={form.accessLevel} onValueChange={(v) => setForm((f) => ({ ...f, accessLevel: v }))}>
                <SelectTrigger id="doc-access" className="border-stone-200"><SelectValue /></SelectTrigger>
                <SelectContent>{ACCESS_LEVELS.map((a) => <SelectItem key={a} value={a}>{a.replace(/_/g, " ").toLowerCase().replace(/^\w/, (x) => x.toUpperCase())}</SelectItem>)}</SelectContent>
              </Select>
            </div>
          </div>
          <div className="space-y-1">
            <Label>Link to employee <span className="text-stone-500">(optional)</span></Label>
            <EmployeePicker value={form.employeeId} onChange={(id) => setForm((f) => ({ ...f, employeeId: id }))} placeholder="Organization-level — search to link…" />
          </div>
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1"><Label htmlFor="doc-issued">Issued on</Label><Input id="doc-issued" type="date" value={form.issuedOn} onChange={(e) => setForm((f) => ({ ...f, issuedOn: e.target.value }))} className="border-stone-200" /></div>
            <div className="space-y-1"><Label htmlFor="doc-expires">Expires on</Label><Input id="doc-expires" type="date" value={form.expiresOn} onChange={(e) => setForm((f) => ({ ...f, expiresOn: e.target.value }))} className="border-stone-200" /></div>
          </div>
          <div className="space-y-1">
            <Label htmlFor="doc-file">File <span className="text-stone-500">(PDF, image, txt, doc — max 5 MB)</span></Label>
            <input ref={fileRef} id="doc-file" type="file" className="sr-only" onChange={(e) => setFile(e.target.files?.[0] || null)} />
            <Button variant="outline" className="border-stone-200" onClick={() => fileRef.current?.click()}><Upload className="mr-2 h-4 w-4" />{file ? file.name : "Choose file"}</Button>
            {fileError && <p role="alert" className="text-xs font-medium text-rose-600">{fileError}</p>}
          </div>
        </DialogBody>
        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)} disabled={working}>Cancel</Button>
          <Button onClick={submit} disabled={working || !form.name || !!fileError}>{working ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : null}Save document</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  )
}
