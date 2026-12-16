"use client";

import { createContext, useContext } from "react";

/**
 * True when a card/widget renders inside an enclosing grid placement frame
 * (WidgetPlacement) that already owns the outer border, radius, and surface.
 */
export const EmbeddedSurfaceContext = createContext(false);

export function useEmbeddedSurface(): boolean {
  return useContext(EmbeddedSurfaceContext);
}
