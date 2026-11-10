"""Second plate import: plates the first script missed (it only read the shop's `plates` collection).

  python3 -I tools/import_more_plates.py [--dry-run]

Sources (both Shopify shops; robots.txt allows /products.json and /collections/*/products.json):
  1. https://www.moominarabia.com/products.json   product types Plates, Mini plates, Platters
  2. https://finnstyle.com/collections/arabia-moomin-plates/products.json   (has the 2025 seasonal plate
     "Beach Day", which the Arabia shop no longer lists)
Only facts the shops state are stored (name from title, description, product URL, year printed in the
title). Single-letter alphabet plates, sets, glass snack plates are skipped. Entries whose name already
exists as a plate (any p###) are skipped, so re-running is safe. Private use only (see CLAUDE.md).
"""
import html, io, json, os, re, sys, time, urllib.request
from PIL import Image, ImageOps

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


def text(body):
    t = html.unescape(re.sub(r"<[^>]+>", " ", body or ""))
    return re.sub(r"\s+", " ", t).strip()


def norm(n):
    return re.sub(r"[^a-z0-9]+", " ", n.lower()).strip()


def name_arabia(title):
    n = re.sub(r"^Moomin\s+(dining\s+|oval\s+|serving\s+)?(mini\s*plate|plate|saucer)\s*", "", title, flags=re.I)
    n = re.sub(r"^\d+([.,]\d+)?\s?(cm|mm)\s+", "", n, flags=re.I)
    return n[:1].upper() + n[1:]


def name_finn(title):
    n = re.sub(r"^Arabia Moomin\s+", "", title)
    n = re.sub(r"\s*(Seasonal\s+)?(Plate|Saucer)\s*$", "", n, flags=re.I)
    return re.sub(r"\s+20\d\d$", "", n).strip()


cat = json.load(open(CATALOG, encoding="utf-8"))
have_urls = {i.get("moreUrl") for i in cat["items"] if i.get("moreUrl")}
have_names = {norm(i["name"]) for i in cat["items"] if i["category"] == "Tallerken"}
n = max(int(i["id"][1:]) for i in cat["items"] if i["id"].startswith("p"))

cands = []  # (name, title, url, body, year, image_url, source)
arabia = []
for page in range(1, 8):
    ps = json.loads(get(f"https://www.moominarabia.com/products.json?limit=250&page={page}"))["products"]
    if not ps:
        break
    arabia += ps
for p in arabia:
    if p["product_type"] not in ("Plates", "Mini plates", "Platters"):
        continue
    t = p["title"].replace("´", "'")
    if re.search(r"\bset\b|\bbox\b|glass|platter 24x32|haru", t, re.I):
        continue
    nm = name_arabia(t)
    if len(nm) <= 2 or re.fullmatch(r"[A-Z]", nm.split()[-1]) and len(nm.split()) == 1:
        continue
    kind = re.sub(r"\s+", " ", re.search(r"Moomin\s+(.*?)\s+\d", t).group(1)) if re.search(r"Moomin\s+(.*?)\s+\d", t) else "plate"
    size = (re.search(r"(\d+[.,]?\d*\s?(?:cm|mm))", t) or [None, ""])[1].replace(" ", "")
    cands.append((nm, f"{kind} {size}".strip(), f"https://www.moominarabia.com/products/{p['handle']}",
                  text(p["body_html"]), (re.search(r"\b(20\d\d)\b", t) or [None, None])[1],
                  p["images"][0]["src"] if p["images"] else None, "moominarabia.com"))
for p in json.loads(get("https://finnstyle.com/collections/arabia-moomin-plates/products.json?limit=250"))["products"]:
    t = p["title"]
    if re.search(r"glass|haru|serving|saucer|snack|fillyjonk", t, re.I):
        continue
    ym = re.search(r"\b(20\d\d)\b", t)
    cands.append((name_finn(t), "plate", f"https://finnstyle.com/products/{p['handle']}", text(p["body_html"]),
                  ym.group(1) if ym else None, p["images"][0]["src"] if p["images"] else None, "finnstyle.com"))

added = 0
seen = set(have_names)
for nm, kind, url, body, year, img, source in cands:
    key = norm(nm)
    if url in have_urls:
        continue
    if key in seen and source == "moominarabia.com":
        # Same name already in the catalog (often another size, e.g. 15cm saucer vs 19cm plate): keep both, tell sizes apart.
        nm = f"{nm} ({kind})"
        key = norm(nm)
    if key in seen:
        continue
    if source == "finnstyle.com" and not year and any(k.startswith(key.split()[0]) for k in seen):
        continue  # the Arabia shop already lists this plate under its colour name
    # same motif in several sizes: say which
    dup = [c for c in cands if norm(c[0]) == key]
    label = f"{nm} ({kind})" if len(dup) > 1 and not nm.endswith(")") else nm
    if norm(label) in seen:
        continue
    seen.add(key if len(dup) == 1 else norm(label))
    n += 1
    e = {"id": f"p{n:03d}", "name": label, "category": "Tallerken"}
    if year:
        e["year"] = int(year)
    if body:
        e["description"] = body
    e["moreUrl"] = url
    e["source"] = source
    print(e["id"], label, year or "", source)
    if not dry:
        if img:
            try:
                im = Image.open(io.BytesIO(get(img)))
                im = ImageOps.exif_transpose(im).convert("RGB")
                im.thumbnail((480, 480))
                im.save(os.path.join(IMG_DIR, e["id"] + ".jpg"), "JPEG", quality=80)
            except Exception as ex:
                print("image failed", e["id"], ex)
        cat["items"].append(e)
    added += 1
if not dry:
    with open(CATALOG, "w", encoding="utf-8") as f:
        json.dump(cat, f, ensure_ascii=False, indent=1)
print("added", added)
