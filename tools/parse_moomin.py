"""Parse a locally saved moomin.com mug-guide page into raw records (facts only).

Usage: python3 -I tools/parse_moomin.py <saved.html>  > raw_moomin.json
No prose from the page is kept - only number, name, years and facts we can read deterministically.
"""
import html, json, re, sys

src = open(sys.argv[1], errors="ignore").read()

# decade section titles (accordion buttons) and the h4 entries, in document order
tokens = []
for m in re.finditer(r'<h4>(.*?)</h4>\s*(.*?)(?=<h4>|<h2 class="accordion-header"|</section>|$)', src, flags=re.S):
    tokens.append((m.start(), m.group(1), m.group(2)))

def clean(t): 
    return re.sub(r"\s+", " ", html.unescape(re.sub(r"<[^>]+>", " ", t))).strip()

records = []
for _, head, body in tokens:
    h = clean(head)
    m = re.match(r"#(\d+)\s+(.*)$", h)
    if not m:
        continue
    num, rest = int(m.group(1)), m.group(2)
    # years at the end: 1990–1993, 2017, 2020–, or (2020)
    y = re.search(r"\(?((?:19|20)\d\d)(?:\s*[–-]\s*((?:19|20)\d\d)?)?\)?\s*$", rest)
    start = end = None
    ongoing = False
    name = rest
    if y:
        start = int(y.group(1))
        if "–" in y.group(0) or "-" in y.group(0):
            if y.group(2): end = int(y.group(2))
            else: ongoing = True
        else:
            end = start
        name = rest[: y.start()].strip(" ,(")
    text = clean(body)
    also = []
    for a in re.finditer(r"also known as\s+[“\"“]?([^”\"”.]+)", text, flags=re.I):
        also.append(a.group(1).strip())
    d = re.search(r"designed by ([A-ZÅÄÖ][\w\.\- ]+?)(?:[,.]| and | for | in )", text)
    low = (name + " " + text).lower()
    season = "Sommer" if re.search(r"\bsummer\b", low) else "Vinter" if re.search(r"\bwinter\b|\bchristmas\b", low) else None
    records.append({
        "number": num, "name": name, "yearStart": start, "yearEnd": end, "ongoing": ongoing,
        "otherNames": also, "designer": d.group(1).strip() if d else None, "season": season,
        "textLen": len(text),
    })

json.dump(records, sys.stdout, ensure_ascii=False, indent=1)
