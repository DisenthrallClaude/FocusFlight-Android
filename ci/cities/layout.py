#!/usr/bin/env python3
"""
Procedural stylised-city layouts for the P9/P10 takeoff shot (pure Python: shapely + earcut).

Each city = coastlines (fractal, with straight sea-walls where a port / runway needs them), a street grid of
blocks whose building heights fall off from one or more CBDs, an airport (runway, taxiway, apron, terminal),
bridges, piers with containers, and a camera. Output: one JSON per city that `build_city.py` (Blender) turns
into geometry + Cycles frames + a GLB, plus a quick painter's-algorithm preview PNG for framing checks.

Units: metres, x east, y north, z up.
"""
import json, math, random, sys, os
import numpy as np
from shapely.geometry import Polygon, Point, LineString, box, MultiPolygon
from shapely.affinity import rotate as srot, translate as stra
from shapely.ops import unary_union
import mapbox_earcut as earcut

W, H = 1080, 2340

# ----------------------------------------------------------------------------- coast

def fractal(ctrl, rough, iters, rng):
    """Midpoint displacement on a closed polygon. rough[i] scales the edge ctrl[i] -> ctrl[i+1]."""
    pts = [(np.array(p, float), r) for p, r in zip(ctrl, rough)]
    amp0 = 0.16
    for it in range(iters):
        out = []
        n = len(pts)
        for i in range(n):
            a, ra = pts[i]; b, _ = pts[(i + 1) % n]
            out.append((a, ra))
            d = b - a; L = np.linalg.norm(d)
            if L < 25: continue
            nrm = np.array([-d[1], d[0]]) / L
            off = rng.gauss(0, 1) * amp0 * L * ra * (0.62 ** it)
            out.append(((a + b) / 2 + nrm * off, ra))
        pts = out
    arr = np.array([p for p, _ in pts])
    # one Chaikin pass to round off spikes
    sm = []
    for i in range(len(arr)):
        a = arr[i]; b = arr[(i + 1) % len(arr)]
        sm.append(0.75 * a + 0.25 * b); sm.append(0.25 * a + 0.75 * b)
    return np.array(sm)

def landmass(ctrl_km, rough, rng, iters=6):
    ctrl = [(x * 1000, y * 1000) for x, y in ctrl_km]
    pts = fractal(ctrl, rough, iters, rng)
    p = Polygon(pts).buffer(0)
    if isinstance(p, MultiPolygon): p = max(p.geoms, key=lambda g: g.area)
    return p

def rect(cx, cy, w, d, rot):
    return srot(box(cx - w / 2, cy - d / 2, cx + w / 2, cy + d / 2), rot, origin=(cx, cy))

# ----------------------------------------------------------------------------- city

class City:
    def __init__(self, name, seed):
        self.name = name; self.rng = random.Random(seed); self.seed = seed
        self.lands = []      # shapely polygons
        self.cbds = []       # (x, y, R, hmax)
        self.excl = []       # polygons where no blocks go
        self.buildings = []  # [cx, cy, w, d, h, rot, z0, mat]
        self.blocks = []     # [cx, cy, w, d, rot]
        self.parks = []      # [cx, cy, w, d, rot]
        self.runway = None
        self.bridges = []
        self.piers = []      # [cx, cy, w, d, rot]
        self.containers = [] # [cx, cy, w, d, h, rot, z0]
        self.breakwaters = []
        self.towers = []     # lighthouse etc [x, y, r, h]
        self.clouds = []     # [x, y, z, sx, sy, sz, rot]
        self.cam = None
        self.screen = {}
        self.landmarks = []

    def add_land(self, ctrl_km, rough, iters=6):
        self.lands.append(landmass(ctrl_km, rough, self.rng, iters))

    def reclaim(self, poly):
        """Union a man-made platform (runway / port) into the land it touches."""
        for i, l in enumerate(self.lands):
            if l.intersects(poly.buffer(200)):
                u = unary_union([l, poly])
                if isinstance(u, MultiPolygon): u = max(u.geoms, key=lambda g: g.area)
                self.lands[i] = u; return
        self.lands.append(poly)

    def airport(self, cx, cy, heading_deg, length=3000, width=60, side=1):
        rot = 90 - heading_deg  # shapely rotation is CCW from +x; heading is CW from north
        cx, cy = cx * 1000, cy * 1000
        self.runway = dict(cx=cx, cy=cy, len=length, wid=width, rot=rot, side=side)
        nx, ny = -math.sin(math.radians(rot)), math.cos(math.radians(rot))
        plat = rect(cx + nx * side * 120, cy + ny * side * 120, length + 360, 360, rot)
        self.reclaim(plat)
        self.excl.append(rect(cx + nx * side * 150, cy + ny * side * 150, length + 420, 470, rot))
        dx, dy = math.cos(math.radians(rot)), math.sin(math.radians(rot))
        # touchdown point ~ 30 % along the runway: the destination marker
        self.airport_pt = (cx - dx * length * 0.18, cy - dy * length * 0.18)

    def bridge(self, a_km, b_km, width=34, clear=38, pylons=True):
        self.bridges.append(dict(a=[a_km[0] * 1000, a_km[1] * 1000], b=[b_km[0] * 1000, b_km[1] * 1000], width=width, clear=clear, pylons=pylons))

    def pier(self, x_km, y_km, heading_deg, length, width=70, containers=True):
        rot = 90 - heading_deg
        dx, dy = math.cos(math.radians(rot)), math.sin(math.radians(rot))
        cx, cy = x_km * 1000 + dx * length / 2, y_km * 1000 + dy * length / 2
        self.piers.append([cx, cy, length, width, rot])
        if containers:
            rng = self.rng
            rows = int(width // 9) - 1
            for r in range(rows):
                off = (r - (rows - 1) / 2) * 8.5
                t = -length / 2 + 25
                while t < length / 2 - 30:
                    if rng.random() < 0.8:
                        ln = rng.choice([12.2, 12.2, 6.1])
                        stack = rng.choice([1, 2, 2, 3])
                        px = cx + dx * t - dy * off; py = cy + dy * t + dx * off
                        self.containers.append([px, py, ln, 2.5, 2.6 * stack, rot, 1.6])
                        t += ln + 1.2
                    else:
                        t += 14

    def cbd(self, x_km, y_km, R_km, hmax):
        self.cbds.append((x_km * 1000, y_km * 1000, R_km * 1000, hmax))

    def intensity(self, x, y):
        best = 0.0; hm = 0.0
        for cx, cy, R, hmax in self.cbds:
            d = math.hypot(x - cx, y - cy) / R
            v = math.exp(-d * d)
            if v > best: best, hm = v, hmax
        return best, hm

    def grid(self, land_idx, angle, bx=118, by=92, street=20, avenue_every=4, margin=55, seed_off=0):
        """Street grid of blocks over one landmass, rotated by angle (deg)."""
        rng = random.Random(self.seed * 31 + land_idx + seed_off)
        land = self.lands[land_idx]
        inner = land.buffer(-margin)
        if inner.is_empty: return
        excl = unary_union(self.excl) if self.excl else None
        c = land.centroid
        # work in grid space: rotate land by -angle around centroid
        lg = srot(inner, -angle, origin=c)
        minx, miny, maxx, maxy = lg.bounds
        i = 0
        x = minx
        while x < maxx:
            wx = bx + (street * 1.8 if i % avenue_every == 0 else 0)
            j = 0; y = miny
            while y < maxy:
                wy = by + (street * 1.8 if j % avenue_every == 0 else 0)
                bw, bd = bx - street, by - street
                gx, gy = x + wx - bx / 2, y + wy - by / 2
                cell = box(gx - bw / 2, gy - bd / 2, gx + bw / 2, gy + bd / 2)
                if lg.contains(cell):
                    wc = srot(Point(gx, gy), angle, origin=c)
                    wcell = srot(cell, angle, origin=c)
                    if excl is None or not excl.intersects(wcell):
                        self.fill_block(wc.x, wc.y, bw, bd, angle, rng)
                y += wy; j += 1
            x += wx; i += 1

    def fill_block(self, cx, cy, bw, bd, rot, rng):
        I, hmax = self.intensity(cx, cy)
        I *= rng.uniform(0.75, 1.15)
        if I < 0.12 and rng.random() < 0.11:
            self.parks.append([cx, cy, bw, bd, rot]); return
        self.blocks.append([cx, cy, bw, bd, rot])
        ca, sa = math.cos(math.radians(rot)), math.sin(math.radians(rot))
        mult = [1.0]
        def put(lx, ly, w, d, h, z0=0.8, mat=0, r_extra=0):
            # every lot gets its own height multiplier (heavy tail: a few stand-out towers per district);
            # stacked crowns reuse their base's multiplier so they stay seated on it
            if z0 <= 0.81:
                r = rng.random()
                mult[0] = rng.uniform(1.9, 3.3) if r < 0.09 else rng.uniform(1.2, 1.8) if r < 0.33 else rng.uniform(0.75, 1.2) if r < 0.68 else rng.uniform(0.32, 0.75)
                if h * mult[0] > 560: mult[0] = 560 / h
            k = mult[0]
            self.buildings.append([cx + lx * ca - ly * sa, cy + lx * sa + ly * ca, w, d, h * k, rot + r_extra, 0.8 + (z0 - 0.8) * k, mat])
        if I > 0.5:
            # podium + 1-2 towers with setbacks
            put(0, 0, bw * 0.92, bd * 0.9, rng.uniform(14, 30))
            n = 2 if bw > 80 and rng.random() < 0.6 else 1
            for k in range(n):
                lx = (k - (n - 1) / 2) * bw * 0.46
                s = rng.uniform(30, 46) if n == 2 else rng.uniform(40, 60)
                h = 120 + hmax * 1.35 * I * rng.uniform(0.55, 1.15)
                mat = 1 if rng.random() < 0.18 else 0
                put(lx, rng.uniform(-6, 6), s, s * rng.uniform(0.8, 1.15), h, mat=mat)
                if h > 140 and rng.random() < 0.65:
                    s2 = s * rng.uniform(0.6, 0.78)
                    put(lx, 0, s2, s2, h * rng.uniform(0.18, 0.32), z0=0.8 + h, mat=mat)
                    if rng.random() < 0.4: put(lx, 0, s2 * 0.4, s2 * 0.4, rng.uniform(10, 30), z0=0.8 + h * 1.25, mat=0)
        elif I > 0.2:
            style = rng.random()
            if style < 0.35:
                # perimeter block: four slabs around a courtyard
                h = 26 + 150 * I * rng.uniform(0.5, 1.1)
                t = min(bw, bd) * rng.uniform(0.22, 0.3)
                put(0, bd / 2 - t / 2 - 2, bw * 0.9, t, h); put(0, -bd / 2 + t / 2 + 2, bw * 0.9, t, h * rng.uniform(0.7, 1.0))
                put(bw / 2 - t / 2 - 2, 0, t, bd * 0.9 - 2 * t, h * rng.uniform(0.8, 1.1)); put(-bw / 2 + t / 2 + 2, 0, t, bd * 0.9 - 2 * t, h * rng.uniform(0.6, 1.0))
                if rng.random() < 0.4: put(bw * 0.2, 0, t * 1.2, t * 1.2, h * 1.8)
            else:
                nx, ny = (2, 2) if rng.random() < 0.6 else (3, 2)
                for a in range(nx):
                    for b in range(ny):
                        if rng.random() < 0.08: continue
                        lw, ld = bw / nx, bd / ny
                        lx = -bw / 2 + lw * (a + 0.5) + rng.uniform(-3, 3); ly = -bd / 2 + ld * (b + 0.5) + rng.uniform(-3, 3)
                        h = 28 + 170 * I * rng.uniform(0.35, 1.15)
                        fw, fd = lw * rng.uniform(0.68, 0.9), ld * rng.uniform(0.68, 0.9)
                        put(lx, ly, fw, fd, h, mat=1 if rng.random() < 0.06 else 0)
                        if rng.random() < 0.35: put(lx, ly, fw * 0.55, fd * 0.55, h * rng.uniform(0.15, 0.4), z0=0.8 + h)
                        elif rng.random() < 0.4: put(lx, ly, fw * 0.3, fd * 0.3, 4, z0=0.8 + h)
        else:
            nx = rng.choice([3, 4, 4, 5]) if bw > 90 else 3; ny = rng.choice([2, 2, 3])
            for a in range(nx):
                for b in range(ny):
                    if rng.random() < 0.1: continue
                    lw, ld = bw / nx, bd / ny
                    lx = -bw / 2 + lw * (a + 0.5) + rng.uniform(-2, 2); ly = -bd / 2 + ld * (b + 0.5) + rng.uniform(-2, 2)
                    h = rng.uniform(12, 30) + 70 * I
                    fw, fd = lw * rng.uniform(0.66, 0.9), ld * rng.uniform(0.66, 0.9)
                    put(lx, ly, fw, fd, h)
                    if rng.random() < 0.3: put(lx, ly + ld * 0.12, fw * 0.32, fd * 0.32, 3.5, z0=0.8 + h)

    # ------------------------------------------------------------------ camera

    def camera(self, tx, ty, yaw, pitch, dist, fov_v=40, focus=None):
        f = np.array([math.sin(math.radians(yaw)) * math.cos(math.radians(pitch)),
                      math.cos(math.radians(yaw)) * math.cos(math.radians(pitch)),
                      -math.sin(math.radians(pitch))])
        t = np.array([tx, ty, 0.0])
        c = t - f * dist
        self.cam = dict(pos=c.tolist(), fwd=f.tolist(), fov_v=fov_v, target=t.tolist(), focus=focus or dist)

    def frame(self, sx=0.55, sy=0.565):
        """Slide the camera target so the destination marker lands on (sx, sy) of the frame."""
        for _ in range(12):
            g = self.unproject_ground(sx, sy)
            a = self.airport_pt
            t = self.cam['target']
            t = [t[0] + (a[0] - g[0]), t[1] + (a[1] - g[1]), 0.0]
            f = np.array(self.cam['fwd']); dist = np.linalg.norm(np.array(self.cam['pos']) - np.array(self.cam['target']))
            self.cam['target'] = t; self.cam['pos'] = (np.array(t) - f * dist).tolist()
        self.cam['focus'] = float(np.linalg.norm(np.array(self.cam['pos']) - np.array([a[0], a[1], 0])))

    def cull(self, margin=0.22):
        def vis(x, y, z=0):
            q = self.project((x, y, z))
            return q is not None and -margin < q[0] < 1 + margin and -margin * 0.6 < q[1] < 1 + margin * 0.4
        self.buildings = [b for b in self.buildings if vis(b[0], b[1], b[6] + b[4] * 0.5)]
        self.blocks = [b for b in self.blocks if vis(b[0], b[1])]
        self.parks = [b for b in self.parks if vis(b[0], b[1])]
        self.containers = [b for b in self.containers if vis(b[0], b[1])]

    def add_landmarks(self):
        """Signature buildings: a needle supertall, a twisting tower, a TV tower, a stadium and a domed hall."""
        rng = random.Random(self.seed * 7 + 3)
        self.landmarks = []
        land = unary_union(self.lands)
        blocks = [b for b in self.blocks if land.contains(Point(b[0], b[1]).buffer(90))]
        def spot(lo, hi, near=None, maxd=1e9):
            c = [b for b in blocks if lo <= self.intensity(b[0], b[1])[0] <= hi and (near is None or math.hypot(b[0] - near[0], b[1] - near[1]) < maxd)]
            return rng.choice(c) if c else None
        def clear(x, y, r):
            self.buildings = [b for b in self.buildings if math.hypot(b[0] - x, b[1] - y) > r + max(b[2], b[3]) / 2]
        c0 = self.cbds[0]; c1 = self.cbds[1] if len(self.cbds) > 1 else self.cbds[0]
        b = spot(0.75, 2, (c0[0], c0[1]), c0[2] * 0.6)
        if b: clear(b[0], b[1], 45); self.landmarks.append(dict(type='spire', x=b[0], y=b[1], h=rng.uniform(560, 640), s=54, rot=b[4]))
        b = spot(0.6, 2, (c1[0], c1[1]), c1[2] * 0.8)
        if b: clear(b[0], b[1], 40); self.landmarks.append(dict(type='twist', x=b[0], y=b[1], h=rng.uniform(380, 460), s=46, rot=b[4]))
        b = spot(0.6, 2, (c0[0], c0[1]), c0[2] * 1.1)
        if b: clear(b[0], b[1], 35); self.landmarks.append(dict(type='blade', x=b[0], y=b[1], h=rng.uniform(300, 380), s=40, rot=b[4] + 35))
        b = spot(0.15, 0.45)
        if b: clear(b[0], b[1], 30); self.landmarks.append(dict(type='tvtower', x=b[0], y=b[1], h=rng.uniform(380, 460), s=10, rot=0))
        b = spot(0.12, 0.4)
        if b: clear(b[0], b[1], 170); self.landmarks.append(dict(type='stadium', x=b[0], y=b[1], h=34, s=150, rot=b[4]))
        b = spot(0.25, 0.6)
        if b: clear(b[0], b[1], 90); self.landmarks.append(dict(type='dome', x=b[0], y=b[1], h=60, s=85, rot=0))

    def basis(self):
        f = np.array(self.cam['fwd']); z = np.array([0, 0, 1.0])
        r = np.cross(f, z); r /= np.linalg.norm(r); u = np.cross(r, f)
        return np.array(self.cam['pos']), f, r, u

    def project(self, p):
        c, f, r, u = self.basis()
        v = np.array(p, float) - c
        zc = v @ f
        if zc <= 1: return None
        tv = math.tan(math.radians(self.cam['fov_v']) / 2); th = tv * W / H
        return ((v @ r) / (zc * th) + 1) / 2, (1 - (v @ u) / (zc * tv)) / 2

    def unproject_ground(self, sx, sy):
        c, f, r, u = self.basis()
        tv = math.tan(math.radians(self.cam['fov_v']) / 2); th = tv * W / H
        d = f + r * (sx * 2 - 1) * th + u * (1 - sy * 2) * tv
        k = -c[2] / d[2]
        return (c + d * k).tolist()

    def route(self, origin_screen=(0.075, 0.272), lift=950):
        self.frame(); self.add_landmarks(); self.cull()
        o = self.unproject_ground(*origin_screen)
        a = self.airport_pt
        # extend the track back so the visible arc enters at the origin sphere
        ox, oy = o[0], o[1]
        track = []
        n = 72
        for k in range(n + 1):
            t = k / n
            x = ox + (a[0] - ox) * t; y = oy + (a[1] - oy) * t
            hgt = lift * (0.45 * (1 - t) + 1.2 * math.sin(math.pi * t)) * (1 - t) ** 0.25  # arches up from the origin, lands on the runway
            track.append([x, y, hgt])
        self.route3d = track
        self.screen = dict(
            arc=[self.project(p) for p in track],
            ground=[self.project([p[0], p[1], 0]) for p in track],
            airport=self.project([a[0], a[1], 4]),
            origin=self.project(track[0]),
        )

    def dump(self, path):
        def poly(p):
            ext = np.array(p.exterior.coords)[:-1]
            tri = earcut.triangulate_float64(ext, np.array([len(ext)], dtype=np.uint32))
            return dict(pts=ext.round(1).tolist(), tri=tri.tolist())
        d = dict(name=self.name, seed=self.seed, lands=[poly(l) for l in self.lands],
                 buildings=[[round(v, 2) for v in b] for b in self.buildings],
                 blocks=[[round(v, 2) for v in b] for b in self.blocks],
                 parks=[[round(v, 2) for v in b] for b in self.parks],
                 runway=self.runway, airport=list(self.airport_pt), bridges=self.bridges, piers=self.piers,
                 containers=[[round(v, 2) for v in c] for c in self.containers], towers=self.towers, landmarks=self.landmarks,
                 breakwaters=self.breakwaters, clouds=self.clouds, cam=self.cam, route3d=self.route3d, screen=self.screen,
                 resolution=[W, H])
        json.dump(d, open(path, 'w'))
        return d

    # ------------------------------------------------------------------ preview

    def preview(self, path, scale=0.5):
        from PIL import Image, ImageDraw
        w, h = int(W * scale), int(H * scale)
        im = Image.new('RGB', (w, h), (14, 15, 18)); dr = ImageDraw.Draw(im)
        c, f, r, u = self.basis()
        def P(p):
            q = self.project(p)
            return None if q is None else (q[0] * w, q[1] * h)
        def depth(p): return (np.array(p) - c) @ f
        for l in self.lands:
            pts = [P((x, y, 0)) for x, y in l.exterior.coords]
            if all(pts): dr.polygon(pts, fill=(70, 70, 74))
        quads = []
        for b in self.blocks + self.parks:
            cx, cy, bw, bd, rot = b
            rr = rect(cx, cy, bw, bd, rot)
            quads.append((depth((cx, cy, 0)) + 1e5, [(x, y, 0.8) for x, y in rr.exterior.coords[:-1]], (92, 92, 96)))
        if self.runway:
            rw = self.runway
            rr = rect(rw['cx'], rw['cy'], rw['len'], rw['wid'], rw['rot'])
            quads.append((depth((rw['cx'], rw['cy'], 0)) + 1e5, [(x, y, 1) for x, y in rr.exterior.coords[:-1]], (40, 40, 42)))
        for p in self.piers:
            rr = rect(*p)
            quads.append((depth((p[0], p[1], 0)) + 1e5, [(x, y, 1.5) for x, y in rr.exterior.coords[:-1]], (88, 88, 92)))
        for b in self.buildings + self.containers:
            cx, cy, bw, bd, hh, rot, z0 = b[:7]
            rr = list(rect(cx, cy, bw, bd, rot).exterior.coords[:-1])
            top = [(x, y, z0 + hh) for x, y in rr]
            dd = depth((cx, cy, z0 + hh / 2))
            for k in range(4):
                a, bb = rr[k], rr[(k + 1) % 4]
                nrm = np.array([bb[1] - a[1], -(bb[0] - a[0]), 0]); nrm /= np.linalg.norm(nrm) + 1e-9
                if nrm @ f < 0:
                    shade = int(120 + 90 * max(0, nrm @ np.array([0.6, -0.5, 0])))
                    quads.append((dd, [(a[0], a[1], z0), (bb[0], bb[1], z0), (bb[0], bb[1], z0 + hh), (a[0], a[1], z0 + hh)], (shade,) * 3))
            quads.append((dd - 0.01, top, (215, 215, 218)))
        quads.sort(key=lambda q: -q[0])
        for _, pts, col in quads:
            pp = [P(p) for p in pts]
            if all(pp): dr.polygon(pp, fill=col)
        for br in self.bridges:
            a, b = P((*br['a'], br['clear'])), P((*br['b'], br['clear']))
            if a and b: dr.line([a, b], fill=(200, 200, 205), width=3)
        s = self.screen
        pts = [(x * w, y * h) for x, y in [q for q in s['arc'] if q]]
        dr.line(pts, fill=(255, 255, 255), width=2)
        pts = [(x * w, y * h) for x, y in [q for q in s['ground'] if q]]
        dr.line(pts, fill=(160, 160, 160), width=1)
        ax, ay = s['airport']; dr.ellipse([ax * w - 6, ay * h - 6, ax * w + 6, ay * h + 6], outline=(255, 255, 255), width=2)
        im.save(path)

# ============================================================================= the four cities

def harbor():
    c = City('harbor', 11)
    R = c.add_land
    # main peninsula: triangle pointing south-west, sea-wall along the south (runway) edge
    R([(-2.7, -1.75), (-1.6, -1.42), (0.2, -1.05), (1.7, -0.78), (1.62, -0.1), (1.3, 0.55), (0.95, 1.05), (0.2, 1.25), (-0.5, 0.95), (-1.3, 0.2), (-2.1, -0.9)],
      [0.15, 0.08, 0.08, 0.5, 0.6, 0.6, 0.8, 0.7, 0.9, 0.8, 0.7])
    # eastern shore with the port and a second CBD
    R([(1.85, 6.0), (1.95, 4.2), (1.62, 3.3), (1.55, 2.35), (1.95, 1.55), (2.45, 0.95), (3.3, 0.55), (4.6, 0.5), (7.0, 0.8), (7.0, 6.0)],
      [0.6, 0.7, 0.3, 0.6, 0.7, 0.8, 0.9, 0.8, 0.2, 0.2])
    # south-east shore
    R([(2.05, -1.45), (2.6, -0.95), (3.6, -0.7), (5.2, -0.9), (7.0, -0.7), (7.0, -6.0), (2.2, -6.0), (1.7, -3.2)],
      [0.8, 0.8, 0.9, 0.7, 0.2, 0.2, 0.6, 0.9])
    # far north-west strip
    R([(-7.0, 3.6), (-4.2, 3.9), (-2.9, 4.6), (-2.3, 5.6), (-2.0, 7.5), (-7.0, 7.5)], [0.7, 0.8, 0.7, 0.6, 0.2, 0.2])
    c.airport(-0.25, -1.08, 79, length=3000, side=1)
    c.cbd(-0.05, 0.42, 0.62, 250); c.cbd(2.55, 2.45, 0.55, 230); c.cbd(-3.6, 5.0, 0.7, 120); c.cbd(4.0, -1.6, 0.6, 70)
    c.pier(1.62, 2.65, 280, 420); c.pier(1.6, 2.25, 272, 380); c.pier(1.7, 1.9, 262, 300)
    c.excl.append(Point(1600, 2300).buffer(260))
    c.bridge((1.25, 0.62), (2.2, 1.25)); c.bridge((1.6, -0.75), (2.15, -1.25), width=26, clear=22, pylons=False)
    c.grid(0, 12); c.grid(1, -18); c.grid(2, 8); c.grid(3, 25)
    c.camera(0.55, 0.55, 8, 50, 11500, fov_v=46)
    c.clouds = [[-1200, 3200, 900, 1400, 420, 160, 20], [-2400, -600, 700, 1100, 380, 140, -15], [3200, -3100, 650, 1500, 500, 170, 10], [3800, 3800, 1100, 1300, 420, 150, 35]]
    c.route()
    return c

def isles():
    c = City('isles', 23)
    R = c.add_land
    R([(-1.0, -0.6), (0.4, -1.1), (1.6, -0.6), (2.0, 0.3), (1.4, 1.2), (0.2, 1.5), (-0.8, 1.0), (-1.3, 0.2)], [0.6, 0.7, 0.6, 0.7, 0.7, 0.6, 0.7, 0.7])
    R([(-3.6, 1.6), (-2.4, 1.3), (-1.7, 2.2), (-2.0, 3.4), (-3.1, 3.8), (-4.1, 2.9)], [0.7, 0.8, 0.7, 0.7, 0.8, 0.7])
    R([(2.6, 2.0), (3.8, 1.7), (4.8, 2.6), (4.6, 4.0), (3.2, 4.3), (2.4, 3.2)], [0.7, 0.7, 0.8, 0.7, 0.7, 0.8])
    R([(-2.6, -4.4), (-0.6, -4.1), (1.8, -4.5), (3.6, -4.0), (6, -3.8), (6, -8), (-6, -8), (-6, -4.2)], [0.7, 0.8, 0.8, 0.6, 0.2, 0.2, 0.2, 0.6])
    # reclaimed island airport south of the main isle
    c.airport(0.55, -1.75, 64, length=2900, side=-1)
    c.cbd(0.35, 0.45, 0.55, 240); c.cbd(-2.9, 2.6, 0.5, 120); c.cbd(3.6, 3.0, 0.5, 150)
    c.bridge((1.75, 0.9), (2.75, 2.25)); c.bridge((-1.05, 0.75), (-1.95, 1.7)); c.bridge((0.1, -0.95), (0.3, -1.45), width=28, clear=16, pylons=False)
    c.pier(1.95, 0.1, 100, 380); c.pier(1.9, -0.25, 108, 320)
    c.grid(0, -6); c.grid(1, 20); c.grid(2, -25); c.grid(3, 4)
    c.camera(0.55, 0.3, -12, 52, 11500, fov_v=46)
    c.clouds = [[-2600, -1200, 800, 1300, 420, 150, 25], [3000, -800, 700, 1200, 380, 150, -20], [-500, 4200, 1000, 1600, 500, 160, 5]]
    c.route(origin_screen=(0.08, 0.26))
    return c

def delta():
    c = City('delta', 37)
    R = c.add_land
    # river mouth: west bank, east bank, a long central island splitting the river
    R([(-6, 6), (-1.6, 6), (-1.25, 3.5), (-1.45, 1.6), (-1.1, 0.0), (-1.6, -1.2), (-2.8, -2.0), (-6, -2.2)], [0.2, 0.3, 0.35, 0.4, 0.4, 0.8, 0.8, 0.2])
    R([(0.15, 4.0), (0.55, 2.2), (0.35, 0.2), (0.1, -1.6), (-0.35, -0.2), (-0.45, 1.8)], [0.3, 0.35, 0.4, 0.6, 0.4, 0.35])
    R([(1.25, 6), (1.45, 3.6), (1.35, 1.4), (1.6, -0.4), (2.6, -1.7), (4.2, -2.2), (7, -2.0), (7, 6)], [0.3, 0.35, 0.4, 0.6, 0.8, 0.7, 0.2, 0.2])
    c.airport(0.2, -2.45, 78, length=3000, side=-1)
    c.cbd(-0.05, 1.3, 0.55, 280); c.cbd(2.2, 1.6, 0.6, 200); c.cbd(-2.6, 2.4, 0.7, 150)
    c.bridge((-1.35, 2.6), (-0.3, 2.55)); c.bridge((0.45, 2.75), (1.45, 2.85)); c.bridge((-1.2, 0.55), (-0.3, 0.55), width=28, clear=24, pylons=False)
    c.bridge((0.3, -0.5), (1.55, -0.2), width=30, clear=30)
    c.pier(1.7, -0.75, 150, 340); c.pier(2.1, -1.25, 160, 380); c.pier(2.6, -1.6, 168, 300)
    c.grid(0, 4); c.grid(1, 8); c.grid(2, -10)
    c.camera(0.2, -1.6, 4, 50, 11500, fov_v=46)
    c.clouds = [[-4200, 2800, 900, 1400, 450, 160, 10], [2400, -3000, 700, 1500, 480, 150, -12], [3500, 3600, 1000, 1200, 400, 150, 30]]
    c.route(origin_screen=(0.07, 0.29))
    return c

def bay():
    c = City('bay', 53)
    R = c.add_land
    # crescent city wrapped around a bay that opens to the south-west
    R([(-6, 6), (6, 6), (6, -4.2), (3.4, -3.6), (2.6, -2.2), (2.9, -0.6), (2.5, 0.9), (1.4, 1.9), (0.0, 2.2), (-1.5, 1.8), (-2.6, 0.8), (-3.1, -0.6), (-3.7, -1.4), (-6, -1.6)],
      [0.2, 0.2, 0.6, 0.7, 0.5, 0.5, 0.5, 0.45, 0.45, 0.5, 0.5, 0.7, 0.7, 0.2])
    # small island with a lighthouse at the mouth
    R([(-0.3, -2.6), (0.4, -2.75), (0.6, -2.3), (0.1, -2.05), (-0.35, -2.25)], [0.8, 0.8, 0.8, 0.8, 0.8], iters=5)
    c.airport(2.5, -1.15, 12, length=2900, side=-1)
    c.cbd(0.0, 1.95, 0.75, 290); c.cbd(2.7, -0.3, 0.55, 160)
    c.breakwaters = [[[2600, -2600], [1500, -2450], [900, -2000]], [[-2400, -300], [-1700, -800]]]
    c.towers = [[150, -2400, 9, 38]]
    c.pier(-2.7, 0.5, 120, 340); c.pier(-2.95, -0.2, 112, 300)
    c.bridge((-2.85, 0.05), (-1.6, -0.75), width=30, clear=26, pylons=False)
    c.grid(0, -14)
    c.grid(1, 0, margin=40)
    c.camera(-0.3, 0.0, -62, 50, 11500, fov_v=46)
    c.clouds = [[-3800, 2200, 900, 1400, 450, 160, 15], [3200, 3000, 1000, 1300, 420, 150, -20], [-200, -4200, 700, 1700, 520, 160, 5]]
    c.route(origin_screen=(0.075, 0.27))
    return c

if __name__ == '__main__':
    out = sys.argv[1] if len(sys.argv) > 1 else os.path.dirname(os.path.abspath(__file__))
    prev = sys.argv[2] if len(sys.argv) > 2 else None
    for fn in (harbor, isles, delta, bay):
        c = fn()
        d = c.dump(os.path.join(out, c.name + '.json'))
        print(c.name, 'lands', len(c.lands), 'blocks', len(c.blocks), 'buildings', len(c.buildings), 'containers', len(c.containers),
              'airport', [round(v, 3) for v in c.screen['airport']], 'origin', [round(v, 3) for v in c.screen['origin']] if c.screen['origin'] else None)
        if prev: c.preview(os.path.join(prev, c.name + '_preview.png'))
