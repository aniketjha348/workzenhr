"use client";

// ---------- Upload dialog ----------

import { useRef, useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { Upload, X } from "lucide-react";
import { api } from "@/shared/middleware/client-api.client";
import { hasPerm } from "@/shared/permissions/permissions";
import { usePermissions } from "@/modules/auth/services/session-store.client";
import type { EmployeeOptionDTO } from "@/modules/employees/types";
import type { DocumentCategoryDTO } from "@/modules/documents/types";
import { useEmployeeOptions } from "@/modules/employees/ui/use-employee-options";
import { MutButton } from "@/components/shared/MutButton";
import { Button } from "@/components/ui/button";
import {
  Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select";
import { cn } from "@/shared/utils/cn";
import { CATEGORY_OPTIONS, VISIBILITY_OPTIONS, fmtBytes } from "./document-constants";

export function UploadDialog({ open, onOpenChange }: { open: boolean; onOpenChange: (open: boolean) => void }) {
  const qc = useQueryClient();
  const permissions = usePermissions();
  const fileInputRef = useRef<HTMLInputElement>(null);
  const [file, setFile] = useState<File | null>(null);
  // Secure default mirrors the API default (HR): an explicit "Everyone"
  // choice is required to publish a document workspace-wide.
  const [form, setForm] = useState({ name: "", category: "POLICY", employeeId: "", visibility: "HR", expiresAt: "" });
  const [dragOver, setDragOver] = useState(false);

  const employeesQ = useEmployeeOptions({ status: "ACTIVE", enabled: open && hasPerm(permissions, "employees:read") });

  // Taxonomy comes from the backend so the picker and the planned retention
  // policy share one list; the local constants are an offline fallback.
  const categoriesQ = useQuery({
    queryKey: ["documents", "categories"],
    queryFn: () => api.get<DocumentCategoryDTO[]>("/api/v1/tenant/documents/categories"),
    enabled: open,
    staleTime: 5 * 60_000,
  });
  const categoryOptions = categoriesQ.data?.length
    ? categoriesQ.data.map((c) => ({ value: c.value, label: c.label }))
    : CATEGORY_OPTIONS;
  const selectedCategory = categoriesQ.data?.find((c) => c.value === form.category) ?? null;

  const mutation = useMutation({
    mutationFn: () => {
      const fd = new FormData();
      fd.append("file", file as File);
      fd.append("name", form.name.trim() || (file as File).name);
      fd.append("category", form.category);
      fd.append("visibility", form.visibility);
      if (form.employeeId) fd.append("employeeId", form.employeeId);
      if (form.expiresAt) fd.append("expiresAt", form.expiresAt);
      return api.postForm("/api/v1/tenant/documents", fd);
    },
    onSuccess: async () => {
      await qc.invalidateQueries({ queryKey: ["documents"] });
      toast.success("Document uploaded.");
      setFile(null);
      setForm((f) => ({ ...f, name: "", employeeId: "", expiresAt: "" }));
      onOpenChange(false);
    },
    onError: (err: Error) => toast.error(err.message),
  });

  function pickFile(f: File | null) {
    if (f && f.size > 5 * 1024 * 1024) {
      toast.error("Documents are limited to 5 MB.");
      return;
    }
    setFile(f);
    if (f && !form.name) setForm((s) => ({ ...s, name: f.name }));
  }

  function removeFile() {
    setFile(null);
    setForm((f) => ({ ...f, name: "" }));
  }

  return (
    <Dialog
      open={open}
      onOpenChange={(next) => {
        if (!next) {
          setFile(null);
          setForm({ name: "", category: "POLICY", employeeId: "", visibility: "HR", expiresAt: "" });
        }
        onOpenChange(next);
      }}
    >
      <DialogContent className="max-h-[85vh] overflow-y-auto sm:max-w-lg">
        <DialogHeader>
          <DialogTitle>Upload document</DialogTitle>
          <DialogDescription>Files up to 5 MB. Visibility controls who can see and download it.</DialogDescription>
        </DialogHeader>

        <div className="space-y-4">
          <div
            onDragOver={(e) => {
              e.preventDefault();
              setDragOver(true);
            }}
            onDragLeave={() => setDragOver(false)}
            onDrop={(e) => {
              e.preventDefault();
              setDragOver(false);
              const f = e.dataTransfer.files?.[0];
              if (f) pickFile(f);
            }}
            className={cn(
              "relative flex w-full flex-col items-center justify-center gap-2 rounded-lg border-2 border-dashed px-4 py-8 text-center transition-colors",
              dragOver ? "border-primary bg-primary/5" : "border-muted-foreground/30 hover:border-muted-foreground/50"
            )}
          >
            <Upload className="h-6 w-6 text-muted-foreground" aria-hidden="true" />
            {file ? (
              <div className="flex flex-wrap items-center justify-center gap-2">
                <span className="max-w-[200px] truncate text-sm font-medium">{file.name}</span>
                <span className="text-xs text-muted-foreground">{fmtBytes(file.size)}</span>
                <button
                  type="button"
                  onClick={removeFile}
                  className="text-xs text-muted-foreground underline hover:text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
                  aria-label={`Remove ${file.name}`}
                >
                  Remove
                </button>
              </div>
            ) : (
              <button
                type="button"
                onClick={() => fileInputRef.current?.click()}
                className="flex flex-col items-center gap-1 rounded-sm focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
              >
                <span className="text-sm font-medium">Drag a file here or click to browse</span>
                <span className="text-xs text-muted-foreground">PDF, images, text — up to 5 MB</span>
              </button>
            )}
            <input
              ref={fileInputRef}
              type="file"
              className="sr-only"
              accept=".pdf,.png,.jpg,.jpeg,.txt,.doc,.docx"
              onChange={(e) => pickFile(e.target.files?.[0] ?? null)}
            />
          </div>

          <div className="grid gap-3 sm:grid-cols-2">
            <div className="space-y-1.5 sm:col-span-2">
              <Label htmlFor="doc-upload-name">Display name</Label>
              <Input id="doc-upload-name" value={form.name} onChange={(e) => setForm((f) => ({ ...f, name: e.target.value }))} placeholder="e.g. POSH Policy 2026" />
            </div>
            <div className="space-y-1.5">
              <Label id="doc-upload-category-label">Category</Label>
              <Select value={form.category} onValueChange={(v) => setForm((f) => ({ ...f, category: v }))}>
                <SelectTrigger id="doc-upload-category" aria-labelledby="doc-upload-category-label" className="w-full"><SelectValue /></SelectTrigger>
                <SelectContent>
                  {categoryOptions.map((c) => (
                    <SelectItem key={c.value} value={c.value}>{c.label}</SelectItem>
                  ))}
                </SelectContent>
              </Select>
              {selectedCategory && (
                <p className="text-xs text-muted-foreground">
                  {selectedCategory.description} Retained {selectedCategory.retentionMonths} months
                  {selectedCategory.requiresExpiry ? " · an expiry date is expected for this category" : ""}.
                </p>
              )}
            </div>
            <div className="space-y-1.5">
              <Label id="doc-upload-visibility-label">Visibility</Label>
              <Select value={form.visibility} onValueChange={(v) => setForm((f) => ({ ...f, visibility: v }))}>
                <SelectTrigger id="doc-upload-visibility" aria-labelledby="doc-upload-visibility-label" className="w-full"><SelectValue /></SelectTrigger>
                <SelectContent>
                  {VISIBILITY_OPTIONS.map((v) => (
                    <SelectItem key={v.value} value={v.value}>{v.label}</SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>
            {hasPerm(permissions, "employees:read") && (
              <div className="space-y-1.5">
                <Label id="doc-upload-employee-label">Link to employee (optional)</Label>
                <Select value={form.employeeId || "none"} onValueChange={(v) => setForm((f) => ({ ...f, employeeId: v === "none" ? "" : v }))}>
                  <SelectTrigger id="doc-upload-employee" aria-labelledby="doc-upload-employee-label" className="w-full"><SelectValue placeholder="Not linked" /></SelectTrigger>
                  <SelectContent>
                    <SelectItem value="none">Not linked</SelectItem>
                    {(employeesQ.data ?? []).map((e) => (
                      <SelectItem key={e.id} value={e.id}>
                        {e.name} · {e.employeeCode}
                      </SelectItem>
                    ))}
                    {employeesQ.isError && (
                      <div role="alert" className="px-3 py-2 text-sm text-danger">
                        Could not load employees — <button type="button" className="underline" onClick={() => employeesQ.refetch()}>try again</button>
                      </div>
                    )}
                    {employeesQ.isLoading && <div className="px-3 py-2 text-sm text-muted-foreground">Loading employees…</div>}
                  </SelectContent>
                </Select>
              </div>
            )}
            <div className="space-y-1.5">
              <Label htmlFor="doc-upload-expires-at">Expiry date (optional)</Label>
              <Input id="doc-upload-expires-at" type="date" value={form.expiresAt} onChange={(e) => setForm((f) => ({ ...f, expiresAt: e.target.value }))} />
            </div>
          </div>
        </div>

        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)}>Cancel</Button>
          <MutButton loading={mutation.isPending} disabled={!file} onClick={() => mutation.mutate()}>
            Upload
          </MutButton>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}