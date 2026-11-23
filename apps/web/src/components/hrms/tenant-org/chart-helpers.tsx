import { EmployeeAvatar } from "@/components/hrms/primitives"

export function renderChartLevel(nodes: Array<{ id: string; name: string; code: string; title: string; department: string | null; managerId: string | null }>, managerId: string | null, depth: number) {
  const children = nodes.filter((n) => n.managerId === managerId)
  if (children.length === 0 && depth > 0) return null
  return children.map((c) => (
    <div key={c.id} style={{ marginLeft: depth * 24 }}>
      <div className="flex items-center gap-2.5 rounded-md border border-stone-100 bg-stone-50/50 px-3 py-2">
        <EmployeeAvatar name={c.name} id={c.code} size="sm" />
        <div className="min-w-0 flex-1">
          <p className="truncate text-sm font-medium">{c.name}</p>
          <p className="truncate text-xs text-stone-400">{c.title}{c.department ? ` · ${c.department}` : ""}</p>
        </div>
        <span className="text-[10px] text-stone-400">{c.code}</span>
      </div>
      {renderChartLevel(nodes, c.id, depth + 1)}
    </div>
  ))
}
