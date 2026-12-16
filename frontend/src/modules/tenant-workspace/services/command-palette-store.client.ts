// Shared open-state for the command palette (trigger button in the
// tenant topbar + the palette body). Kept in its own dependency-free
// module so the trigger/wrapper never pull cmdk into the tenant shell
// bundle — the palette body lazy-loads this store's consumers.
import { create } from "zustand";

export const useCommandPaletteStore = create<{
  open: boolean;
  setOpen: (open: boolean) => void;
  toggle: () => void;
}>((set) => ({
  open: false,
  setOpen: (open) => set({ open }),
  toggle: () => set((s) => ({ open: !s.open })),
}));
