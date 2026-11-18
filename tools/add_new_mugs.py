"""Adds mugs that came out after the saved moomin.com guide (which ends at #189), by hand, from Moomin Arabia's shop.

  python3 -I tools/add_new_mugs.py [--dry-run]

Facts only, as the shop and Norwegian retailers state them; the picture is the shop's first product photo, resized
like the other catalog pictures. Private use only (see CLAUDE.md). Ids go on from m190; re-running replaces them.
"""
import io, json, os, sys, urllib.request
from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
CATALOG = os.path.join(ROOT, "app/src/main/assets/catalog.json")
IMG_DIR = os.path.join(ROOT, "app/src/main/assets/catalog-img")
UA = "Mozilla/5.0 (X11; Linux x86_64) MummiCatalogBot/1.0"
dry = "--dry-run" in sys.argv

ENTRIES = [
    # moominarabia.com/products/moomin-mug-0-3l-winternight-glow (en), /fi-fi/... "Talviyön hehku",
    # /no-no/... "Vinternattsglød"; kitchn.no article "Vinternattsglød – ny samlekopp fra Moomin Arabia (2026)":
    # in Moomin Arabia's shop-in-shops from October 2026.
    dict(id="m190", name="Winternight glow", nameFi="Talviyön hehku", category="Kopp", year=2026,
         ongoing=True, motifSource="Moominland Midwinter; Tove Jansson's gouache for a French edition (1972)",
         description="In the Moominland Midwinter book, Moomintroll experiences the wonders and whims of winter for the first "
                     "time and meets Too-ticky, Little My, and the Groke. The mug is faithful to Tove Jansson's original, which "
                     "she painted for a French edition of the book. A collaboration with the Moomin Museum in Finland.",
         moreUrl="https://www.moominarabia.com/products/moomin-mug-0-3l-winternight-glow", source="moominarabia.com",
         image="https://cdn.shopify.com/s/files/1/0920/1637/8233/files/1086436_Moomin_mug_0_3L_Winternight_glow_A-1x1-eCom-01.jpg"),
]

data = json.load(open(CATALOG, encoding="utf-8"))
ids = {e["id"] for e in ENTRIES}
items = [e for e in data["items"] if e["id"] not in ids]
for entry in ENTRIES:
    e = {k: v for k, v in entry.items() if k != "image"}
    # keep mugs together: insert after the last m### entry
    last = max(i for i, x in enumerate(items) if x["id"].startswith("m"))
    items.insert(last + 1, e)
    print("add", e["id"], e["name"])
    if not dry:
        req = urllib.request.Request(entry["image"], headers={"User-Agent": UA})
        im = Image.open(io.BytesIO(urllib.request.urlopen(req, timeout=30).read())).convert("RGB")
        im.thumbnail((480, 480))
        im.save(os.path.join(IMG_DIR, e["id"] + ".jpg"), "JPEG", quality=80)
        print("  picture", im.size)
if not dry:
    data["items"] = items
    json.dump(data, open(CATALOG, "w", encoding="utf-8"), ensure_ascii=False, indent=1)
