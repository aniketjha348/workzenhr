import { afterEach, describe, expect, spyOn, test } from "bun:test";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import type { ReactNode } from "react";

import { api } from "@/shared/middleware/client-api.client";
import { CheckInCard } from "@/modules/employees/ui/ess/EssCheckInCard";
import type { AttendanceRecordDTO } from "@/modules/attendance/types";

type Restore = () => void;
const restores: Restore[] = [];
afterEach(() => {
  while (restores.length) restores.pop()!();
});

function makeWrapper() {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return function Wrapper({ children }: { children: ReactNode }) {
    return <QueryClientProvider client={qc}>{children}</QueryClientProvider>;
  };
}

function mockQueries() {
  const get = spyOn(api, "get").mockImplementation((async (url: string) => {
    if (url.startsWith("/api/v1/tenant/attendance/my-schedule")) {
      return { timezone: "Asia/Kolkata", today: "2026-12-17", days: [] };
    }
    return {};
  }) as never);
  const post = spyOn(api, "post").mockImplementation((async () => ({})) as never);
  restores.push(() => {
    get.mockRestore();
    post.mockRestore();
  });
  return post;
}

function setGeolocation(value: unknown) {
  const original = Object.getOwnPropertyDescriptor(navigator, "geolocation");
  Object.defineProperty(navigator, "geolocation", { value, configurable: true });
  restores.push(() => {
    if (original) Object.defineProperty(navigator, "geolocation", original);
    else Object.defineProperty(navigator, "geolocation", { value: undefined, configurable: true });
  });
}

describe("CheckInCard — geolocation on punch", () => {
  test("check-in sends the captured coordinates with the punch", async () => {
    const post = mockQueries();
    setGeolocation({
      getCurrentPosition: (success: PositionCallback) =>
        success({
          coords: { latitude: 18.5204, longitude: 73.8567, accuracy: 12 },
        } as GeolocationPosition),
    });
    render(<CheckInCard record={null} />, { wrapper: makeWrapper() });

    fireEvent.click(await screen.findByRole("button", { name: /Check in/ }));

    await waitFor(() => expect(post).toHaveBeenCalled());
    expect(post).toHaveBeenCalledWith("/api/v1/tenant/attendance/check-in", {
      latitude: 18.5204,
      longitude: 73.8567,
      accuracyMeters: 12,
    });
  });

  test("denied location still records the punch and explains why", async () => {
    const post = mockQueries();
    setGeolocation({
      getCurrentPosition: (_success: PositionCallback, error?: PositionErrorCallback) =>
        error?.({ code: 1 } as GeolocationPositionError),
    });
    render(<CheckInCard record={null} />, { wrapper: makeWrapper() });

    fireEvent.click(await screen.findByRole("button", { name: /Check in/ }));

    expect(await screen.findByText(/Location permission is off/)).not.toBeNull();
    await waitFor(() =>
      expect(post).toHaveBeenCalledWith("/api/v1/tenant/attendance/check-in", {}),
    );
  });

  test("a biometric record with location shows the map link and source", async () => {
    mockQueries();
    setGeolocation(undefined);
    const record: AttendanceRecordDTO = {
      id: "r1",
      employeeId: "e1",
      employeeName: "Ada Lovelace",
      employeeCode: "E001",
      date: "2026-12-17",
      checkIn: "2026-12-17T09:00:00",
      checkOut: null,
      workedMinutes: null,
      status: "PRESENT",
      lateMinutes: 0,
      overtimeMinutes: 0,
      correctionStatus: null,
      source: "BIOMETRIC",
      checkInLatitude: 18.5204,
      checkInLongitude: 73.8567,
      checkInAccuracyMeters: 12,
    };
    render(<CheckInCard record={record} />, { wrapper: makeWrapper() });

    expect(await screen.findByText("Punch source: Biometric")).not.toBeNull();
    expect(screen.getByText(/Check-in location/).textContent).toContain("±12 m");
    const map = screen.getByRole("link", { name: "View map" });
    expect(map.getAttribute("href")).toBe(
      "https://www.openstreetmap.org/?mlat=18.5204&mlon=73.8567#map=16/18.5204/73.8567",
    );
    expect(map.getAttribute("rel")).toContain("noopener");
  });
});
