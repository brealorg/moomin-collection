"""Build app/src/main/assets/catalog.json from locally saved source pages.

  python3 -I tools/build_catalog.py "<moomin.com guide>.html" "<finmug list>.html" [--fi "<Finnish guide>.html"]

--fi adds the Finnish mug names (field nameFi) from the Finnish version of the same guide; entries are
matched by their guide number, which is the same in both languages. It is used for the Tori search.

Facts (number, name, other names, years, season when stated explicitly) plus the short description
and article link from the moomin.com guide (private use, see CLAUDE.md). No prices. Run `-I` so nothing from the current dir is imported.
"""
import html, json, re, sys

def clean(t):
    return re.sub(r"\s+", " ", html.unescape(re.sub(r"<[^>]+>", " ", t))).strip()

# ---------- fact extraction from the short descriptions (nothing but titles/names is kept) ----------
SERIES = ("Alphabet", "Classics", "Rebel Club")          # named, repeated series only; generic phrases are noise
NOT_DESIGNERS = {"Tove Jansson", "Lars Jansson"}          # original artists, not the mug designer

def motif_sources(text):
    """Comic/novel titles the artwork is based on, as 'Title (year)'."""
    out = []
    m = re.search(r"stories?:\s*(.+?),?\s+originally published in (\d{4}) and (\d{4})", text)
    if m:
        parts = re.split(r"\s+and\s+", m.group(1), maxsplit=1)
        if len(parts) == 2:
            out += [f"{parts[0].strip()} ({m.group(2)})", f"{parts[1].strip()} ({m.group(3)})"]
    for m in re.finditer(r"(?:comic strip|comic|novel|book|picture book|short story|story|stories)\s+(?:“|\")?((?:#\d+\s+)?[A-Z][^()“”\"]{2,70}?)(?:”|\")?\s*\(((?:19|20)\d\d)\)", text):
        t = re.sub(r"^(?:by|from)\s+", "", m.group(1).strip())
        t = re.sub(r"\s+([?!])", r"\1", t)
        out.append(f"{t} ({m.group(2)})")
    uniq = []
    for o in out:
        if o not in uniq: uniq.append(o)
    return uniq

def find_designer(text):
    m = re.search(r"(?:selected|chosen|designed|created|drawn|picked) by (?:the (?:mug )?designer )?([A-Z][a-zA-ZåäöÅÄÖ]+ [A-Z][a-zA-ZåäöÅÄÖ]+)", text) \
        or re.search(r"(?:mug )?designer ([A-Z][a-zA-ZåäöÅÄÖ]+ [A-Z][a-zA-ZåäöÅÄÖ]+)", text)
    return m.group(1) if m and m.group(1) not in NOT_DESIGNERS else None

def find_series(text):
    for name in SERIES:
        if re.search(rf"\b{name}\s+(?:series|collection)\b", text):
            return name
    return None

# ---------- moomin.com (primary) ----------
args = sys.argv[1:]
FI_PATH = None
if "--fi" in args:
    i = args.index("--fi"); FI_PATH = args[i + 1]; del args[i:i + 2]
src = open(args[0], errors="ignore").read()
blocks = re.findall(r'<h4>(.*?)</h4>\s*(.*?)(?=<h4>|<h2 class="accordion-header"|</section>|$)', src, flags=re.S)
RAW_BODIES = {}
seen, rows = set(), []
for head, body in blocks:
    h = clean(head)
    m = re.match(r"#(\d+)\s+(.*)$", h)
    if not m or int(m.group(1)) in seen:      # skip non-mug headings and the duplicated #102 block
        continue
    seen.add(int(m.group(1)))
    num, rest = int(m.group(1)), m.group(2)
    y = re.search(r"\(?((?:19|20)\d\d)(?:\s*([–-])\s*((?:19|20)\d\d)?)?(?:,\s*(?:19|20)\d\d)*\)?\s*$", rest)
    start = end = None; ongoing = False; name = rest
    if y:
        start = int(y.group(1))
        if y.group(2):
            end, ongoing = (int(y.group(3)), False) if y.group(3) else (None, True)
        else:
            end = start
        name = rest[:y.start()].strip(" ,(")
    name = re.sub(r"^Mug\s+", "", name)          # "Mug Green" -> "Green"
    text = clean(body)
    # the short description (everything before the "Read more"/"Buy" links) and the article link
    desc = re.split(r"\s*(?:Read more here|Buy mug|\bBuy\b)", text)[0].strip()
    link = re.search(r'<a href="(https://www\.moomin\.com/[^"]+)"[^>]*>\s*Read more here', body)
    also = [a.group(1).strip() for a in re.finditer(r"also known as\s+[“\"“]?([^”\"”.]+)", text, flags=re.I)]
    motif = motif_sources(text)
    designer = find_designer(text)
    series = find_series(text)
    season = None
    s = re.search(r"seasonal\s+(summer|winter)\s+mug", text, flags=re.I)
    if s: season = "Sommer" if s.group(1).lower() == "summer" else "Vinter"
    rows.append({"num": num, "name": name, "start": start, "end": end, "ongoing": ongoing, "also": also, "season": season,
                 "motif": motif, "designer": designer, "series": series,
                 "desc": desc, "more": link.group(1) if link else None})

# ---------- finmug (cross-check + fills years the moomin.com headings lack) ----------
# usage: build_catalog.py <moomin.html> <finmug page> [<finmug page> ...]
fin = []
for path in args[1:]:
    ft = re.sub(r"<script.*?</script>|<style.*?</style>|<svg.*?</svg>", "", open(path, errors="ignore").read(), flags=re.S)
    for l in [l.strip() for l in html.unescape(re.sub(r"<[^>]+>", "\n", ft)).split("\n") if l.strip()]:
        m = re.match(r"Moomin [Mm]ug: (.+?) \(((?:19|20)\d\d)(?:\s*-\s*((?:19|20)\d\d)?)?\)$", l)
        if m:
            single = "-" not in l[l.rfind("("):]
            fin.append((m.group(1), int(m.group(2)), int(m.group(3)) if m.group(3) else None, single))
norm = lambda x: re.sub(r"[^a-z0-9]", "", x.lower().replace("’", ""))
mism, filled = [], []
for r in rows:
    if r["start"] is None:
        hit = [f for f in fin if norm(f[0]) == norm(r["name"])]
        if len({(h[1], h[2], h[3]) for h in hit}) == 1:        # only an unambiguous match
            _, a, b, single = hit[0]
            r["start"], r["end"], r["ongoing"] = a, (a if single else b), (not single and b is None)
            filled.append((r["num"], r["name"], a, b))
        continue
    for name, a, b, single in fin:
        if r["start"] == a and norm(r["name"]) in norm(name) and not r["ongoing"] and r["end"] != (a if single else b):
            mism.append((r["num"], r["name"], r["start"], r["end"], name, a, b))

# ---------- years the guide headings lack but a saved page states outright ----------
# number -> (first year, still sold, where it says so). Only facts stated in the text; nothing is inferred.
YEAR_FACTS = {
    179: (2026, True, "moomin.com article 'Love in Every Moment' (2.12.2025): Sweethearts and Loving Care from 21 January 2026"),
    182: (2026, True, "Finnish guide: Lomakuumetta (Holiday Rush) opens the 2026 summer collection"),
    180: (2026, True, "moomin.com article 'Love in Every Moment' (2.12.2025): Sweethearts and Loving Care from 21 January 2026"),
    178: (2026, True, "moomin.com guide: 'In 2026, Moomin Arabia dedicated the mug's anniversary year to love'"),
    189: (2026, True, "moomin.com guide: Gift of Love 'marks the 2026 seasonal collection'"),
    # Not stated per mug. The guide lists mugs in launch order (no exception among the 189 entries), and these sit
    # between #182 (2026) and #188 (Moomin's Day mug 2026), so they are 2026 by position.
    183: (2026, True, "derived: guide order, between #182 and #188 (both 2026)"),
    184: (2026, True, "derived: guide order, between #182 and #188 (both 2026)"),
    185: (2026, True, "derived: guide order, between #182 and #188 (both 2026)"),
    186: (2026, True, "derived: guide order, between #182 and #188 (both 2026)"),
    187: (2026, True, "derived: guide order, between #182 and #188 (both 2026)"),
}
for r in rows:
    fact = YEAR_FACTS.get(r["num"])
    if fact and r["start"] is None:
        r["start"], r["end"], r["ongoing"] = fact[0], None, fact[1]

# ---------- what Norwegian shops call the mug (kitchn.no product titles saved by the user, 2026-11) ----------
# number -> Finn search words. A distinctive word stands alone ("hufsa"); a common word ("fred", "kjærlighet") gets
# "mummi OR mummikopp" in front, or it would match anything. Only mugs the shop listed are here.
_G = "(mummi OR mummikopp) "
FINN_QUERY = {
    10: _G + "fred", 132: _G + "fred", 12: _G + "kjærlighet", 131: _G + "kjærlighet",
    28: "hufsa", 30: "tufsla vifsla", 83: "tufsla vifsla", 31: "tooticki", 75: "tooticki", 34: "hattifnattene",
    38: "mymlen", 54: "mymlens mamma", 61: "mummi flytter", 68: "mummihuset", 76: "stamfaren",
    81: "tro mot opprinnelsen", 84: "trollmannen", 86: _G + "vennskap", 90: _G + "ninni", 97: _G + "sov godt",
    100: _G + "misa", 146: "bisamrotta", 161: "venner for alltid", 162: "familietid",
    178: _G + "kjærlighet 30 år", 179: _G + "kjærester", 180: _G + "omtanke", 182: _G + "ferieklar",
    184: "rebel club", 185: "talk it all out", 186: "party queue", 187: "boss lady", 189: "kjærlighetsgave",
}

# ---------- Finnish names (same guide numbers) ----------
fi_names = {}
if FI_PATH:
    ft = re.sub(r"<script.*?</script>|<style.*?</style>|<svg.*?</svg>", "", open(FI_PATH, errors="ignore").read(), flags=re.S)
    for l in [l.strip() for l in html.unescape(re.sub(r"<[^>]+>", "\n", ft)).split("\n") if l.strip()]:
        m = re.match(r"^#(\d+)\s+(.+)$", l)
        if not m or int(m.group(1)) in fi_names:
            continue
        rest = m.group(2)
        rest = re.sub(r"\s*\(?(?:19|20)\d\d(?:\s*[–-]\s*(?:(?:19|20)\d\d)?)?(?:,\s*(?:19|20)\d\d)*\)?\s*$", "", rest).strip(" ,(")
        rest = re.sub(r"\s+(?:19|20)[\do]{2}(?:\s*[–-]\s*(?:(?:19|20|2o)[\do]{2})?)?$", "", rest).strip(" ,(")   # the source has typos like "2o23"
        rest = re.sub(r"^Muki\s+", "", rest)       # "Muki Vihreä" -> "Vihreä" (like "Mug Green" -> "Green")
        if rest:
            fi_names[int(m.group(1))] = rest

items = []
for r in rows:
    e = {"id": f"m{r['num']:03d}", "name": r["name"], "category": "Kopp"}
    if r["num"] in fi_names: e["nameFi"] = fi_names[r["num"]]
    if r["num"] in FINN_QUERY: e["finnQuery"] = FINN_QUERY[r["num"]]
    if r["also"]: e["otherNames"] = r["also"]
    if r["start"]: e["year"] = r["start"]
    if r["end"] and r["end"] != r["start"]: e["yearEnd"] = r["end"]
    if r["ongoing"]: e["ongoing"] = True
    if r["season"]: e["season"] = r["season"]
    if r["motif"]: e["motifSource"] = "; ".join(r["motif"])
    if r["designer"]: e["designer"] = r["designer"]
    if r["series"]: e["series"] = r["series"]
    if r["desc"]: e["description"] = r["desc"]
    if r["more"]: e["moreUrl"] = r["more"]
    e["source"] = "moomin.com mug guide"
    items.append(e)

out = {"version": 1, "note": "Facts only (name, other names, years). Source: moomin.com mug guide; numbering is not official.", "items": items}
json.dump(out, open("app/src/main/assets/catalog.json", "w"), ensure_ascii=False, indent=1)
print(f"{len(items)} items; with year {sum('year' in i for i in items)}; season {sum('season' in i for i in items)}; otherNames {sum('otherNames' in i for i in items)}; ongoing {sum('ongoing' in i for i in items)}")
print(f"finnQuery {sum('finnQuery' in i for i in items)}")
print(f"nameFi {sum('nameFi' in i for i in items)}")
print(f"description {sum('description' in i for i in items)}; moreUrl {sum('moreUrl' in i for i in items)}")
print(f"motifSource {sum('motifSource' in i for i in items)}; designer {sum('designer' in i for i in items)}; series {sum('series' in i for i in items)}")
print("no year:", [i['name'] for i in items if 'year' not in i])
print("seasons:", [(i['id'], i['name'], i['season']) for i in items if 'season' in i])
print("years filled from finmug:", filled)
print("finmug year mismatches:", mism)
