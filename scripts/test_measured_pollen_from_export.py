import csv
import importlib.util
import io
import tempfile
import unittest
import unittest.mock
from pathlib import Path

_spec = importlib.util.spec_from_file_location("measured_pollen_from_export", Path(__file__).with_name("measured-pollen-from-export.py"))
seed = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(seed)

HEADER = ["Kuupäev", "Jaam", "Andmete tüüp", "Alternaria", "Kadakas", "Kask", "Kõrrelised", "Lepp", "Puju", "Sarapuu", "Malts",
          "Mina - Sümptom", "Mina - Sümptomid"]
SECRET = "nohu, köha\n\"öine\" ärkamine 47"


def export(*rows, header=HEADER):
    text = io.StringIO()
    writer = csv.writer(text, lineterminator="\n")
    writer.writerow(header)
    writer.writerows(rows)
    return "﻿" + text.getvalue()


def run(text):
    with tempfile.TemporaryDirectory() as folder:
        source, target = Path(folder, "export.csv"), Path(folder, "seed.csv")
        source.write_text(text, encoding="utf-8")
        code = seed.main(["script", str(source), str(target)])
        return code, (target.read_text(encoding="utf-8") if target.exists() else None)


class Seed(unittest.TestCase):
    def test_measured_rows_become_one_line_per_indicator_and_empty_cells_zero(self):
        code, out = run(export(["01.05.2026", "Tallinn", "Mõõdetud", "", "2", "120", "", "0.3", "", "", "", "Jah (3/5)", SECRET]))

        self.assertEqual(0, code)
        self.assertEqual(
            ["date,station,indicator,value", "2026-05-01,23,44,0", "2026-05-01,23,47,2", "2026-05-01,23,48,120",
             "2026-05-01,23,49,0", "2026-05-01,23,51,0.3", "2026-05-01,23,57,0", "2026-05-01,23,59,0", "2026-05-01,23,62,0"],
            out.splitlines()
        )

    def test_forecast_and_empty_rows_are_left_out(self):
        code, out = run(export(
            ["30.04.2026", "Tallinn", "", "", "", "", "", "", "", "", "", "Ei", ""],
            ["01.05.2026", "Tallinn", "Prognoositud", "", "", "40", "", "", "", "", "", "Ei", ""],
            ["02.05.2026", "Tartu", "Mõõdetud", "1", "1", "1", "1", "1", "1", "1", "1", "Ei", ""],
        ))

        self.assertEqual(0, code)
        self.assertEqual({"2026-05-02,25"}, {",".join(line.split(",")[:2]) for line in out.splitlines()[1:]})

    def test_the_peoples_columns_never_reach_the_seed_or_the_output(self):
        stdout = io.StringIO()
        with unittest.mock.patch("sys.stdout", stdout):
            code, out = run(export(["01.05.2026", "Tallinn", "Mõõdetud", "1", "", "", "", "", "", "", "", "Jah (3/5)", SECRET]))

        self.assertEqual(0, code)
        for text in (out, stdout.getvalue()):
            self.assertNotIn("nohu", text)
            self.assertNotIn("Jah", text)
            self.assertNotIn("Mina", text)
        self.assertEqual("date,station,indicator,value", out.splitlines()[0])
        self.assertTrue(all(len(line.split(",")) == 4 for line in out.splitlines()))

    def test_an_english_export_is_read_the_same_way(self):
        header = ["Date", "Station", "Data type", "Birch", "Alder", "Mina - Symptom"]
        code, out = run(export(["01.05.2026", "Pärnu", "Measured", "12", "", "Yes"], header=header))

        self.assertEqual(0, code)
        self.assertEqual(["2026-05-01,27,48,12", "2026-05-01,27,51,0"], out.splitlines()[1:])

    def test_a_file_that_is_not_an_export_is_not_written(self):
        code, out = run("a,b,c\n1,2,3\n")

        self.assertEqual(1, code)
        self.assertIsNone(out)

    def test_a_value_that_is_not_a_number_stops_without_a_seed(self):
        code, out = run(export(["01.05.2026", "Tallinn", "Mõõdetud", "=1+1", "", "", "", "", "", "", "", "Ei", ""]))

        self.assertEqual(1, code)
        self.assertIsNone(out)

    def test_an_unknown_station_stops_without_a_seed(self):
        code, out = run(export(["01.05.2026", "Narva", "Mõõdetud", "1", "", "", "", "", "", "", "", "Ei", ""]))

        self.assertEqual(1, code)
        self.assertIsNone(out)

    def test_an_export_without_measured_rows_is_not_written(self):
        code, out = run(export(["01.05.2026", "Tallinn", "Prognoositud", "1", "", "", "", "", "", "", "", "Ei", ""]))

        self.assertEqual(1, code)
        self.assertIsNone(out)


if __name__ == "__main__":
    unittest.main()
