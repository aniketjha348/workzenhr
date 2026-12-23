"use client";

import * as React from "react";
import { format } from "date-fns";
import { CalendarIcon, XIcon } from "lucide-react";
import {
  DayPicker,
  type DateRange,
  type Matcher,
} from "react-day-picker";

import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Popover,
  PopoverContent,
  PopoverTrigger,
} from "@/components/ui/popover";
import { cn } from "@/shared/utils/cn";

// ---------- DatePicker (A4) ----------
//
// Controlled date input built on the existing Popover + Button primitives
// and react-day-picker (v9) for the calendar grid (keyboard navigation is
// DayPicker's built-in roving-focus arrow-key behaviour).
//
// Single mode (default): `value: Date | undefined`.
// Range mode: `mode="range"`, `value: DateRange | undefined`.
//
// RHF usage: pass `value`/`onChange` from a Controller render prop (see
// ui/form.tsx). For labelling, pass `id` (e.g. the FormItem id) plus
// `aria-describedby`/`aria-invalid`, or use the shared Field component's
// `labelledBy` mode — this is a composite control, so a wrapping
// FormControl Slot cannot label the trigger button for you.
//
// A small numeric year field above the calendar covers the brief's
// "inputmode=numeric for year entry" requirement: type a 4-digit year and
// press Enter (or blur) to jump the calendar to that year.

export type DatePickerBaseProps = {
  id?: string;
  disabled?: boolean;
  required?: boolean;
  placeholder?: string;
  /** Format a selected date for the trigger label. Defaults to `dd MMM yyyy`. */
  formatDate?: (date: Date) => string;
  /** aria-label for the clear button. Defaults: "Clear date" / "Clear dates". */
  clearLabel?: string;
  className?: string;
  triggerClassName?: string;
  "aria-label"?: string;
  "aria-labelledby"?: string;
  "aria-describedby"?: string;
  "aria-invalid"?: React.AriaAttributes["aria-invalid"];
  /** Days that cannot be selected (forwarded to DayPicker `disabled`). */
  disabledDays?: Matcher | Matcher[];
  /** Number of months shown side by side. */
  numberOfMonths?: number;
  /** Month shown initially when no value is selected. */
  defaultMonth?: Date;
};

export type DatePickerSingleProps = DatePickerBaseProps & {
  mode?: "single";
  value?: Date | undefined;
  onChange?: (date: Date | undefined) => void;
};

export type DatePickerRangeProps = DatePickerBaseProps & {
  mode: "range";
  value?: DateRange | undefined;
  onChange?: (range: DateRange | undefined) => void;
};

export type DatePickerProps = DatePickerSingleProps | DatePickerRangeProps;

const defaultFormatDate = (date: Date) => format(date, "dd MMM yyyy");

function startOfMonth(date: Date): Date {
  return new Date(date.getFullYear(), date.getMonth(), 1);
}

export function DatePicker(props: DatePickerProps) {
  const {
    id,
    disabled,
    required,
    placeholder,
    formatDate = defaultFormatDate,
    clearLabel,
    className,
    triggerClassName,
    disabledDays,
    numberOfMonths,
    defaultMonth,
    "aria-label": ariaLabel,
    "aria-labelledby": ariaLabelledBy,
    "aria-describedby": ariaDescribedBy,
    "aria-invalid": ariaInvalid,
  } = props;

  const isRange = props.mode === "range";
  const singleValue = isRange ? undefined : props.value;
  const rangeValue = isRange ? props.value : undefined;
  const selectedAnchor = isRange ? rangeValue?.from : singleValue;
  const hasValue = isRange
    ? Boolean(rangeValue?.from)
    : Boolean(singleValue);

  const [open, setOpen] = React.useState(false);
  const [month, setMonth] = React.useState<Date>(() =>
    startOfMonth(selectedAnchor ?? defaultMonth ?? new Date()),
  );
  const [yearText, setYearText] = React.useState<string>(() =>
    String((selectedAnchor ?? defaultMonth ?? new Date()).getFullYear()),
  );
  const [yearError, setYearError] = React.useState(false);
  const yearId = React.useId();
  const triggerRef = React.useRef<HTMLButtonElement>(null);

  // Every month change (nav buttons, keyboard month jumps, year entry)
  // keeps the year field in sync, so the field can never hold a stale year
  // that blur would snap the calendar back to (I1).
  const handleMonthChange = (nextMonth: Date) => {
    setMonth(nextMonth);
    setYearText(String(nextMonth.getFullYear()));
    setYearError(false);
  };

  // Follow external value changes (e.g. RHF reset) into the visible month,
  // without fighting manual month navigation while nothing changes.
  const anchorKey = selectedAnchor
    ? `${selectedAnchor.getFullYear()}-${selectedAnchor.getMonth()}`
    : undefined;
  const anchorRef = React.useRef(anchorKey);
  React.useEffect(() => {
    if (anchorKey && anchorRef.current !== anchorKey) {
      anchorRef.current = anchorKey;
      const [year, monthIdx] = anchorKey.split("-").map(Number);
      setMonth(new Date(year, monthIdx, 1));
      setYearText(String(year));
    }
  }, [anchorKey]);

  const applyYear = () => {
    const trimmed = yearText.trim();
    if (/^\d{4}$/.test(trimmed) && Number(trimmed) >= 1) {
      setYearError(false);
      handleMonthChange(new Date(Number(trimmed), month.getMonth(), 1));
    } else {
      setYearError(true);
      setYearText(String(month.getFullYear()));
    }
  };

  const handleSingleSelect = (date: Date | undefined) => {
    (props as DatePickerSingleProps).onChange?.(date);
    if (date) setOpen(false);
  };

  const handleRangeSelect = (range: DateRange | undefined) => {
    (props as DatePickerRangeProps).onChange?.(range);
    if (range?.from && range?.to) setOpen(false);
  };

  const handleClear = () => {
    if (isRange) {
      (props as DatePickerRangeProps).onChange?.(undefined);
    } else {
      (props as DatePickerSingleProps).onChange?.(undefined);
    }
    // Clearing unmounts this (focused) button; move focus to the trigger
    // instead of dropping it on <body> (I4).
    triggerRef.current?.focus();
  };

  const triggerText = isRange
    ? rangeValue?.from && rangeValue?.to
      ? `${formatDate(rangeValue.from)} – ${formatDate(rangeValue.to)}`
      : rangeValue?.from
        ? `${formatDate(rangeValue.from)} –`
        : (placeholder ?? "Pick dates")
    : singleValue
      ? formatDate(singleValue)
      : (placeholder ?? "Pick a date");

  const dayPickerClassNames = {
    root: "relative w-full",
    months: "flex flex-col sm:flex-row gap-4",
    month: "space-y-3",
    month_caption:
      "flex h-8 items-center justify-center text-sm font-medium max-sm:h-10",
    caption_label: "text-sm font-medium",
    nav: "pointer-events-none absolute inset-x-0 top-0 flex items-center justify-between",
    button_previous:
      "pointer-events-auto inline-flex size-8 items-center justify-center rounded-md hover:bg-accent hover:text-accent-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring disabled:pointer-events-none disabled:opacity-50 max-sm:size-10",
    button_next:
      "pointer-events-auto inline-flex size-8 items-center justify-center rounded-md hover:bg-accent hover:text-accent-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring disabled:pointer-events-none disabled:opacity-50 max-sm:size-10",
    chevron: "size-4",
    weekdays: "flex",
    weekday: "w-9 text-center text-xs font-normal text-muted-foreground max-sm:w-10",
    month_grid: "w-full border-collapse space-y-1",
    weeks: "",
    week: "flex w-full mt-1",
    day: "relative p-0 text-center text-sm",
    day_button:
      "inline-flex size-9 items-center justify-center whitespace-nowrap rounded-md font-normal outline-none transition-colors hover:bg-accent hover:text-accent-foreground focus-visible:ring-2 focus-visible:ring-ring disabled:pointer-events-none disabled:opacity-50 max-sm:size-10",
    selected:
      "bg-primary text-primary-foreground rounded-md hover:bg-primary hover:text-primary-foreground",
    today: "font-semibold text-primary-strong",
    range_start: "bg-primary text-primary-foreground rounded-md",
    range_middle: "bg-accent text-accent-foreground rounded-none",
    range_end: "bg-primary text-primary-foreground rounded-md",
    outside: "text-muted-foreground opacity-50",
    disabled: "text-muted-foreground opacity-50",
    hidden: "invisible",
  } as const;

  return (
    <div className={cn("flex items-center gap-1", className)}>
      <Popover open={open} onOpenChange={setOpen}>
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
              "flex-1 justify-start font-normal",
              !hasValue && "text-muted-foreground",
              triggerClassName,
            )}
          >
            <CalendarIcon className="size-4 opacity-70" aria-hidden="true" />
            <span className="truncate">{triggerText}</span>
          </Button>
        </PopoverTrigger>
        <PopoverContent
          align="start"
          aria-label="Choose a date"
          className="w-auto p-3"
          // Programmatic close (selection) unmounts the focused day button;
          // explicitly return focus to the trigger instead of relying on
          // Radix's default close-focus behaviour (I4).
          onCloseAutoFocus={(event) => {
            event.preventDefault();
            triggerRef.current?.focus();
          }}
        >
          <div className="mb-2 space-y-1">
            <div className="flex items-center gap-2">
              <Label htmlFor={yearId} className="text-sm font-normal text-muted-foreground">
                Year
              </Label>
              <Input
                id={yearId}
                value={yearText}
                inputMode="numeric"
                pattern="[0-9]*"
                disabled={disabled}
                aria-invalid={yearError || undefined}
                className="h-8 w-24"
                onChange={(event) => {
                  setYearError(false);
                  setYearText(event.target.value);
                }}
                onBlur={applyYear}
                onKeyDown={(event) => {
                  if (event.key === "Enter") applyYear();
                }}
              />
            </div>
            {yearError && (
              <p role="status" className="text-xs text-destructive">
                Enter a 4-digit year.
              </p>
            )}
          </div>
          {isRange ? (
            <DayPicker
              mode="range"
              // First click starts an incomplete range ({from, to: undefined})
              // instead of DayPicker's default complete single-day range, so
              // the popover stays open for the second click and only closes
              // once both ends are picked (see handleRangeSelect).
              resetOnSelect
              selected={rangeValue}
              onSelect={handleRangeSelect}
              month={month}
              onMonthChange={handleMonthChange}
              disabled={disabledDays}
              numberOfMonths={numberOfMonths}
              showOutsideDays
              classNames={dayPickerClassNames}
            />
          ) : (
            <DayPicker
              mode="single"
              selected={singleValue}
              onSelect={handleSingleSelect}
              month={month}
              onMonthChange={handleMonthChange}
              disabled={disabledDays}
              numberOfMonths={numberOfMonths}
              showOutsideDays
              classNames={dayPickerClassNames}
            />
          )}
        </PopoverContent>
      </Popover>
      {hasValue && (
        <Button
          type="button"
          variant="ghost"
          size="icon"
          disabled={disabled}
          aria-label={
            clearLabel ?? (isRange ? "Clear dates" : "Clear date")
          }
          onClick={handleClear}
          className="shrink-0 text-muted-foreground hover:text-foreground"
        >
          <XIcon className="size-4" aria-hidden="true" />
        </Button>
      )}
    </div>
  );
}
