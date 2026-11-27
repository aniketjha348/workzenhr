"use client"
// Quick-review drawer for a pending leave request on the dashboard.
// The full approval workflow stays on the Leave page; this only previews.
import { Drawer, DrawerContent, DrawerClose } from "@/components/ui/drawer"
import { Button } from "@/components/ui/button"
import { fmtDate } from "@/lib/client/format"
import { StatusBadge } from "@/components/hrms/primitives"

export interface PendingLeave {
  id: string
  employee: { firstName: string; lastName: string; employeeCode: string }
  leaveType: { name: string; code: string }
  startDate: string
  days: number
}

export function LeaveRequestDrawer({
  request,
  onClose,
  onOpenFull,
}: {
  request: PendingLeave | null
  onClose: () => void
  onOpenFull: (id: string) => void
}) {
  return (
    <Drawer open={Boolean(request)} onOpenChange={(open) => { if (!open) onClose() }} direction="right">
      {request && (
        <DrawerContent
          title="Leave request"
          description={`${request.employee.firstName} ${request.employee.lastName} · ${request.employee.employeeCode}`}
        >
          <div className="space-y-4">
            <div className="flex items-center justify-between rounded-lg border border-border bg-muted/30 p-3">
              <span className="text-xs text-muted-foreground">Status</span>
              <StatusBadge status="PENDING" />
            </div>
            <dl className="grid grid-cols-2 gap-3 text-sm">
              <div><dt className="text-xs text-muted-foreground">Leave type</dt><dd className="mt-0.5 font-medium">{request.leaveType.name}</dd></div>
              <div><dt className="text-xs text-muted-foreground">Duration</dt><dd className="mt-0.5 font-medium tabular-nums">{request.days} day{request.days === 1 ? "" : "s"}</dd></div>
              <div className="col-span-2"><dt className="text-xs text-muted-foreground">Start date</dt><dd className="mt-0.5 font-medium tabular-nums">{fmtDate(request.startDate)}</dd></div>
            </dl>
            <div className="flex gap-2 pt-2">
              <Button size="sm" className="bg-primary hover:bg-primary/90" onClick={() => onOpenFull(request.id)}>Review in Leave</Button>
              <DrawerClose asChild><Button size="sm" variant="outline">Close</Button></DrawerClose>
            </div>
          </div>
        </DrawerContent>
      )}
    </Drawer>
  )
}
