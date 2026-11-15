"""Fourth import: Moomin pitchers (jugs), serving bowls/dishes and finmug.fi's "other discontinued" plates.

  python3 -I tools/import_jugs_serving.py [--dry-run]

Sources (both Shopify shops; robots.txt allows products and products.json):
  1. https://www.moominarabia.com/products.json  product types "Jugs" and "Serving Bowls" (official pictures).
     The two glass pitchers ("100cl clear", "100cl pine green") are left out: not Arabia ceramics (owner's choice).
  2. https://finmug.fi/products.json  Finnish titles "Muumikaadin: …" (pitchers), "Muumi tarjoilukulho/-vati: …"
     (serving bowl / dish) and product type "Muut poistuneet" (other discontinued plates). The English name and
     the production years come from the same product's /en/products/<handle>.json.
A pitcher that both shops sell becomes one entry: the official picture, plus the years and Finnish name from finmug.
Stored: names, years, product URL, one product picture (resized). No prices, stock or conditions.
Entries whose name already exists in the same category (or whose URL is already used) are skipped, so re-running
is safe. Private use only (see CLAUDE.md).
"""
import io, json, os, re, sys, time, urllib.request

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
CATALOG = os.path.join(ROOT, "app/src/main/assets/catalog.json")
IMG_DIR = os.path.join(ROOT, "app/src/main/assets/catalog-img")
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


def products(shop):
    out = []
    for page in range(1, 10):
        batch = json.loads(get(f"{shop}/products.json?limit=250&page={page}"))["products"]
        if not batch:
            break
        out += batch
    return out


def split_title(title):
    """'1.1L Muumikaadin: Uimahuone (2020–)' -> ('Muumikaadin', 'Uimahuone', '2020–')"""
    t = re.sub(r"^\s*[\d.,]+\s*(?:l|cl|dl)\s+", "", title, flags=re.I)
    m = re.match(r"\s*([^:]+):\s*(.+?)\s*(?:\(([^)]*\d{4}[^)]*)\))?\s*$", t)
    if not m:
        return None
    return m.group(1).strip(), m.group(2).strip(), (m.group(3) or "").strip()


def years_of(span):
    years = [int(y) for y in re.findall(r"\d{4}", span)]
    if not years:
        return {}
    open_end = span.rstrip().endswith(("-", "–"))
    e = {"year": min(years), "ongoing": open_end}
    if not open_end:
        e["yearEnd"] = max(years)
    return e


def size_of(title):
    m = re.search(r"(\d+(?:[.,]\d+)?)\s*(l|cl|dl|mm|cm)\b", title, re.I)
    if not m:
        return None
    n, unit = m.group(1).replace(",", "."), m.group(2).lower()
    return f"{n} {'L' if unit == 'l' else unit}"


cat = json.load(open(CATALOG, encoding="utf-8"))
items = cat["items"]
have = {(i["category"], norm(i["name"])) for i in items}
have_urls = {i.get("moreUrl") for i in items if i.get("moreUrl")}


def next_id(prefix):
    n = max([int(i["id"][1:]) for i in items + new if i["id"].startswith(prefix) and i["id"][1:].isdigit()] or [0])
    return f"{prefix}{n + 1:03d}"


new = []          # entries to add
pictures = {}     # id -> image URL

# ---- 1. finmug.fi: Finnish listing, English product pages ----
FM = "https://finmug.fi"
FI_KINDS = {"muumikaadin": ("Kanne", "k", "pitcher"), "muumi tarjoilukulho": ("Bolle", "b", "serving bowl"),
            "muumi tarjoiluvati": ("Tallerken", "p", "serving dish"), "muumilautanen": ("Tallerken", "p", None)}
# finmug's own English names for the same pitchers the official shop sells, plus one title finmug left in Swedish.
# Matched by hand from the official descriptions (same size and picture), never guessed from a similar name.
ALIASES = {"moomin house": "Moominhouse", "twilight moment": "Moment of twilight",
           "afternoon in the lounge": "Afternoon in parlor", "äventyr stor": "Adventure large"}
english = {p["id"]: p for p in products(FM + "/en")}
finmug = {}       # (category, norm english name) -> entry
for p in products(FM):
    parts = split_title(p["title"])
    if not parts:
        continue
    kind = FI_KINDS.get(parts[0].lower())
    if kind is None:
        continue
    if parts[0].lower() == "muumilautanen" and p.get("product_type") != "Muut poistuneet":
        continue  # ordinary plates were imported before
    category, prefix, label = kind
    en = english.get(p["id"])
    if en is None:
        print("no English title, skipped:", p["title"])
        continue
    en_parts = split_title(en["title"]) or parts
    name = re.sub(r",\s*", " ", en_parts[1]).strip()
    name = ALIASES.get(name.lower(), name)
    if label and label != "pitcher":
        name = f"{name} {label}"
    e = {"name": name, "category": category, "nameFi": re.sub(r",\s*", " ", parts[1]).strip(), **years_of(parts[2] or en_parts[2])}
    size = size_of(p["title"])
    if size:
        e["otherNames"] = [f"{name} {label or 'plate'} {size}"]
    e["moreUrl"] = f"{FM}/en/products/{en['handle']}"
    e["source"] = "finmug.fi"
    e["_prefix"] = prefix
    if p.get("images"):
        e["_img"] = p["images"][0]["src"]
    e["_size"] = size
    finmug.setdefault((category, norm(name)), []).append(e)

# Two different pieces with the same name (Family 0.6 L from 2005, Family 1.1 L from 2024): the size tells them apart.
merged = {}
for key, group in finmug.items():
    if len(group) == 1:
        merged[key] = group[0]
        continue
    for e in group:
        e["name"] = f"{e['name']} {e['_size'] or e.get('year', '')}".strip()
        e["nameFi"] = f"{e['nameFi']} {e['_size'] or ''}".strip()
        merged[(e["category"], norm(e["name"]))] = e
finmug = merged

# ---- 2. moominarabia.com: current pitchers and serving bowls, official pictures ----
MA = "https://www.moominarabia.com"
for p in products(MA):
    ptype = p.get("product_type")
    title = p["title"]
    if ptype == "Jugs":
        if re.search(r"\b100\s*cl\b", title, re.I):
            continue  # glass pitchers, left out
        category, prefix, label = "Kanne", "k", "pitcher"
        name = re.sub(r"(?i)^moomin pitcher\s*", "", title)
    elif ptype == "Serving Bowls":
        category, prefix = "Bolle", "b"
        label = "dipping bowl" if "dipping" in title.lower() else "serving bowl"
        name = re.sub(r"(?i)^moomin (mini dipping bowl|serving bowl)\s*", "", title)
    else:
        continue
    size = size_of(name)
    name = re.sub(r"(?i)\b\d+(?:[.,]\d+)?\s*(l|cl|mm|cm)\b", "", name)
    name = re.sub(r"\s+", " ", name).strip(" ,")
    if label != "pitcher":
        name = f"{name} {label}"
    name = name[:1].upper() + name[1:]
    key = (category, norm(name))
    e = finmug.pop(key, None) or {}
    e.update({"name": e.get("name", name), "category": category, "moreUrl": f"{MA}/products/{p['handle']}",
              "source": "moominarabia.com" + (" + finmug.fi" if e else ""), "_prefix": prefix})
    if size:
        e["otherNames"] = sorted(set(e.get("otherNames", []) + [f"{name} {label} {size}"]))
    if p.get("images"):
        e["_img"] = p["images"][0]["src"]  # the official picture wins
    if "year" not in e or e.get("yearEnd"):
        # sold in the official shop today, so still in production whatever older listings say (e.g. Ancestor)
        e.pop("yearEnd", None)
        e["ongoing"] = True
    finmug[("ma",) + key] = e

# ---- 3. new ids, skipping what the catalog already has ----
for e in finmug.values():
    key = (e["category"], norm(e["name"]))
    if key in have or e["moreUrl"] in have_urls:
        continue
    have.add(key)
    e.pop("_size", None)
    e["id"] = next_id(e.pop("_prefix"))
    pictures[e["id"]] = e.pop("_img", None)
    new.append(e)

new.sort(key=lambda e: e["id"])
for e in new:
    print(e["id"], e["category"], "|", e["name"], "|", e.get("nameFi", ""), "|", e.get("year", ""), e.get("yearEnd", ""), "|", e["source"])
print("new entries:", len(new), {c: sum(1 for e in new if e["category"] == c) for c in ("Kanne", "Bolle", "Tallerken")})

if not dry:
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
    order = ["id", "name", "otherNames", "nameFi", "category", "year", "yearEnd", "ongoing", "moreUrl", "source"]
    items += [{k: e[k] for k in order if k in e} for e in new]
    cat["version"] = cat.get("version", 1) + 1
    cat["note"] = cat["note"].rstrip(".") + ". Pitchers, serving bowls and other discontinued plates: moominarabia.com and finmug.fi."
    with open(CATALOG, "w", encoding="utf-8") as f:
        json.dump(cat, f, ensure_ascii=False, indent=1)
    print("written, catalog version", cat["version"])
