#!/usr/bin/env python3
"""Synthetic punch generator for testing the Workzen connector end-to-end
WITHOUT any hardware (Wave BF).

Generates check-in/check-out punches for the configured devices with ISO-8601
offset timestamps so the tenant timezone conversion is exercised. Re-running
with the same seed produces the same externalEventIds, which the server must
report as DUPLICATEs (idempotency proof).

Usage:
    python simulator.py --config connector.json [--employees EMP001,EMP002]
                        [--days 1] [--seed 42]

Then run:  python connector.py --config connector.json --once
"""

from __future__ import annotations

import argparse
import json
from datetime import datetime, timedelta, timezone
from pathlib import Path


def synthetic_events(config: dict, employees: list[str] | None = None,
                     days: int = 1, seed: int = 42) -> list[dict]:
    devices = config.get("devices", [])
    if not devices:
        raise SystemExit("config has no devices[] -- add the registered device id first")
    codes = employees or [d.get("simulator_employee_code", "EMP001") for d in devices]
    now = datetime.now(timezone.utc)
    events: list[dict] = []
    for device in devices:
        device_id = device["device_id"]
        for code in codes:
            for day_offset in range(days):
                day = (now - timedelta(days=day_offset)).date()
                for kind, hour, minute in (("IN", 9, 15), ("OUT", 18, 45)):
                    occurred = datetime(day.year, day.month, day.day, hour, minute, tzinfo=timezone.utc)
                    events.append(
                        {
                            "deviceId": device_id,
                            "deviceEmployeeCode": code,
                            "occurredAt": occurred.strftime("%Y-%m-%dT%H:%M:%S+00:00"),
                            "eventType": kind,
                            "verificationMethod": "FINGERPRINT",
                            "externalEventId": f"sim-{seed}-{device_id}-{code}-{day.isoformat()}-{kind}",
                        }
                    )
    return events


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Workzen biometric simulator (no hardware)")
    parser.add_argument("--config", default="connector.json")
    parser.add_argument("--employees", default="", help="Comma-separated device employee codes")
    parser.add_argument("--days", type=int, default=1)
    parser.add_argument("--seed", type=int, default=42)
    parser.add_argument("--out", default="", help="Write JSONL here instead of stdout")
    args = parser.parse_args(argv)

    config = json.loads(Path(args.config).read_text(encoding="utf-8"))
    employees = [c.strip() for c in args.employees.split(",") if c.strip()] or None
    events = synthetic_events(config, employees, args.days, args.seed)
    lines = "\n".join(json.dumps(e) for e in events)
    if args.out:
        Path(args.out).write_text(lines + "\n", encoding="utf-8")
        print(f"wrote {len(events)} synthetic event(s) to {args.out}")
    else:
        print(lines)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
