#!/usr/bin/env python3
"""Builds app/src/main/assets/nearby/surrey_care.json, the medical centres bundled with VisitWise.

The Find care nearby screen lists hospitals, clinics, health centres and doctors' offices in
Surrey, BC. Asking OpenStreetMap's Overpass API live from the phone was too slow and often
failed (the free public servers are frequently overloaded), so the places are downloaded once
here and shipped with the app. The phone then only sorts them by distance, so the patient's
location never leaves the phone.

The output keeps Overpass's own JSON shape ({"elements": [...]}), with only the tags the app
reads, sorted by ID so a rebuild only shows real changes in Git.

Usage, from the project root (re-run now and then to pick up changes to the map):
    python3 tools/build_surrey_care.py

Data source: (c) OpenStreetMap contributors, available under the Open Database Licence (ODbL):
https://www.openstreetmap.org/copyright
"""

import json
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path

PROJECT = Path(__file__).resolve().parent.parent
OUTPUT = PROJECT / "app/src/main/assets/nearby/surrey_care.json"

# The main server first, then mirrors with the same data.
SERVERS = [
    "https://overpass-api.de/api/interpreter",
    "https://overpass.kumi.systems/api/interpreter",
    "https://overpass.private.coffee/api/interpreter",
]

# A box around Surrey, BC (south, west, north, east). A box is much lighter for the busy
# public servers than Surrey's exact city boundary; it also takes in the edges of Delta,
# Langley and White Rock, which patients near the city limits will want anyway.
SURREY_BOX = "49.002,-122.925,49.220,-122.675"
QUERY = f"""
[out:json][timeout:90][bbox:{SURREY_BOX}];
(
  nwr["amenity"~"^(hospital|clinic|doctors)$"];
  nwr["healthcare"~"^(hospital|clinic|centre|doctor)$"];
);
out center tags;
"""

# The tags MedicalPlace.kt reads; everything else is dropped to keep the file small.
KEPT_TAGS = {
    "name", "amenity", "healthcare", "emergency", "opening_hours", "disused:amenity",
    "addr:housenumber", "addr:street", "addr:city", "phone", "contact:phone",
}

# Places left out on purpose, as (type, id). OpenStreetMap maps node 9115152224, named only
# "Emergency", as a hospital, but it is Surrey Memorial Hospital's emergency entrance, about
# 100 m from the hospital itself, which is already listed with emergency=yes. Kept, it showed
# up as a second, nameless hospital.
SKIPPED = {("node", 9115152224)}


def download() -> dict:
    """Runs the query on each server in turn until one answers with a complete result."""
    body = urllib.parse.urlencode({"data": QUERY}).encode()
    # The public servers are often overloaded for a while, so keep trying for about 40 minutes.
    for attempt in range(8):
        for server in SERVERS:
            request = urllib.request.Request(server, data=body, headers={"User-Agent": "VisitWise/1.0 (data build)"})
            try:
                with urllib.request.urlopen(request, timeout=180) as response:
                    answer = json.load(response)
            except (urllib.error.URLError, TimeoutError, json.JSONDecodeError) as error:
                print(f"{server}: {error}", file=sys.stderr)
                continue
            if "error" in answer.get("remark", ""):
                print(f"{server}: {answer['remark']}", file=sys.stderr)
                continue
            return answer
        time.sleep(min(60 * (attempt + 1), 300))
    sys.exit("Every Overpass server failed; try again later.")


def main() -> None:
    answer = download()
    elements = []
    for element in answer.get("elements", []):
        if (element["type"], element["id"]) in SKIPPED:
            continue
        tags ={k: v for k, v in element.get("tags", {}).items() if k in KEPT_TAGS}
        if "name" not in tags:
            continue  # The app leaves out unnamed places anyway.
        kept = {"type": element["type"], "id": element["id"]}
        if "center" in element:
            kept["center"] = element["center"]
        else:
            kept["lat"], kept["lon"] = element["lat"], element["lon"]
        kept["tags"] = dict(sorted(tags.items()))
        elements.append(kept)
    elements.sort(key=lambda e: (e["type"], e["id"]))

    OUTPUT.parent.mkdir(parents=True, exist_ok=True)
    data = {
        "source": "(c) OpenStreetMap contributors, ODbL. Built by tools/build_surrey_care.py.",
        "osm_base": answer.get("osm3s", {}).get("timestamp_osm_base"),
        "elements": elements,
    }
    OUTPUT.write_text(json.dumps(data, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")
    print(f"Wrote {len(elements)} places to {OUTPUT.relative_to(PROJECT)}")


if __name__ == "__main__":
    main()
