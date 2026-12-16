"use client";

import * as React from "react";
import { UploadIcon, XIcon } from "lucide-react";

import { Button } from "@/components/ui/button";
import { cn } from "@/shared/utils/cn";

// ---------- FileUpload (A4) ----------
//
// Native <input type="file"> (no upload happens in this component) inside a
// dropzone that also accepts drag-drop and paste. Client-side validation
// (accept list, per-file max size, max file count) runs on selection;
// rejected files are NOT added and each rejection is reported in an inline
// role="alert" summary next to the dropzone.
//
// Controlled like the other A4 forms (`value`/`onChange`, RHF Controller
// friendly); uncontrolled with internal state when `value` is omitted.
// `onChange` fires only when the accepted file list actually changes.
//
// Progress: this component performs no upload, so it never fabricates a
// progress value. When the CALLER's own upload supplies real progress,
// pass it via the `progress` prop (0–100) and a real progressbar renders;
// omit it and no progress UI appears at all.
//
// Image previews / object URLs are deliberately out of scope for A4 (the
// selected files are listed by name and size); add preview rendering in the
// consuming feature if it needs thumbnails.

export type FileValidationOptions = {
  accept?: string;
  maxSizeBytes?: number;
};

export function formatFileSize(bytes: number): string {
  if (!Number.isFinite(bytes) || bytes < 0) return "0 B";
  const trim = (n: number) => String(Number(n.toFixed(1)));
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${trim(bytes / 1024)} KB`;
  return `${trim(bytes / (1024 * 1024))} MB`;
}

/**
 * Whether `file` matches an HTML `accept` value: `.ext` tokens match by
 * file name, `type/*` by mime prefix, other tokens by exact mime type.
 * An empty/omitted accept list matches everything.
 */
export function matchesAccept(file: File, accept?: string): boolean {
  if (!accept) return true;
  const tokens = accept
    .split(",")
    .map((token) => token.trim().toLowerCase())
    .filter(Boolean);
  if (tokens.length === 0) return true;

  const name = file.name.toLowerCase();
  const type = (file.type || "").toLowerCase();
  return tokens.some((token) => {
    if (token === "*/*") return true;
    if (token.startsWith(".")) return name.endsWith(token);
    if (token.endsWith("/*")) return type.startsWith(token.slice(0, -1));
    return type === token;
  });
}

/** Returns a human-readable rejection reason, or null when the file is valid. */
export function validateFile(
  file: File,
  options: FileValidationOptions,
): string | null {
  if (!matchesAccept(file, options.accept)) {
    return `${file.name} is not an accepted file type.`;
  }
  if (
    options.maxSizeBytes !== undefined &&
    file.size > options.maxSizeBytes
  ) {
    return `${file.name} is too large (max ${formatFileSize(options.maxSizeBytes)}).`;
  }
  return null;
}

export type FileUploadProps = {
  value?: File[];
  onChange?: (files: File[]) => void;
  /** HTML accept attribute value, e.g. ".pdf,image/*". Also used to validate. */
  accept?: string;
  /** Per-file size limit in bytes. */
  maxSizeBytes?: number;
  /** Maximum number of files held at once (ignored when multiple is false). */
  maxFiles?: number;
  /** Allow selecting/dropping more than one file. Defaults to true. */
  multiple?: boolean;
  disabled?: boolean;
  title?: React.ReactNode;
  browseLabel?: string;
  /** Overrides the auto-generated hint (accept / size / count constraints). */
  hint?: React.ReactNode;
  /**
   * Caller-supplied upload progress, 0–100. Renders a progressbar only when
   * provided; this component never computes progress itself.
   */
  progress?: number;
  id?: string;
  className?: string;
  "aria-describedby"?: string;
  "aria-invalid"?: React.AriaAttributes["aria-invalid"];
};

export function FileUpload({
  value,
  onChange,
  accept,
  maxSizeBytes,
  maxFiles,
  multiple = true,
  disabled,
  title = "Drag and drop files here",
  browseLabel = "Browse files",
  hint,
  progress,
  id,
  className,
  "aria-describedby": ariaDescribedBy,
  "aria-invalid": ariaInvalid,
}: FileUploadProps) {
  const uid = React.useId();
  const inputId = id ?? `file-upload-${uid}`;
  const hintId = `${inputId}-hint`;
  const errorId = `${inputId}-error`;
  const inputRef = React.useRef<HTMLInputElement>(null);
  const browseRef = React.useRef<HTMLButtonElement>(null);

  const controlled = value !== undefined;
  const [uncontrolledFiles, setUncontrolledFiles] = React.useState<File[]>([]);
  const files = value ?? uncontrolledFiles;
  const [errors, setErrors] = React.useState<string[]>([]);
  const [dragActive, setDragActive] = React.useState(false);

  const applyFiles = (incoming: File[] | FileList) => {
    const list = Array.from(incoming);
    if (list.length === 0 || disabled) return;

    const rejectionErrors: string[] = [];
    const accepted: File[] = [];
    for (const file of list) {
      const error = validateFile(file, { accept, maxSizeBytes });
      if (error) rejectionErrors.push(error);
      else accepted.push(file);
    }

    let next: File[] | null = null;
    if (!multiple) {
      if (accepted.length > 0) {
        next = accepted.slice(0, 1);
        if (accepted.length > 1) {
          rejectionErrors.push("Only one file can be uploaded.");
        }
      }
    } else {
      const capacity =
        maxFiles === undefined
          ? Number.POSITIVE_INFINITY
          : Math.max(0, maxFiles - files.length);
      const kept = accepted.slice(0, capacity);
      const excess = accepted.slice(kept.length);
      for (const file of excess) {
        rejectionErrors.push(
          `${file.name} exceeds the maximum of ${maxFiles} files.`,
        );
      }
      if (kept.length > 0) next = [...files, ...kept];
    }

    setErrors(rejectionErrors);
    if (next) {
      if (!controlled) setUncontrolledFiles(next);
      onChange?.(next);
    }
  };

  const removeAt = (index: number) => {
    if (disabled) return;
    const next = files.filter((_, i) => i !== index);
    if (!controlled) setUncontrolledFiles(next);
    onChange?.(next);
    // Removing a file unmounts this (focused) button; move focus to the
    // Browse button instead of dropping it on <body> (I4).
    browseRef.current?.focus();
  };

  const autoHint = [
    accept ? `Accepted types: ${accept}` : null,
    maxSizeBytes !== undefined
      ? `Max size: ${formatFileSize(maxSizeBytes)} per file`
      : null,
    multiple && maxFiles !== undefined ? `Up to ${maxFiles} files` : null,
    "Drag, paste, or browse to upload.",
  ]
    .filter(Boolean)
    .join(" · ");
  const hintContent = hint ?? autoHint;

  const progressValue =
    progress === undefined || !Number.isFinite(progress)
      ? undefined
      : Math.min(100, Math.max(0, progress));

  const describedBy =
    [
      ariaDescribedBy,
      hintContent ? hintId : null,
      errors.length > 0 ? errorId : null,
    ]
      .filter(Boolean)
      .join(" ") || undefined;

  return (
    <div className={cn("grid gap-2", className)}>
      {/* Not focusable (I3): an unnamed, invisible tab stop helps nobody.
          The Browse button below is the keyboard path; paste still works
          via focus-within because onPaste bubbles from any focused
          descendant. The div carries no role — it is a plain container. */}
      <div
        data-slot="file-upload-dropzone"
        aria-describedby={describedBy}
        onDragOver={(event) => {
          event.preventDefault();
          setDragActive(true);
        }}
        onDragLeave={(event) => {
          if (
            event.relatedTarget instanceof Node &&
            event.currentTarget.contains(event.relatedTarget)
          ) {
            return;
          }
          setDragActive(false);
        }}
        onDrop={(event) => {
          event.preventDefault();
          setDragActive(false);
          applyFiles(event.dataTransfer.files);
        }}
        onPaste={(event) => {
          const pasted = event.clipboardData
            ? Array.from(event.clipboardData.files)
            : [];
          if (pasted.length > 0) {
            event.preventDefault();
            applyFiles(pasted);
          }
        }}
        className={cn(
          "flex flex-col items-center gap-2 rounded-lg border border-dashed border-input bg-card px-4 py-6 text-center transition-colors",
          dragActive && "border-primary bg-accent",
          disabled && "opacity-50",
        )}
      >
        <UploadIcon
          className="size-6 text-muted-foreground"
          aria-hidden="true"
        />
        <p className="text-sm font-medium">{title}</p>
        {hintContent && (
          <p id={hintId} className="text-xs text-muted-foreground">
            {hintContent}
          </p>
        )}
        <Button
          ref={browseRef}
          type="button"
          variant="outline"
          size="sm"
          disabled={disabled}
          onClick={() => inputRef.current?.click()}
        >
          {browseLabel}
        </Button>
        <input
          ref={inputRef}
          id={inputId}
          type="file"
          // Out of the tab order (I3): sr-only + focusable was an invisible
          // tab stop. Still programmatically focusable/clickable via Browse.
          tabIndex={-1}
          className="sr-only"
          accept={accept}
          multiple={multiple}
          disabled={disabled}
          aria-label="Upload files"
          aria-describedby={describedBy}
          aria-invalid={errors.length > 0 ? true : ariaInvalid}
          onChange={(event) => {
            if (event.target.files) applyFiles(event.target.files);
            // Reset so selecting the same file again re-fires change.
            event.target.value = "";
          }}
        />
      </div>

      {errors.length > 0 && (
        <div
          id={errorId}
          role="alert"
          className="rounded-md border border-destructive/30 px-3 py-2 text-sm text-destructive"
        >
          <ul className="list-disc pl-4">
            {errors.map((error) => (
              <li key={error}>{error}</li>
            ))}
          </ul>
        </div>
      )}

      {progressValue !== undefined && (
        <div
          role="progressbar"
          aria-valuemin={0}
          aria-valuemax={100}
          aria-valuenow={progressValue}
          aria-label="Upload progress"
          className="h-2 w-full overflow-hidden rounded-full bg-secondary"
        >
          <div
            className="h-full bg-primary transition-[width]"
            style={{ width: `${progressValue}%` }}
          />
        </div>
      )}

      {files.length > 0 && (
        <ul className="grid gap-1">
          {files.map((file, index) => (
            <li
              key={`${file.name}-${file.size}-${index}`}
              className="flex items-center justify-between gap-2 rounded-md border bg-card px-3 py-2 text-sm"
            >
              <span className="min-w-0 truncate">
                {file.name}{" "}
                <span className="text-muted-foreground">
                  ({formatFileSize(file.size)})
                </span>
              </span>
              <button
                type="button"
                aria-label={`Remove ${file.name}`}
                disabled={disabled}
                onClick={() => removeAt(index)}
                className="grid size-6 shrink-0 place-items-center rounded-md outline-none hover:bg-accent hover:text-accent-foreground focus-visible:ring-2 focus-visible:ring-ring disabled:pointer-events-none disabled:opacity-50"
              >
                <XIcon className="size-4" aria-hidden="true" />
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
