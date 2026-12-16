"use client";

import { useId } from "react";
import { ChevronsUpDown } from "lucide-react";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { cn } from "@/shared/utils/cn";

// ---------- FilterSelect ----------

export function FilterSelect({
  label,
  value,
  onChange,
  options,
  placeholder = "All",
  className,
}: {
  label?: string;
  value: string;
  onChange: (value: string) => void;
  options: { value: string; label: string }[];
  placeholder?: string;
  className?: string;
}) {
  const uid = useId();
  const labelId = label ? `filter-${uid}` : undefined;
  const triggerId = label ? `${labelId}-trigger` : undefined;
  return (
    <div className={cn("space-y-1", className)}>
      {label && <label id={labelId} htmlFor={triggerId} className="text-xs font-medium text-muted-foreground">{label}</label>}
      <Select value={value} onValueChange={onChange}>
        <SelectTrigger id={triggerId} aria-labelledby={labelId} className="h-9 w-full min-w-32 bg-card">
          <span className="flex items-center gap-1 truncate">
            <ChevronsUpDown className="h-3.5 w-3.5 text-muted-foreground" />
            {value && value !== "ALL" ? (options.find((o) => o.value === value)?.label ?? value) : placeholder}
          </span>
        </SelectTrigger>
        <SelectContent>
          <SelectItem value="ALL">{placeholder}</SelectItem>
          {options.map((o) => (
            <SelectItem key={o.value} value={o.value}>
              {o.label}
            </SelectItem>
          ))}
        </SelectContent>
      </Select>
    </div>
  );
}
