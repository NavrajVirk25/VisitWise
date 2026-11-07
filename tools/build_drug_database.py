#!/usr/bin/env python3
"""Builds app/src/main/assets/databases/drugs.db, the drug data bundled with VisitWise.

The source is Health Canada's Drug Product Database extract of marketed products
(allfiles.zip). Only human drugs whose current status is MARKETED are kept, with their
DIN, brand name, company, first pharmaceutical form and active ingredients.

The tables are created from Room's exported schema
(app/schemas/ca.kpu.visitwise.data.drugs.DrugDatabase/<version>.json), so the file always
matches what the app expects. If the DrugDatabase entities change, build the app once so Room
exports the new schema, then run this script again.

Usage, from the project root:
    python3 tools/build_drug_database.py                 # downloads the extract
    python3 tools/build_drug_database.py allfiles.zip    # uses a zip already downloaded

Data source: Health Canada, Drug Product Database, used under Health Canada's terms:
https://www.canada.ca/en/health-canada/services/drugs-health-products/drug-products/drug-product-database.html
"""

import csv
import io
import json
import sqlite3
import sys
import urllib.request
import zipfile
from pathlib import Path

EXTRACT_URL = (
    "https://www.canada.ca/content/dam/hc-sc/documents/services/"
    "drug-product-database/allfiles.zip"
)
PROJECT = Path(__file__).resolve().parent.parent
SCHEMA_DIR = PROJECT / "app/schemas/ca.kpu.visitwise.data.drugs.DrugDatabase"
OUTPUT = PROJECT / "app/src/main/assets/databases/drugs.db"


def read_table(archive: zipfile.ZipFile, name: str):
    """Yields the rows of one comma-separated, quoted file in the extract."""
    with archive.open(f"{name}.txt") as raw:
        text = io.TextIOWrapper(raw, encoding="utf-8", errors="replace", newline="")
        yield from csv.reader(text)


def format_strength(strength: str, unit: str, dosage_value: str, dosage_unit: str):
    """"5 MG", or "160 MG / 5 ML" for a liquid; None when no strength is listed.

    Must match formatStrength() in the app's data/drugs/DrugStrength.kt, which formats the
    live API's answers the same way.
    """
    amount = " ".join(part for part in (strength.strip(), unit.strip()) if part)
    if not amount:
        return None
    per = " ".join(part for part in (dosage_value.strip(), dosage_unit.strip()) if part)
    return f"{amount} / {per}" if per else amount


def latest_schema():
    """Room's exported schema with the highest version number."""
    files = sorted(SCHEMA_DIR.glob("*.json"), key=lambda path: int(path.stem))
    if not files:
        sys.exit(f"No exported schema in {SCHEMA_DIR}. Build the app once first.")
    return json.loads(files[-1].read_text())["database"]


def main():
    if len(sys.argv) > 1:
        archive_bytes = Path(sys.argv[1]).read_bytes()
    else:
        print(f"Downloading {EXTRACT_URL}")
        with urllib.request.urlopen(EXTRACT_URL, timeout=120) as response:
            archive_bytes = response.read()
    archive = zipfile.ZipFile(io.BytesIO(archive_bytes))

    # Each product's current status is the row flagged "Y".
    current_status = {row[0]: row[2] for row in read_table(archive, "status") if row[1] == "Y"}
    products = {
        row[0]: row
        for row in read_table(archive, "drug")
        if row[2] == "Human" and current_status.get(row[0]) == "MARKETED"
    }
    companies, forms = {}, {}
    for row in read_table(archive, "comp"):
        companies.setdefault(row[0], row[3].strip())
    for row in read_table(archive, "form"):
        forms.setdefault(row[0], row[2].strip())

    schema = latest_schema()
    OUTPUT.parent.mkdir(parents=True, exist_ok=True)
    OUTPUT.unlink(missing_ok=True)
    db = sqlite3.connect(OUTPUT)
    for entity in schema["entities"]:
        db.execute(entity["createSql"].replace("${TABLE_NAME}", entity["tableName"]))
        for index in entity.get("indices", []):
            db.execute(index["createSql"].replace("${TABLE_NAME}", entity["tableName"]))
    # Room's own bookkeeping: with the matching identity hash it trusts the file's tables.
    for statement in schema["setupQueries"]:
        db.execute(statement)

    db.executemany(
        "INSERT INTO drug_products (din, brandName, company, form) VALUES (?, ?, ?, ?)",
        [
            (row[3].strip(), row[4].strip(), companies.get(code) or None, forms.get(code) or None)
            for code, row in products.items()
        ],
    )
    ingredient_rows = [
        (products[row[0]][3].strip(), row[2].strip(), format_strength(row[4], row[5], row[7], row[9]))
        for row in read_table(archive, "ingred")
        if row[0] in products and row[2].strip()
    ]
    db.executemany("INSERT INTO drug_ingredients (din, name, strength) VALUES (?, ?, ?)", ingredient_rows)

    # Room compares this with the database version and would otherwise try to migrate from 0.
    db.execute(f"PRAGMA user_version = {schema['version']}")
    db.commit()
    db.execute("VACUUM")
    db.close()
    print(f"Wrote {OUTPUT.relative_to(PROJECT)}: {len(products)} products, "
          f"{len(ingredient_rows)} ingredients, {OUTPUT.stat().st_size // 1024} KB")


if __name__ == "__main__":
    main()
