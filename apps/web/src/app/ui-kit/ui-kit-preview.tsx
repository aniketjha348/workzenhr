"use client"

import { useState } from "react"
import { toast } from "sonner"
import { Users, ShieldCheck, IndianRupee } from "lucide-react"
import { Badge } from "@/components/ui/badge"
import { Button } from "@/components/ui/button"
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card"
import {
  Dialog,
  DialogBody,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
  DialogTrigger,
} from "@/components/ui/dialog"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { NativeSelect } from "@/components/ui/native-select"
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/components/ui/select"
import { Switch } from "@/components/ui/switch"
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs"
import { Accordion, AccordionContent, AccordionItem, AccordionTrigger } from "@/components/ui/accordion"
import {
  ConfirmDialog,
  DataTable,
  EmployeeAvatar,
  EmptyState,
  ErrorState,
  LoadingRows,
  PageHeader,
  StatCard,
  StatusBadge,
  type Column,
} from "@/components/hrms/primitives"
import { money } from "@/lib/client/format"

interface SampleMember {
  id: string
  name: string
  role: string
  department: string
  status: string
  ctcMonthly: number
}

const SAMPLE_ROWS: SampleMember[] = [
  { id: "1", name: "Aarav Mehta", role: "Engineering Lead", department: "Engineering", status: "ACTIVE", ctcMonthly: 185000 },
  { id: "2", name: "Diya Nair", role: "HR Specialist", department: "People Ops", status: "PROBATION", ctcMonthly: 72000 },
  { id: "3", name: "Rohan Kulkarni", role: "Payroll Analyst", department: "Finance", status: "NOTICE_PERIOD", ctcMonthly: 94000 },
]

const SAMPLE_COLUMNS: Column<SampleMember>[] = [
  {
    key: "name",
    header: "Employee",
    sortValue: (r) => r.name,
    render: (r) => (
      <div className="flex items-center gap-2.5">
        <EmployeeAvatar name={r.name} id={r.id} size="sm" />
        <div>
          <p className="font-medium text-foreground">{r.name}</p>
          <p className="text-xs text-muted-foreground">{r.role}</p>
        </div>
      </div>
    ),
  },
  { key: "department", header: "Department", sortValue: (r) => r.department, render: (r) => r.department },
  { key: "status", header: "Status", sortValue: (r) => r.status, render: (r) => <StatusBadge status={r.status} /> },
  {
    key: "ctc",
    header: "Monthly Gross",
    sortValue: (r) => r.ctcMonthly,
    className: "text-right",
    render: (r) => <span className="font-medium tabular-nums">{money(r.ctcMonthly)}</span>,
  },
]

export function UiKitPreview() {
  const [confirmOpen, setConfirmOpen] = useState(false)
  const [saving, setSaving] = useState(false)
  const [roleFilter, setRoleFilter] = useState("HR_ADMIN")
  const [notifications, setNotifications] = useState(true)

  return (
    <div className="mx-auto max-w-6xl space-y-6 p-6">
      <PageHeader
        breadcrumbs={["Design System", "UI Kit"]}
        title="WorkZenHR UI Kit"
        description="Canonical primitives from components/ui and components/hrms/primitives."
        actions={<Badge variant="outline">Canonical v1</Badge>}
      />

      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <StatCard label="Employees" value={128} sub="124 active · 4 probation" tone="positive" icon={<Users className="h-4 w-4" />} />
        <StatCard label="Monthly Payroll" value={money(4820000)} sub="Statutory compliant" tone="default" icon={<IndianRupee className="h-4 w-4" />} />
        <Card className="py-0">
          <CardHeader className="px-4 pt-4 pb-2">
            <CardTitle className="text-sm">Domain Statuses</CardTitle>
            <CardDescription className="text-xs">Title-case badges with dot cues</CardDescription>
          </CardHeader>
          <CardContent className="flex flex-wrap gap-1.5 px-4 pb-4">
            <StatusBadge status="ACTIVE" />
            <StatusBadge status="PROBATION" />
            <StatusBadge status="PENDING" />
            <StatusBadge status="TERMINATED" />
            <StatusBadge status="FULL_TIME" />
          </CardContent>
        </Card>
        <Card className="py-0">
          <CardHeader className="px-4 pt-4 pb-2">
            <CardTitle className="text-sm">Interactive Actions</CardTitle>
            <CardDescription className="text-xs">Toast, AlertDialog &amp; Dialog</CardDescription>
          </CardHeader>
          <CardContent className="flex flex-wrap gap-2 px-4 pb-4">
            <Button size="sm" onClick={() => toast.success("Saved", { description: "Canonical Sonner toast works." })}>
              Toast
            </Button>
            <Button size="sm" variant="outline" onClick={() => setConfirmOpen(true)}>
              Confirm
            </Button>
            <Dialog>
              <DialogTrigger asChild>
                <Button size="sm" variant="secondary">Dialog</Button>
              </DialogTrigger>
              <DialogContent>
                <DialogHeader>
                  <DialogTitle>Canonical Dialog</DialogTitle>
                  <DialogDescription>Includes sticky-safe DialogBody and 32px close button.</DialogDescription>
                </DialogHeader>
                <DialogBody className="py-1 text-sm text-muted-foreground">
                  Scrollable body content stays bounded cleanly inside mobile viewports.
                </DialogBody>
                <DialogFooter>
                  <Button size="sm" onClick={() => toast.info("Action confirmed")}>Save</Button>
                </DialogFooter>
              </DialogContent>
            </Dialog>
          </CardContent>
        </Card>
      </div>

      <Tabs defaultValue="table">
        <TabsList>
          <TabsTrigger value="table">DataTable</TabsTrigger>
          <TabsTrigger value="forms">Forms</TabsTrigger>
          <TabsTrigger value="states">States</TabsTrigger>
          <TabsTrigger value="faq">Accordion</TabsTrigger>
        </TabsList>

        <TabsContent value="table" className="pt-3">
          <DataTable
            columns={SAMPLE_COLUMNS}
            rows={SAMPLE_ROWS}
            searchKeys={(r) => `${r.name} ${r.role} ${r.department}`}
            filters={[
              {
                key: "status",
                label: "status",
                options: [
                  { value: "ACTIVE", label: "Active" },
                  { value: "PROBATION", label: "Probation" },
                  { value: "NOTICE_PERIOD", label: "Notice Period" },
                ],
              },
            ]}
            onRowClick={(r) => toast.info(`Selected ${r.name}`)}
          />
        </TabsContent>

        <TabsContent value="forms" className="pt-3">
          <Card>
            <CardHeader>
              <CardTitle>Accessible Form Controls</CardTitle>
              <CardDescription>Consistent 36px height for Input, Select and NativeSelect; Textarea and Switch use their own documented sizing. All controls have focus rings and programmatic labels.</CardDescription>
            </CardHeader>
            <CardContent className="grid gap-4 sm:grid-cols-2">
              <div className="space-y-1.5">
                <Label htmlFor="kit-name">Full name</Label>
                <Input id="kit-name" placeholder="Aarav Mehta" />
              </div>
              <div className="space-y-1.5">
                <Label htmlFor="kit-role">Role (Radix Select)</Label>
                <Select value={roleFilter} onValueChange={setRoleFilter}>
                  <SelectTrigger id="kit-role"><SelectValue /></SelectTrigger>
                  <SelectContent>
                    <SelectItem value="HR_ADMIN">HR Admin</SelectItem>
                    <SelectItem value="PAYROLL_ADMIN">Payroll Admin</SelectItem>
                    <SelectItem value="EMPLOYEE">Employee</SelectItem>
                  </SelectContent>
                </Select>
              </div>
              <div className="space-y-1.5">
                <Label htmlFor="kit-size">Organization size (NativeSelect)</Label>
                <NativeSelect id="kit-size" defaultValue="16-50">
                  <option value="1-15">1–15 employees</option>
                  <option value="16-50">16–50 employees</option>
                  <option value="51-200">51–200 employees</option>
                </NativeSelect>
              </div>
              <div className="flex items-center justify-between rounded-md border border-border px-3 py-2">
                <Label htmlFor="kit-notif" className="cursor-pointer">Payroll alerts</Label>
                <Switch id="kit-notif" checked={notifications} onCheckedChange={setNotifications} />
              </div>
              <div className="flex flex-wrap gap-2 sm:col-span-2">
                <Button loading={saving} onClick={() => { setSaving(true); setTimeout(() => setSaving(false), 600) }}>
                  <ShieldCheck className="h-4 w-4" aria-hidden="true" />
                  {saving ? "Saving…" : "Loading button demo"}
                </Button>
              </div>
            </CardContent>
          </Card>
        </TabsContent>

        <TabsContent value="states" className="grid gap-4 pt-3 lg:grid-cols-3">
          <EmptyState title="No records yet" description="Canonical empty state from hrms/primitives." />
          <ErrorState message="Could not fetch records." onRetry={() => toast.info("Retrying…")} />
          <Card className="py-4">
            <CardContent className="px-4">
              <p className="mb-2 text-xs font-medium text-muted-foreground">LoadingRows</p>
              <LoadingRows rows={3} />
            </CardContent>
          </Card>
        </TabsContent>

        <TabsContent value="faq" className="pt-3">
          <Accordion type="single" collapsible className="rounded-lg border border-border bg-card px-4">
            <AccordionItem value="item-1">
              <AccordionTrigger>Single canonical token system</AccordionTrigger>
              <AccordionContent className="text-muted-foreground">
                All components consume semantic CSS tokens from app/globals.css and canonical primitives from components/ui and components/hrms/primitives.
              </AccordionContent>
            </AccordionItem>
          </Accordion>
        </TabsContent>
      </Tabs>

      <ConfirmDialog
        open={confirmOpen}
        onOpenChange={setConfirmOpen}
        title="Confirm action?"
        description="Backed by accessible Radix AlertDialog with safe initial focus on Cancel."
        confirmLabel="Confirm"
        onConfirm={() => {
          setConfirmOpen(false)
          toast.success("Confirmed")
        }}
      />
    </div>
  )
}
