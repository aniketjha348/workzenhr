import { describe, expect, test } from "bun:test";

import {
  punchLocationNotice,
  punchMapLink,
  requestPunchLocation,
} from "@/shared/utils/geolocation";

type Geo = Pick<Geolocation, "getCurrentPosition">;

describe("requestPunchLocation", () => {
  test("returns coordinates and accuracy on success", async () => {
    const geo: Geo = {
      getCurrentPosition: (success) =>
        success({
          coords: { latitude: 18.5204, longitude: 73.8567, accuracy: 12 },
        } as GeolocationPosition),
    };
    const result = await requestPunchLocation(geo);
    expect(result).toEqual({
      status: "ok",
      location: { latitude: 18.5204, longitude: 73.8567, accuracyMeters: 12 },
    });
  });

  test("non-finite accuracy becomes null instead of NaN", async () => {
    const geo: Geo = {
      getCurrentPosition: (success) =>
        success({
          coords: { latitude: 1, longitude: 2, accuracy: Number.NaN },
        } as GeolocationPosition),
    };
    expect(await requestPunchLocation(geo)).toEqual({
      status: "ok",
      location: { latitude: 1, longitude: 2, accuracyMeters: null },
    });
  });

  test("maps permission, position and timeout errors", async () => {
    const failing = (code: number): Geo => ({
      getCurrentPosition: (_success, error) =>
        error?.({ code } as GeolocationPositionError),
    });
    expect(await requestPunchLocation(failing(1))).toEqual({ status: "denied" });
    expect(await requestPunchLocation(failing(2))).toEqual({ status: "unavailable" });
    expect(await requestPunchLocation(failing(3))).toEqual({ status: "timeout" });
  });

  test("reports unsupported when geolocation is absent", async () => {
    expect(await requestPunchLocation(null)).toEqual({ status: "unsupported" });
    expect(await requestPunchLocation({} as Geo)).toEqual({ status: "unsupported" });
  });

  test("a synchronous throw is treated as unavailable", async () => {
    const geo: Geo = {
      getCurrentPosition: () => {
        throw new Error("blocked");
      },
    };
    expect(await requestPunchLocation(geo)).toEqual({ status: "unavailable" });
  });

  test("guards against a browser that never calls back", async () => {
    const geo: Geo = { getCurrentPosition: () => {} };
    expect(await requestPunchLocation(geo, 0)).toEqual({ status: "timeout" });
  });
});

describe("punch location copy + links", () => {
  test("notice copy names the reason without blocking the punch", () => {
    expect(punchLocationNotice("denied")).toContain("permission is off");
    expect(punchLocationNotice("denied")).toContain("without GPS");
    expect(punchLocationNotice("unsupported")).toContain("can't share location");
    expect(punchLocationNotice("timeout")).toContain("timed out");
    expect(punchLocationNotice("unavailable")).toContain("Couldn't get your location");
  });

  test("map link points at the recorded coordinates", () => {
    expect(punchMapLink(18.52, 73.85)).toBe(
      "https://www.openstreetmap.org/?mlat=18.52&mlon=73.85#map=16/18.52/73.85",
    );
  });
});
