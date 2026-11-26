"use client"
// Server-searchable employee picker. Replaces the old pattern of loading
// `?pageSize=500` into a <Select>, which silently hid everyone past the first
// page in large workspaces.
import { useEffect, useId, useRef, useState } from "react"
import { Input } from "@/components/ui/input"
import { api } from "@/lib/client/api"
import { Loader2, X } from "lucide-react"

export interface EmployeeOption {
  id: string
  firstName: string
  lastName: string
  employeeCode: string
  email?: string | null
  employmentStatus?: string
}

interface EmployeePickerProps {
  value: string
  onChange: (id: string, employee?: EmployeeOption) => void
  placeholder?: string
  id?: string
  disabled?: boolean
  autoFocus?: boolean
  /** Hide the clear button when the caller always requires a selection. */
  clearable?: boolean
  /** Exclude the record being edited (nobody reports to themselves). */
  excludeId?: string
}

export function EmployeePicker({
  value, onChange, placeholder = "Search by name or employee code…",
  id, disabled, autoFocus, clearable = true, excludeId,
}: EmployeePickerProps) {
  const [query, setQuery] = useState("")
  const [open, setOpen] = useState(false)
  const [options, setOptions] = useState<EmployeeOption[]>([])
  const [selected, setSelected] = useState<EmployeeOption | null>(null)
  const [loading, setLoading] = useState(false)
  const [activeIndex, setActiveIndex] = useState(0)
  const boxRef = useRef<HTMLDivElement>(null)
  const optionRefs = useRef<Array<HTMLButtonElement | null>>([])
  const listId = useId()
  const visibleOptions = options.filter((employee) => employee.id !== excludeId)

  // Hydrate the label for an externally supplied id (edit forms, prefilled
  // dialogs) without needing the full employee payload from the parent.
  useEffect(() => {
    let cancelled = false
    // An empty value renders the input; no state reset is needed (and an
    // effect must not set state synchronously).
    if (!value) return
    if (selected?.id === value) return
    void api<{ employees: EmployeeOption[] }>(`/api/v1/tenant/employees/options?id=${encodeURIComponent(value)}`)
      .then((res) => { if (!cancelled) setSelected(res.employees[0] ?? null) })
      .catch(() => { if (!cancelled) setSelected(null) })
    return () => { cancelled = true }
  }, [value, selected?.id])

  // Debounced server search while the dropdown is open.
  useEffect(() => {
    if (!open) return
    let cancelled = false
    const timer = setTimeout(() => {
      setLoading(true)
      setOptions([])
      const q = query.trim()
      void api<{ employees: EmployeeOption[] }>(
        `/api/v1/tenant/employees/options?limit=20${q ? `&q=${encodeURIComponent(q)}` : ""}`,
      )
        .then((res) => { if (!cancelled) setOptions(res.employees) })
        .catch(() => { if (!cancelled) setOptions([]) })
        .finally(() => { if (!cancelled) setLoading(false) })
    }, 220)
    return () => { cancelled = true; clearTimeout(timer) }
  }, [open, query])

  // Close when focus/click moves outside the picker.
  useEffect(() => {
    if (!open) return
    const onPointerDown = (event: MouseEvent) => {
      if (boxRef.current && !boxRef.current.contains(event.target as Node)) setOpen(false)
    }
    document.addEventListener("mousedown", onPointerDown)
    return () => document.removeEventListener("mousedown", onPointerDown)
  }, [open])

  // Keep the highlighted row visible as the selection moves.
  useEffect(() => {
    if (open) optionRefs.current[activeIndex]?.scrollIntoView({ block: "nearest" })
  }, [activeIndex, open])

  const choose = (employee: EmployeeOption) => {
    setSelected(employee)
    setOpen(false)
    setQuery("")
    onChange(employee.id, employee)
  }

  const clear = () => {
    setSelected(null)
    setQuery("")
    onChange("")
  }

  return (
    <div ref={boxRef} className="relative">
      {selected && value ? (
        <div className="flex items-center justify-between gap-2 rounded-md border border-stone-200 bg-white px-3 py-2 text-sm">
          <span className="min-w-0 truncate">
            {selected.firstName} {selected.lastName}{" "}
            <span className="text-xs text-stone-400">({selected.employeeCode})</span>
          </span>
          {clearable && !disabled && (
            <button
              type="button"
              onClick={clear}
              aria-label={`Clear ${selected.firstName} ${selected.lastName}`}
              className="inline-flex h-6 w-6 shrink-0 items-center justify-center rounded-sm text-stone-400 hover:bg-stone-100 hover:text-stone-700 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-600"
            >
              <X className="h-3.5 w-3.5" aria-hidden="true" />
            </button>
          )}
        </div>
      ) : (
        <Input
          id={id}
          role="combobox"
          aria-expanded={open}
          aria-controls={listId}
          aria-autocomplete="list"
          aria-activedescendant={open && visibleOptions.length > 0 ? `${listId}-option-${activeIndex}` : undefined}
          autoComplete="off"
          autoFocus={autoFocus}
          disabled={disabled}
          value={query}
          onChange={(event) => { setQuery(event.target.value); setActiveIndex(0); setOpen(true) }}
          onFocus={() => { setActiveIndex(0); setOpen(true) }}
          onKeyDown={(event) => {
            if (event.key === "ArrowDown") {
              event.preventDefault()
              if (!open) setOpen(true)
              else setActiveIndex((index) => Math.min(index + 1, Math.max(0, visibleOptions.length - 1)))
            } else if (event.key === "ArrowUp") {
              event.preventDefault()
              setActiveIndex((index) => Math.max(0, index - 1))
            } else if (event.key === "Home") {
              event.preventDefault()
              setActiveIndex(0)
            } else if (event.key === "End") {
              event.preventDefault()
              setActiveIndex(Math.max(0, visibleOptions.length - 1))
            } else if (event.key === "Enter") {
              if (open && visibleOptions[activeIndex]) {
                event.preventDefault()
                choose(visibleOptions[activeIndex])
              }
            } else if (event.key === "Escape") {
              setOpen(false)
            } else if (event.key === "Tab") {
              setOpen(false)
            }
          }}
          placeholder={placeholder}
          className="border-stone-200"
        />
      )}

      {open && !selected && (
        <div
          id={listId}
          role="listbox"
          aria-label="Matching employees"
          className="absolute z-50 mt-1 max-h-56 w-full overflow-auto rounded-md border border-stone-200 bg-white py-1 shadow-lg"
        >
          {loading ? (
            <p className="flex items-center gap-2 px-3 py-2 text-xs text-stone-400">
              <Loader2 className="h-3.5 w-3.5 animate-spin" aria-hidden="true" /> Searching…
            </p>
          ) : options.length === 0 ? (
            <p className="px-3 py-2 text-xs text-stone-400">
              No employees match{query.trim() ? ` “${query.trim()}”` : ""}.
            </p>
          ) : (
            visibleOptions.map((employee, index) => (
              <button
                key={employee.id}
                id={`${listId}-option-${index}`}
                ref={(element) => { optionRefs.current[index] = element }}
                type="button"
                role="option"
                aria-selected={index === activeIndex}
                onMouseDown={(event) => event.preventDefault()}
                onMouseEnter={() => setActiveIndex(index)}
                onClick={() => choose(employee)}
                className={`flex w-full items-center justify-between gap-2 px-3 py-2 text-left text-sm focus-visible:outline-none ${index === activeIndex ? "bg-stone-100" : "hover:bg-stone-50"}`}
              >
                <span className="truncate">
                  {employee.firstName} {employee.lastName}
                  {employee.employmentStatus && employee.employmentStatus !== "ACTIVE" && (
                    <span className="ml-1.5 text-[11px] text-stone-400">{employee.employmentStatus.toLowerCase()}</span>
                  )}
                </span>
                <span className="shrink-0 text-xs text-stone-400">{employee.employeeCode}</span>
              </button>
            ))
          )}
        </div>
      )}
    </div>
  )
}
