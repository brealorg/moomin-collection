"""Sixth import: single Moomin mini mugs (12 ml) from finmug.fi.

  python3 -I tools/import_mini_mugs.py [--dry-run]

finmug.fi lists "12ml Moomin Mini Mug: <name> (<years>)" (English, /en/products.json) and the Finnish title for the
same product id. A mini mug the catalog already has (from moominarabia.com) keeps its name and picture and gets the
Finnish name, finmug's name as another name, and the years (only when finmug's English and Finnish pages agree).
The rest become new entries "n###" with finmug's picture. Matches whose names differ were checked by eye against
both pictures (MATCHED_BY_PICTURE). "Surprise Box" is left out: a blind box, not one mug. Re-running is safe.
Private use only (see CLAUDE.md).
"""
import io, json, os, re, sys, time, urllib.request

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
CATALOG = os.path.join(ROOT, "app/src/main/assets/catalog.json")
IMG_DIR = os.path.join(ROOT, "app/src/main/assets/catalog-img")
FM = "https://finmug.fi"
UA = "MummiCatalogBot/1.0"
dry = "--dry-run" in sys.argv

# finmug handle -> existing catalog id, for names that differ between the shops (same picture, checked 2026-11-15)
MATCHED_BY_PICTURE = {
    "mini-moomin-mug-muskrat": "n001",              # The Muskrat On Cave = Muskrat
    "mini-moomin-mug-sniff-on-the-beach": "n002",   # Sniff on the Beach, Blue = Sniff
    "mini-moomin-mug-love-pink": "n005",            # Love, Pink = Love
    "mini-moomin-mug-moominmamma-marmelade": "n012",  # spelling only
}
SKIP = {"mini-moomin-mug-surprise-box"}


def get(url):
    req = urllib.request.Request(url, headers={"User-Agent": UA})
    with urllib.request.urlopen(req, timeout=30) as r:
        data = r.read()
    time.sleep(1.0)
    return data


def products(shop):
    out = []
    for page in range(1, 10):
        batch = json.loads(get(f"{shop}/products.json?limit=250&page={page}"))["products"]
        if not batch:
            break
        out += batch
    return out


def norm(n):
    n = re.sub(r"[^a-z0-9]+", " ", n.lower()).strip()
    return n.replace("grass green", "green").replace("lilac", "lila")


def parse(title, word):
    m = re.match(rf"^\s*12\s*ml\s+{word}:\s*(.+?)\s*(?:\(([^)]*)\))?\s*$", title, re.I)
    return (m.group(1).strip(), (m.group(2) or "").strip()) if m else None


def years_of(span):
    years = [int(y) for y in re.findall(r"\d{4}", span)]
    if not years:
        return {}
    open_end = span.rstrip().endswith(("-", "–"))
    e = {"year": min(years), "ongoing": open_end}
    if not open_end:
        e["yearEnd"] = max(years)
    return e


cat = json.load(open(CATALOG, encoding="utf-8"))
items = cat["items"]
minis = {i["id"]: i for i in items if i["category"] == "MiniKopp"}
by_name = {norm(i["name"]): i for i in minis.values()}
counter = max(int(i[1:]) for i in minis)

finnish = {p["id"]: p for p in products(FM)}
new, pictures, enriched = [], {}, 0
for p in products(FM + "/en"):
    if p["handle"] in SKIP:
        continue
    en = parse(p["title"], "Moomin Mini Mug")
    if not en:
        continue
    fi = parse(finnish.get(p["id"], {}).get("title", ""), "Muumi minimuki")
    en_name, en_span = en
    # "Summer Dance (Sweden 2026)": the country is part of what the edition is, the year goes to the years
    edition = re.sub(r"\s*\d{4}.*$", "", en_span).strip()
    name = en_name.split(" & ")[0]  # "Moomin's Day 2025 & Moomin Mugs Book": the mug itself
    fi_name = fi[0].split(" & ")[0] if fi else None
    years = years_of(en_span) if fi is None or years_of(en_span) == years_of(fi[1]) else {}
    existing = minis.get(MATCHED_BY_PICTURE.get(p["handle"], "")) or by_name.get(norm(name))
    if existing:
        changed = False
        if fi_name and not existing.get("nameFi"):
            existing["nameFi"] = fi_name; changed = True
        other = f"{en_name}" + (f" ({edition})" if edition else "")
        if norm(other) != norm(existing["name"]) and other not in existing.get("otherNames", []):
            existing["otherNames"] = existing.get("otherNames", []) + [other]; changed = True
        if years and "year" not in existing:
            existing.update(years); changed = True
        if changed:
            enriched += 1
            print("update", existing["id"], existing["name"], "|", existing.get("nameFi"), "|", existing.get("year"), existing.get("yearEnd"))
        continue
    counter += 1
    # "Love, Yellow" -> "Love Yellow", like the other catalog names
    e = {"id": f"n{counter:03d}", "name": re.sub(r",\s*", " ", name) + (f" {edition}" if edition else ""), "category": "MiniKopp"}
    if en_name != e["name"]:
        e["otherNames"] = [en_name]
    if fi_name:
        e["nameFi"] = fi_name
    e.update(years)
    e["moreUrl"] = f"{FM}/en/products/{p['handle']}"
    e["source"] = "finmug.fi"
    pictures[e["id"]] = p["images"][0]["src"] if p.get("images") else None
    new.append(e)
    by_name[norm(name)] = e
    print("new   ", e["id"], e["name"], "|", e.get("nameFi"), "|", e.get("year"), e.get("yearEnd"))
print("new:", len(new), "updated:", enriched)

if not dry:
    from PIL import Image, ImageOps
    for e in new:
        url = pictures.get(e["id"])
        if not url:
            print("no picture", e["id"])
            continue
        im = Image.open(io.BytesIO(get(url)))
        im = ImageOps.exif_transpose(im).convert("RGBA")
        white = Image.new("RGBA", im.size, (255, 255, 255, 255))
        im = Image.alpha_composite(white, im).convert("RGB")  # transparent product shots go on white, not black
        im.thumbnail((480, 480))
        im.save(os.path.join(IMG_DIR, e["id"] + ".jpg"), "JPEG", quality=80)
    order = ["id", "name", "otherNames", "nameFi", "category", "year", "yearEnd", "ongoing", "moreUrl", "source"]
    items += [{k: e[k] for k in order if k in e} for e in new]
    cat["version"] = cat.get("version", 1) + 1
    cat["note"] = cat["note"].rstrip(".") + ". More mini mugs and their Finnish names: finmug.fi."
    with open(CATALOG, "w", encoding="utf-8") as f:
        json.dump(cat, f, ensure_ascii=False, indent=1)
    print("written, catalog version", cat["version"])
