"use client";

// SearchableSelect — combobox with search, single/multi selection, keyboard nav,
// and portalled Popover positioning aligned to WorkZenHR tokens.

import React, { useState, useRef, useEffect, useMemo, useId } from "react";
import { Search, ChevronDown, X, Check } from "lucide-react";
import { Label } from "@/components/ui/label";
import { Popover, PopoverAnchor, PopoverContent } from "@/components/ui/popover";
import { cn } from "@/shared/utils/cn";

export interface SearchableSelectOption {
  value: string | number;
  label: string;
  description?: string;
  icon?: React.ReactNode;
  disabled?: boolean;
}

export interface SearchableSelectProps {
  options: SearchableSelectOption[];
  value?: string | number | (string | number)[];
  /** Single mode emits the option value (or "" on clear); multiple mode emits the array. */
  onChange: (value: string | number | (string | number)[]) => void;
  placeholder?: string;
  label?: string;
  error?: string;
  multiple?: boolean;
  disabled?: boolean;
  className?: string;
  searchPlaceholder?: string;
  noOptionsMessage?: string;
  renderOption?: (option: SearchableSelectOption) => React.ReactNode;
}

export const SearchableSelect: React.FC<SearchableSelectProps> = ({
  options,
  value,
  onChange,
  placeholder = "Select an option",
  label,
  error,
  multiple = false,
  disabled = false,
  className = "",
  searchPlaceholder = "Search…",
  noOptionsMessage = "No options found",
  renderOption,
}) => {
  const uid = useId();
  const labelId = `${uid}-label`;
  const triggerId = `${uid}-trigger`;
  const listboxId = `${uid}-listbox`;
  const errorId = `${uid}-error`;
  const [isOpen, setIsOpen] = useState(false);
  const [searchQuery, setSearchQuery] = useState("");
  const [activeIndex, setActiveIndex] = useState(-1);
  const triggerRef = useRef<HTMLDivElement>(null);
  const inputRef = useRef<HTMLInputElement>(null);
  const listRef = useRef<HTMLDivElement>(null);

  const selectedValues = useMemo(() => {
    if (value === undefined || value === null) return [];
    return Array.isArray(value) ? value : [value];
  }, [value]);

  const filteredOptions = useMemo(() => {
    const query = searchQuery.trim().toLowerCase();
    if (!query) return options;
    return options.filter(
      (option) =>
        option.label.toLowerCase().includes(query) ||
        option.description?.toLowerCase().includes(query)
    );
  }, [options, searchQuery]);

  const openMenu = () => {
    if (disabled) return;
    setSearchQuery("");
    setActiveIndex(filteredOptions.length > 0 ? 0 : -1);
    setIsOpen(true);
    setTimeout(() => inputRef.current?.focus(), 0);
  };

  const closeMenu = () => {
    setIsOpen(false);
    setActiveIndex(-1);
  };

  const toggleOpen = () => {
    if (disabled) return;
    if (isOpen) closeMenu();
    else openMenu();
  };

  const handleSelect = (option: SearchableSelectOption) => {
    if (option.disabled) return;
    if (multiple) {
      const isSelected = selectedValues.includes(option.value);
      const newValue = isSelected
        ? selectedValues.filter((v) => v !== option.value)
        : [...selectedValues, option.value];
      onChange(newValue);
    } else {
      onChange(option.value);
      closeMenu();
      triggerRef.current?.focus();
    }
  };

  const removeValue = (val: string | number, e: React.MouseEvent) => {
    e.stopPropagation();
    if (disabled) return;
    const newValue = selectedValues.filter((v) => v !== val);
    onChange(newValue);
    triggerRef.current?.focus();
  };

  const handleKeyDown = (e: React.KeyboardEvent) => {
    if (disabled) return;
    if (!isOpen) {
      if (e.key === "Enter" || e.key === " " || e.key === "ArrowDown" || e.key === "ArrowUp") {
        e.preventDefault();
        openMenu();
      }
      return;
    }
    switch (e.key) {
      case "ArrowDown":
        e.preventDefault();
        setActiveIndex((prev) => (prev < filteredOptions.length - 1 ? prev + 1 : prev));
        break;
      case "ArrowUp":
        e.preventDefault();
        setActiveIndex((prev) => (prev > 0 ? prev - 1 : prev));
        break;
      case "Enter":
        e.preventDefault();
        if (activeIndex >= 0 && activeIndex < filteredOptions.length) {
          handleSelect(filteredOptions[activeIndex]);
        }
        break;
      case "Escape":
        e.preventDefault();
        closeMenu();
        triggerRef.current?.focus();
        break;
      case "Tab":
        closeMenu();
        break;
    }
  };

  useEffect(() => {
    if (activeIndex >= 0 && listRef.current) {
      const activeElement = listRef.current.children[activeIndex] as HTMLElement | undefined;
      activeElement?.scrollIntoView({ block: "nearest" });
    }
  }, [activeIndex]);

  const selectedOptions = options.filter((opt) => selectedValues.includes(opt.value));
  const activeOptionId =
    isOpen && activeIndex >= 0 && activeIndex < filteredOptions.length
      ? `${uid}-option-${activeIndex}`
      : undefined;

  return (
    <div className={cn("w-full space-y-1.5", className)}>
      {label && (
        <Label id={labelId} htmlFor={triggerId}>
          {label}
        </Label>
      )}

      <Popover
        open={isOpen}
        onOpenChange={(next) => {
          if (disabled) return;
          if (next) openMenu();
          else closeMenu();
        }}
      >
        <PopoverAnchor asChild>
          <div
            ref={triggerRef}
            id={triggerId}
            role="combobox"
            aria-expanded={isOpen}
            aria-haspopup="listbox"
            aria-controls={isOpen ? listboxId : undefined}
            aria-activedescendant={activeOptionId}
            aria-labelledby={label ? labelId : undefined}
            aria-invalid={error ? true : undefined}
            aria-describedby={error ? errorId : undefined}
            aria-disabled={disabled || undefined}
            onClick={toggleOpen}
            onKeyDown={handleKeyDown}
            tabIndex={disabled ? -1 : 0}
            className={cn(
              "min-h-9 max-sm:min-h-11 w-full px-3 py-1.5 flex flex-wrap gap-1.5 items-center",
              "bg-card hover:border-muted-foreground/50 disabled:hover:border-border dark:bg-input/30 border border-border rounded-lg cursor-pointer shadow-xs transition-[border-color,box-shadow] outline-none",
              "focus-visible:ring-[3px] focus-visible:ring-ring/50 focus-visible:border-ring",
              isOpen && "ring-[3px] ring-ring/50 border-ring",
              disabled && "opacity-50 cursor-not-allowed bg-muted",
              error && "border-destructive focus-visible:ring-destructive/20 focus-visible:border-destructive"
            )}
          >
            {selectedOptions.length === 0 ? (
              <span className="text-muted-foreground text-compact">{placeholder}</span>
            ) : (
              <div className="flex flex-wrap gap-1.5">
                {multiple ? (
                  selectedOptions.map((opt) => (
                    <span
                      key={opt.value}
                      className="inline-flex items-center gap-1 px-2.5 py-0.5 bg-primary/10 text-primary-strong text-xs font-medium rounded-full border border-primary/20"
                    >
                      {opt.label}
                      <button
                        type="button"
                        data-compact=""
                        aria-label={`Remove ${opt.label}`}
                        disabled={disabled}
                        onClick={(e) => removeValue(opt.value, e)}
                        className="relative inline-flex size-4 items-center justify-center rounded-sm hover:bg-accent hover:text-accent-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring max-sm:after:absolute max-sm:after:-inset-3"
                      >
                        <X size={12} aria-hidden="true" />
                      </button>
                    </span>
                  ))
                ) : (
                  <span className="text-foreground text-compact font-medium">{selectedOptions[0].label}</span>
                )}
              </div>
            )}

            <div className="ml-auto flex items-center gap-1 pl-2">
              {selectedValues.length > 0 && !multiple && !disabled && (
                <button
                  type="button"
                  data-compact=""
                  aria-label="Clear selection"
                  onClick={(e) => {
                    e.stopPropagation();
                    onChange("");
                    triggerRef.current?.focus();
                  }}
                  className="relative inline-flex size-5 items-center justify-center rounded-sm text-muted-foreground hover:text-destructive transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring max-sm:after:absolute max-sm:after:-inset-3"
                >
                  <X size={14} aria-hidden="true" />
                </button>
              )}
              <ChevronDown
                size={16}
                aria-hidden="true"
                className={cn("text-muted-foreground transition-transform duration-200", isOpen && "rotate-180")}
              />
            </div>
          </div>
        </PopoverAnchor>

        <PopoverContent
          align="start"
          aria-label={label ?? placeholder ?? "Select an option"}
          onOpenAutoFocus={(event) => {
            event.preventDefault();
            inputRef.current?.focus();
          }}
          onCloseAutoFocus={(event) => {
            event.preventDefault();
            triggerRef.current?.focus();
          }}
          className="w-[var(--radix-popover-trigger-width)] min-w-56 p-0 overflow-hidden"
        >
          <div className="p-2 border-b border-border bg-popover">
            <div className="relative">
              <Search size={14} aria-hidden="true" className="absolute left-2.5 top-1/2 -translate-y-1/2 text-muted-foreground" />
              <input
                ref={inputRef}
                type="text"
                aria-label={searchPlaceholder}
                className="w-full pl-8 pr-2.5 py-1.5 text-base sm:text-sm max-sm:min-h-11 bg-muted/50 dark:bg-input/30 border border-border rounded-lg outline-none focus-visible:border-ring focus-visible:ring-[3px] focus-visible:ring-ring/50 transition-colors"
                placeholder={searchPlaceholder}
                value={searchQuery}
                onChange={(e) => {
                  setSearchQuery(e.target.value);
                  setActiveIndex(0);
                }}
                onKeyDown={handleKeyDown}
              />
            </div>
          </div>

          <div
            id={listboxId}
            role="listbox"
            aria-multiselectable={multiple || undefined}
            className="max-h-[260px] overflow-y-auto p-1"
            ref={listRef}
          >
            {filteredOptions.length > 0 ? (
              filteredOptions.map((option, index) => {
                const isSelected = selectedValues.includes(option.value);
                const isActive = index === activeIndex;
                return (
                  <div
                    key={option.value}
                    id={`${uid}-option-${index}`}
                    role="option"
                    aria-selected={isSelected}
                    aria-disabled={option.disabled || undefined}
                    onClick={() => handleSelect(option)}
                    onMouseEnter={() => setActiveIndex(index)}
                    className={cn(
                      "group flex items-start gap-2 px-2 py-1.5 rounded-md cursor-pointer transition-colors duration-150 max-sm:min-h-11",
                      isActive ? "bg-primary/10 text-primary-strong" : "text-foreground hover:bg-muted hover:text-foreground",
                      option.disabled && "opacity-50 cursor-not-allowed"
                    )}
                  >
                    {(option.icon || multiple) && (
                      <div className="mt-0.5 shrink-0">
                        {multiple ? (
                          <div
                            className={cn(
                              "w-4 h-4 rounded-[4px] border flex items-center justify-center transition-colors",
                              isSelected ? "bg-primary border-primary text-primary-foreground" : "border-input bg-transparent"
                            )}
                          >
                            {isSelected && <Check size={10} strokeWidth={3} aria-hidden="true" />}
                          </div>
                        ) : (
                          option.icon
                        )}
                      </div>
                    )}

                    <div className="flex-1 min-w-0">
                      {renderOption ? (
                        renderOption(option)
                      ) : (
                        <>
                          <div className={cn("text-sm font-medium leading-tight truncate", isSelected && !multiple && "text-primary-strong")}>
                            {option.label}
                          </div>
                          {option.description && (
                            <div className="text-xs mt-0.5 line-clamp-1 text-muted-foreground">{option.description}</div>
                          )}
                        </>
                      )}
                    </div>

                    {!multiple && isSelected && <Check size={14} className="text-primary-strong shrink-0 mt-0.5" aria-hidden="true" />}
                  </div>
                );
              })
            ) : (
              <div className="px-3 py-8 text-center text-muted-foreground text-sm">{noOptionsMessage}</div>
            )}
          </div>
        </PopoverContent>
      </Popover>

      {error && <p id={errorId} className="text-xs font-medium text-destructive">{error}</p>}
    </div>
  );
};
