"use client";

import * as React from "react";
import { CheckIcon, ChevronDownIcon, XIcon } from "lucide-react";

import { Button } from "@/components/ui/button";
import { Checkbox } from "@/components/ui/checkbox";
import { Input } from "@/components/ui/input";
import {
  Popover,
  PopoverContent,
  PopoverTrigger,
} from "@/components/ui/popover";
import { cn } from "@/shared/utils/cn";

// ---------- MultiSelect (A4) ----------
//
// Controlled multi-value picker built on the existing Popover + Button
// primitives, with the codebase's native-checkbox option pattern (see
// LeaveTypeDialog's EligibilityMultiSelect): each option is a real
// <input type="checkbox"> inside a <label>, so keyboard and screen-reader
// behaviour comes from the platform. Selected values render as removable
// chips (each with its own aria-labelled remove button) next to the trigger.
//
// RHF usage: pass `value`/`onChange` from a Controller render prop. For
// labelling, pass `id` plus aria attributes to the trigger, or use the
// shared Field component's `labelledBy` mode (composite control).
//
// Deliberately NOT included (brief scope): creatable options, grouped
// options and virtualization — add them behind this controlled API when a
// consumer actually needs them.

export type MultiSelectOption = {
  value: string;
  label: string;
  disabled?: boolean;
};

export type MultiSelectProps = {
  options: MultiSelectOption[];
  value: string[];
  onChange: (value: string[]) => void;
  placeholder?: string;
  searchPlaceholder?: string;
  /** Show a filter input at the top of the popover. Defaults to true. */
  searchable?: boolean;
  emptyMessage?: string;
  disabled?: boolean;
  required?: boolean;
  id?: string;
  className?: string;
  triggerClassName?: string;
  "aria-label"?: string;
  "aria-labelledby"?: string;
  "aria-describedby"?: string;
  "aria-invalid"?: React.AriaAttributes["aria-invalid"];
};

export function MultiSelect({
  options,
  value,
  onChange,
  placeholder = "Select options",
  searchPlaceholder = "Search options…",
  searchable = true,
  emptyMessage = "No options match your search.",
  disabled,
  required,
  id,
  className,
  triggerClassName,
  "aria-label": ariaLabel,
  "aria-labelledby": ariaLabelledBy,
  "aria-describedby": ariaDescribedBy,
  "aria-invalid": ariaInvalid,
}: MultiSelectProps) {
  const [open, setOpen] = React.useState(false);
  const [query, setQuery] = React.useState("");
  const triggerRef = React.useRef<HTMLButtonElement>(null);

  const handleOpenChange = (next: boolean) => {
    setOpen(next);
    if (!next) setQuery("");
  };

  const labelFor = (optionValue: string) =>
    options.find((option) => option.value === optionValue)?.label ??
    optionValue;

  const toggle = (option: MultiSelectOption) => {
    if (option.disabled || disabled) return;
    onChange(
      value.includes(option.value)
        ? value.filter((v) => v !== option.value)
        : [...value, option.value],
    );
  };

  const removeValue = (optionValue: string) => {
    if (disabled) return;
    onChange(value.filter((v) => v !== optionValue));
    // Removing a chip unmounts this (focused) button; move focus to the
    // trigger instead of dropping it on <body> (I4).
    triggerRef.current?.focus();
  };

  const normalizedQuery = query.trim().toLowerCase();
  const filteredOptions = normalizedQuery
    ? options.filter(
        (option) =>
          option.label.toLowerCase().includes(normalizedQuery) ||
          option.value.toLowerCase().includes(normalizedQuery),
      )
    : options;

  const triggerText =
    value.length > 0 ? `${value.length} selected` : placeholder;

  return (
    <div className={cn("grid gap-2", className)}>
      <Popover open={open} onOpenChange={handleOpenChange}>
        <div className="flex flex-wrap items-center gap-1.5">
          {value.map((optionValue) => {
            const label = labelFor(optionValue);
            return (
              <span
                key={optionValue}
                className="inline-flex items-center gap-1 rounded-md border border-transparent bg-secondary px-2 py-0.5 text-xs font-medium text-secondary-foreground"
              >
                {label}
                <button
                  type="button"
                  data-compact=""
                  aria-label={`Remove ${label}`}
                  disabled={disabled}
                  onClick={() => removeValue(optionValue)}
                  className="relative -mr-1 grid size-4 place-items-center rounded-sm outline-none hover:bg-accent hover:text-accent-foreground focus-visible:ring-2 focus-visible:ring-ring disabled:pointer-events-none disabled:opacity-50 max-sm:after:absolute max-sm:after:-inset-3.5"
                >
                  <XIcon className="size-3" aria-hidden="true" />
                </button>
              </span>
            );
          })}
          <PopoverTrigger asChild>
            <Button
              ref={triggerRef}
              id={id}
              type="button"
              variant="outline"
              disabled={disabled}
              aria-label={ariaLabel}
              aria-labelledby={ariaLabelledBy}
              aria-describedby={ariaDescribedBy}
              aria-invalid={ariaInvalid}
              aria-required={required || undefined}
              className={cn(
                "min-w-40 flex-1 justify-between font-normal",
                triggerClassName,
              )}
            >
              <span
                className={cn(
                  "truncate",
                  value.length === 0 && "text-muted-foreground",
                )}
              >
                {triggerText}
              </span>
              <ChevronDownIcon
                className="size-4 shrink-0 opacity-50"
                aria-hidden="true"
              />
            </Button>
          </PopoverTrigger>
        </div>
        <PopoverContent
          align="start"
          aria-label="Select options"
          className="w-64 min-w-[var(--radix-popover-trigger-width)] max-w-sm p-2"
          // Return focus to the trigger on close (e.g. Escape from the
          // search input) rather than dropping it on <body> (I4).
          onCloseAutoFocus={(event) => {
            event.preventDefault();
            triggerRef.current?.focus();
          }}
        >
          {searchable && (
            <Input
              aria-label={searchPlaceholder}
              placeholder={searchPlaceholder}
              value={query}
              onChange={(event) => setQuery(event.target.value)}
              className="mb-2 h-9"
            />
          )}
          {/* Options render as a labelled group of checkbox labels —
              deliberately NOT a listbox: rows are native checkboxes,
              not role=option elements (I2). */}
          {filteredOptions.length === 0 ? (
            <p className="px-2 py-6 text-center text-sm text-muted-foreground">
              {emptyMessage}
            </p>
          ) : (
            <div
              role="group"
              aria-label="Options"
              className="max-h-60 overflow-y-auto"
            >
              {filteredOptions.map((option) => {
                const selected = value.includes(option.value);
                const optionDisabled = Boolean(disabled || option.disabled);
                return (
                  <label
                    key={option.value}
                    className={cn(
                      "flex cursor-pointer items-center gap-2 rounded-md px-2 py-2 text-sm hover:bg-accent hover:text-accent-foreground focus-within:bg-accent focus-within:text-accent-foreground max-sm:min-h-11",
                      optionDisabled &&
                        "cursor-not-allowed opacity-50 hover:bg-transparent hover:text-inherit focus-within:bg-transparent focus-within:text-inherit",
                    )}
                  >
                    <Checkbox
                      checked={selected}
                      disabled={optionDisabled}
                      onCheckedChange={() => toggle(option)}
                    />
                    <span className="flex-1">{option.label}</span>
                    {selected && (
                      <CheckIcon
                        className="size-4 shrink-0"
                        aria-hidden="true"
                      />
                    )}
                  </label>
                );
              })}
            </div>
          )}
        </PopoverContent>
      </Popover>
    </div>
  );
}
