"use client";

import { useId } from "react";
import { Label } from "@/components/ui/label";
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
      {label && (
        <Label id={labelId} htmlFor={triggerId} className="text-2xs font-medium uppercase tracking-wider text-muted-foreground">
          {label}
        </Label>
      )}
      <Select value={value} onValueChange={onChange}>
        <SelectTrigger id={triggerId} aria-labelledby={labelId} className="h-10 w-full min-w-32 rounded-lg bg-card">
          <SelectValue placeholder={placeholder}>
            {value && value !== "ALL" ? (options.find((o) => o.value === value)?.label ?? value) : placeholder}
          </SelectValue>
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
