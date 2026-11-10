"""Third import: discontinued Moomin plates and bowls (collector/older models) from finmug.fi.

  python3 -I tools/import_discontinued.py [--dry-run]

finmug.fi is a Shopify shop for used/discontinued Arabia items; robots.txt allows crawling products and
collections. We read the listing pages /en/collections/discontinued-moomin-{plates,bowls}, then the public
/en/products/<handle>.json of each product titled "Moomin Plate: <name> (<years>)" or "Moomin Bowl: ...".
Stored: name, production years from the title, product URL, one product picture (resized). Prices,
conditions and stock are not stored. Entries whose name already exists in the same category are skipped,
so re-running is safe. Private use only (see CLAUDE.md).
"""
import io, json, os, re, sys, time, urllib.request
from PIL import Image, ImageOps

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
CATALOG = os.path.join(ROOT, "app/src/main/assets/catalog.json")
IMG_DIR = os.path.join(ROOT, "app/src/main/assets/catalog-img")
SHOP = "https://finmug.fi"
UA = "MummiCatalogBot/1.0"
dry = "--dry-run" in sys.argv


def get(url):
    req = urllib.request.Request(url, headers={"User-Agent": UA})
    with urllib.request.urlopen(req, timeout=30) as r:
        data = r.read()
    time.sleep(1.0)
    return data


def norm(n):
    return re.sub(r"[^a-z0-9]+", " ", n.lower()).strip()


cat = json.load(open(CATALOG, encoding="utf-8"))
items = cat["items"]
have = {(i["category"], norm(i["name"])) for i in items}
have_urls = {i.get("moreUrl") for i in items if i.get("moreUrl")}
counters = {"n": max([int(i["id"][1:]) for i in items if i["id"].startswith("n")] or [0]), "p": max(int(i["id"][1:]) for i in items if i["id"].startswith("p")),
            "b": max(int(i["id"][1:]) for i in items if i["id"].startswith("b"))}
KINDS = {"plate": ("Tallerken", "p"), "bowl": ("Bolle", "b"), "mini plate": ("Tallerken", "p"),
         "mini mug": ("MiniKopp", "n")}
COLLECTIONS = ["discontinued-moomin-plates", "discontinued-moomin-bowls", "moomin-collectors-plates",
               "seasonal-moomin-plates", "seasonal-moomin-bowls", "mini-moomin-plates", "moomin-bowls",
               "moomin-plates", "moomin-mini-mugs"]

handles = []
for coll in COLLECTIONS:
    for page in range(1, 6):
        html = get(f"{SHOP}/en/collections/{coll}?page={page}").decode("utf-8", "replace")
        found = [h for h in re.findall(r'href="/en/products/([^"?#]+)', html) if h not in handles]
        if not found:
            break
        handles += found
print(len(handles), "product links")

added = 0
for h in handles:
    try:
        p = json.loads(get(f"{SHOP}/en/products/{h}.json"))["product"]
    except Exception as ex:
        print("skip", h, ex)
        continue
    m = re.match(r"Moomin (plate|bowl|mini plate|mini mug):\s*(.+?)\s*(?:\(([\d,\s\-–]+)\))?\s*$", p["title"], re.I)
    if not m:
        continue
    category, prefix = KINDS[m.group(1).lower()]
    name = re.sub(r",\s*", " ", m.group(2)).strip()
    span = m.group(3) or ""
    years = [int(y) for y in re.findall(r"\d{4}", span)]
    url = f"{SHOP}/en/products/{h}"
    if (category, norm(name)) in have or url in have_urls:
        continue
    have.add((category, norm(name)))
    counters[prefix] += 1
    e = {"id": f"{prefix}{counters[prefix]:03d}", "name": name, "category": category}
    if years:
        e["year"] = min(years)
        open_end = span.strip().endswith("-") or span.strip().endswith("–")
        if not open_end:
            e["yearEnd"] = max(years)
        e["ongoing"] = open_end
    e["moreUrl"] = url
    e["source"] = "finmug.fi (discontinued)"
    print(e["id"], category, name, span)
    if not dry:
        if p.get("images"):
            try:
                im = Image.open(io.BytesIO(get(p["images"][0]["src"])))
                im = ImageOps.exif_transpose(im).convert("RGB")
                im.thumbnail((480, 480))
                im.save(os.path.join(IMG_DIR, e["id"] + ".jpg"), "JPEG", quality=80)
            except Exception as ex:
                print("image failed", e["id"], ex)
        items.append(e)
    added += 1
if not dry:
    cat["note"] = cat["note"].rstrip(".") + ". Discontinued plates and bowls: finmug.fi."
    with open(CATALOG, "w", encoding="utf-8") as f:
        json.dump(cat, f, ensure_ascii=False, indent=1)
print("added", added)
