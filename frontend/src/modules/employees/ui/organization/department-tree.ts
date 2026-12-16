// Organization — department hierarchy helpers (V15). Pure functions over the
// flat department list and the nested tree endpoint payload: option lists
// for the parent selector, descendant exclusion (cycle prevention), and a
// client-side tree build used as a fallback when the tree endpoint fails.
import type { DepartmentDTO, DepartmentTreeNodeDTO } from "@/modules/employees/types";

export interface DepartmentOption {
  id: string;
  label: string;
}

/** Ids of every descendant of `rootId` (excluding the root itself). */
export function descendantIds(
  departments: { id: string; parentId: string | null | undefined }[],
  rootId: string,
): Set<string> {
  const childrenOf = new Map<string, string[]>();
  for (const d of departments) {
    if (d.parentId) {
      const list = childrenOf.get(d.parentId) ?? [];
      list.push(d.id);
      childrenOf.set(d.parentId, list);
    }
  }
  const out = new Set<string>();
  const stack = [...(childrenOf.get(rootId) ?? [])];
  while (stack.length > 0) {
    const id = stack.pop()!;
    if (out.has(id)) continue;
    out.add(id);
    stack.push(...(childrenOf.get(id) ?? []));
  }
  return out;
}

function indent(depth: number): string {
  return depth > 0 ? `${"— ".repeat(depth)}` : "";
}

/** Flattened tree options (depth-indented), excluding the given ids. */
export function flattenTreeOptions(
  nodes: DepartmentTreeNodeDTO[],
  exclude: Set<string>,
): DepartmentOption[] {
  const out: DepartmentOption[] = [];
  const walk = (list: DepartmentTreeNodeDTO[], depth: number, seen: Set<string>) => {
    for (const node of list) {
      if (seen.has(node.id)) continue;
      seen.add(node.id);
      if (!exclude.has(node.id)) {
        out.push({ id: node.id, label: `${indent(depth)}${node.name}` });
      }
      walk(node.children ?? [], depth + 1, seen);
    }
  };
  walk(nodes, 0, new Set());
  return out;
}

/** Flat-list options with depth computed from the parentId chain. */
export function flatOptions(
  departments: DepartmentDTO[],
  exclude: Set<string>,
): DepartmentOption[] {
  const parentOf = new Map(departments.map((d) => [d.id, d.parentId ?? null]));
  const depthOf = (id: string): number => {
    let depth = 0;
    let cursor = parentOf.get(id) ?? null;
    const seen = new Set<string>([id]);
    while (cursor && parentOf.has(cursor) && !seen.has(cursor)) {
      depth += 1;
      seen.add(cursor);
      cursor = parentOf.get(cursor) ?? null;
    }
    return depth;
  };
  return departments
    .filter((d) => !exclude.has(d.id))
    .map((d) => ({ id: d.id, label: `${indent(depthOf(d.id))}${d.name}` }));
}

/**
 * Parent-selector options: prefers the nested tree endpoint data (already
 * hierarchy-ordered) and falls back to the flat department list. The
 * department being edited and its descendants are excluded so a circular
 * hierarchy cannot be picked (the backend guards too).
 */
export function departmentParentOptions({
  departments,
  tree,
  editingId,
}: {
  departments: DepartmentDTO[];
  tree: DepartmentTreeNodeDTO[] | undefined;
  editingId: string | undefined;
}): DepartmentOption[] {
  const exclude = new Set<string>();
  if (editingId) {
    exclude.add(editingId);
    const source = tree && tree.length > 0
      ? flattenAll(tree)
      : departments.map((d) => ({ id: d.id, parentId: d.parentId ?? null }));
    for (const id of descendantIds(source, editingId)) exclude.add(id);
  }
  if (tree && tree.length > 0) return flattenTreeOptions(tree, exclude);
  return flatOptions(departments, exclude);
}

function flattenAll(nodes: DepartmentTreeNodeDTO[]): { id: string; parentId: string | null }[] {
  const out: { id: string; parentId: string | null }[] = [];
  const walk = (list: DepartmentTreeNodeDTO[]) => {
    for (const n of list) {
      out.push({ id: n.id, parentId: n.parentId ?? null });
      walk(n.children ?? []);
    }
  };
  walk(nodes);
  return out;
}

/** Build a nested tree from flat departments (fallback view data). */
export function buildDepartmentTree(departments: DepartmentDTO[]): DepartmentTreeNodeDTO[] {
  const byId = new Map(departments.map((d) => [d.id, d]));
  const childrenOf = new Map<string, DepartmentDTO[]>();
  const roots: DepartmentDTO[] = [];
  for (const d of departments) {
    if (d.parentId && d.parentId !== d.id && byId.has(d.parentId)) {
      const list = childrenOf.get(d.parentId) ?? [];
      list.push(d);
      childrenOf.set(d.parentId, list);
    } else {
      roots.push(d);
    }
  }
  const toNode = (d: DepartmentDTO, seen: Set<string>): DepartmentTreeNodeDTO => ({
    id: d.id,
    name: d.name,
    description: d.description ?? null,
    headEmployeeId: d.headEmployeeId ?? null,
    headName: d.headName ?? null,
    location: d.location ?? null,
    employeeCount: d.employeeCount ?? null,
    parentId: d.parentId ?? null,
    children: (childrenOf.get(d.id) ?? [])
      .filter((c) => !seen.has(c.id))
      .map((c) => toNode(c, new Set(seen).add(c.id))),
  });
  const seen = new Set<string>();
  const tree = roots.map((r) => { seen.add(r.id); return toNode(r, new Set([r.id])); });
  // Cycle leftovers (bad pre-guard data): surface as roots like the backend.
  for (const d of departments) {
    if (!seen.has(d.id)) {
      seen.add(d.id);
      tree.push(toNode(d, new Set([d.id])));
    }
  }
  return tree;
}
