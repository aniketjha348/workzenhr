import { EmployeeAvatar } from "@/components/hrms/primitives"

type ChartNode = {
  id: string
  name: string
  code: string
  title: string
  department: string | null
  managerId: string | null
}

function renderSubtree(
  byManager: Map<string | null, ChartNode[]>,
  managerId: string | null,
  depth: number,
  visited: Set<string>,
) {
  if (depth > 50) return null
  const children = byManager.get(managerId) || []
  if (children.length === 0 && depth > 0) return null
  return children.map((c) => {
    if (visited.has(c.id)) return null
    const nextVisited = new Set(visited)
    nextVisited.add(c.id)
    // Cap the per-level indent so very deep hierarchies cannot push cards
    // outside the scroll container (or off screen on narrow viewports).
    const indent = Math.min(depth, 8) * 16
    return (
      <div key={c.id} style={{ marginLeft: indent }}>
        <div className="flex min-w-0 flex-wrap items-center gap-2.5 rounded-md border border-stone-100 bg-stone-50/50 px-3 py-2">
          <EmployeeAvatar name={c.name} id={c.code} size="sm" />
          <div className="min-w-0 flex-1">
            <p className="truncate text-sm font-medium">{c.name}</p>
            <p className="truncate text-xs text-stone-400">{c.title}{c.department ? ` · ${c.department}` : ""}</p>
          </div>
          <span className="text-[10px] text-stone-400">{c.code}</span>
        </div>
        {renderSubtree(byManager, c.id, depth + 1, nextVisited)}
      </div>
    )
  })
}

export function renderChartLevel(nodes: ChartNode[], managerId: string | null, depth: number) {
  const byManager = new Map<string | null, ChartNode[]>()
  for (const n of nodes) {
    const list = byManager.get(n.managerId)
    if (list) list.push(n)
    else byManager.set(n.managerId, [n])
  }
  return renderSubtree(byManager, managerId, depth, new Set())
}
