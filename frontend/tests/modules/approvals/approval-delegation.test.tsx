import { afterEach, describe, expect, spyOn, test } from "bun:test";
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import type { ReactNode } from "react";
import { toast } from "sonner";

import { api } from "@/shared/middleware/client-api.client";
import { ApprovalDelegationPanel } from "@/modules/approvals/ui/ApprovalDelegationPanel";
import type { ApprovalDelegationRow } from "@/modules/approvals/types";

// Fix round 1 regression — a failed revoke must not look successful:
// the error propagates out of ConfirmDialog's onConfirm, so the hook's
// error toast shows and the dialog stays open for a retry.

type Restore = () => void;
const restores: Restore[] = [];
afterEach(() => {
  while (restores.length) restores.pop()!();
});

function makeWrapper() {
  const qc = new QueryClient({
    defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
  });
  return function Wrapper({ children }: { children: ReactNode }) {
    return <QueryClientProvider client={qc}>{children}</QueryClientProvider>;
  };
}

const ROW: ApprovalDelegationRow = {
  id: "d1",
  delegatorUserId: "me",
  delegatorEmail: "me@example.com",
  delegateUserId: "u2",
  delegateEmail: "delegate@example.com",
  module: null,
  moduleLabel: "All approvals",
  note: null,
  startsAt: "2026-12-01T00:00:00",
  endsAt: "2026-12-31T23:59:59",
  active: true,
  revokedAt: null,
};

function mockDelegationsGet() {
  const spy = spyOn(api, "get").mockImplementation((async (url: string) => {
    if (url.includes("/tenant/approvals/delegations")) return { outgoing: [ROW], incoming: [] };
    throw new Error(`unexpected GET ${url}`);
  }) as never);
  restores.push(() => spy.mockRestore());
}

async function openRevokeConfirm() {
  render(<ApprovalDelegationPanel />, { wrapper: makeWrapper() });
  fireEvent.click(await screen.findByRole("button", { name: "Revoke" }));
  const dialog = await screen.findByRole("alertdialog");
  expect(within(dialog).queryByText("Revoke this delegation?") === null).toBe(false);
  return dialog;
}

describe("ApprovalDelegationPanel revoke", () => {
  test("failed revoke: error toast shows, success toast does not, dialog stays open", async () => {
    const consoleSpy = spyOn(console, "error").mockImplementation(() => {});
    restores.push(() => consoleSpy.mockRestore());
    mockDelegationsGet();
    const del = spyOn(api, "del").mockImplementation((async () => {
      throw new Error("Network down");
    }) as never);
    restores.push(() => del.mockRestore());
    const errorToast = spyOn(toast, "error").mockImplementation((() => "") as never);
    const successToast = spyOn(toast, "success").mockImplementation((() => "") as never);
    restores.push(
      () => errorToast.mockRestore(),
      () => successToast.mockRestore(),
    );

    const dialog = await openRevokeConfirm();
    fireEvent.click(within(dialog).getByRole("button", { name: "Revoke" }));

    await waitFor(() => expect(errorToast).toHaveBeenCalledWith("Network down"));
    expect(successToast).not.toHaveBeenCalled();
    expect(screen.queryByRole("alertdialog") === null).toBe(false);
    expect(screen.queryByText("Revoke this delegation?") === null).toBe(false);
  });

  test("successful revoke: success toast shows and dialog closes", async () => {
    mockDelegationsGet();
    const del = spyOn(api, "del").mockImplementation((async () => ({
      id: "d1",
      revoked: true,
    })) as never);
    restores.push(() => del.mockRestore());
    const errorToast = spyOn(toast, "error").mockImplementation((() => "") as never);
    const successToast = spyOn(toast, "success").mockImplementation((() => "") as never);
    restores.push(
      () => errorToast.mockRestore(),
      () => successToast.mockRestore(),
    );

    const dialog = await openRevokeConfirm();
    fireEvent.click(within(dialog).getByRole("button", { name: "Revoke" }));

    await waitFor(() => expect(successToast).toHaveBeenCalledWith("Delegation revoked."));
    expect(errorToast).not.toHaveBeenCalled();
    await waitFor(() => expect(screen.queryByRole("alertdialog") === null).toBe(true));
  });
});
