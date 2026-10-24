#!/usr/bin/env python3

import json
import re
import sys
import time
import urllib.request
from datetime import date, datetime, timedelta
from pathlib import Path
from zoneinfo import ZoneInfo

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "shared/src/commonMain/kotlin/ee/nano"
API = "https://www.ohuseire.ee/api/monitoring/et"


def kotlin_const(path: Path, pattern: str) -> str:
    match = re.search(pattern, path.read_text(encoding="utf-8"))
    if not match:
        sys.exit(f"cannot find {pattern!r} in {path.relative_to(ROOT)}")
    return match.group(1)


REPO = SRC / "data/remote/PollenRepository.kt"
LIVE_WINDOW_DAYS = int(kotlin_const(REPO, r"LIVE_WINDOW_DAYS\s*=\s*(\d+)"))
INDICATORS = kotlin_const(REPO, r'MEASURED_INDICATORS\s*=\s*"([\d,]+)"')
STATIONS = {
    int(station_id): name
    for name, station_id in re.findall(
        r"^\s*([A-Z]+)\((\d+),", (SRC / "domain/enum/PollenStation.kt").read_text(encoding="utf-8"), re.M
    )
}


def fetch(start: date, end: date, station: int) -> list:
    query = (
        f"indicators={INDICATORS}&range={start:%d.%m.%Y},{end:%d.%m.%Y}"
        f"&resolution=*&stations={station}&type=POLLEN"
    )
    for attempt in range(3):
        try:
            with urllib.request.urlopen(f"{API}?{query}", timeout=30) as response:
                return json.load(response)
        except Exception as error:  # noqa: BLE001 - any failure is retried, then reported
            if attempt == 2:
                raise RuntimeError(f"GET {API}?{query} failed: {error}") from error
            time.sleep(5)
    return []


def day(row: dict) -> str:
    return row["measured"][:10]


def check_station(station: int, name: str, today: date) -> tuple[list, list]:
    failures, warnings = [], []
    live_start = today - timedelta(days=LIVE_WINDOW_DAYS - 1)

    live = fetch(live_start, today, station)
    if any(row.get("id") is None for row in live):
        failures.append(
            f"range from today-{LIVE_WINDOW_DAYS - 1} ({live_start}) came back in archive form (null ids): "
            "Ohuseire moved the live boundary closer to today, so the app now trusts padded zeros. "
            "Lower LIVE_WINDOW_DAYS in PollenRepository.kt."
        )

    margin = fetch(live_start - timedelta(days=1), today, station)
    if any(row.get("id") is None for row in margin):
        failures.append(
            f"range from today-{LIVE_WINDOW_DAYS} came back in archive form: the boundary moved by a day and "
            "PollenRepository's one-day clock-skew margin is gone. Lower LIVE_WINDOW_DAYS."
        )

    archive_start = live_start - timedelta(days=2)
    archive = fetch(archive_start, today, station)
    if not archive or any(row.get("id") is not None for row in archive):
        warnings.append(
            f"range from today-{LIVE_WINDOW_DAYS + 1} is no longer in the archive form "
            f"({len(archive)} rows, {sum(row.get('id') is not None for row in archive)} with ids): "
            "the boundary moved back or the archive form changed; re-verify LIVE_WINDOW_DAYS."
        )
        return failures, warnings

    live_values = {(day(row), row["indicator"]): row["value"] for row in margin}
    for row in archive:
        key = (day(row), row["indicator"])
        if key in live_values and live_values[key] != row["value"]:
            failures.append(
                f"archive and live disagree on {key[0]} indicator {key[1]}: "
                f"archive {row['value']!r}, live {live_values[key]!r}"
            )
            break

    margin_start = str(live_start - timedelta(days=1))
    last_live_day = max((day(row) for row in margin), default="")
    padding = {
        row["value"] for row in archive
        if day(row) >= margin_start and day(row) > last_live_day and day(row) <= str(today)
    }
    unexpected = padding - {"0", ""}
    if unexpected:
        failures.append(
            f"archive padding after {last_live_day} is {sorted(unexpected)!r}, not \"0\": "
            "PollenRepository.dropArchivePadding would keep it as measured data."
        )
    if not padding and (last_live_day or margin_start) < str(today - timedelta(days=1)):
        warnings.append(f"archive did not pad the days after {last_live_day}; the padding behaviour changed.")

    print(
        f"  {name:<10} live window: {len(live)} rows, last live day {last_live_day or 'none'}; "
        f"archive: {len(archive)} rows, padding {sorted(padding) or 'none'}"
    )
    return failures, warnings


def main() -> int:
    today = datetime.now(ZoneInfo("Europe/Tallinn")).date()
    print(f"Ohuseire response forms on {today} (LIVE_WINDOW_DAYS={LIVE_WINDOW_DAYS}, indicators {INDICATORS})")
    all_failures, all_warnings = [], []
    for station, name in sorted(STATIONS.items()):
        try:
            failures, warnings = check_station(station, name, today)
        except RuntimeError as error:
            failures, warnings = [str(error)], []
        all_failures += [f"{name}: {message}" for message in failures]
        all_warnings += [f"{name}: {message}" for message in warnings]
    for message in all_warnings:
        print(f"WARNING {message}")
    for message in all_failures:
        print(f"FAIL {message}")
    print("OK" if not all_failures else f"{len(all_failures)} failure(s)")
    return 1 if all_failures else 0


if __name__ == "__main__":
    sys.exit(main())
