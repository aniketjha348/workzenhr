"use client";

// Module selection for the platform plan editor: grouped by catalog category,
// always-on modules locked as Core, the rest selectable.
import { ALWAYS_ON_MODULES, MODULE_CATALOG, MODULE_CATEGORIES } from "@/modules/billing/services/module-catalog";
import { cn } from "@/shared/utils/cn";
import { Badge } from "@/components/ui/badge";

export function PlanModulePicker({
  selected,
  onChange,
  disabled = false,
}: {
  selected: string[];
  onChange: (next: string[]) => void;
  disabled?: boolean;
}) {
  const selectedSet = new Set(selected);
  const optional = MODULE_CATALOG.filter((m) => !ALWAYS_ON_MODULES.includes(m.key));
  const selectedOptional = optional.filter((m) => selectedSet.has(m.key)).length;

  const toggle = (key: string) => {
    if (disabled || ALWAYS_ON_MODULES.includes(key)) return;
    const next = new Set(selectedSet);
    if (next.has(key)) next.delete(key);
    else next.add(key);
    onChange([...next]);
  };

  const setCategory = (keys: string[], on: boolean) => {
    if (disabled) return;
    const next = new Set(selectedSet);
    for (const key of keys) {
      if (ALWAYS_ON_MODULES.includes(key)) next.add(key);
      else if (on) next.add(key);
      else next.delete(key);
    }
    onChange([...next]);
  };

  return (
    <div className="space-y-3">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <p className="text-sm font-medium">Modules</p>
        <p className="text-xs text-muted-foreground">
          {selectedOptional}/{optional.length} optional · {ALWAYS_ON_MODULES.length} core always included
        </p>
      </div>

      {MODULE_CATEGORIES.map((category) => {
        const modules = MODULE_CATALOG.filter((m) => m.category === category);
        if (modules.length === 0) return null;
        const keys = modules.map((m) => m.key);
        return (
          <fieldset key={category} className="rounded-lg border p-3">
            <legend className="flex items-center gap-2 px-1 text-xs font-semibold uppercase tracking-wide text-muted-foreground">
              {category}
              <span className="flex gap-2 normal-case">
                <button type="button" disabled={disabled} className="text-xs font-normal text-primary-strong hover:underline disabled:pointer-events-none disabled:opacity-50" onClick={() => setCategory(keys, true)}>
                  select all
                </button>
                <button type="button" disabled={disabled} className="text-xs font-normal text-muted-foreground hover:underline disabled:pointer-events-none disabled:opacity-50" onClick={() => setCategory(keys, false)}>
                  clear
                </button>
              </span>
            </legend>
            <div className="mt-1 grid gap-1.5 sm:grid-cols-2">
              {modules.map((module) => {
                const locked = ALWAYS_ON_MODULES.includes(module.key);
                const checked = locked || selectedSet.has(module.key);
                return (
                  <label
                    key={module.key}
                    className={cn(
                      "flex items-start gap-2 rounded-md p-1.5 text-sm",
                      locked ? "opacity-80" : "cursor-pointer hover:bg-accent/40"
                    )}
                  >
                    <input
                      type="checkbox"
                      className="mt-0.5 h-4 w-4 accent-primary"
                      checked={checked}
                      disabled={locked || disabled}
                      onChange={() => toggle(module.key)}
                    />
                    <span className="min-w-0">
                      <span className="flex flex-wrap items-center gap-1.5 font-medium">
                        {module.label}
                        {locked && <Badge variant="secondary" className="px-1.5 py-0 text-xs">Core</Badge>}
                      </span>
                      <span className="block text-xs text-muted-foreground">{module.description}</span>
                    </span>
                  </label>
                );
              })}
            </div>
          </fieldset>
        );
      })}
    </div>
  );
}
