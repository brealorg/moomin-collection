"""Map images from a browser-saved "Webpage, Complete" copy of the moomin.com mug guide to catalog ids.

  python3 -I tools/import_catalog_images.py "<saved page>.html" "<saved page>_files" [--dry-run]
  python3 -I tools/import_catalog_images.py "<saved page>.html" catalog-src-images --download

--download fetches the images named in the page from the (open) assets.moomin.com server, one at a
time with a pause, and stops at the first 403/429/5xx. assets.moomin.com/robots.txt allows all
crawlers; the www.moomin.com site itself blocks bots and is never contacted.

The saved HTML still has the original <img data-src="https://.../file.jpg"> right before each
"<h4>#N Name" heading; the browser stores the same file name in the *_files folder. Each image is
resized to max 480 px (JPEG q80) and written to app/src/main/assets/catalog-img/mNNN.jpg, where mNNN
is the id used in catalog.json. Nothing is downloaded; only local files are read.
"""
import html, os, re, sys, time, urllib.error, urllib.parse, urllib.request
from PIL import Image, ImageOps

args = [a for a in sys.argv[1:] if not a.startswith("--")]
dry = "--dry-run" in sys.argv
download = "--download" in sys.argv
UA = "MummisamlingenImporter/1.0 (private, single-user hobby app)"
page, folder = args[0], args[1]
src = open(page, errors="ignore").read()

# images are in the component block that contains the heading
blocks = re.split(r'<!-- article -->', src)
found, missing, dupes = {}, [], []
if download:
    os.makedirs(folder, exist_ok=True)
files = {f.lower(): f for f in os.listdir(folder)}


def fetch(url, dest):
    """One polite request; abort the whole run on any refusal."""
    req = urllib.request.Request(urllib.parse.quote(url, safe=":/?&=%"), headers={"User-Agent": UA})
    try:
        with urllib.request.urlopen(req, timeout=30) as r, open(dest, "wb") as out:
            out.write(r.read())
    except urllib.error.HTTPError as e:
        print(f"STOP: {e.code} for {url} - not continuing"); sys.exit(2)
    time.sleep(0.7)

for b in blocks:
    h = re.search(r"<h4>\s*#(\d+)\s", b)
    if not h:
        continue
    num = int(h.group(1))
    m = re.search(r'<img[^>]*?data-src="([^"]+)"', b, flags=re.S) or re.search(r'<img[^>]*?\ssrc="([^"]+)"', b, flags=re.S)
    if not m:
        missing.append((num, "no <img> in block")); continue
    name = os.path.basename(html.unescape(m.group(1)).split("?")[0])
    path = files.get(name.lower())
    if path is None and download and not dry:
        url = html.unescape(m.group(1))
        if url.startswith("https://assets.moomin.com/"):        # only the host whose robots.txt allows it
            fetch(url, os.path.join(folder, name)); files[name.lower()] = name; path = name
    if path is None:                      # some browsers prefix/suffix names; fall back to a contains-match
        stem = os.path.splitext(name)[0].lower()
        path = next((f for k, f in files.items() if k.startswith(stem)), None)
    if path is None:
        missing.append((num, f"{name} not in folder")); continue
    if num in found:
        dupes.append(num); continue
    found[num] = os.path.join(folder, path)

out = "app/src/main/assets/catalog-img"
if not dry:
    os.makedirs(out, exist_ok=True)
for num, p in sorted(found.items()):
    if dry:
        continue
    im = ImageOps.exif_transpose(Image.open(p)).convert("RGB")
    im.thumbnail((480, 480))
    im.save(f"{out}/m{num:03d}.jpg", "JPEG", quality=80, optimize=True)
print(f"mapped {len(found)} images; missing {len(missing)}; duplicate blocks {len(dupes)}")
for n, why in missing[:30]:
    print("  missing:", n, why)
if not dry:
    total = sum(os.path.getsize(f"{out}/{f}") for f in os.listdir(out))
    print(f"wrote {len(os.listdir(out))} files, {total/1e6:.1f} MB to {out}")
