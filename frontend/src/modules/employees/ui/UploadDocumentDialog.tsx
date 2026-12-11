"use client";

// Employee detail — upload-document dialog.
// Split from EmployeeDetailPage.tsx (behavior-preserving).
import { useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import {
  Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select, SelectContent, SelectItem, SelectTrigger, SelectValue,
} from "@/components/ui/select";
import { MutButton } from "@/components/shared/MutButton";
import { api } from "@/shared/middleware/client-api.client";
import { statusLabel } from "@/shared/utils/format";

const DOC_CATEGORIES = ["OFFER_LETTER", "CONTRACT", "CERTIFICATE", "POLICY", "ID_PROOF", "OTHER"];
const DOC_VISIBILITIES = [
  { value: "ALL", label: "Everyone in the workspace" },
  { value: "HR", label: "People managers (HR)" },
  { value: "MANAGERS", label: "Managers" },
  { value: "PAYROLL", label: "Payroll admins" },
];

export function UploadDocumentDialog({
  open, onOpenChange, employeeId,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  employeeId: string;
}) {
  const qc = useQueryClient();
  const [file, setFile] = useState<File | null>(null);
  const [name, setName] = useState("");
  const [category, setCategory] = useState("OTHER");
  const [visibility, setVisibility] = useState("HR");
  const [expiresAt, setExpiresAt] = useState("");
  const [wasOpen, setWasOpen] = useState(false);

  if (open && !wasOpen) {
    // Render-phase reset when the dialog opens (avoids cascading effect renders)
    setWasOpen(true);
    setFile(null);
    setName("");
    setCategory("OTHER");
    setVisibility("HR");
    setExpiresAt("");
  } else if (!open && wasOpen) {
    setWasOpen(false);
  }

  const mutation = useMutation({
    mutationFn: () => {
      const form = new FormData();
      if (file) form.append("file", file);
      form.append("name", name.trim());
      form.append("category", category);
      form.append("employeeId", employeeId);
      form.append("visibility", visibility);
      if (expiresAt) form.append("expiresAt", expiresAt);
      return api.postForm("/api/v1/tenant/documents", form);
    },
    onSuccess: () => {
      toast.success("Document uploaded");
      void qc.invalidateQueries({ queryKey: ["tenant", "employee", employeeId] });
      void qc.invalidateQueries({ queryKey: ["tenant", "documents"] });
      onOpenChange(false);
    },
    onError: (err: Error) => toast.error(err.message),
  });

  return (
    <Dialog open={open} onOpenChange={(o) => { if (!mutation.isPending) onOpenChange(o); }}>
      <DialogContent className="rounded-lg">
        <DialogHeader>
          <DialogTitle>Upload document</DialogTitle>
          <DialogDescription>Attach a file to this employee. Maximum size 5 MB.</DialogDescription>
        </DialogHeader>
        <div className="space-y-3">
          <div>
            <Label htmlFor="doc-file" className="text-xs text-muted-foreground">File *</Label>
            <Input id="doc-file"
              type="file"
              className="mt-1"
              accept=".pdf,.png,.jpg,.jpeg,.doc,.docx,.xls,.xlsx"
              onChange={(e) => {
                const f = e.target.files?.[0] ?? null;
                setFile(f);
                if (f && !name) setName(f.name.replace(/\.[^.]+$/, ""));
              }}
            />
          </div>
          <div>
            <Label htmlFor="doc-display-name" className="text-xs text-muted-foreground">Display name *</Label>
            <Input id="doc-display-name" className="mt-1" value={name} onChange={(e) => setName(e.target.value)} placeholder="e.g. Offer letter 2026" />
          </div>
          <div className="grid gap-3 sm:grid-cols-2">
            <div>
              <Label id="doc-category-label" className="text-xs text-muted-foreground">Category</Label>
              <Select value={category} onValueChange={setCategory}>
                <SelectTrigger id="doc-category" aria-labelledby="doc-category-label" className="mt-1 w-full"><SelectValue /></SelectTrigger>
                <SelectContent>
                  {DOC_CATEGORIES.map((c) => (
                    <SelectItem key={c} value={c}>{statusLabel(c)}</SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>
            <div>
              <Label id="doc-visibility-label" className="text-xs text-muted-foreground">Visibility</Label>
              <Select value={visibility} onValueChange={setVisibility}>
                <SelectTrigger id="doc-visibility" aria-labelledby="doc-visibility-label" className="mt-1 w-full"><SelectValue /></SelectTrigger>
                <SelectContent>
                  {DOC_VISIBILITIES.map((v) => (
                    <SelectItem key={v.value} value={v.value}>{v.label}</SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>
          </div>
          <div>
            <Label htmlFor="doc-expires-on" className="text-xs text-muted-foreground">Expires on (optional)</Label>
            <Input id="doc-expires-on" type="date" className="mt-1" value={expiresAt} onChange={(e) => setExpiresAt(e.target.value)} />
          </div>
        </div>
        <DialogFooter>
          <MutButton variant="outline" onClick={() => onOpenChange(false)}>Cancel</MutButton>
          <MutButton
            loading={mutation.isPending}
            onClick={() => {
              if (!file) {
                toast.error("Choose a file to upload.");
                return;
              }
              if (!name.trim()) {
                toast.error("Give the document a name.");
                return;
              }
              mutation.mutate();
            }}
          >
            Upload
          </MutButton>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
