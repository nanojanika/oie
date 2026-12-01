#!/usr/bin/env python3
"""Writes the measured pollen of an Õie CSV export as a pollen-only seed file.

Usage: python3 -I scripts/measured-pollen-from-export.py EXPORT.csv SEED.csv

Only the date, station, data type and pollen columns of the export are looked at, and only rows whose
data type is measured (Mõõdetud / Measured) are kept. The people's columns are never written or printed.
The seed has the lines "date,station,indicator,value" (ISO date, Ohuseire station and indicator ids);
an empty pollen cell of a measured day is written as 0, as Ohuseire sends it.
"""
import csv
import re
import sys

SEED_HEADER = "date,station,indicator,value"

DATE_HEADERS = {"Kuupäev", "Date"}
STATION_HEADERS = {"Jaam", "Station"}
TYPE_HEADERS = {"Andmete tüüp", "Data type"}
MEASURED = {"Mõõdetud", "Measured"}

INDICATORS = {
    "Alternaria": 44,
    "Kadakas": 47, "Juniper": 47,
    "Kask": 48, "Birch": 48,
    "Kõrrelised": 49, "Grasses": 49,
    "Lepp": 51, "Alder": 51,
    "Puju": 57, "Mugwort": 57,
    "Sarapuu": 59, "Hazel": 59,
    "Malts": 62, "Goosefoot": 62,
}

STATIONS = {"Tallinn": 23, "Tartu": 25, "Pärnu": 27, "Jõhvi": 29, "Kuressaare": 31}

DISPLAY_DATE = re.compile(r"^(\d{2})\.(\d{2})\.(\d{4})$")
VALUE = re.compile(r"^\d+(\.\d+)?$")


class ExportError(Exception):
    pass


def pollen_columns(header):
    if len(header) < 4 or header[0] not in DATE_HEADERS or header[1] not in STATION_HEADERS or header[2] not in TYPE_HEADERS:
        raise ExportError("the first columns are not date, station and data type: not an Õie CSV export")
    columns = []
    for index in range(3, len(header)):
        indicator = INDICATORS.get(header[index])
        if indicator is None:
            break
        columns.append((index, indicator))
    if not columns:
        raise ExportError("the export has no pollen columns")
    return columns


def seed_rows(rows):
    header = next(rows, None)
    if header is None:
        raise ExportError("the export is empty")
    columns = pollen_columns(header)
    seed = {}
    for line, row in enumerate(rows, start=2):
        if len(row) < 3 or row[2] not in MEASURED:
            continue
        date = DISPLAY_DATE.match(row[0])
        station = STATIONS.get(row[1])
        if date is None or station is None or len(row) <= columns[-1][0]:
            raise ExportError(f"line {line}: the date, station or pollen columns are not as the app writes them")
        iso = f"{date.group(3)}-{date.group(2)}-{date.group(1)}"
        for index, indicator in columns:
            value = row[index].strip() or "0"
            if not VALUE.match(value):
                raise ExportError(f"line {line}: a pollen cell is not a number")
            seed[(iso, station, indicator)] = value
    return [(iso, station, indicator, value) for (iso, station, indicator), value in sorted(seed.items())]


def read_export(path):
    with open(path, encoding="utf-8-sig", newline="") as export:
        return seed_rows(csv.reader(export))


def write_seed(path, rows):
    with open(path, "w", encoding="utf-8", newline="") as seed:
        seed.write(SEED_HEADER + "\n")
        for iso, station, indicator, value in rows:
            seed.write(f"{iso},{station},{indicator},{value}\n")


def main(argv):
    if len(argv) != 3:
        print(__doc__.strip().splitlines()[2], file=sys.stderr)
        return 2
    try:
        rows = read_export(argv[1])
    except (ExportError, UnicodeDecodeError, csv.Error) as error:
        print(f"Not written: {error}", file=sys.stderr)
        return 1
    if not rows:
        print("Not written: the export has no measured pollen rows", file=sys.stderr)
        return 1
    write_seed(argv[2], rows)
    days = sorted({(iso, station) for iso, station, _, _ in rows})
    with_values = {(iso, station) for iso, station, _, value in rows if float(value) > 0}
    stations = sorted({station for _, station in days})
    print(f"{len(rows)} values, {len(days)} station days ({len(with_values)} with pollen), "
          f"{days[0][0]}..{days[-1][0]}, stations {stations}")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
