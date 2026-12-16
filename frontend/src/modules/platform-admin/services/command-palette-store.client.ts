// Shared open-state for the platform admin command palette (trigger button
// in the platform topbar + lazy-loaded palette body).
import { create } from "zustand";

export const usePlatformCommandPaletteStore = create<{
  open: boolean;
  setOpen: (open: boolean) => void;
  toggle: () => void;
}>((set) => ({
  open: false,
  setOpen: (open) => set({ open }),
  toggle: () => set((s) => ({ open: !s.open })),
}));
