"""Converts the DEIS (Ministerio de Salud de Chile) ICD-10 tabular list into the Flyway migration of the catalog.

MEJ-23 (Jira RHE-112). The workbook "Lista tabular CIE-10 - agosto 2026", published by the Departamento de
Estadísticas e Información de Salud (DEIS) at https://deis.minsal.cl/centrofic/, has one sheet per kind of code,
each with a title row, a header row ("Código", "Descripción") and then one code per row:

- "Códigos, más (cruz o daga)": codes allowed as the principal diagnosis (PRINCIPAL);
- "Códigos (asterisco)": codes allowed only as a complementary diagnosis (COMPLEMENTARY);
- "Códigos (causa externa)": external causes, V01-Y98 (EXTERNAL_CAUSE).

Every code has 4 characters and no dot: "M545" is M54.5 and "G20X" is the 3-character category G20, which has no
subdivisions. The list only has the codes that can be coded, never the title of a category that is divided. The
rules, documented in docs/catalogs/cie10.md:

- the code keeps the catalog's notation: the dot after the third character, and no "X" (M54.5, G20);
- parent_code is the 3-character category of a 4-character code, and null for a 3-character code;
- only the principal codes can be chosen, except U82-U85 (resistance to antimicrobials, complementary codes);
- the descriptions are copied verbatim.

The migration upserts every code: the codes already in the catalog keep their rows (treatments point at them) and
take the description of the list. The codes in the catalog before this migration become frequent, with the extra
frequent codes below. The SHA-256 of the workbook goes into the header of the migration.

Uses only the standard library (Python 3.10+):
    python tools/catalogs/icd10_deis_to_sql.py "Lista tabular CIE-10 - agosto 2026.xlsx" \
        backend/src/main/resources/db/migration/V31__icd10_full_catalog.sql
"""

import hashlib
import re
import sys
import zipfile
import xml.etree.ElementTree as ET

MAIN = "{http://schemas.openxmlformats.org/spreadsheetml/2006/main}"
RELS = "{http://schemas.openxmlformats.org/package/2006/relationships}"
DOC_RELS = "{http://schemas.openxmlformats.org/officeDocument/2006/relationships}"

# The kind of each sheet, by a word of its name
SHEET_KINDS = (("asterisco", "COMPLEMENTARY"), ("causa externa", "EXTERNAL_CAUSE"), ("cruz o daga", "PRINCIPAL"))
NOT_SELECTABLE_CATEGORIES = ("U82", "U83", "U84", "U85")
# Frequent in physiotherapy besides the codes already in the catalog (MEJ-19, D36; MEJ-23, D168)
EXTRA_FREQUENT = ("M79.7", "G21.4", "R29.6")
LIST_CODE = re.compile(r"[A-Z][0-9]{2}[0-9X]")
ROWS_PER_INSERT = 500


class Entry:
    """One code of the list in the catalog's notation."""

    def __init__(self, list_code, description, kind):
        if not LIST_CODE.fullmatch(list_code):
            raise ValueError(f"Unexpected code {list_code!r}")
        if not description:
            raise ValueError(f"Code {list_code} without a description")
        self.code = catalog_code(list_code)
        self.description = description
        self.kind = kind
        self.parent_code = self.code[:3] if len(self.code) > 3 else None
        self.selectable = kind == "PRINCIPAL" and self.code[:3] not in NOT_SELECTABLE_CATEGORIES


def catalog_code(list_code):
    """M545 -> M54.5; G20X -> G20 (a category without subdivisions)."""
    return list_code[:3] if list_code[3] == "X" else f"{list_code[:3]}.{list_code[3]}"


def read_workbook(path):
    """The entries of the three sheets, in the order of the list."""
    with zipfile.ZipFile(path) as workbook:
        shared = [
            "".join(t.text or "" for t in item.iter(MAIN + "t"))
            for item in ET.fromstring(workbook.read("xl/sharedStrings.xml")).iter(MAIN + "si")
        ]
        targets = {
            rel.get("Id"): "xl/" + rel.get("Target").lstrip("/").removeprefix("xl/")
            for rel in ET.fromstring(workbook.read("xl/_rels/workbook.xml.rels")).iter(RELS + "Relationship")
        }
        entries = []
        seen = set()
        for sheet in ET.fromstring(workbook.read("xl/workbook.xml")).iter(MAIN + "sheet"):
            kind = sheet_kind(sheet.get("name"))
            for list_code, description in rows(workbook.read(targets[sheet.get(DOC_RELS + "id")]), shared):
                entry = Entry(list_code, description, kind)
                if entry.code in seen:
                    raise ValueError(f"Code {entry.code} appears twice")
                seen.add(entry.code)
                entries.append(entry)
    return entries


def sheet_kind(name):
    lowered = name.lower()
    for word, kind in SHEET_KINDS:
        if word in lowered:
            return kind
    raise ValueError(f"Unexpected sheet {name!r}")


def rows(sheet_xml, shared):
    """(code, description) of each row of a sheet that has a code; the title, the header and empty rows are skipped."""
    for row in ET.fromstring(sheet_xml).iter(MAIN + "row"):
        cells = {}
        for cell in row.iter(MAIN + "c"):
            column = re.match(r"[A-Z]+", cell.get("r")).group()
            cells[column] = cell_text(cell, shared)
        code = cells.get("A", "").strip()
        if LIST_CODE.fullmatch(code):
            yield code, " ".join(cells.get("B", "").split())


def cell_text(cell, shared):
    value = cell.find(MAIN + "v")
    if cell.get("t") == "s" and value is not None:
        return shared[int(value.text)]
    if cell.get("t") == "inlineStr":
        return "".join(t.text or "" for t in cell.iter(MAIN + "t"))
    return value.text if value is not None and value.text else ""


def sql_text(value):
    return "'" + value.replace("'", "''") + "'"


def migration(entries, sha256, file_name):
    counts = {kind: sum(1 for e in entries if e.kind == kind) for _, kind in SHEET_KINDS}
    selectable = sum(1 for e in entries if e.selectable)
    lines = [
        "-- =====================================================================",
        "-- Rehab Elite - V31: full ICD-10 catalog (MEJ-23, RHE-112)",
        "-- GENERATED by tools/catalogs/icd10_deis_to_sql.py: do not edit by hand.",
        f"-- Source: \"{file_name}\", Departamento de Estadisticas e Informacion de",
        "-- Salud (DEIS), Ministerio de Salud de Chile, https://deis.minsal.cl/centrofic/",
        f"-- SHA-256 of the workbook: {sha256}",
        "-- ICD-10 (c) World Health Organization; Spanish edition by PAHO.",
        f"-- Codes: {len(entries)} (principal {counts['PRINCIPAL']}, complementary"
        f" {counts['COMPLEMENTARY']}, external cause {counts['EXTERNAL_CAUSE']}); {selectable} selectable.",
        "-- Descriptions are user-facing and therefore stay in Spanish.",
        "-- No code is removed: the codes already in the catalog keep their rows",
        "-- and take the description of the list. Details in docs/catalogs/cie10.md.",
        "-- =====================================================================",
        "",
        "-- The codes loaded before this migration (V2 and V25) are the frequent ones",
        "UPDATE icd10_diagnoses SET frequent = true;",
        "",
    ]
    for start in range(0, len(entries), ROWS_PER_INSERT):
        chunk = entries[start:start + ROWS_PER_INSERT]
        lines.append("INSERT INTO icd10_diagnoses (code, description, parent_code, code_kind, selectable) VALUES")
        values = [
            f"    ({sql_text(e.code)}, {sql_text(e.description)}, "
            f"{sql_text(e.parent_code) if e.parent_code else 'NULL'}, {sql_text(e.kind)}, "
            f"{'true' if e.selectable else 'false'})"
            for e in chunk
        ]
        lines.append(",\n".join(values))
        lines.append("ON CONFLICT (code) DO UPDATE SET description = EXCLUDED.description,")
        lines.append("    parent_code = EXCLUDED.parent_code, code_kind = EXCLUDED.code_kind,")
        lines.append("    selectable = EXCLUDED.selectable;")
        lines.append("")
    extra = ", ".join(sql_text(code) for code in EXTRA_FREQUENT)
    lines += [
        "-- Frequent in physiotherapy besides the codes of V2 and V25 (D36, D168)",
        f"UPDATE icd10_diagnoses SET frequent = true WHERE code IN ({extra});",
        "",
        "-- Every row now has its kind and whether it can be chosen",
        "ALTER TABLE icd10_diagnoses ALTER COLUMN code_kind DROP DEFAULT;",
        "ALTER TABLE icd10_diagnoses ALTER COLUMN selectable DROP DEFAULT;",
        "",
    ]
    return "\n".join(lines)


def main(source, target):
    with open(source, "rb") as workbook:
        sha256 = hashlib.sha256(workbook.read()).hexdigest()
    entries = read_workbook(source)
    missing = [code for code in EXTRA_FREQUENT if code not in {e.code for e in entries}]
    if missing:
        raise ValueError(f"Frequent codes missing from the list: {missing}")
    with open(target, "w", encoding="utf-8", newline="\n") as out:
        out.write(migration(entries, sha256, source.replace("\\", "/").rsplit("/", 1)[-1]))
    print(f"{len(entries)} codes, {sum(1 for e in entries if e.selectable)} selectable, SHA-256 {sha256}")


if __name__ == "__main__":
    if len(sys.argv) != 3:
        sys.exit("Usage: icd10_deis_to_sql.py <workbook.xlsx> <V31 migration.sql>")
    main(sys.argv[1], sys.argv[2])
