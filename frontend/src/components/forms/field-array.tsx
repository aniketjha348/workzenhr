"use client";

import * as React from "react";
import {
  useFieldArray,
  useFormContext,
  type Control,
  type FieldArrayPath,
  type FieldArrayPathValue,
  type FieldArrayWithId,
  type FieldValues,
} from "react-hook-form";

import { cn } from "@/shared/utils/cn";

// ---------- FieldArray (A4) ----------
//
// Thin typed wrapper over RHF `useFieldArray` (render-prop pattern). It
// owns no row UI: the consumer renders one control row per `fields` entry
// (typically `field.id` as the React key plus ui/form primitives) and its
// own Add/Remove/Move buttons wired to the helpers below.
//
// Guards are hard no-ops, not just disabled-state hints:
// - `append` does nothing once `max` rows exist,
// - `remove` does nothing while at or below `min` rows,
// - `move` does nothing for out-of-range indexes.
// `canAppend`/`canRemove` are exposed so consumers can disable their
// buttons accordingly. Row-level validation stays the consumer's Zod/RHF
// schema job — this wrapper does not add its own rules.
//
// Must be rendered inside a ui/form `<Form>` (FormProvider), like the
// other ui/form primitives; `control` may override the context control.

export type FieldArrayHelpers<
  TFieldValues extends FieldValues = FieldValues,
  TName extends FieldArrayPath<TFieldValues> = FieldArrayPath<TFieldValues>,
> = {
  fields: FieldArrayWithId<TFieldValues, TName>[];
  append: (value: FieldArrayPathValue<TFieldValues, TName>) => void;
  remove: (index: number) => void;
  move: (from: number, to: number) => void;
  canAppend: boolean;
  canRemove: boolean;
};

export type FieldArrayProps<
  TFieldValues extends FieldValues = FieldValues,
  TName extends FieldArrayPath<TFieldValues> = FieldArrayPath<TFieldValues>,
> = {
  name: TName;
  control?: Control<TFieldValues>;
  /** Minimum rows kept; `remove` no-ops at or below this count. */
  min?: number;
  /** Maximum rows allowed; `append` no-ops at or above this count. */
  max?: number;
  className?: string;
  children: (helpers: FieldArrayHelpers<TFieldValues, TName>) => React.ReactNode;
};

export function FieldArray<
  TFieldValues extends FieldValues = FieldValues,
  TName extends FieldArrayPath<TFieldValues> = FieldArrayPath<TFieldValues>,
>({
  name,
  control,
  min,
  max,
  className,
  children,
}: FieldArrayProps<TFieldValues, TName>) {
  const form = useFormContext<TFieldValues>();
  const {
    fields,
    append: rhfAppend,
    remove: rhfRemove,
    move: rhfMove,
  } = useFieldArray({ control: control ?? form.control, name });

  const canAppend = max === undefined || fields.length < max;
  const canRemove = fields.length > (min ?? 0);

  const append = React.useCallback(
    (value: FieldArrayPathValue<TFieldValues, TName>) => {
      if (max !== undefined && fields.length >= max) return;
      rhfAppend(value);
    },
    [fields.length, max, rhfAppend],
  );

  const remove = React.useCallback(
    (index: number) => {
      if (fields.length <= (min ?? 0)) return;
      rhfRemove(index);
    },
    [fields.length, min, rhfRemove],
  );

  const move = React.useCallback(
    (from: number, to: number) => {
      const inRange = (i: number) =>
        Number.isInteger(i) && i >= 0 && i < fields.length;
      if (!inRange(from) || !inRange(to) || from === to) return;
      rhfMove(from, to);
    },
    [fields.length, rhfMove],
  );

  const helpers: FieldArrayHelpers<TFieldValues, TName> = {
    fields,
    append,
    remove,
    move,
    canAppend,
    canRemove,
  };

  // className is applied to a wrapper only when the consumer asks for one;
  // otherwise render the consumer's tree directly so layout stays theirs.
  if (className) {
    return <div className={cn(className)}>{children(helpers)}</div>;
  }
  return <>{children(helpers)}</>;
}
