// WorkZen HR — browser geolocation helper for self attendance punches.
//
// Never blocks a punch: callers get a discriminated result and record
// location-less punches when permission is denied, the device has no GPS or
// the lookup times out. Coordinates are validated server-side too.

export interface PunchGeoPayload {
  latitude: number;
  longitude: number;
  accuracyMeters: number | null;
}

export type PunchGeoResult =
  | { status: "ok"; location: PunchGeoPayload }
  | { status: "unsupported" | "denied" | "unavailable" | "timeout" };

type GeolocationLike = Pick<Geolocation, "getCurrentPosition">;

function mapError(code: number): Exclude<PunchGeoResult["status"], "ok"> {
  if (code === 1) return "denied";
  if (code === 3) return "timeout";
  return "unavailable";
}

/** Default browser geolocation lookup with a hard timeout guard. */
export function requestPunchLocation(
  geolocation: GeolocationLike | null | undefined = typeof navigator !== "undefined"
    ? navigator.geolocation
    : null,
  timeoutMs = 8000,
): Promise<PunchGeoResult> {
  if (!geolocation || typeof geolocation.getCurrentPosition !== "function") {
    return Promise.resolve({ status: "unsupported" });
  }
  return new Promise((resolve) => {
    let settled = false;
    const finish = (result: PunchGeoResult) => {
      if (settled) return;
      settled = true;
      clearTimeout(guard);
      resolve(result);
    };
    // Some embedded browsers ignore the timeout option; guard anyway.
    const guard = setTimeout(() => finish({ status: "timeout" }), timeoutMs + 250);
    try {
      geolocation.getCurrentPosition(
        (position) => {
          const accuracy = position.coords.accuracy;
          finish({
            status: "ok",
            location: {
              latitude: position.coords.latitude,
              longitude: position.coords.longitude,
              accuracyMeters: Number.isFinite(accuracy) ? accuracy : null,
            },
          });
        },
        (error) => finish({ status: mapError(error?.code ?? 2) }),
        { enableHighAccuracy: false, timeout: timeoutMs, maximumAge: 60_000 },
      );
    } catch {
      finish({ status: "unavailable" });
    }
  });
}

/** Human-readable reason shown when a punch was recorded without GPS. */
export function punchLocationNotice(status: Exclude<PunchGeoResult["status"], "ok">): string {
  switch (status) {
    case "denied":
      return "Location permission is off — punch recorded without GPS.";
    case "unsupported":
      return "This device can't share location — punch recorded without GPS.";
    case "timeout":
      return "Location lookup timed out — punch recorded without GPS.";
    default:
      return "Couldn't get your location — punch recorded without GPS.";
  }
}

/** OpenStreetMap link for a recorded punch location. */
export function punchMapLink(latitude: number, longitude: number): string {
  return `https://www.openstreetmap.org/?mlat=${latitude}&mlon=${longitude}#map=16/${latitude}/${longitude}`;
}
