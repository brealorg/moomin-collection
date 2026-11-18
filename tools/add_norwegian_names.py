"""Gives catalog entries their Norwegian names ("namesNo"), so the app's search finds "Ferieklar" as well as
"Holiday Rush" and "Lomakuumetta".

  python3 -I tools/add_norwegian_names.py [--dry-run]

Two sources, both what Norwegian shops actually call the item (never our own translations):
  1. a mug's own "finnQuery" (kitchn.no product titles the user saved, 2026-11), minus the
     "(mummi OR mummikopp)" prefix; words that are just the English name are skipped.
  3. tools/names_arabia.json: Moomin Arabia's own Norwegian product titles (tools/sync_moomin_arabia.py).
  2. tools/names_no.json: {"<catalog id>": {"no": "<name>", "source": "<url>"}}, collected from Norwegian
     retailers' product pages (respecting robots.txt), 2026-11-18; "also" lists other spellings the shops use
     ("Snusmumrikken"). Keys starting with "_" are notes and ignored.
namesNo is rebuilt from these each run, so the script can be re-run. The catalog version goes up when anything
changed, so the app links free-text items again (a hand-typed "Ferieklar" finds its catalog entry).
Plates and mini mugs with the mug's motif get the mug's names at search time in the app; they are not copied here.
"""
import json, os, re, sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
CATALOG = os.path.join(ROOT, "app/src/main/assets/catalog.json")
NAMES = os.path.join(ROOT, "tools/names_no.json")
ARABIA = os.path.join(ROOT, "tools/names_arabia.json")   # written by sync_moomin_arabia.py
dry = "--dry-run" in sys.argv


def key(s):
    s = s.lower().replace("æ", "ae").replace("ø", "o").replace("å", "a")
    return re.sub(r"[^\w]+", " ", s).strip()


def nice(words):
    return words[:1].upper() + words[1:]


data = json.load(open(CATALOG, encoding="utf-8"))
extra = {k: v for k, v in json.load(open(NAMES, encoding="utf-8")).items() if not k.startswith("_")} if os.path.exists(NAMES) else {}
arabia = json.load(open(ARABIA, encoding="utf-8")) if os.path.exists(ARABIA) else {}
ids = {e["id"] for e in data["items"]}
unknown = sorted(set(extra) - ids)
if unknown:
    sys.exit(f"names_no.json has ids that are not in the catalog: {unknown}")

changed, count = 0, 0
for e in data["items"]:
    names = []
    fq = e.get("finnQuery")
    if fq and e.get("category", "Kopp") == "Kopp" and " OR " not in fq.replace("(mummi OR mummikopp)", ""):
        words = fq.replace("(mummi OR mummikopp)", "").strip()
        if words:
            names.append(nice(words))
    if e["id"] in extra:
        names += [extra[e["id"]]["no"].strip()] + [a.strip() for a in extra[e["id"]].get("also", [])]
    if e["id"] in arabia:
        names.append(arabia[e["id"]]["no"].strip())
    seen, unique = {key(e["name"])} | {key(n) for n in e.get("otherNames", [])}, []
    for n in names:
        # "Party Queue" or "ABC L" are just the English name; nothing new to search for
        if key(n) not in seen and key(n) not in key(e["name"]):
            seen.add(key(n))
            unique.append(n)
    before = e.get("namesNo")
    if unique:
        e["namesNo"] = unique
        count += 1
    else:
        e.pop("namesNo", None)
    if before != e.get("namesNo"):
        changed += 1
        print(f"{e['id']:6} {e['name']:40} {before} -> {e.get('namesNo')}")

print(f"{count} entries have a Norwegian name; {changed} changed")
if changed and not dry:
    data["version"] += 1
    if "Norwegian names" not in data["note"]:
        data["note"] += " Norwegian names (namesNo): Norwegian retailers' product titles (tools/add_norwegian_names.py)."
    json.dump(data, open(CATALOG, "w", encoding="utf-8"), ensure_ascii=False, indent=1)
    print("catalog version", data["version"])
