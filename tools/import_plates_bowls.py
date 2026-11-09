"""Add Moomin plates (p###), bowls (b###) and mini mugs (n###) to app/src/main/assets/catalog.json.

  python3 -I tools/import_plates_bowls.py [--no-images]

Source: the official Moomin Arabia shop https://www.moominarabia.com (Shopify; robots.txt allows
/collections and /products, only cart/checkout/admin are disallowed). We read the public
collections/<plates|bowls|minimugs>/products.json (3 requests) and download one product image per
entry from cdn.shopify.com with a pause between requests. Private use only (see CLAUDE.md).

Only facts the shop states are stored: name (from the product title), description (product text),
moreUrl (product page), series (only when the text says "from the X collection"), year (only when
the text states a release year for the plate itself). Everything else stays unset. Existing items
are never touched; entries already present (same moreUrl) are skipped, so re-running is safe.
Sets/boxes combining several pieces (mug + plate, blind boxes, loving-care box) are skipped.
"""
import html, io, json, os, re, sys, time, urllib.request
from PIL import Image, ImageOps

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
CATALOG = os.path.join(ROOT, "app/src/main/assets/catalog.json")
IMG_DIR = os.path.join(ROOT, "app/src/main/assets/catalog-img")
SHOP = "https://www.moominarabia.com"
UA = "MummiCatalogBot/1.0"  # generic client name; the longer UA string got HTTP 429 from the shop
SOURCE = "moominarabia.com"
COLLECTIONS = [("plates", "Tallerken", "p"), ("bowls", "Bolle", "b"), ("minimugs", "MiniKopp", "n")]
SKIP = re.compile(r"\bset mug\b|blindbox|\bbox\b", re.I)
no_images = "--no-images" in sys.argv


def get(url):
    req = urllib.request.Request(url, headers={"User-Agent": UA})
    with urllib.request.urlopen(req, timeout=30) as r:
        data = r.read()
    time.sleep(1.0)
    return data


def text(body):
    t = html.unescape(re.sub(r"<[^>]+>", " ", body or ""))
    t = t.replace("‚Äô", "’").replace("‚Äú", "“").replace("‚Äù", "”")  # mojibake in some bodies
    return re.sub(r"\s+", " ", t).strip()


def short_name(title):
    n = re.sub(r"^Moomin\s+(dining\s+|pasta\s+)?(mini\s*plate|plate|saucer|bowl|mini\s*mug|minimug)\s*", "", title, flags=re.I)
    n = re.sub(r"^(set\s+)?\d+\s?(cm|mm|cl)\s+", "", n, flags=re.I)
    n = re.sub(r"\s+", " ", n).strip()
    return n[:1].upper() + n[1:]


def kind_size(title):
    m = re.search(r"Moomin\s+(.*?)\s+(\d+\s?(?:cm|mm|cl))", title, re.I)
    return (m.group(1) + " " + m.group(2).replace(" ", "")) if m else title


cat = json.load(open(CATALOG, encoding="utf-8"))
have = {i.get("moreUrl") for i in cat["items"] if i.get("moreUrl")}
added = {"Tallerken": 0, "Bolle": 0, "MiniKopp": 0}
imgs = 0
for coll, category, prefix in COLLECTIONS:
    prods = json.loads(get(f"{SHOP}/collections/{coll}/products.json?limit=250"))["products"]
    todo = [p for p in prods if not SKIP.search(p["title"])]
    names = [short_name(p["title"]) for p in todo]
    n = sum(1 for i in cat["items"] if i["id"].startswith(prefix))
    for p, nm in zip(todo, names):
        url = f"{SHOP}/products/{p['handle']}"
        if url in have:
            continue
        if names.count(nm) > 1:  # same motif in several shapes/sizes: say which
            nm = f"{nm} ({kind_size(p['title'])})"
        body = text(p["body_html"])
        e = {"id": f"{prefix}{n + 1:03d}", "name": nm, "category": category}
        y = re.search(r"released in ((?:19|20)\d\d)|Collector.s plates ((?:19|20)\d\d)", body)
        if y:
            e["year"] = int(y.group(1) or y.group(2))
        s = re.search(r"from the (Moomin [A-Z][\w ]+?) collection", body)
        if s:
            e["series"] = s.group(1)
        if body:
            e["description"] = body
        e["moreUrl"] = url
        e["source"] = SOURCE
        if not no_images and p["images"]:
            dest = os.path.join(IMG_DIR, e["id"] + ".jpg")
            try:
                im = Image.open(io.BytesIO(get(p["images"][0]["src"])))
                im = ImageOps.exif_transpose(im).convert("RGB")
                im.thumbnail((480, 480))
                im.save(dest, "JPEG", quality=80)
                imgs += 1
            except Exception as ex:
                print("image failed", e["id"], ex)
        cat["items"].append(e)
        n += 1
        added[category] += 1
cat["note"] = cat["note"].rstrip(".") + ". Plates, bowls and mini mugs: moominarabia.com shop."
with open(CATALOG, "w", encoding="utf-8") as f:
    json.dump(cat, f, ensure_ascii=False, indent=1)
print("added", added, "images", imgs)
