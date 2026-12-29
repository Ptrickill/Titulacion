"""Tests of icd10_deis_to_sql.py with a small synthetic workbook shaped like the DEIS list (MEJ-23).

Run from the repository root: python -m unittest discover -s tools/catalogs
"""

import io
import os
import tempfile
import unittest
import zipfile

import icd10_deis_to_sql as tool

SHEETS = (
    ("Códigos (asterisco)", [("G032", "Meningitis en enfermedades bacterianas clasificadas en otra parte")]),
    ("Códigos, más (cruz o daga)", [
        ("M545", "Lumbago no especificado"),
        ("G20X", "Enfermedad de Parkinson"),
        ("U820", "Resistencia a la penicilina"),
        ("M797", "Fibromialgia"),
        ("G214", "Parkinsonismo vascular"),
        ("R296", "Tendencia a caer, no clasificada en otra parte"),
        ("S460", "Traumatismo del músculo(s) y tendón(es) del manguito rotatorio del hombro"),
        ("K291", "Otras gastritis agudas  de l'ejemplo"),
    ]),
    ("Códigos (causa externa)", [("W010", "Caída en el mismo nivel por deslizamiento, Vivienda")]),
)


def workbook(sheets=SHEETS):
    """An .xlsx in memory: a title row, a header row, an empty row and the codes of each sheet."""
    strings = []

    def index(text):
        strings.append(text)
        return len(strings) - 1

    buffer = io.BytesIO()
    with zipfile.ZipFile(buffer, "w") as z:
        sheet_entries = []
        rels = []
        for number, (name, rows) in enumerate(sheets, start=1):
            sheet_entries.append(f'<sheet name="{name}" sheetId="{number}" r:id="rId{number}"/>')
            rels.append(f'<Relationship Id="rId{number}" Type="worksheet" Target="worksheets/sheet{number}.xml"/>')
            xml_rows = [f'<row r="1"><c r="B1" t="s"><v>{index("Lista tabular CIE-10: " + name)}</v></c></row>',
                        f'<row r="2"><c r="A2" t="s"><v>{index("Código")}</v></c>'
                        f'<c r="B2" t="s"><v>{index("Descripción")}</v></c></row>',
                        '<row r="3"><c r="A3" t="s"><v>' + str(index("")) + '</v></c></row>']
            for line, (code, description) in enumerate(rows, start=4):
                xml_rows.append(f'<row r="{line}"><c r="A{line}" t="s"><v>{index(code)}</v></c>'
                                f'<c r="B{line}" t="s"><v>{index(description)}</v></c></row>')
            z.writestr(f"xl/worksheets/sheet{number}.xml",
                       f'<worksheet xmlns="{tool.MAIN[1:-1]}"><sheetData>{"".join(xml_rows)}</sheetData></worksheet>')
        z.writestr("xl/workbook.xml",
                   f'<workbook xmlns="{tool.MAIN[1:-1]}" xmlns:r="{tool.DOC_RELS[1:-1]}">'
                   f'<sheets>{"".join(sheet_entries)}</sheets></workbook>')
        z.writestr("xl/_rels/workbook.xml.rels",
                   f'<Relationships xmlns="{tool.RELS[1:-1]}">{"".join(rels)}</Relationships>')
        shared = "".join(f"<si><t>{s.replace('&', '&amp;')}</t></si>" for s in strings)
        z.writestr("xl/sharedStrings.xml", f'<sst xmlns="{tool.MAIN[1:-1]}">{shared}</sst>')
    return buffer.getvalue()


class ToolTests(unittest.TestCase):

    def setUp(self):
        handle, self.path = tempfile.mkstemp(suffix=".xlsx")
        with os.fdopen(handle, "wb") as out:
            out.write(workbook())

    def tearDown(self):
        os.remove(self.path)

    def test_codes_keep_the_notation_of_the_catalog(self):
        self.assertEqual(tool.catalog_code("M545"), "M54.5")
        self.assertEqual(tool.catalog_code("G20X"), "G20")
        with self.assertRaises(ValueError):
            tool.Entry("M54.5", "Lumbago no especificado", "PRINCIPAL")

    def test_reads_every_sheet_with_its_kind_parent_and_selectability(self):
        entries = {e.code: e for e in tool.read_workbook(self.path)}

        self.assertEqual(len(entries), 10)
        self.assertEqual((entries["M54.5"].kind, entries["M54.5"].parent_code, entries["M54.5"].selectable),
                         ("PRINCIPAL", "M54", True))
        self.assertEqual((entries["G20"].parent_code, entries["G20"].selectable), (None, True))
        self.assertFalse(entries["U82.0"].selectable)
        self.assertEqual((entries["G03.2"].kind, entries["G03.2"].selectable), ("COMPLEMENTARY", False))
        self.assertEqual((entries["W01.0"].kind, entries["W01.0"].selectable), ("EXTERNAL_CAUSE", False))
        # Verbatim, only the repeated spaces are collapsed
        self.assertEqual(entries["K29.1"].description, "Otras gastritis agudas de l'ejemplo")

    def test_the_migration_upserts_every_code_and_marks_the_frequent_ones(self):
        sql = tool.migration(tool.read_workbook(self.path), "abc123", "lista.xlsx")

        self.assertIn("SHA-256 of the workbook: abc123", sql)
        self.assertIn("('M54.5', 'Lumbago no especificado', 'M54', 'PRINCIPAL', true)", sql)
        self.assertIn("('G20', 'Enfermedad de Parkinson', NULL, 'PRINCIPAL', true)", sql)
        self.assertIn("'Otras gastritis agudas de l''ejemplo'", sql)
        self.assertIn("ON CONFLICT (code) DO UPDATE SET description = EXCLUDED.description,", sql)
        self.assertIn("WHERE code IN ('M79.7', 'G21.4', 'R29.6');", sql)
        self.assertLess(sql.index("UPDATE icd10_diagnoses SET frequent = true;"), sql.index("INSERT INTO"))

    def test_a_repeated_code_or_an_unknown_sheet_stops_the_conversion(self):
        repeated = SHEETS[:1] + (("Códigos, más (cruz o daga)", [("G032", "Otra vez")]),)
        unknown = (("Otra hoja", [("M545", "Lumbago no especificado")]),)
        for sheets in (repeated, unknown):
            with open(self.path, "wb") as out:
                out.write(workbook(sheets))
            with self.assertRaises(ValueError):
                tool.read_workbook(self.path)

    def test_main_writes_the_migration_and_needs_the_extra_frequent_codes(self):
        target = self.path + ".sql"
        try:
            tool.main(self.path, target)
            with open(target, encoding="utf-8") as sql:
                self.assertIn("V31: full ICD-10 catalog", sql.read())
            with open(self.path, "wb") as out:
                out.write(workbook((SHEETS[1][0:1] + ([("M545", "Lumbago no especificado")],),)))
            with self.assertRaises(ValueError):
                tool.main(self.path, target)
        finally:
            if os.path.exists(target):
                os.remove(target)


if __name__ == "__main__":
    unittest.main()
