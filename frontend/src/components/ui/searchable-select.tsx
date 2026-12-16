"use client";

// SearchableSelect — adapted from erp-ui-package (SearchableSelect.tsx) to
// WorkZenHR design tokens. Combobox with search, single/multi, keyboard nav.

import React, { useState, useRef, useEffect, useMemo, useId } from "react";
import { Search, ChevronDown, X, Check } from "lucide-react";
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
  searchPlaceholder = "Search...",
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
  const containerRef = useRef<HTMLDivElement>(null);
  const inputRef = useRef<HTMLInputElement>(null);
  const listRef = useRef<HTMLDivElement>(null);

  const selectedValues = useMemo(() => {
    if (value === undefined || value === null) return [];
    return Array.isArray(value) ? value : [value];
  }, [value]);

  const filteredOptions = useMemo(() => {
    return options.filter(
      (option) =>
        option.label.toLowerCase().includes(searchQuery.toLowerCase()) ||
        option.description?.toLowerCase().includes(searchQuery.toLowerCase())
    );
  }, [options, searchQuery]);

  const toggleOpen = () => {
    if (disabled) return;
    setIsOpen(!isOpen);
    if (!isOpen) {
      setSearchQuery("");
      setActiveIndex(-1);
      setTimeout(() => inputRef.current?.focus(), 50);
    }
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
      setIsOpen(false);
    }
  };

  const removeValue = (val: string | number, e: React.MouseEvent) => {
    e.stopPropagation();
    if (disabled) return;
    const newValue = selectedValues.filter((v) => v !== val);
    onChange(newValue);
  };

  const handleKeyDown = (e: React.KeyboardEvent) => {
    if (disabled) return;
    if (!isOpen) {
      if (e.key === "Enter" || e.key === "ArrowDown" || e.key === "ArrowUp") {
        toggleOpen();
        e.preventDefault();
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
        setIsOpen(false);
        break;
      case "Tab":
        setIsOpen(false);
        break;
    }
  };

  useEffect(() => {
    const handleClickOutside = (event: MouseEvent) => {
      if (containerRef.current && !containerRef.current.contains(event.target as Node)) {
        setIsOpen(false);
      }
    };
    document.addEventListener("mousedown", handleClickOutside);
    return () => document.removeEventListener("mousedown", handleClickOutside);
  }, []);

  useEffect(() => {
    if (activeIndex >= 0 && listRef.current) {
      const activeElement = listRef.current.children[activeIndex] as HTMLElement;
      if (activeElement) {
        activeElement.scrollIntoView({ block: "nearest" });
      }
    }
  }, [activeIndex]);

  const selectedOptions = options.filter((opt) => selectedValues.includes(opt.value));

  return (
    <div className={cn("w-full space-y-1.5", className)} ref={containerRef}>
      {label && (
        <label id={labelId} htmlFor={triggerId} className="text-sm font-medium text-muted-foreground select-none">
          {label}
        </label>
      )}

      <div className="relative">
        <div
          id={triggerId}
          role="combobox"
          aria-expanded={isOpen}
          aria-haspopup="listbox"
          aria-controls={isOpen ? listboxId : undefined}
          aria-labelledby={label ? labelId : undefined}
          aria-invalid={error ? true : undefined}
          aria-describedby={error ? errorId : undefined}
          aria-disabled={disabled || undefined}
          onClick={toggleOpen}
          onKeyDown={handleKeyDown}
          tabIndex={disabled ? -1 : 0}
          className={cn(
            "min-h-[40px] w-full px-3 py-1.5 flex flex-wrap gap-1.5 items-center",
            "bg-card border border-input rounded-md cursor-pointer transition-[border-color,box-shadow] duration-200",
            "focus:outline-none focus-visible:ring-2 focus-visible:ring-ring/50 focus-visible:border-ring",
            isOpen && "ring-2 ring-ring/50 border-ring shadow-xs",
            disabled && "opacity-50 cursor-not-allowed bg-muted",
            error && "border-danger focus-visible:ring-danger/20 focus-visible:border-danger"
          )}
        >
          {selectedOptions.length === 0 ? (
            <span className="text-muted-foreground text-sm">{placeholder}</span>
          ) : (
            <div className="flex flex-wrap gap-1.5">
              {multiple ? (
                selectedOptions.map((opt) => (
                  <div
                    key={opt.value}
                    className="inline-flex items-center gap-1 px-2 py-0.5 bg-primary/10 text-primary text-xs font-medium rounded-md border border-primary/20"
                  >
                    {opt.label}
                    <button
                      type="button"
                      aria-label={`Remove ${opt.label}`}
                      disabled={disabled}
                      onClick={(e) => removeValue(opt.value, e)}
                      className="inline-flex size-4 items-center justify-center rounded-sm hover:text-primary/80 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
                    >
                      <X size={12} aria-hidden="true" />
                    </button>
                  </div>
                ))
              ) : (
                <span className="text-foreground text-sm font-medium">{selectedOptions[0].label}</span>
              )}
            </div>
          )}

          <div className="ml-auto flex items-center gap-1 pl-2">
            {selectedValues.length > 0 && !multiple && !disabled && (
              <button
                type="button"
                aria-label="Clear selection"
                onClick={(e) => {
                  e.stopPropagation();
                  onChange("");
                }}
                className="inline-flex size-5 items-center justify-center rounded-sm text-muted-foreground hover:text-danger transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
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

        {isOpen && (
          <div className="absolute z-[100] mt-2 top-full left-0 w-full bg-card border border-border rounded-md shadow-pop overflow-hidden">
            <div className="p-2 border-b border-border sticky top-0 bg-card z-10">
              <div className="relative">
                <Search size={14} aria-hidden="true" className="absolute left-2.5 top-1/2 -translate-y-1/2 text-muted-foreground" />
                <input
                  ref={inputRef}
                  type="text"
                  aria-label={searchPlaceholder}
                  className="w-full pl-8 pr-3 py-1.5 text-sm bg-background border border-input rounded-md focus:outline-none focus:border-ring transition-colors"
                  placeholder={searchPlaceholder}
                  value={searchQuery}
                  onChange={(e) => setSearchQuery(e.target.value)}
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
                      role="option"
                      aria-selected={isSelected}
                      aria-disabled={option.disabled || undefined}
                      onClick={() => handleSelect(option)}
                      onMouseEnter={() => setActiveIndex(index)}
                      className={cn(
                        "group flex items-start gap-3 px-3 py-2 rounded-md cursor-pointer transition-colors duration-150",
                        isActive ? "bg-accent text-accent-foreground" : "text-muted-foreground hover:bg-accent hover:text-accent-foreground",
                        option.disabled && "opacity-50 cursor-not-allowed"
                      )}
                    >
                      {(option.icon || multiple) && (
                        <div className="mt-0.5 shrink-0">
                          {multiple ? (
                            <div
                              className={cn(
                                "w-4 h-4 rounded border flex items-center justify-center transition-colors",
                                isSelected ? "bg-primary border-primary text-primary-foreground" : "border-input bg-transparent"
                              )}
                            >
                              {isSelected && <Check size={10} strokeWidth={3} />}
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
                            <div className={cn("text-sm font-medium leading-tight truncate", isSelected && !multiple && "text-primary")}>
                              {option.label}
                            </div>
                            {option.description && (
                              <div className="text-xs mt-0.5 line-clamp-1 opacity-70">{option.description}</div>
                            )}
                          </>
                        )}
                      </div>

                      {!multiple && isSelected && <Check size={14} className="text-primary shrink-0" />}
                    </div>
                  );
                })
              ) : (
                <div className="px-3 py-8 text-center text-muted-foreground text-sm italic">{noOptionsMessage}</div>
              )}
            </div>
          </div>
        )}

        {error && <p id={errorId} className="text-xs text-danger mt-1 ml-1">{error}</p>}
      </div>
    </div>
  );
};
