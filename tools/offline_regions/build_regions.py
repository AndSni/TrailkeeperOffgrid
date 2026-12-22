#!/usr/bin/env python3
"""Builds android/app/src/main/assets/offline_regions.json (schema 3).

Dev-time tool, Python 3 stdlib only. It downloads Natural Earth 1:10m
admin-0 countries and admin-1 states/provinces (public domain), reads the
shapefiles with a small built-in reader and writes the offline map areas.
The app makes no network request for this data.

Usage: python3 -I build_regions.py [--out PATH]
See README.md for the rules.
"""
import argparse
import json
import math
import os
import re
import struct
import sys
import unicodedata
import urllib.request
import zipfile

HERE = os.path.dirname(os.path.abspath(__file__))
CACHE = os.path.join(HERE, ".cache")
DEFAULT_OUT = os.path.normpath(os.path.join(
    HERE, "..", "..", "android", "app", "src", "main", "assets", "offline_regions.json"))
BASE_URL = "https://naciscdn.org/naturalearth/10m/cultural/"
DATASETS = ("ne_10m_admin_0_countries", "ne_10m_admin_1_states_provinces")

# Same numbers as OfflineEstimate.kt (K/data/OfflineEstimate.kt).
MIN_ZOOM, MAX_ZOOM, RASTER_MAX_ZOOM = 4, 14, 6
TILE_LIMIT = 200_000

SEP = " \u2013 "
CLUSTER_KM = 300.0        # parts closer than this stay with the country
MIN_FAR_KM2 = 100.0       # smaller far clusters (remote islets) are dropped
MIN_RING_KM2 = 1.0        # smaller rings are ignored for boxes
LAT_MAX = 85.05
MAX_CELLS = 150
GROUP_ABOVE = 100         # more admin-1 units than this: group by "region"
MAX_GROUPS = 40

NAME_FIX = {
    "United States of America": "United States",
    "Czech Republic": "Czechia",
    "Republic of Serbia": "Serbia",
    "The Bahamas": "Bahamas",
    "Democratic Republic of the Congo": "DR Congo",
    "Republic of the Congo": "Congo",
    "United Republic of Tanzania": "Tanzania",
    "Ivory Coast": "C\u00f4te d'Ivoire",
    "People's Republic of China": "China",
    "East Timor": "Timor-Leste",
    "The Gambia": "Gambia",
    "Turkish Republic of Northern Cyprus": "Northern Cyprus",
}
# Far cluster labels: (ADM0_A3, computed label) -> better name. The computed
# label is the admin-1 name with most overlap, or a compass word.
LABEL_FIX = {
    ("MYS", "Sarawak"): "Borneo",
    ("ESP", "Las Palmas"): "Canary Islands",
    ("ZAF", "Western Cape"): "Prince Edward Islands",
    ("CHL", "Valpara\u00edso"): "Easter Island",
    ("NOR", "Nordland"): "Jan Mayen",
    ("SYC", "Coralline Seychelles"): "Outer Islands",
    ("FRA", "Guadeloupe"): "Guadeloupe and Martinique",
    ("RUS", "Chukotka Autonomous Okrug"): "Chukotka (east of 180\u00b0)",
    ("FJI", "Northern"): "Eastern Islands",
    ("KIR", "east"): "Line Islands",
}
# Countries whose grouped regions are prefixed with the NE "geonunit" (UK nations).
GEO_PREFIX = {"GBR"}
# Crimea and Sevastopol belong to Ukraine (internationally recognised borders).
# NE lists them under Russia; main() moves the admin-1 units and the admin-0 ring.
CRIMEA_UNITS = {"Autonomous Republic of Crimea", "Sevastopol"}
CRIMEA_BOX = (32.3, 44.2, 36.8, 46.4)
# The main (unlabelled) cluster is the one holding this point, not the largest.
MAIN_POINT = {"MYS": (101.7, 3.1), "KIR": (173.0, 1.4)}
# Antarctica, claims, bases, reefs and leased areas: no use for trail maps.
SKIP_ADM0 = {"ATA", "ATF", "SGS", "HMD", "BJN", "SER", "SCR", "KAB", "CSI", "PGA",
             "SPI", "CLP", "IOA", "ESB", "USG", "BRI", "CNM", "KAS", "WSB", "BRT",
             "UMI", "ATC"}
# Natural Earth "Seven seas" entries get a continent here.
SEVEN_SEAS = {"SYC": "Africa", "MUS": "Africa", "SHN": "Africa", "MDV": "Asia",
              "IOT": "Asia"}


# ---------------------------------------------------------------- tile count
def _x(lon, n):
    return (lon + 180.0) / 360.0 * n


def _y(lat, n):
    l = min(max(lat, -85.0511), 85.0511)
    return (1.0 - math.asinh(math.tan(math.radians(l))) / math.pi) / 2.0 * n


def _clamp(v, lo, hi):
    return min(max(v, lo), hi)


def tile_count(w, s, e, n_, z):
    n = 2.0 ** z
    x1 = _clamp(math.floor(_x(w, n)), 0.0, n - 1)
    x2 = _clamp(math.ceil(_x(e, n)) - 1, 0.0, n - 1)
    y1 = _clamp(math.floor(_y(n_, n)), 0.0, n - 1)
    y2 = _clamp(math.ceil(_y(s, n)) - 1, 0.0, n - 1)
    return int(max(0.0, x2 - x1 + 1) * max(0.0, y2 - y1 + 1))


def tiles(box):
    w, s, e, n = box
    total = 0
    for z in range(MIN_ZOOM, MAX_ZOOM + 1):
        c = tile_count(w, s, e, n, z)
        total += c
        if z <= RASTER_MAX_ZOOM:
            total += c
    return total


def round_out(box):
    w, s, e, n = box
    return (max(-180.0, math.floor(w * 100) / 100), max(-LAT_MAX, math.floor(s * 100) / 100),
            min(180.0, math.ceil(e * 100) / 100), min(LAT_MAX, math.ceil(n * 100) / 100))


def fits(box):
    return tiles(round_out(box)) <= TILE_LIMIT


# ------------------------------------------------------------------ download
def fetch(name):
    d = os.path.join(CACHE, name)
    shp = os.path.join(d, name + ".shp")
    if not os.path.exists(shp):
        os.makedirs(d, exist_ok=True)
        zpath = os.path.join(CACHE, name + ".zip")
        if not os.path.exists(zpath):
            print("downloading", BASE_URL + name + ".zip", file=sys.stderr)
            req = urllib.request.Request(BASE_URL + name + ".zip",
                                         headers={"User-Agent": "offline-regions-build"})
            with urllib.request.urlopen(req, timeout=120) as r, open(zpath + ".part", "wb") as f:
                f.write(r.read())
            os.replace(zpath + ".part", zpath)
        with zipfile.ZipFile(zpath) as z:
            for m in z.namelist():
                if os.path.basename(m) == m and m.startswith(name):  # no paths
                    z.extract(m, d)
    return d, name


def ne_version(d, name):
    p = os.path.join(d, name + ".VERSION.txt")
    return open(p).read().strip() if os.path.exists(p) else "unknown"


# ------------------------------------------------------------ shapefile read
def read_dbf(path):
    d = open(path, "rb").read()
    count = struct.unpack("<I", d[4:8])[0]
    hl, rl = struct.unpack("<HH", d[8:12])
    fields, p = [], 32
    while d[p] != 0x0D:
        fields.append((d[p:p + 11].split(b"\0")[0].decode("ascii"), d[p + 16]))
        p += 32
    rows = []
    for i in range(count):
        rec, o, row = d[hl + i * rl:hl + (i + 1) * rl], 1, {}
        for name, ln in fields:
            row[name] = rec[o:o + ln].decode("utf-8", "replace").replace("\0", "").strip()
            o += ln
        rows.append(row)
    return rows


def read_shp(path):
    """Returns one list of rings per record; a ring is a list of (lon, lat).
    Only polygon shapes (types 5, 15, 25). Holes are dropped (clockwise = outer)."""
    d = open(path, "rb").read()
    pos, out = 100, []
    while pos < len(d):
        clen = struct.unpack(">i", d[pos + 4:pos + 8])[0] * 2
        c = d[pos + 8:pos + 8 + clen]
        pos += 8 + clen
        st = struct.unpack("<i", c[:4])[0]
        if st == 0:
            out.append([])
            continue
        if st not in (5, 15, 25):
            raise ValueError("not a polygon shapefile: type %d" % st)
        nparts, npts = struct.unpack("<ii", c[36:44])
        parts = list(struct.unpack("<%di" % nparts, c[44:44 + 4 * nparts]))
        o = 44 + 4 * nparts
        flat = struct.unpack("<%dd" % (2 * npts), c[o:o + 16 * npts])
        pts = list(zip(flat[0::2], flat[1::2]))
        parts.append(npts)
        rings = []
        for a, b in zip(parts, parts[1:]):
            ring = pts[a:b]
            if len(ring) >= 4 and _signed_area(ring) < 0:
                rings.append(ring)
        out.append(rings)
    return out


def _signed_area(ring):
    s = 0.0
    for (x1, y1), (x2, y2) in zip(ring, ring[1:] + ring[:1]):
        s += x1 * y2 - x2 * y1
    return s / 2.0


# ------------------------------------------------------------------ geometry
class Ring:
    __slots__ = ("pts", "box", "km2")

    def __init__(self, pts):
        self.pts = pts
        xs = [p[0] for p in pts]
        ys = [p[1] for p in pts]
        self.box = (min(xs), min(ys), max(xs), max(ys))
        mid = math.radians((self.box[1] + self.box[3]) / 2)
        self.km2 = abs(_signed_area(pts)) * 111.32 ** 2 * math.cos(mid)


def union(boxes):
    return (min(b[0] for b in boxes), min(b[1] for b in boxes),
            max(b[2] for b in boxes), max(b[3] for b in boxes))


def gap_km(a, b):
    """Distance in km between two boxes (0 when they overlap)."""
    dx = max(0.0, a[0] - b[2], b[0] - a[2])
    lo, hi = max(a[1], b[1]), min(a[3], b[3])
    if lo <= hi:                       # overlap in latitude
        dy, lat = 0.0, (lo + hi) / 2
    else:                              # gap between the boxes
        dy = lo - hi
        lat = (lo + hi) / 2
    return math.hypot(dx * 111.32 * math.cos(math.radians(lat)), dy * 111.32)


def overlap(a, b):
    w = min(a[2], b[2]) - max(a[0], b[0])
    h = min(a[3], b[3]) - max(a[1], b[1])
    return w * h if w > 0 and h > 0 else 0.0


def _seg_hits_box(p, q, box):
    x0, y0, x1, y1 = box
    dx, dy = q[0] - p[0], q[1] - p[1]
    t0, t1 = 0.0, 1.0
    for pp, qq in ((-dx, p[0] - x0), (dx, x1 - p[0]), (-dy, p[1] - y0), (dy, y1 - p[1])):
        if pp == 0:
            if qq < 0:
                return False
        else:
            t = qq / pp
            if pp < 0:
                if t > t1:
                    return False
                t0 = max(t0, t)
            else:
                if t < t0:
                    return False
                t1 = min(t1, t)
    return True


def _inside(pt, ring):
    x, y = pt
    c = False
    for (x1, y1), (x2, y2) in zip(ring, ring[1:] + ring[:1]):
        if (y1 > y) != (y2 > y) and x < (x2 - x1) * (y - y1) / (y2 - y1) + x1:
            c = not c
    return c


def has_land(cell, rings):
    x0, y0, x1, y1 = cell
    for r in rings:
        b = r.box
        if b[2] < x0 or b[0] > x1 or b[3] < y0 or b[1] > y1:
            continue
        pts = r.pts
        for x, y in pts:
            if x0 <= x <= x1 and y0 <= y <= y1:
                return True
        for p, q in zip(pts, pts[1:]):
            if _seg_hits_box(p, q, cell):
                return True
        if _inside((x0, y0), pts):
            return True
    return False


def compass(dx, dy):
    """8-way compass name for an offset (dx east, dy north); None if tiny."""
    if abs(dx) < 1e-9 and abs(dy) < 1e-9:
        return None
    a = math.degrees(math.atan2(dy, dx)) % 360
    names = ["east", "north-east", "north", "north-west", "west", "south-west", "south", "south-east"]
    return names[int(((a + 22.5) % 360) // 45)]


def wrap_dlon(a, b):
    d = (a - b + 180.0) % 360.0 - 180.0
    return d


# -------------------------------------------------------------------- naming
def slug(name):
    s = unicodedata.normalize("NFKD", name).encode("ascii", "ignore").decode()
    s = re.sub(r"[^a-z0-9]+", "-", s.lower()).strip("-")
    return s or "area"


def sort_key(name):
    """Accent-free, case-free, numbers in natural order ("part 2" before "part 10")."""
    t = unicodedata.normalize("NFKD", name).encode("ascii", "ignore").decode().lower()
    return re.sub(r"\d+", lambda m: m.group().zfill(6), t)


def fix_name(n):
    return NAME_FIX.get(n, n)


# ------------------------------------------------------------------- splitting
def cell_label(cell, box):
    """Compass word of a cell inside box: thirds in each direction."""
    w, s_, e, n = box
    fx = ((cell[0] + cell[2]) / 2 - w) / (e - w)
    fy = (n - (cell[1] + cell[3]) / 2) / (n - s_)
    col = "west" if fx < 1 / 3 else "east" if fx > 2 / 3 else ""
    row = "north" if fy < 1 / 3 else "south" if fy > 2 / 3 else ""
    return "-".join(x for x in (row, col) if x) or "central"


def grid_split(box, rings):
    """Splits box into the fewest land cells that each fit the tile limit.
    Returns [(label, cell_box)]. Cells without land of [rings] are dropped.
    Equal compass labels get a number, north-west to south-east."""
    w, s, e, n = box
    for total in range(2, MAX_CELLS + 1):
        best = None
        for nx in range(1, total + 1):
            if total % nx:
                continue
            ny = total // nx
            land = []
            ok = True
            for r in range(ny):
                for c in range(nx):
                    cell = (w + (e - w) * c / nx, n - (n - s) * (r + 1) / ny,
                            w + (e - w) * (c + 1) / nx, n - (n - s) * r / ny)
                    if not fits(cell):
                        if not has_land(cell, rings):
                            continue
                        ok = False
                        break
                    if not has_land(cell, rings):
                        continue
                    land.append(cell)
                if not ok:
                    break
            if ok and land and (best is None or len(land) < len(best)):
                best = land
        if best:
            labels = [cell_label(c, box) for c in best]
            if max(labels.count(x) for x in labels) > 3:   # too many alike: plain numbers
                return [("part %d" % (i + 1), c) for i, c in enumerate(best)]
            out = []
            count = {}
            for lab, cell in zip(labels, best):
                if labels.count(lab) > 1:
                    count[lab] = count.get(lab, 0) + 1
                    lab = "%s %d" % (lab, count[lab])
                out.append((lab, cell))
            return out
    raise RuntimeError("cannot split %r into %d cells" % (box, MAX_CELLS))


def tight(cell, rings):
    """Shrinks the cell to the part of it that touches the given rings' boxes."""
    hit = [r.box for r in rings if overlap(r.box, cell) > 0 or has_land(cell, [r])]
    if not hit:
        return cell
    u = union(hit)
    return (max(cell[0], u[0]), max(cell[1], u[1]), min(cell[2], u[2]), min(cell[3], u[3]))


# ---------------------------------------------------------------------- build
def cluster(rings):
    """Single-linkage clusters of rings, gap below CLUSTER_KM."""
    rs = [r for r in rings if r.km2 >= MIN_RING_KM2] or sorted(rings, key=lambda r: -r.km2)[:1]
    parent = list(range(len(rs)))

    def find(i):
        while parent[i] != i:
            parent[i] = parent[parent[i]]
            i = parent[i]
        return i

    order = sorted(range(len(rs)), key=lambda i: rs[i].box[0])
    for ai, i in enumerate(order):
        for j in order[ai + 1:]:
            if rs[j].box[0] - rs[i].box[2] > 40:   # too far east at any latitude we use
                break
            if gap_km(rs[i].box, rs[j].box) < CLUSTER_KM:
                parent[find(j)] = find(i)
    groups = {}
    for i in range(len(rs)):
        groups.setdefault(find(i), []).append(rs[i])
    return list(groups.values())


def build_country(adm0, rings, units):
    """Returns the list of top-level entries for one country.
    Each entry: dict(name, box, regions=[(name, box)])."""
    cname = fix_name(adm0["NAME_EN"] or adm0["ADMIN"])
    clusters = cluster(rings)
    info = []
    for cl in clusters:
        info.append({"rings": cl, "box": union([r.box for r in cl]),
                     "km2": sum(r.km2 for r in cl)})
    info.sort(key=lambda c: -c["km2"])
    pt = MAIN_POINT.get(adm0["ADM0_A3"])
    if pt:
        for k, c in enumerate(info):
            b = c["box"]
            if b[0] <= pt[0] <= b[2] and b[1] <= pt[1] <= b[3]:
                info.insert(0, info.pop(k))
                break
    main = info[0]
    keep = [main] + [c for c in info[1:] if c["km2"] >= MIN_FAR_KM2]
    mc = ((main["box"][0] + main["box"][2]) / 2, (main["box"][1] + main["box"][3]) / 2)

    # name the far clusters
    for c in keep[1:]:
        best, bo = None, 0.0
        for u in units:
            o = sum(overlap(r.box, c["box"]) for r in u["rings"])
            if o > bo:
                best, bo = u["name"], o
        if best and sort_key(best) != sort_key(cname):
            c["label"] = best
        else:
            cc = ((c["box"][0] + c["box"][2]) / 2, (c["box"][1] + c["box"][3]) / 2)
            c["label"] = compass(wrap_dlon(cc[0], mc[0]), cc[1] - mc[1]) or "far"
    for c in keep[1:]:
        c["label"] = LABEL_FIX.get((adm0["ADM0_A3"], c["label"]), c["label"])
    seen = {}
    for c in keep[1:]:
        seen.setdefault(sort_key(c["label"]), []).append(c)
    for group in seen.values():
        if len(group) > 1 or any(sort_key(c["label"]) == sort_key(cname) for c in group):
            ref = main if len(group) == 1 else group[0]
            for c in group[(0 if len(group) == 1 else 1):]:
                cc = ((c["box"][0] + c["box"][2]) / 2, (c["box"][1] + c["box"][3]) / 2)
                rc = ((ref["box"][0] + ref["box"][2]) / 2, (ref["box"][1] + ref["box"][3]) / 2)
                c["label"] += " (%s)" % (compass(wrap_dlon(cc[0], rc[0]), cc[1] - rc[1]) or "far")
    entries = []
    for k, c in enumerate(keep):
        name = cname if k == 0 else cname + SEP + c["label"]
        entries.append(make_entry(name, c, units, adm0["ADM0_A3"] in GEO_PREFIX))
    return entries


def group_units(units, prefix_geo=False):
    if len(units) <= GROUP_ABOVE:
        return units
    groups = {}
    for u in units:
        groups.setdefault((u["geo"] if prefix_geo else "", u["group"] or u["name"]), []).append(u)
    if len(groups) < 2 or len(groups) > MAX_GROUPS:
        return units
    out = []
    for (geo, g), us in groups.items():
        out.append({"name": group_name(geo, g), "rings": [r for u in us for r in u["rings"]],
                    "group": g, "geo": geo})
    return out


def group_name(geo, region):
    """UK style: "Scotland - Eastern", "Wales - East" (not "East Wales")."""
    if not geo or region == geo:
        return region
    if region.endswith(" " + geo):
        region = region[:-len(geo) - 1]
    return geo + SEP + region


def unit_leaves(prefix, rings):
    """Leaf boxes [(name, box)] of one area. It stays one leaf when it fits.
    Else far island groups become own leaves ("north islands") and the main
    part is cut by grid_split."""
    box = union([r.box for r in rings])
    if fits(box):
        return [(prefix, round_out(box))]
    cls = sorted(({"rings": cl, "box": union([r.box for r in cl]),
                   "km2": sum(r.km2 for r in cl)} for cl in cluster(rings)),
                 key=lambda c: -c["km2"])
    main = cls[0]
    far = [c for c in cls[1:] if c["km2"] >= MIN_FAR_KM2]
    mc = ((main["box"][0] + main["box"][2]) / 2, (main["box"][1] + main["box"][3]) / 2)
    parts = [(prefix, main)]
    labels = []
    for c in far:
        cc = ((c["box"][0] + c["box"][2]) / 2, (c["box"][1] + c["box"][3]) / 2)
        labels.append((compass(wrap_dlon(cc[0], mc[0]), cc[1] - mc[1]) or "far") + " islands")
    for k, (c, lab) in enumerate(zip(far, labels)):
        if labels.count(lab) > 1:
            lab = "%s %d" % (lab, labels[:k].count(lab) + 1)
        parts.append((prefix + SEP + lab, c))
    out = []
    for nm, c in parts:
        if fits(c["box"]):
            out.append((nm, round_out(c["box"])))
        else:
            for label, cell in grid_split(c["box"], c["rings"]):
                out.append((nm + SEP + label, round_out(tight(cell, c["rings"]))))
    return out


def make_entry(name, c, units, prefix_geo=False):
    box = round_out(c["box"])
    entry = {"name": name, "box": box, "regions": []}
    if tiles(box) <= TILE_LIMIT:
        return entry
    cb = c["box"]
    mine = []
    for u in group_units(units, prefix_geo):
        rs = [r for r in u["rings"] if r.km2 >= MIN_RING_KM2] or u["rings"][:1]
        rs = [r for r in rs if cb[0] <= (r.box[0] + r.box[2]) / 2 <= cb[2]
              and cb[1] <= (r.box[1] + r.box[3]) / 2 <= cb[3]]
        if rs:
            mine.append({"name": u["name"], "rings": rs})
    regs = []
    if len(mine) >= 2:
        for u in mine:
            regs.extend(unit_leaves(name + SEP + u["name"], u["rings"]))
    else:
        regs.extend(unit_leaves(name, c["rings"]))
    entry["regions"] = regs
    return entry


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", default=DEFAULT_OUT)
    args = ap.parse_args()

    d0, n0 = fetch(DATASETS[0])
    d1, n1 = fetch(DATASETS[1])
    v0, v1 = ne_version(d0, n0), ne_version(d1, n1)
    a0 = read_dbf(os.path.join(d0, n0 + ".dbf"))
    g0 = read_shp(os.path.join(d0, n0 + ".shp"))
    a1 = read_dbf(os.path.join(d1, n1 + ".dbf"))
    g1 = read_shp(os.path.join(d1, n1 + ".shp"))

    units_by = {}
    for row, rings in zip(a1, g1):
        if not rings:
            continue
        nm = row["name_en"] or row["name"]
        if not nm:                       # offshore stubs without a name
            continue
        a3 = row["adm0_a3"]
        if a3 == "RUS" and nm in CRIMEA_UNITS:       # see README, "Crimea"
            a3 = "UKR"
        units_by.setdefault(a3, []).append({
            "name": nm, "type": row["type_en"], "group": row["region"],
            "geo": row["geonunit"], "rings": [Ring(r) for r in rings]})
    for a3, us in list(units_by.items()):
        # Same name and type twice (one unit in several records): merge.
        merged = {}
        for u in us:
            m = merged.setdefault((u["name"], u["type"]), u)
            if m is not u:
                m["rings"] = m["rings"] + u["rings"]
        us = list(merged.values())
        # Same name, different types (city and province): keep the type.
        names = [u["name"] for u in us]
        for u in us:
            if names.count(u["name"]) > 1 and u["type"]:
                u["name"] = "%s (%s)" % (u["name"], u["type"])
        units_by[a3] = us

    # Crimea: the admin-0 polygon sits in Russia; give it to Ukraine.
    rings_by = {}
    for row, rings in zip(a0, g0):
        rings_by[row["ADM0_A3"]] = list(rings)
    rus = rings_by.get("RUS", [])
    crimea = [r for r in rus if Ring(r).box[0] >= CRIMEA_BOX[0] and Ring(r).box[1] >= CRIMEA_BOX[1]
              and Ring(r).box[2] <= CRIMEA_BOX[2] and Ring(r).box[3] <= CRIMEA_BOX[3]]
    rings_by["RUS"] = [r for r in rus if not any(r is c for c in crimea)]
    rings_by["UKR"] = rings_by.get("UKR", []) + crimea

    out, countries = [], 0
    for row in a0:
        a3 = row["ADM0_A3"]
        rings = rings_by[a3]
        if a3 in SKIP_ADM0 or not rings:
            continue
        cont = row["CONTINENT"]
        if cont.startswith("Seven"):
            cont = SEVEN_SEAS.get(a3, "Oceania")
        if cont == "Antarctica":
            continue
        countries += 1
        for e in build_country(row, [Ring(r) for r in rings], units_by.get(a3, [])):
            e["continent"] = cont
            out.append(e)

    # unique names, ids; stable order
    used_names, used_ids = set(), set()

    def uniq(name):
        n, k = name, 2
        while n.lower() in used_names:
            n = "%s (%d)" % (name, k)
            k += 1
        used_names.add(n.lower())
        return n

    def uid(name):
        i, k = slug(name), 2
        base = i
        while i in used_ids:
            i = "%s-%d" % (base, k)
            k += 1
        used_ids.add(i)
        return i

    out.sort(key=lambda e: (e["continent"], sort_key(e["name"])))
    stats = {"leaves": 0, "max": (0, ""), "withregions": 0, "regionleaves": 0, "far": 0, "grid": 0}
    js = []
    for e in out:
        e["name"] = uniq(e["name"])
        item = {"id": uid(e["name"]), "name": e["name"], "continent": e["continent"],
                "bbox": list(e["box"])}
        if SEP in e["name"]:
            stats["far"] += 1
        leaves = []
        if e["regions"]:
            stats["withregions"] += 1
            item["regions"] = []
            for rname, rbox in sorted(e["regions"], key=lambda r: sort_key(r[0])):
                rname = uniq(rname)
                item["regions"].append({"id": uid(rname), "name": rname, "bbox": list(rbox)})
                leaves.append((rname, rbox))
                stats["regionleaves"] += 1
                if rname.count(SEP) > e["name"].count(SEP) + 1:
                    stats["grid"] += 1
        else:
            leaves.append((e["name"], e["box"]))
        for nm, bx in leaves:
            t = tiles(bx)
            assert t <= TILE_LIMIT, (nm, t)
            stats["leaves"] += 1
            if t > stats["max"][0]:
                stats["max"] = (t, nm)
        js.append(item)

    note = ("Offline map areas. Natural Earth 1:10m admin-0 countries and admin-1 "
            "states/provinces, version %s (public domain, naturalearthdata.com), built by "
            "tools/offline_regions/build_regions.py. Overseas parts are own entries. "
            "An entry over the tile limit has regions. bbox is [west, south, east, north]."
            % (v0 if v0 == v1 else v0 + "/" + v1))
    doc = {"schema": 3, "note": note, "quick": [], "countries": js}
    text = json.dumps(doc, ensure_ascii=False, separators=(",", ":")) + "\n"
    with open(args.out, "w", encoding="utf-8", newline="\n") as f:
        f.write(text)
    print("countries (NE units used): %d" % countries)
    print("top-level entries: %d (far-part entries: %d, with regions: %d)"
          % (len(js), stats["far"], stats["withregions"]))
    print("region entries: %d (grid parts: %d)" % (stats["regionleaves"], stats["grid"]))
    print("leaves (downloadable entries): %d" % stats["leaves"])
    print("max leaf tiles: %d (%s)" % stats["max"])
    print("json bytes: %d" % len(text.encode("utf-8")))


if __name__ == "__main__":
    main()
