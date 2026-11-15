"""Fifth import: boxed sets of Moomin mini mugs (the winter sets 2011-2021, Classic 1-3, The Seasons 2026) from finmug.fi.

  python3 -I tools/import_mini_sets.py [--dry-run]

finmug.fi's listing (products.json, English titles from /en/products.json, matched by product id) has
"12ml Moomin Mini Mugs: <name> (<year>)" for each boxed set. Each becomes a catalog entry of category Sett
("s###"), so a scan of the box can match it, it gets its picture, a price guide and a line on the wishlist sheet.
Single mini mugs ("Mini Mug:", singular) are left out. Stored: names, years, product URL, one picture (resized).
Entries already in the catalog (same name, or same URL) are skipped, so re-running is safe. Private use only.
"""
import io, json, os, re, sys, time, urllib.request

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
CATALOG = os.path.join(ROOT, "app/src/main/assets/catalog.json")
IMG_DIR = os.path.join(ROOT, "app/src/main/assets/catalog-img")
FM = "https://finmug.fi"
UA = "MummiCatalogBot/1.0"
dry = "--dry-run" in sys.argv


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
    return re.sub(r"[^a-z0-9]+", " ", n.lower()).strip()


def parse(title, word):
    """'12ml Moomin Mini Mugs: Snow Moonlight (2021)' -> ('Snow Moonlight', '2021')"""
    m = re.match(rf"^\s*12\s*ml\s+{word}:\s*(.+?)\s*(?:\(([^)]*\d{{4}}[^)]*)\))?\s*$", title, re.I)
    if not m:
        return None
    name = m.group(1).strip()
    n = re.match(r"^(\d)\.\s*(.+)$", name)  # "1. Classic" -> "Classic 1"
    if n:
        name = f"{n.group(2)} {n.group(1)}"
    return name, (m.group(2) or "")


cat = json.load(open(CATALOG, encoding="utf-8"))
items = cat["items"]
have = {(i["category"], norm(i["name"])) for i in items}
have_urls = {i.get("moreUrl") for i in items if i.get("moreUrl")}
counter = max([int(i["id"][1:]) for i in items if i["id"].startswith("s") and i["id"][1:].isdigit()] or [0])

finnish = {p["id"]: p for p in products(FM)}
new, pictures = [], {}
for p in products(FM + "/en"):
    en = parse(p["title"], "Moomin Mini Mugs")
    if not en:
        continue
    fi = parse(finnish.get(p["id"], {}).get("title", ""), "Muumi minimukit")
    name = f"{en[0]} mini mugs"
    url = f"{FM}/en/products/{p['handle']}"
    if ("Sett", norm(name)) in have or url in have_urls:
        continue
    counter += 1
    e = {"id": f"s{counter:03d}", "name": name, "otherNames": [f"Moomin Mini Mugs {en[0]}"], "category": "Sett"}
    if fi:
        e["nameFi"] = f"{fi[0]} minimukit"
    years = [int(y) for y in re.findall(r"\d{4}", en[1])]
    if years:
        e["year"] = min(years)
        if not en[1].rstrip().endswith(("-", "–")):
            e["yearEnd"] = max(years)
        e["ongoing"] = en[1].rstrip().endswith(("-", "–"))
    e["moreUrl"] = url
    e["source"] = "finmug.fi"
    pictures[e["id"]] = p["images"][0]["src"] if p.get("images") else None
    new.append(e)
    print(e["id"], "|", e["name"], "|", e.get("nameFi", ""), "|", e.get("year", ""))
print("new sets:", len(new))

if not dry and new:
    from PIL import Image, ImageOps
    for e in new:
        url = pictures.get(e["id"])
        if not url:
            print("no picture", e["id"])
            continue
        im = Image.open(io.BytesIO(get(url)))
        im = ImageOps.exif_transpose(im).convert("RGB")
        im.thumbnail((480, 480))
        im.save(os.path.join(IMG_DIR, e["id"] + ".jpg"), "JPEG", quality=80)
    items += new
    cat["version"] = cat.get("version", 1) + 1
    cat["note"] = cat["note"].rstrip(".") + ". Boxed mini mug sets: finmug.fi."
    with open(CATALOG, "w", encoding="utf-8") as f:
        json.dump(cat, f, ensure_ascii=False, indent=1)
    print("written, catalog version", cat["version"])
