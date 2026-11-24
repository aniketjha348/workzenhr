import React from "react";
import { cn } from "../../utils/cn";

export interface Column<T> {
  key: string;
  header: string;
  render: (row: T) => React.ReactNode;
  className?: string;
  hideOnMobile?: boolean;
}

export function Table<T>({ columns, rows, className }: { columns: Column<T>[]; rows: T[]; className?: string }) {
  return (
    <div className={cn("overflow-x-auto rounded-lg border border-stone-200 bg-white", className)}>
      <table className="w-full text-left text-sm">
        <thead className="bg-stone-50 text-xs font-medium text-stone-500">
          <tr>
            {columns.map((c) => (
              <th key={c.key} className={cn("h-9 px-4", c.hideOnMobile && "hidden md:table-cell", c.className)}>
                {c.header}
              </th>
            ))}
          </tr>
        </thead>
        <tbody className="divide-y divide-stone-100">
          {rows.map((row, i) => (
            <tr key={i} className="hover:bg-stone-50/60">
              {columns.map((c) => (
                <td key={c.key} className={cn("px-4 py-2.5 text-sm", c.hideOnMobile && "hidden md:table-cell", c.className)}>
                  {c.render(row)}
                </td>
              ))}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}
