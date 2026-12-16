#!/usr/bin/env python3
"""Offline unit checks for the hikvision-isapi fetcher normalizer.

Run: python test_hikvision_fetcher.py
No device / network needed -- pure functions only.
"""
import sys

sys.path.insert(0, ".")
from connector import hikvision_isapi_events, _digest_auth_header, _verify_method

DEVICE = {"device_id": "dev-1"}


def search_response():
    return {
        "AcsEvent": {
            "InfoList": [
                {"major": 5, "minor": 75, "time": "2026-11-16T08:59:12+05:00",
                 "employeeNoString": "1001", "currentVerifyMode": "face",
                 "serialNo": 5821, "attendanceStatus": "checkIn"},
                {"major": 5, "minor": 21, "time": "2026-11-16T09:00:00+05:00",
                 "employeeNoString": "1001", "currentVerifyMode": "invalid",
                 "serialNo": 5822},
                {"major": 5, "minor": 38, "time": "2026-11-16T09:01:00+05:00",
                 "employeeNoString": "1002", "currentVerifyMode": "card",
                 "serialNo": 5823},
            ]
        }
    }


def main() -> int:
    failures = 0

    def check(name, cond):
        nonlocal failures
        print(f"{'PASS' if cond else 'FAIL'}  {name}")
        if not cond:
            failures += 1

    events, cursor = hikvision_isapi_events(search_response(), DEVICE, cursor=0)
    check("two success punches forwarded", len(events) == 2)
    check("cursor advanced past all events", cursor == 5823)
    check("face punch mapped", events[0]["verificationMethod"] == "FACE")
    check("checkIn direction", events[0]["eventType"] == "CHECK_IN")
    check("external id from serialNo", events[0]["externalEventId"] == "hik-5821")
    check("card punch, UNKNOWN direction (no attendanceStatus)",
          events[1]["verificationMethod"] == "CARD" and events[1]["eventType"] == "UNKNOWN")

    # Second cycle with the saved cursor: nothing re-forwarded.
    events2, cursor2 = hikvision_isapi_events(search_response(), DEVICE, cursor=cursor)
    check("cursor prevents replays", events2 == [] and cursor2 == 5823)

    check("combo verify mode stays UNKNOWN", _verify_method("cardOrFaceOrFp") == "UNKNOWN")
    check("fp alias maps", _verify_method("fp") == "FINGERPRINT")

    header = _digest_auth_header("admin", "secret", "ISAPI", "abc123",
                                 "/ISAPI/AccessControl/AcsEvent?format=json", "POST", "auth")
    check("digest header shape", header.startswith('Digest username="admin"'))
    check("digest header has nonce/uri/qop",
          'nonce="abc123"' in header and "qop=auth" in header and "response=" in header)

    print(f"\n{failures} failure(s)")
    return 1 if failures else 0


if __name__ == "__main__":
    raise SystemExit(main())
