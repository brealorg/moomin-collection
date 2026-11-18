"""Links the catalog to Moomin Arabia's shop (moominarabia.com) and takes the shop's Finnish and Norwegian names.

  python3 -I tools/sync_moomin_arabia.py <download dir> [--fetch] [--dry-run]

--fetch downloads /products.json in English, /no-no/ and /fi-fi/ (Shopify's public product list; robots.txt
allows it) into <download dir>; without it the files already there are used.

For every tableware product (mugs, mini mugs, plates, bowls, pitchers) the script finds the catalog entry it is:
  1. by the shop handle in the entry's moreUrl, else
  2. by the motif name (the title without "Moomin mug 0,3L") against the entry's name/other names, same kind.
A match gets "shopIds" (so the app knows the product) and, where the entry has none, the shop's Finnish name
("nameFi"); the shop's Norwegian name goes to tools/names_arabia.json for add_norwegian_names.py.
Products that match nothing are listed; MANUAL links them by hand, IGNORE marks ones that are not catalog items
(for example gift boxes of two mugs already in the catalog). Every other product id (towels, bags...) goes to
"knownShopIds", so the app's weekly check only reports tableware that came out after this run.
"""
import glob, json, os, re, sys, time, urllib.request

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
CATALOG = os.path.join(ROOT, "app/src/main/assets/catalog.json")
NAMES_OUT = os.path.join(ROOT, "tools/names_arabia.json")
UA = "Mozilla/5.0 (X11; Linux x86_64) MummiCatalogBot/1.0"
SHOP = "https://www.moominarabia.com"
LOCALES = {"en": "", "no": "/no-no", "fi": "/fi-fi"}
args = [a for a in sys.argv[1:] if not a.startswith("--")]
if not args:
    sys.exit(__doc__)
DL = args[0]
dry = "--dry-run" in sys.argv

KIND = {"Mugs": "Kopp", "Cups": "Kopp", "Mini Mugs": "MiniKopp", "Minimugs": "MiniKopp", "Plates": "Tallerken",
        "Mini plates": "Tallerken", "Bowls": "Bolle", "Serving Bowls": "Bolle", "Serving Bowls & Platters": "Bolle",
        "Jugs": "Kanne"}
# Words that name the kind of thing, not the motif, in the three languages.
BRANDS = {"moomin", "mummi", "muumi", "muumit"}
TYPE_WORDS = set("""mug mugs cup tea mini minimug plate saucer bowl serving dipping pitcher platter pasta oval
 kopp tekopp minikopp bolle asjett miniasjett minitallerken tallerken skål dyppeskål serveringsskål mugge karaffel fat
 pastatallerken muki teemuki minimuki kuppi kulho lautanen minilautanen pikkulautanen kaadin dippikulho tarjoilukulho
 pastakulho ovaali""".split())
SIZE = re.compile(r"^\d+(?:[.,]\d+)?(?:l|cl|ml|cm|mm)?$", re.I)

# product id -> catalog id, for matches the names cannot make (checked by hand, 2026-11-18: the shop's current
# colour versions; the Norwegian retailers name the same mugs, see tools/names_no.json)
MANUAL = {
    15153600823673: "m128",  # Moominpappa grey
    15153601380729: "m129",  # Hemulen yellow
    15153605640569: "m070",  # Snufkin green
    15153607770489: "m075",  # Tooticky violet
    15153609474425: "m083",  # Thingumy and Bob green
    15153609802105: "m089",  # Moomintroll grass-green
    15153610228089: "m099",  # Snorkmaiden lila
    15153613209977: "m106",  # Fillyjonk grey
    15153616945529: "m145",  # Sniff blue
    15309076693369: "m178",  # Love 30 anniversary Limited Edition
    15309077348729: "m178",  # Love 30
}
# product ids that are not catalog items of their own
IGNORE = {
    15153617928569, 15153617994105,  # glass pitchers (left out by the owner, see import_jugs_serving.py)
    15153627595129, 15153627890041, 15387438252409, 15493009310073, 15493009342841,  # Haru dinnerware line, not in the catalog
    15309063389561,  # mini mug blind box (one of several existing mini mugs)
    15309079183737,  # Sweethearts & Loving Care 2pc: the two mugs m179 and m180 in one box
}
# products the catalog lacks: added as new entries (with the shop's picture, description and names)
ADD = {
    15428429611385,  # Moomin bowl 15cm Summer dance
    15493021761913,  # Moomin mug 0,4L Love beige (m131 is the pink 0.4 l Love)
}
IMG_DIR = os.path.join(ROOT, "app/src/main/assets/catalog-img")
PREFIX = {"Kopp": "m", "MiniKopp": "n", "Tallerken": "p", "Bolle": "b", "Kanne": "k"}


def key(s):
    """Lowercase words; "ABC Ä" and "ABC A" stay different."""
    return re.sub(r"[^\w]+", " ", s.lower()).strip()


def loose(s):
    """For name matching: no "the", no spaces or hyphens ("Moominhouse" = "Moomin house", "Too-ticky" = "Tooticky")."""
    return re.sub(r"^the ", "", key(s)).replace(" ", "")


def motif(title):
    """'Moomin mug 0,3L Winternight glow' -> 'Winternight glow'; None when nothing is left."""
    t = re.sub(r",\s*Beams$", "", title.strip())
    t = re.sub(r"\s+\d+\s*(?:pc|pcs|stk|kpl)\.?$", "", t, flags=re.I)
    t = t.replace("´", "'").replace("\xa0", " ")
    t = re.sub(r"(\d)\s+(l|cl|ml|cm|mm)\b", r"\1\2", t, flags=re.I)      # "0,4 l" -> "0,4l"
    t = re.sub(r"([a-zäöå])(\d+(?:[.,]\d+)?(?:l|cl|ml|cm|mm))\b", r"\1 \2", t, flags=re.I)   # "lautanen19cm"
    words = t.split()
    if words and words[0].lower() in BRANDS:          # only the first word: "Moomin mug 0,3L Moomin house"
        words.pop(0)
    while words and (words[0].lower().strip(",") in TYPE_WORDS or SIZE.match(words[0].strip(","))):
        words.pop(0)
    name = " ".join(words).strip(" ,-–")
    # a title that does not follow the pattern ("Mummi på eventyr – Flytter kopp 0,3L") gives no name
    if not name or any(SIZE.match(w) and re.search(r"\d", w) for w in name.split()) or any(w.lower() in TYPE_WORDS - {"mini"} for w in name.split()[-2:]):
        return None
    return name[:1].upper() + name[1:]


def fetch():
    os.makedirs(DL, exist_ok=True)
    for loc, prefix in LOCALES.items():
        page = 1
        while True:
            url = f"{SHOP}{prefix}/products.json?limit=250&page={page}"
            body = urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": UA}), timeout=30).read()
            products = json.loads(body).get("products", [])
            if not products:
                break
            open(os.path.join(DL, f"{loc}-{page}.json"), "wb").write(body)
            page += 1
            time.sleep(1.5)


def load(loc):
    return {p["id"]: p for f in sorted(glob.glob(os.path.join(DL, f"{loc}-*.json"))) for p in json.load(open(f)).get("products", [])}


if "--fetch" in sys.argv:
    for f in glob.glob(os.path.join(DL, "*.json")):
        os.remove(f)
    fetch()
en, no, fi = load("en"), load("no"), load("fi")
if not en:
    sys.exit("no downloaded products; run with --fetch")

data = json.load(open(CATALOG, encoding="utf-8"))
items = data["items"]
by_id = {e["id"]: e for e in items}
by_handle = {}
for e in items:
    m = re.search(r"moominarabia\.com/(?:[a-z-]+/)?products/([^/?#]+)", e.get("moreUrl") or "")
    if m:
        by_handle[m.group(1)] = e


def names(e):
    out = {key(e["name"])} | {key(n) for n in e.get("otherNames", [])}
    # "Love 0.4l" is the motif "Love" in the bigger mug
    out |= {re.sub(r"\s*0 [34]l$", "", k) for k in list(out)}
    return {loose(k) for k in out}


def find(p, kind, m):
    if p["id"] in ADD:
        return next((e for e in items if p["id"] in e.get("addedFromShop", [])), None)
    if p["id"] in MANUAL:
        return by_id[MANUAL[p["id"]]]
    if p["handle"] in by_handle:
        return by_handle[p["handle"]]
    if not m:
        return None
    big = bool(re.search(r"0,4\s*l", p["title"], re.I))
    words = m.split()
    hits = []
    # "Moominpappa grey", "Loving Care Box": drop words from the end until the name is known
    while words and not hits:
        hits = [e for e in items if e.get("category", "Kopp") == kind and loose(" ".join(words)) in names(e)]
        if not hits:
            words = words[:-1] if len(words) > 1 else []
    if hits and len(words) < len(m.split()):
        fuzzy.append((p["title"], [e["id"] + " " + e["name"] for e in hits]))
    if len(hits) > 1 and kind == "Kopp":   # same motif in both sizes: the 0.4 l mug is the one named so
        sized = [e for e in hits if bool(re.search(r"0\.4\s*l", e["name"], re.I)) == big]
        hits = sized or hits
    return hits[0] if len(hits) == 1 else None


def add_entry(p, kind):
    """A new catalog entry from a shop product: names in three languages, description, picture."""
    import html, io
    from PIL import Image
    prefix = PREFIX[kind]
    used = {int(e["id"][1:]) for e in items if e["id"][0] == prefix and e["id"][1:].isdigit()}
    new_id = f"{prefix}{max(used) + 1:03d}"
    name = motif(p["title"])
    if kind == "Kopp" and re.search(r"0,4\s*l", p["title"], re.I):
        name += " 0.4l"
    e = {"id": new_id, "name": name, "category": kind, "addedFromShop": [p["id"]]}
    desc = re.sub(r"\s+", " ", html.unescape(re.sub(r"<[^>]+>", " ", p.get("body_html") or ""))).strip()
    if desc:
        e["description"] = desc
    e["moreUrl"] = f"{SHOP}/products/{p['handle']}"
    e["source"] = "moominarabia.com"
    if p.get("images") and not dry:
        req = urllib.request.Request(p["images"][0]["src"], headers={"User-Agent": UA})
        im = Image.open(io.BytesIO(urllib.request.urlopen(req, timeout=30).read())).convert("RGB")
        im.thumbnail((480, 480))
        im.save(os.path.join(IMG_DIR, new_id + ".jpg"), "JPEG", quality=80)
    last = max(i for i, x in enumerate(items) if x["id"][0] == prefix)
    items.insert(last + 1, e)
    by_id[new_id] = e
    print(f"  ADDED {new_id} {name!r} ({kind})")


for pid in sorted(ADD):
    if not any(pid in e.get("addedFromShop", []) for e in items):
        add_entry(en[pid], KIND[en[pid]["product_type"]])

fuzzy = []
for e in items:
    e.pop("shopIds", None)
known, unmatched, arabia_no, fi_added = [], [], {}, 0
for pid, p in sorted(en.items()):
    kind = KIND.get(p.get("product_type"))
    if kind is None or pid in IGNORE:
        known.append(pid)
        continue
    m = motif(p["title"])
    e = find(p, kind, m)
    if e is None:
        unmatched.append(p)
        continue
    e.setdefault("shopIds", []).append(pid)
    if pid in fi and not e.get("nameFi"):
        f = motif(fi[pid]["title"])
        if f and key(f) != key(m or ""):
            e["nameFi"] = f
            fi_added += 1
    if pid in no:
        n = motif(no[pid]["title"])
        if n and key(n) != key(m or "") and e["id"] not in arabia_no:
            arabia_no[e["id"]] = {"no": n, "source": f"{SHOP}/no-no/products/{no[pid]['handle']}"}

print(f"{len(en)} products: {sum(len(e.get('shopIds', [])) for e in items)} linked to {sum(1 for e in items if e.get('shopIds'))} entries, "
      f"{len(known)} not tableware, {len(unmatched)} tableware without a match; {fi_added} Finnish and {len(arabia_no)} Norwegian names")
for p in unmatched:
    print(f"  UNMATCHED {p['id']} [{p.get('product_type')}] {p['title']!r} -> motif {motif(p['title'])!r}"
          f" | no {no.get(p['id'], {}).get('title')!r} | {p['created_at'][:10]}")
for title, hit in fuzzy:
    print(f"  LOOSE {title!r} -> {hit}")
if unmatched:
    sys.exit("Tableware without a match: link it in MANUAL, add it in ADD or leave it out in IGNORE")
if not dry:
    data["knownShopIds"] = sorted(known)
    json.dump(data, open(CATALOG, "w", encoding="utf-8"), ensure_ascii=False, indent=1)
    json.dump(arabia_no, open(NAMES_OUT, "w", encoding="utf-8"), ensure_ascii=False, indent=1)
