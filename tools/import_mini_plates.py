"""Seventh import: the mini plates (10.5 and 12 cm) and small 15 cm plates the earlier plate imports missed.

  python3 -I tools/import_mini_plates.py [--dry-run]

1. https://www.moominarabia.com/products.json  product type "Mini plates" whose product page is not in the catalog yet:
   the ABC letter mini plates (series "Alphabet") and three Haru mini plates. Official pictures.
2. https://finmug.fi/products.json + /en/products.json  "Small Moomin plate: …" (the first finmug import only read
   titles starting "Moomin plate"). Two of them are plates the catalog already has under the official shop's name
   (checked by picture 2026-11-15): those get the Finnish name and years only (SAME_AS).
Names follow the catalog's plate style: "<name> (mini plate 10.5cm)". Re-running is safe. Private use only.
"""
import io, json, os, re, sys, time, urllib.request

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
CATALOG = os.path.join(ROOT, "app/src/main/assets/catalog.json")
IMG_DIR = os.path.join(ROOT, "app/src/main/assets/catalog-img")
MA, FM = "https://www.moominarabia.com", "https://finmug.fi"
UA = "MummiCatalogBot/1.0"
dry = "--dry-run" in sys.argv

SAME_AS = {"small-moomin-plate-family-time-15cm-2025": "p019", "small-moomin-plate-love-15cm": "p012"}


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
by_id = {i["id"]: i for i in items}
have_urls = {i.get("moreUrl", "").rstrip("/") for i in items}
counter = max(int(i["id"][1:]) for i in items if i["id"].startswith("p") and i["id"][1:].isdigit())
new, pictures = [], {}


def add(name, url, picture, **extra):
    global counter
    counter += 1
    e = {"id": f"p{counter:03d}", "name": name, "category": "Tallerken", **extra, "moreUrl": url}
    new.append(e)
    pictures[e["id"]] = picture
    print("new   ", e["id"], name, "|", e.get("nameFi", ""), "|", e.get("year", ""), e.get("yearEnd", ""), "|", e["source"])


# 1. official shop
for p in products(MA):
    if p.get("product_type") != "Mini plates":
        continue
    url = f"{MA}/products/{p['handle']}"
    if url in have_urls:
        continue
    m = re.match(r"(?i)^moomin mini plate\s+([\d,.]+)\s*cm\s+(.+)$", p["title"].strip())
    if not m:
        print("skip (title)", p["title"]); continue
    size, rest = m.group(1).replace(",", "."), m.group(2).strip()
    extra = {"otherNames": [p["title"].strip()], "ongoing": True, "source": "moominarabia.com"}
    if re.fullmatch(r"[A-Z]", rest):
        extra["series"] = "Alphabet"
        name = f"ABC {rest} (mini plate {size}cm)"  # like the mugs "ABC A 0.4l"
    else:
        name = f"{rest} (mini plate {size}cm)"
    add(name, url, p["images"][0]["src"] if p.get("images") else None, **extra)

# 2. finmug small plates
finnish = {p["id"]: p for p in products(FM)}
for p in products(FM + "/en"):
    m = re.match(r"(?i)^\s*small moomin plate:\s*(.+?)\s*(?:\(([^)]*\d{4}[^)]*)\))?\s*$", p["title"])
    if not m:
        continue
    body, span = m.group(1), m.group(2) or ""
    sm = re.search(r"\(?\s*([\d,.]+)\s*cm\s*\)?", body)
    size = sm.group(1).replace(",", ".") if sm else None
    motif = re.sub(r"\s*,?\s*\(?\s*[\d,.]+\s*cm\s*\)?", "", body).strip(" ,")
    fi_title = finnish.get(p["id"], {}).get("title", "")
    fm_fi = re.match(r"^\s*[^:]+:\s*(.+?)\s*(?:\([^)]*\d{4}[^)]*\))?\s*$", fi_title)
    fi = re.sub(r"\s*,?\s*\(?\s*[\d,.]+\s*cm\s*\)?", "", fm_fi.group(1)).strip(" ,") if fm_fi else None
    url = f"{FM}/en/products/{p['handle']}"
    if p["handle"] in SAME_AS:
        e = by_id[SAME_AS[p["handle"]]]
        if fi and not e.get("nameFi"):
            e["nameFi"] = fi
        if "year" not in e:
            e.update(years_of(span))
        e.setdefault("otherNames", [])
        if p["title"] not in e["otherNames"]:
            e["otherNames"].append(p["title"])
        print("update", e["id"], e["name"], "|", e.get("nameFi"), "|", e.get("year"))
        continue
    if url in have_urls:
        continue
    kind = "mini plate" if size and float(size) < 13 else "saucer"
    name = f"{re.sub(r',\s*', ' ', motif)} ({kind} {size}cm)"
    extra = {"otherNames": [p["title"]], **({"nameFi": fi} if fi else {}), **years_of(span), "source": "finmug.fi"}
    add(name, url, p["images"][0]["src"] if p.get("images") else None, **extra)

print("new:", len(new))
if not dry and new:
    from PIL import Image, ImageOps
    for e in new:
        url = pictures.get(e["id"])
        if not url:
            print("no picture", e["id"]); continue
        im = Image.open(io.BytesIO(get(url)))
        im = ImageOps.exif_transpose(im).convert("RGBA")
        im = Image.alpha_composite(Image.new("RGBA", im.size, (255, 255, 255, 255)), im).convert("RGB")
        im.thumbnail((480, 480))
        im.save(os.path.join(IMG_DIR, e["id"] + ".jpg"), "JPEG", quality=80)
    order = ["id", "name", "otherNames", "nameFi", "category", "series", "year", "yearEnd", "ongoing", "moreUrl", "source"]
    items += [{k: e[k] for k in order if k in e} for e in new]
    cat["version"] = cat.get("version", 1) + 1
    cat["note"] = cat["note"].rstrip(".") + ". Mini plates (ABC, Haru) and small plates: moominarabia.com and finmug.fi."
    with open(CATALOG, "w", encoding="utf-8") as f:
        json.dump(cat, f, ensure_ascii=False, indent=1)
    print("written, catalog version", cat["version"])
