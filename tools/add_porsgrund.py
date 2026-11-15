"""Adds Porsgrunds Porselænsfabrik's Moomin line ("Moomin by Porsgrund", 2018-) to the catalog, by hand.

  python3 -I tools/add_porsgrund.py [--dry-run]

Only what a source confirms (checked 2026-11-15):
  - Christmas balls, 299 kr in a gift box; a new ball each year from 2018 (press releases on mynewsdesk.com,
    3 Norske Design Group: 2018-09-18 launch, 2019-10-21 "Fun in the snow", 2020-10-29 skiing, 2021-10-15
    "Moomin on ice").
  - "Snorkfrøken strikker", art. 353-119049, EAN 7026580561666, 6.5 x 8.5 cm (multitrend.no product page).
  - Tea-light lanterns in the Nordic Light series, 2019 (press release 2019-10-08); names from porsgrund.com's
    former product pages "Lyslykt Sommer i Mummidalen" / "Lyslykt Venner i Mummidalen".
The 2018 launch had seven balls that the sources do not name, so they are left out; the owner adds the ones she
has with "Add to catalog". Pictures: only the multitrend product shot exists online; the others have none.
Private use only (see CLAUDE.md).
"""
import io, json, os, sys, urllib.request

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
CATALOG = os.path.join(ROOT, "app/src/main/assets/catalog.json")
IMG_DIR = os.path.join(ROOT, "app/src/main/assets/catalog-img")
UA = "Mozilla/5.0 (X11; Linux x86_64) MummiCatalogBot/1.0"
dry = "--dry-run" in sys.argv
BALL = {"category": "Annet", "series": "Porsgrund Christmas balls", "maker": "Porsgrund", "finnQuery": "porsgrund mummi julekule"}
LANTERN = {"category": "Annet", "series": "Porsgrund lanterns", "maker": "Porsgrund", "finnQuery": "porsgrund mummi lyslykt"}
ENTRIES = [
    dict(id="g001", name="Snorkmaiden knitting", otherNames=["Snorkfrøken strikker", "Mummi julekule Snorkfrøken strikker", "353-119049"],
         description="Porsgrund porcelain Christmas ball, 6.5 x 8.5 cm: Snorkmaiden knits by a campfire while curious Hattifatteners gather around.",
         moreUrl="https://www.multitrend.no/mummi-julekule-snorkfroken-strikker-porsgrund-porselen/cat-p/c/p10518553", **BALL),
    dict(id="g002", name="Fun in the snow", otherNames=["Årets Mummi julekule 2019"], year=2019,
         description="Porsgrund's Moomin Christmas ball of the year 2019.",
         moreUrl="https://www.mynewsdesk.com/no/3-norske-design-group/pressreleases/aarets-mummi-julekule-fra-porsgrunds-porselaensfabrik-2929105", **BALL),
    dict(id="g003", name="Ski trip", otherNames=["Lille My tar Mummitrollet og Snorkfrøken med på skitur", "Årets Mummi julekule 2020"], year=2020,
         description="Porsgrund's Moomin Christmas ball of the year 2020: Little My takes Moomintroll and Snorkmaiden skiing.",
         moreUrl="https://www.mynewsdesk.com/no/3-norske-design-group/news/aarets-mummijulekule-fra-porsgrunds-porselaensfabrik-er-snart-her-413951", **BALL),
    dict(id="g004", name="Moomin on ice", otherNames=["Mummitrollet og Lille My på isen", "Årets Mummi julekule 2021"], year=2021,
         description="Porsgrund's Moomin Christmas ball of the year 2021: Moomintroll and Little My playing on the ice.",
         moreUrl="https://www.mynewsdesk.com/no/3-norske-design-group/pressreleases/aarets-mummi-julekule-fra-porsgrunds-porselaensfabrik-3136523", **BALL),
    dict(id="g005", name="Summer in Moominvalley (lantern)", otherNames=["Lyslykt Sommer i Mummidalen", "Flowerfield"], year=2019,
         description="Tea-light lantern in thin tinted porcelain, Porsgrund's Nordic Light series, made with Moomin Characters.",
         moreUrl="https://www.mynewsdesk.com/no/3-norske-design-group/pressreleases/aarets-julegave-til-alle-moomin-fans-fra-porsgrunds-porselaensfabrik-2928941", **LANTERN),
    dict(id="g006", name="Friends in Moominvalley (lantern)", otherNames=["Lyslykt Venner i Mummidalen", "Friendship"], year=2019,
         description="Tea-light lantern in thin tinted porcelain, Porsgrund's Nordic Light series, made with Moomin Characters.",
         moreUrl="https://www.mynewsdesk.com/no/3-norske-design-group/pressreleases/aarets-julegave-til-alle-moomin-fans-fra-porsgrunds-porselaensfabrik-2928941", **LANTERN),
]
PICTURES = {"g001": "https://asset1-327a.kxcdn.com/w768384/DataImage.ashx/ee26220e-10608726"}

cat = json.load(open(CATALOG, encoding="utf-8"))
have = {i["id"] for i in cat["items"]}
new = [e | {"source": "Porsgrund (press releases, retailers)"} for e in ENTRIES if e["id"] not in have]
for e in new:
    print(e["id"], e["name"], e.get("year", ""))
if not dry and new:
    from PIL import Image, ImageOps
    for id_, url in PICTURES.items():
        if id_ in {e["id"] for e in new}:
            raw = urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": UA}), timeout=30).read()
            im = ImageOps.exif_transpose(Image.open(io.BytesIO(raw))).convert("RGBA")
            im = Image.alpha_composite(Image.new("RGBA", im.size, (255, 255, 255, 255)), im).convert("RGB")
            im.thumbnail((480, 480))
            im.save(os.path.join(IMG_DIR, id_ + ".jpg"), "JPEG", quality=80)
    cat["items"] += new
    cat["version"] = cat.get("version", 1) + 1
    cat["note"] = cat["note"].rstrip(".") + ". Porsgrund's Moomin Christmas balls and lanterns: by hand from press releases."
    with open(CATALOG, "w", encoding="utf-8") as f:
        json.dump(cat, f, ensure_ascii=False, indent=1)
    print("written, catalog version", cat["version"])
