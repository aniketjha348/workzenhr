#!/usr/bin/env python3
"""Workzen HR biometric connector (Wave BF).

Runs on the office LAN next to the biometric terminals. It:
  - reads punch logs from configured devices through vendor-specific
    *fetchers* (only the generic push contract ships today; see README),
  - queues them in a local SQLite outbox so nothing is lost while the
    office internet is down,
  - POSTs batches to the Workzen cloud ingestion endpoint over HTTPS with
    the connector bearer token from config (never from the device),
  - sends heartbeats so the admin UI can show connectivity.

Standard library only (Python 3.10+). No fingerprint/face templates are
handled -- punch logs only.

Config (connector.json next to this script, or --config PATH):
  {
    "base_url": "https://hr.example.com",
    "connector_id": "<uuid from admin UI>",
    "token": "bzk_conn_...",
    "devices": [{"device_id": "<uuid>", "fetcher": "generic-push"}],
    "batch_size": 100,
    "poll_seconds": 60,
    "outbox_path": "outbox.sqlite3"
  }

The simulator (simulator.py) can drive this connector end-to-end against a
workzen backend without any hardware.
"""

from __future__ import annotations

import argparse
import hashlib
import json
import os
import random
import signal
import sqlite3
import sys
import time
import urllib.error
import urllib.request
from datetime import datetime, timedelta, timezone
from pathlib import Path


# --------------------------------------------------------------------------
# Outbox: durable local queue (SQLite WAL). Rows survive restarts.
# --------------------------------------------------------------------------

class Outbox:
    def __init__(self, path: Path) -> None:
        self.conn = sqlite3.connect(str(path), check_same_thread=False)
        self.conn.execute("PRAGMA journal_mode=WAL")
        self.conn.execute(
            """
            CREATE TABLE IF NOT EXISTS outbox (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                payload TEXT NOT NULL,
                attempts INTEGER NOT NULL DEFAULT 0,
                next_retry_at REAL NOT NULL DEFAULT 0,
                last_error TEXT
            )
            """
        )
        self.conn.commit()

    def enqueue(self, events: list[dict]) -> int:
        with self.conn:
            self.conn.executemany(
                "INSERT INTO outbox (payload) VALUES (?)",
                [(json.dumps(e),) for e in events],
            )
        return len(events)

    def peek_batch(self, limit: int) -> list[tuple[int, dict]]:
        now = time.time()
        rows = self.conn.execute(
            "SELECT id, payload FROM outbox WHERE next_retry_at <= ? ORDER BY id LIMIT ?",
            (now, limit),
        ).fetchall()
        return [(row_id, json.loads(payload)) for row_id, payload in rows]

    def ack(self, ids: list[int]) -> None:
        if not ids:
            return
        with self.conn:
            self.conn.executemany("DELETE FROM outbox WHERE id = ?", [(i,) for i in ids])

    def failure(self, ids: list[int], error: str) -> None:
        now = time.time()
        with self.conn:
            for row_id in ids:
                row = self.conn.execute(
                    "SELECT attempts FROM outbox WHERE id = ?", (row_id,)
                ).fetchone()
                if not row:
                    continue
                attempts = row[0] + 1
                delay = min(300.0, (2 ** min(attempts, 8)) * random.uniform(0.5, 1.5))
                self.conn.execute(
                    "UPDATE outbox SET attempts = ?, next_retry_at = ?, last_error = ? WHERE id = ?",
                    (attempts, now + delay, error[:500], row_id),
                )

    def size(self) -> int:
        row = self.conn.execute("SELECT COUNT(*) FROM outbox").fetchone()
        return int(row[0]) if row else 0


# --------------------------------------------------------------------------
# Device fetchers. Only "generic-push" is implemented today: it expects the
# device (or its bridge) to POST JSON punches into a local drop file, or a
# vendor SDK adapter to be plugged in here per model. Vendor-specific
# fetchers MUST be written from lab-captured payloads -- never invented.
# --------------------------------------------------------------------------

def fetch_generic_push(device_config: dict, since: datetime) -> list[dict]:
    """Read punches dropped by a bridge into a JSONL file (offline demo path).

    device_config: {"device_id": ..., "inbox_path": "punches.jsonl"}
    Each line: {"deviceEmployeeCode": ..., "occurredAt": iso8601,
                "eventType": "IN|OUT|UNKNOWN", "verificationMethod": ...,
                "externalEventId": optional}
    """
    inbox = device_config.get("inbox_path")
    if not inbox:
        return []
    path = Path(inbox)
    if not path.exists():
        return []
    events: list[dict] = []
    for line in path.read_text(encoding="utf-8").splitlines():
        line = line.strip()
        if not line:
            continue
        try:
            raw = json.loads(line)
        except json.JSONDecodeError:
            continue
        events.append(
            {
                "deviceId": device_config["device_id"],
                "deviceEmployeeCode": raw.get("deviceEmployeeCode", ""),
                "occurredAt": raw.get("occurredAt", ""),
                "eventType": raw.get("eventType", "UNKNOWN"),
                "verificationMethod": raw.get("verificationMethod", "UNKNOWN"),
                "externalEventId": raw.get("externalEventId"),
            }
        )
    # Consume the inbox: punches now live in the outbox until acknowledged.
    path.write_text("", encoding="utf-8")
    return events


# --------------------------------------------------------------------------
# Hikvision ISAPI fetcher (Wave BH).
#
# Polls the device's AcsEvent search endpoint:
#   POST /ISAPI/AccessControl/AcsEvent?format=json   (HTTP Digest auth)
#   {"AcsEventCond":{"searchID":...,"searchResultPosition":0,
#    "maxResults":200,"major":5,"minor":0,
#    "startTime":ISO,"endTime":ISO}}
# Response fields per official ISAPI docs: major/minor, time (ISO-8601),
# employeeNoString, currentVerifyMode, attendanceStatus, serialNo.
# Only major=5 success minors become punches; the rest are skipped here
# (the server applies the same rule if a raw event ever leaks through).
#
# device_config: {"device_id":..., "fetcher":"hikvision-isapi",
#   "ip":"192.168.1.64", "port":80, "username":"admin",
#   "password":"...", "window_hours":2 (optional),
#   "state_path":"hikvision-state.json" (optional)}
#
# Cursoring: a small JSON sidecar stores the last processed serialNo per
# device. On each cycle we search [now-window, now] and only forward
# events with serialNo > cursor (or all when no cursor exists yet). The
# window overlaps previous cycles on purpose -- server-side dedup makes
# the overlap harmless, and device clocks can drift a little.
# --------------------------------------------------------------------------

HIKVISION_SUCCESS_MINORS = {1, 22, 38, 75, 113}


def _digest_auth_header(username: str, password: str, realm: str, nonce: str,
                        uri: str, method: str, qop: str = "auth") -> str:
    """RFC 2617 MD5 Digest (no qop -> legacy form). Stdlib only."""
    ha1 = hashlib.md5(f"{username}:{realm}:{password}".encode()).hexdigest()
    ha2 = hashlib.md5(f"{method}:{uri}".encode()).hexdigest()
    if qop:
        cnonce = "workzenhr-connector"
        nc = "00000001"
        response = hashlib.md5(
            f"{ha1}:{nonce}:{nc}:{cnonce}:{qop}:{ha2}".encode()
        ).hexdigest()
        return (
            f'Digest username="{username}", realm="{realm}", nonce="{nonce}", '
            f'uri="{uri}", qop={qop}, nc={nc}, cnonce="{cnonce}", response="{response}"'
        )
    response = hashlib.md5(f"{ha1}:{nonce}:{ha2}".encode()).hexdigest()
    return (
        f'Digest username="{username}", realm="{realm}", nonce="{nonce}", '
        f'uri="{uri}", response="{response}"'
    )


def _parse_digest_challenge(header: str) -> dict:
    parts = {}
    for chunk in header.split(",", 1)[0].split("Digest", 1)[-1].split(","):
        chunk = chunk.strip()
        if "=" in chunk:
            key, _, value = chunk.partition("=")
            parts[key.strip()] = value.strip().strip('"')
    return parts


def _hikvision_post_json(url: str, body: dict, username: str, password: str,
                         timeout: float = 15.0) -> dict:
    """POST JSON to an ISAPI endpoint, answering Digest challenges."""
    data = json.dumps(body).encode("utf-8")
    headers = {"Content-Type": "application/json"}
    req = urllib.request.Request(url, data=data, headers=headers, method="POST")
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:  # noqa: S310 (operator-configured LAN device)
            text = resp.read().decode("utf-8")
            return json.loads(text) if text else {}
    except urllib.error.HTTPError as exc:
        if exc.code != 401:
            raise
        challenge = _parse_digest_challenge(exc.headers.get("WWW-Authenticate", ""))
        nonce = challenge.get("nonce", "")
        realm = challenge.get("realm", "")
        qop = challenge.get("qop", "")
        uri = urllib.request.urlparse(url).path + "?format=json"
        headers = {
            "Content-Type": "application/json",
            "Authorization": _digest_auth_header(
                username, password, realm, nonce, uri, "POST", qop),
        }
        req = urllib.request.Request(url, data=data, headers=headers, method="POST")
        with urllib.request.urlopen(req, timeout=timeout) as resp:  # noqa: S310
            text = resp.read().decode("utf-8")
            return json.loads(text) if text else {}


def _verify_method(current_verify_mode: str) -> str:
    return {
        "face": "FACE",
        "fingerPrint": "FINGERPRINT",
        "fp": "FINGERPRINT",
        "card": "CARD",
        "password": "PIN",
        "pin": "PIN",
        "pw": "PIN",
    }.get((current_verify_mode or "").strip(), "UNKNOWN")


def hikvision_isapi_events(raw_response: dict, device_config: dict, cursor: int) -> tuple[list[dict], int]:
    """Normalize one AcsEvent search response into canonical events.

    Pure function (no I/O) so it is unit-testable without a device.
    Returns (events, new_cursor).
    """
    info_list = (((raw_response or {}).get("AcsEvent") or {}).get("InfoList")) or []
    events: list[dict] = []
    new_cursor = cursor
    for item in info_list:
        if not isinstance(item, dict):
            continue
        serial_no = item.get("serialNo")
        try:
            serial_no = int(serial_no) if serial_no is not None else None
        except (TypeError, ValueError):
            serial_no = None
        if serial_no is not None:
            new_cursor = max(new_cursor, serial_no)
            if serial_no <= cursor and cursor > 0:
                continue  # already forwarded in an earlier cycle
        if item.get("major") != 5 or item.get("minor") not in HIKVISION_SUCCESS_MINORS:
            continue  # denied / door / stranger -- not a punch
        employee_code = item.get("employeeNoString") or item.get("employeeNo")
        occurred_at = item.get("time")
        if employee_code in (None, "") or not occurred_at:
            continue  # malformed -- server-side raw rules would reject anyway
        kind = {"checkIn": "CHECK_IN", "checkOut": "CHECK_OUT"}.get(
            item.get("attendanceStatus"), "UNKNOWN")
        events.append({
            "deviceId": device_config["device_id"],
            "deviceEmployeeCode": str(employee_code),
            # Device sends ISO-8601 with offset (official format); when the
            # firmware omits the offset the server still needs one -- we pass
            # the value through and let the server tenant-zone rule apply to
            # offset-less values via its parser fallback. To be safe, append
            # the connector-local offset when missing.
            "occurredAt": _ensure_offset(str(occurred_at)),
            "eventType": kind,
            "verificationMethod": _verify_method(item.get("currentVerifyMode") or ""),
            "externalEventId": f"hik-{serial_no}" if serial_no is not None else None,
        })
    return events, new_cursor


def _ensure_offset(value: str) -> str:
    text = value.strip().replace("Z", "+00:00")
    # Already has an offset like +05:00 / -04:00 at the end?
    tail = text[-6:] if len(text) >= 6 else ""
    if len(tail) == 6 and tail[0] in "+-" and tail[3] == ":":
        return text
    if "T" in text:
        local = datetime.now().astimezone()
        offset = local.strftime("%z")
        return f"{text}{offset[:3]}:{offset[3:]}" if offset else text
    return text


def fetch_hikvision_isapi(device_config: dict, since: datetime) -> list[dict]:
    ip = device_config.get("ip")
    if not ip:
        return []
    port = int(device_config.get("port", 80))
    username = device_config.get("username", "admin")
    password = device_config.get("password", "")
    window_hours = float(device_config.get("window_hours", 2))
    state_path = Path(device_config.get("state_path", "hikvision-state.json"))
    cursor = 0
    if state_path.exists():
        try:
            cursor = int(json.loads(state_path.read_text(encoding="utf-8")).get("cursor", 0))
        except Exception:
            cursor = 0
    end = datetime.now().astimezone()
    start = end - timedelta(hours=window_hours)
    body = {
        "AcsEventCond": {
            "searchID": f"workzen-{int(time.time())}",
            "searchResultPosition": 0,
            "maxResults": 200,
            "major": 5,
            "minor": 0,
            "startTime": start.isoformat(timespec="seconds"),
            "endTime": end.isoformat(timespec="seconds"),
        }
    }
    url = f"http://{ip}:{port}/ISAPI/AccessControl/AcsEvent?format=json"
    response = _hikvision_post_json(url, body, username, password)
    events, new_cursor = hikvision_isapi_events(response, device_config, cursor)
    if new_cursor != cursor:
        state_path.write_text(json.dumps({"cursor": new_cursor}), encoding="utf-8")
    return events


FETCHERS = {"generic-push": fetch_generic_push, "hikvision-isapi": fetch_hikvision_isapi}


# --------------------------------------------------------------------------
# Cloud client
# --------------------------------------------------------------------------

class CloudClient:
    def __init__(self, base_url: str, connector_id: str, token: str, timeout: float = 30.0) -> None:
        self.base_url = base_url.rstrip("/")
        self.connector_id = connector_id
        self.token = token
        self.timeout = timeout

    def _post(self, path: str, body: dict) -> dict:
        url = f"{self.base_url}/api/v1/device/connectors/{self.connector_id}{path}"
        req = urllib.request.Request(
            url,
            data=json.dumps(body).encode("utf-8"),
            headers={
                "Authorization": f"Bearer {self.token}",
                "Content-Type": "application/json",
            },
            method="POST",
        )
        try:
            with urllib.request.urlopen(req, timeout=self.timeout) as resp:  # noqa: S310 (configured base_url)
                payload = resp.read().decode("utf-8")
                return json.loads(payload) if payload else {}
        except urllib.error.HTTPError as exc:
            # 4xx (auth/validation) is not retryable blindly -- surface it.
            detail = exc.read().decode("utf-8", "replace")[:300]
            raise RuntimeError(f"HTTP {exc.code} on {path}: {detail}") from exc

    def ingest(self, events: list[dict]) -> dict:
        return self._post("/events", {"events": events})

    def heartbeat(self, device_ids: list[str], version: str) -> dict:
        return self._post("/heartbeat", {"connectorVersion": version, "deviceIds": device_ids})


# --------------------------------------------------------------------------
# Main loop
# --------------------------------------------------------------------------

VERSION = "1.0.0"


class Connector:
    def __init__(self, config: dict, base_dir: Path) -> None:
        self.config = config
        self.client = CloudClient(config["base_url"], config["connector_id"], config["token"])
        outbox_path = Path(config.get("outbox_path", "outbox.sqlite3"))
        if not outbox_path.is_absolute():
            outbox_path = base_dir / outbox_path
        self.outbox = Outbox(outbox_path)
        self.batch_size = int(config.get("batch_size", 100))
        self.stop_requested = False

    def request_stop(self, *_args) -> None:
        self.stop_requested = True

    def run_once(self) -> None:
        # 1) Pull new punches from devices into the durable outbox first.
        now = datetime.now(timezone.utc)
        for device in self.config.get("devices", []):
            fetcher = FETCHERS.get(device.get("fetcher", ""))
            if fetcher is None:
                print(f"[connector] unknown fetcher {device.get('fetcher')!r} for device {device.get('device_id')}", flush=True)
                continue
            try:
                events = fetcher(device, now)
            except Exception as exc:  # a broken device must not kill the loop
                print(f"[connector] fetch failed for {device.get('device_id')}: {exc}", flush=True)
                continue
            if events:
                self.outbox.enqueue(events)
                print(f"[connector] queued {len(events)} event(s) from device {device['device_id']}", flush=True)

        # 2) Flush the outbox in batches; failures back off per-row.
        while True:
            batch = self.outbox.peek_batch(self.batch_size)
            if not batch:
                break
            ids = [row_id for row_id, _ in batch]
            events = [event for _, event in batch]
            try:
                result = self.client.ingest(events)
            except Exception as exc:
                self.outbox.failure(ids, str(exc))
                print(f"[connector] ingest failed ({len(ids)} event(s) kept for retry): {exc}", flush=True)
                break
            data = result.get("data") or {}
            print(
                f"[connector] ingested received={data.get('received')} applied={data.get('applied')} "
                f"duplicates={data.get('duplicates')} unmapped={data.get('unmapped')} "
                f"failed={data.get('failed')} conflicts={data.get('conflicts')}",
                flush=True,
            )
            # The server dedupes replays, so ack the whole batch only on a
            # well-formed 2xx. Per-event FAILED rows are server-side records;
            # the outbox copy is still acked because the server kept the raw.
            self.outbox.ack(ids)

        # 3) Heartbeat (best effort; failures are expected offline).
        device_ids = [d["device_id"] for d in self.config.get("devices", []) if d.get("device_id")]
        try:
            self.client.heartbeat(device_ids, VERSION)
        except Exception as exc:
            print(f"[connector] heartbeat failed (will retry next cycle): {exc}", flush=True)

    def run(self, poll_seconds: float) -> None:
        signal.signal(signal.SIGINT, self.request_stop)
        try:
            signal.signal(signal.SIGTERM, self.request_stop)
        except (ValueError, AttributeError):
            pass  # not available on every platform/thread
        print(f"[connector] starting (outbox={self.outbox.size()} pending, poll={poll_seconds}s)", flush=True)
        while not self.stop_requested:
            try:
                self.run_once()
            except Exception as exc:  # never die silently in a service
                print(f"[connector] cycle error: {exc}", flush=True)
            self._sleep(poll_seconds)
        print("[connector] stopped cleanly", flush=True)

    def _sleep(self, seconds: float) -> None:
        end = time.time() + seconds
        while not self.stop_requested and time.time() < end:
            time.sleep(min(0.5, max(0.0, end - time.time())))


def load_config(path: Path) -> dict:
    config = json.loads(path.read_text(encoding="utf-8"))
    for key in ("base_url", "connector_id", "token"):
        if not config.get(key):
            raise SystemExit(f"config missing required key: {key}")
    return config


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Workzen HR biometric connector")
    parser.add_argument("--config", default="connector.json", help="Path to connector.json")
    parser.add_argument("--once", action="store_true", help="Run a single cycle and exit")
    parser.add_argument("--simulate", action="store_true", help="Inject synthetic punches from simulator.py logic")
    args = parser.parse_args(argv)

    config_path = Path(args.config)
    if not config_path.is_absolute():
        config_path = Path.cwd() / config_path
    config = load_config(config_path)
    connector = Connector(config, config_path.parent)

    if args.simulate:
        from simulator import synthetic_events  # local import: simulator ships beside this file

        events = synthetic_events(config)
        connector.outbox.enqueue(events)
        print(f"[connector] simulator queued {len(events)} synthetic event(s)", flush=True)

    if args.once:
        connector.run_once()
        return 0
    connector.run(float(config.get("poll_seconds", 60)))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
