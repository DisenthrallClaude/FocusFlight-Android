"""
Blender (4.2) builder for one procedural city layout (see layout.py).

  blender -b --factory-startup -P build_city.py -- <city.json> <out_dir> [samples] [res_scale]

Writes <name>.png (P10 takeoff frame, 1080x2340, Cycles: soft sun shadows, AO from GI, DOF, volume clouds),
<name>_window.png (high oblique view used through the P11 cabin window), <name>.glb (the same geometry for the
real-time Filament path) and <name>_meta.json (camera + projected route, copied from the layout).
"""
import bpy, bmesh, json, math, sys, os, random
from mathutils import Vector, Matrix

argv = sys.argv[sys.argv.index('--') + 1:]
SRC, OUT = argv[0], argv[1]
SAMPLES = int(argv[2]) if len(argv) > 2 else 96
SCALE = float(argv[3]) if len(argv) > 3 else 1.0
os.makedirs(OUT, exist_ok=True)
D = json.load(open(SRC))
NAME = D['name']
TOP = 9.0  # land surface height above the sea (embankment reads as a lit rim)
rng = random.Random(D['seed'])

bpy.ops.wm.read_factory_settings(use_empty=True)
scn = bpy.context.scene

# ------------------------------------------------------------------ materials

def principled(name, col, rough, metal=0.0, spec=0.5):
    m = bpy.data.materials.new(name); m.use_nodes = True
    b = m.node_tree.nodes['Principled BSDF']
    b.inputs['Base Color'].default_value = (*col, 1)
    b.inputs['Roughness'].default_value = rough
    b.inputs['Metallic'].default_value = metal
    try: b.inputs['Specular IOR Level'].default_value = spec
    except Exception: pass
    return m, b

def link(m, a, b): m.node_tree.links.new(a, b)

def building_mat(name, wall, roof, rough, metal, floor_amp):
    m, b = principled(name, wall, rough, metal)
    nt = m.node_tree; N = nt.nodes
    attr = N.new('ShaderNodeAttribute'); attr.attribute_name = 'tint'
    geo = N.new('ShaderNodeNewGeometry')
    sep = N.new('ShaderNodeSeparateXYZ'); link(m, geo.outputs['Normal'], sep.inputs[0])
    roofk = N.new('ShaderNodeMapRange'); roofk.inputs['From Min'].default_value = 0.6; roofk.inputs['From Max'].default_value = 0.95
    link(m, sep.outputs['Z'], roofk.inputs['Value'])
    mix = N.new('ShaderNodeMixRGB')
    mix.inputs['Color1'].default_value = (*wall, 1); mix.inputs['Color2'].default_value = (*roof, 1)
    link(m, roofk.outputs['Result'], mix.inputs['Fac'])
    mul = N.new('ShaderNodeMixRGB'); mul.blend_type = 'MULTIPLY'; mul.inputs['Fac'].default_value = 1.0
    link(m, mix.outputs['Color'], mul.inputs['Color1']); link(m, attr.outputs['Color'], mul.inputs['Color2'])
    link(m, mul.outputs['Color'], b.inputs['Base Color'])
    # floor lines: sin(z * 2pi / 3.6 m), only on walls
    tc = N.new('ShaderNodeTexCoord'); sz = N.new('ShaderNodeSeparateXYZ'); link(m, tc.outputs['Object'], sz.inputs[0])
    k = N.new('ShaderNodeMath'); k.operation = 'MULTIPLY'; k.inputs[1].default_value = 2 * math.pi / 3.6; link(m, sz.outputs['Z'], k.inputs[0])
    s = N.new('ShaderNodeMath'); s.operation = 'SINE'; link(m, k.outputs[0], s.inputs[0])
    p = N.new('ShaderNodeMath'); p.operation = 'POWER'; p.inputs[1].default_value = 6.0
    a = N.new('ShaderNodeMath'); a.operation = 'ABSOLUTE'; link(m, s.outputs[0], a.inputs[0]); link(m, a.outputs[0], p.inputs[0])
    bump = N.new('ShaderNodeBump'); bump.inputs['Strength'].default_value = floor_amp; bump.inputs['Distance'].default_value = 0.4
    link(m, p.outputs[0], bump.inputs['Height']); link(m, bump.outputs['Normal'], b.inputs['Normal'])
    return m

M = {}
M['land'], _ = principled('land', (0.05, 0.05, 0.053), 0.92)
M['block'], _ = principled('block', (0.13, 0.13, 0.135), 0.88)
M['park'], _ = principled('park', (0.06, 0.06, 0.062), 0.95)
M['bldg'] = building_mat('bldg', (0.5, 0.5, 0.52), (0.76, 0.76, 0.78), 0.68, 0.0, 0.22)
M['glass'] = building_mat('glass', (0.30, 0.31, 0.34), (0.55, 0.55, 0.57), 0.3, 0.55, 0.35)
M['runway'], _ = principled('runway', (0.055, 0.055, 0.06), 0.9)
M['taxi'], _ = principled('taxi', (0.10, 0.10, 0.105), 0.88)
M['mark'], _ = principled('mark', (0.82, 0.82, 0.84), 0.6)
M['pier'], _ = principled('pier', (0.24, 0.24, 0.25), 0.85)
M['white'], _ = principled('white', (0.78, 0.78, 0.8), 0.45)
M['cont'] = building_mat('cont', (0.42, 0.42, 0.44), (0.5, 0.5, 0.52), 0.6, 0.2, 0.0)
M['bridge'], _ = principled('bridge', (0.62, 0.62, 0.64), 0.5, 0.3)
M['glassp'], _ = principled('glassp', (0.42, 0.43, 0.46), 0.22, 0.6)

# water: near-black glossy sea with two octaves of ripples
wm, wb = principled('water', (0.02, 0.022, 0.026), 0.3)
N = wm.node_tree.nodes
tc = N.new('ShaderNodeTexCoord')
n1 = N.new('ShaderNodeTexNoise'); n1.inputs['Scale'].default_value = 1 / 120.0; n1.inputs['Detail'].default_value = 6
n2 = N.new('ShaderNodeTexNoise'); n2.inputs['Scale'].default_value = 1 / 9.0; n2.inputs['Detail'].default_value = 3
link(wm, tc.outputs['Object'], n1.inputs['Vector']); link(wm, tc.outputs['Object'], n2.inputs['Vector'])
add = N.new('ShaderNodeMath'); add.operation = 'ADD'; link(wm, n1.outputs['Fac'], add.inputs[0])
m2 = N.new('ShaderNodeMath'); m2.operation = 'MULTIPLY'; m2.inputs[1].default_value = 0.35; link(wm, n2.outputs['Fac'], m2.inputs[0]); link(wm, m2.outputs[0], add.inputs[1])
bump = N.new('ShaderNodeBump'); bump.inputs['Strength'].default_value = 0.5; bump.inputs['Distance'].default_value = 3.0
link(wm, add.outputs[0], bump.inputs['Height']); link(wm, bump.outputs['Normal'], wb.inputs['Normal'])
M['water'] = wm

# cloud volume
cm = bpy.data.materials.new('cloud'); cm.use_nodes = True
N = cm.node_tree.nodes; N.remove(N['Principled BSDF'])
vol = N.new('ShaderNodeVolumePrincipled'); vol.inputs['Color'].default_value = (0.92, 0.93, 0.95, 1); vol.inputs['Anisotropy'].default_value = 0.35
tc = N.new('ShaderNodeTexCoord')
mp = N.new('ShaderNodeVectorMath'); mp.operation = 'MULTIPLY_ADD'; mp.inputs[1].default_value = (2, 2, 2); mp.inputs[2].default_value = (-1, -1, -1)
link(cm, tc.outputs['Generated'], mp.inputs[0])
ln = N.new('ShaderNodeVectorMath'); ln.operation = 'LENGTH'; link(cm, mp.outputs[0], ln.inputs[0])
fall = N.new('ShaderNodeMapRange'); fall.inputs['From Min'].default_value = 1.0; fall.inputs['From Max'].default_value = 0.2; link(cm, ln.outputs['Value'], fall.inputs['Value'])
nz = N.new('ShaderNodeTexNoise'); nz.inputs['Scale'].default_value = 3.2; nz.inputs['Detail'].default_value = 8; nz.inputs['Roughness'].default_value = 0.62
link(cm, tc.outputs['Generated'], nz.inputs['Vector'])
nm = N.new('ShaderNodeMapRange'); nm.inputs['From Min'].default_value = 0.48; nm.inputs['From Max'].default_value = 0.78; link(cm, nz.outputs['Fac'], nm.inputs['Value'])
mu = N.new('ShaderNodeMath'); mu.operation = 'MULTIPLY'; link(cm, fall.outputs['Result'], mu.inputs[0]); link(cm, nm.outputs['Result'], mu.inputs[1])
dn = N.new('ShaderNodeMath'); dn.operation = 'MULTIPLY'; dn.inputs[1].default_value = 0.03; link(cm, mu.outputs[0], dn.inputs[0])
link(cm, dn.outputs[0], vol.inputs['Density'])
link(cm, vol.outputs['Volume'], N['Material Output'].inputs['Volume'])
M['cloud'] = cm

# ------------------------------------------------------------------ mesh helpers

class Batch:
    """Accumulates many boxes / prisms into one mesh with a per-vertex 'tint' colour."""
    def __init__(self, name, mat):
        self.name, self.mat = name, mat
        self.v, self.f, self.t = [], [], []

    def box(self, cx, cy, w, d, h, rot, z0, tint=1.0, bottom=False):
        a = math.radians(rot); ca, sa = math.cos(a), math.sin(a)
        base = len(self.v)
        for (lx, ly) in ((-w / 2, -d / 2), (w / 2, -d / 2), (w / 2, d / 2), (-w / 2, d / 2)):
            self.v.append((cx + lx * ca - ly * sa, cy + lx * sa + ly * ca, z0))
        for k in range(4):
            x, y, _ = self.v[base + k]; self.v.append((x, y, z0 + h))
        self.f += [(base + 4, base + 5, base + 6, base + 7),
                   (base, base + 1, base + 5, base + 4), (base + 1, base + 2, base + 6, base + 5),
                   (base + 2, base + 3, base + 7, base + 6), (base + 3, base, base + 4, base + 7)]
        if bottom: self.f.append((base + 3, base + 2, base + 1, base))
        self.t += [tint] * 8

    def ribbon(self, pts, width, thick, tint=1.0):
        """Strip along a 3-D polyline (bridge decks, cables, breakwaters)."""
        base = len(self.v); n = len(pts)
        for i, p in enumerate(pts):
            q0 = Vector(pts[max(i - 1, 0)]); q1 = Vector(pts[min(i + 1, n - 1)])
            dvec = (q1 - q0); dvec.z = 0
            if dvec.length < 1e-6: dvec = Vector((1, 0, 0))
            dvec.normalize(); side = Vector((-dvec.y, dvec.x, 0)) * (width / 2)
            P = Vector(p)
            for s in (P - side, P + side, P + side - Vector((0, 0, thick)), P - side - Vector((0, 0, thick))):
                self.v.append(tuple(s))
        for i in range(n - 1):
            a = base + i * 4; b = a + 4
            self.f += [(a, a + 1, b + 1, b), (a + 1, a + 2, b + 2, b + 1), (a + 2, a + 3, b + 3, b + 2), (a + 3, a, b, b + 3)]
        self.f += [(base + 3, base + 2, base + 1, base), (base + (n - 1) * 4, base + (n - 1) * 4 + 1, base + (n - 1) * 4 + 2, base + (n - 1) * 4 + 3)]
        self.t += [tint] * (n * 4)

    def build(self, collection=None):
        me = bpy.data.meshes.new(self.name)
        me.from_pydata(self.v, [], self.f)
        me.update()
        ca = me.color_attributes.new('tint', 'FLOAT_COLOR', 'POINT')
        for i, t in enumerate(self.t): ca.data[i].color = (t, t, t, 1)
        me.materials.append(self.mat)
        ob = bpy.data.objects.new(self.name, me)
        (collection or scn.collection).objects.link(ob)
        return ob

def land_object(i, L):
    pts, tri = L['pts'], L['tri']
    n = len(pts)
    verts = [(x, y, TOP) for x, y in pts] + [(x, y, -6.0) for x, y in pts]
    faces = [tuple(tri[k:k + 3]) for k in range(0, len(tri), 3)]
    # make every top triangle face up
    fixed = []
    for a, b, c in faces:
        ax, ay = pts[a]; bx, by = pts[b]; cx, cy = pts[c]
        cr = (bx - ax) * (cy - ay) - (by - ay) * (cx - ax)
        fixed.append((a, b, c) if cr > 0 else (a, c, b))
    area = sum((pts[k][0] * pts[(k + 1) % n][1] - pts[(k + 1) % n][0] * pts[k][1]) for k in range(n))
    ccw = area > 0
    for k in range(n):
        k2 = (k + 1) % n
        fixed.append((k, k + n, k2 + n, k2) if ccw else (k2, k2 + n, k + n, k))
    me = bpy.data.meshes.new(f'land{i}'); me.from_pydata(verts, [], fixed); me.update()
    me.materials.append(M['land'])
    ob = bpy.data.objects.new(f'land{i}', me); scn.collection.objects.link(ob)
    bv = ob.modifiers.new('bevel', 'BEVEL'); bv.width = 2.5; bv.segments = 3; bv.limit_method = 'ANGLE'; bv.angle_limit = math.radians(40)
    return ob

# ------------------------------------------------------------------ build the city

objs = {}
for i, L in enumerate(D['lands']): objs[f'land{i}'] = land_object(i, L)

blocks = Batch('blocks', M['block'])
for cx, cy, w, d, rot in D['blocks']: blocks.box(cx, cy, w, d, 0.9, rot, TOP)
objs['blocks'] = blocks.build()
parks = Batch('parks', M['park'])
for cx, cy, w, d, rot in D['parks']: parks.box(cx, cy, w, d, 0.5, rot, TOP)
if parks.v: objs['parks'] = parks.build()

bl = Batch('buildings', M['bldg']); gl = Batch('glass', M['glass'])
for cx, cy, w, d, h, rot, z0, mat in D['buildings']:
    (gl if mat == 1 else bl).box(cx, cy, w, d, h, rot, TOP + z0, tint=rng.uniform(0.84, 1.12))
objs['buildings'] = bl.build(); objs['glass'] = gl.build() if gl.v else None
for k in ('buildings', 'glass'):
    if objs[k]:
        bv = objs[k].modifiers.new('bevel', 'BEVEL'); bv.width = 0.7; bv.segments = 1; bv.limit_method = 'ANGLE'

# airport
rw = D['runway']
a = math.radians(rw['rot']); dx, dy = math.cos(a), math.sin(a); nx, ny = -dy, dx; side = rw['side']
cx, cy, L, Wd = rw['cx'], rw['cy'], rw['len'], rw['wid']
air = Batch('runway', M['runway']); taxi = Batch('taxi', M['taxi']); mark = Batch('marks', M['mark'])
air.box(cx, cy, L, Wd, 0.6, rw['rot'], TOP)
for t in range(-int(L / 2) + 400, int(L / 2) - 400, 55): mark.box(cx + dx * t, cy + dy * t, 30, 1.0, 0.1, rw['rot'], TOP + 0.6)
for e in (-1, 1):
    for k in range(8):
        off = (k - 3.5) * 3.6
        mark.box(cx + dx * e * (L / 2 - 40) + nx * off, cy + dy * e * (L / 2 - 40) + ny * off, 40, 1.8, 0.1, rw['rot'], TOP + 0.6)
    for k in (-1, 1):
        mark.box(cx + dx * e * (L / 2 - 330) + nx * k * 9, cy + dy * e * (L / 2 - 330) + ny * k * 9, 55, 5, 0.1, rw['rot'], TOP + 0.6)
for k in (-1, 1):
    mark.box(cx + nx * k * (Wd / 2 - 2), cy + ny * k * (Wd / 2 - 2), L - 20, 0.9, 0.1, rw['rot'], TOP + 0.6)
to = side * 150
taxi.box(cx + nx * to, cy + ny * to, L - 200, 24, 0.5, rw['rot'], TOP)
for t in range(-int(L / 2) + 200, int(L / 2) - 100, 620):
    taxi.box(cx + dx * t + nx * side * 75, cy + dy * t + ny * side * 75, 22, 150, 0.45, rw['rot'], TOP)
ap = side * 255
taxi.box(cx + dx * L * 0.12 + nx * ap, cy + dy * L * 0.12 + ny * ap, 1000, 150, 0.5, rw['rot'], TOP)
objs['runway'] = air.build(); objs['taxi'] = taxi.build(); objs['marks'] = mark.build()
term = Batch('terminal', M['white'])
tx, ty = cx + dx * L * 0.12 + nx * side * 360, cy + dy * L * 0.12 + ny * side * 360
term.box(tx, ty, 760, 46, 18, rw['rot'], TOP)
term.box(tx, ty, 700, 30, 5, rw['rot'], TOP + 18)
for k in range(5):  # piers / gates
    t = (k - 2) * 150
    term.box(tx + dx * t - nx * side * 45, ty + dy * t - ny * side * 45, 14, 60, 9, rw['rot'], TOP)
for k in range(3):  # hangars
    t = L * 0.38 + k * 95
    term.box(cx + dx * t + nx * side * 330, cy + dy * t + ny * side * 330, 70, 60, 20, rw['rot'], TOP)
term.box(cx - dx * L * 0.2 + nx * side * 330, cy - dy * L * 0.2 + ny * side * 330, 9, 9, 62, 0, TOP)  # tower
objs['terminal'] = term.build()
# parked airliners on the apron: fuselage + wings + tail
jets = Batch('jets', M['white'])
for k in range(7):
    t = (k - 3) * 120 + L * 0.12
    px, py = cx + dx * t + nx * side * 290, cy + dy * t + ny * side * 290
    r = rw['rot'] + 90
    jets.box(px, py, 4.2, 44, 4.5, r, TOP + 0.6)
    jets.box(px - nx * side * 1, py - ny * side * 1, 40, 5.5, 1.2, r - 90 + 90, TOP + 2.0)
    jets.box(px + nx * side * 19, py + ny * side * 19, 14, 3, 1.0, r - 90 + 90, TOP + 3.0)
objs['jets'] = jets.build()

# bridges
brm = Batch('bridges', M['bridge'])
for br in D['bridges']:
    A = Vector((*br['a'], 0)); B = Vector((*br['b'], 0))
    n = 40; pts = []
    for k in range(n + 1):
        t = k / n; P = A.lerp(B, t)
        P.z = TOP + 1.0 + br['clear'] * (1 - (2 * t - 1) ** 2) ** 0.7
        pts.append(tuple(P))
    brm.ribbon(pts, br['width'], 3.0)
    dvec = (B - A); dvec.z = 0; ln = dvec.length; dvec.normalize(); sidev = Vector((-dvec.y, dvec.x, 0))
    # piers under the deck
    for k in range(2, n - 1, 4):
        P = Vector(pts[k]); brm.box(P.x, P.y, 6, br['width'] * 0.7, P.z - 3, math.degrees(math.atan2(dvec.y, dvec.x)), 0)
    if br['pylons']:
        for tt in (0.3, 0.7):
            P = A.lerp(B, tt); deckz = TOP + 1.0 + br['clear'] * (1 - (2 * tt - 1) ** 2) ** 0.7
            top = deckz + 95
            for s in (-1, 1):
                Q = P + sidev * s * (br['width'] / 2 + 2)
                brm.box(Q.x, Q.y, 6, 6, top, math.degrees(math.atan2(dvec.y, dvec.x)), 0)
                for j in range(1, 7):
                    for dirn in (-1, 1):
                        off = dirn * j * min(ln * 0.035, 32)
                        R = Q + dvec * off
                        tz = TOP + 1.0 + br['clear'] * (1 - (2 * (tt + off / ln) - 1) ** 2) ** 0.7 if 0 < tt + off / ln < 1 else deckz
                        brm.ribbon([(Q.x, Q.y, top - j * 4), (R.x, R.y, tz)], 0.7, 0.7)
            brm.box(P.x, P.y, 5, br['width'] + 10, 5, math.degrees(math.atan2(dvec.y, dvec.x)), top - 6)
for bw in D.get('breakwaters', []):
    brm.ribbon([(x, y, TOP - 3) for x, y in bw], 26, 12)
objs['bridges'] = brm.build() if brm.v else None

pm = Batch('piers', M['pier'])
for cx2, cy2, l2, w2, r2 in D['piers']: pm.box(cx2, cy2, l2, w2, TOP + 3.5, r2, -5.5)
if pm.v: objs['piers'] = pm.build()
ct = Batch('containers', M['cont'])
for c in D['containers']: ct.box(c[0], c[1], c[2], c[3], c[4], c[5], TOP - 2.0, tint=rng.choice([0.6, 0.8, 1.0, 1.2, 0.9]))
if ct.v: objs['containers'] = ct.build()
for x, y, r, h in D.get('towers', []):
    bpy.ops.mesh.primitive_cylinder_add(radius=r, depth=h, location=(x, y, TOP + h / 2), vertices=24)
    ob = bpy.context.active_object; ob.data.materials.append(M['white'])

# signature buildings
lm_glass = Batch('landmark_glass', M['glass']); lm_white = Batch('landmark_white', M['bldg'])
def smooth(ob):
    for pl in ob.data.polygons: pl.use_smooth = True
for L in D.get('landmarks', []):
    x, y, h, sz, r = L['x'], L['y'], L['h'], L['s'], L.get('rot', 0)
    t = L['type']
    if t == 'spire':
        z = TOP; tiers = 6
        for k in range(tiers):
            th = h * 0.15; w = sz * (1 - 0.13 * k)
            lm_glass.box(x, y, w, w, th, r + k * 4, z, tint=1.05); z += th
            lm_white.box(x, y, w * 1.04, w * 1.04, 2.5, r + k * 4, z - 1.2)
        bpy.ops.mesh.primitive_cone_add(vertices=16, radius1=sz * 0.22, radius2=0.6, depth=h * 0.16, location=(x, y, z + h * 0.08))
        bpy.context.active_object.data.materials.append(M['bridge'])
    elif t == 'twist':
        n = 36
        for k in range(n):
            lm_glass.box(x, y, sz, sz * 0.82, h / n + 0.2, r + k * 2.6, TOP + k * h / n, tint=1.0 + 0.1 * (k % 2))
    elif t == 'blade':
        n = 24
        for k in range(n):
            f = k / n
            lm_glass.box(x + math.cos(math.radians(r)) * sz * 0.35 * f, y + math.sin(math.radians(r)) * sz * 0.35 * f, sz * (1 - 0.75 * f), sz * 0.42, h / n + 0.2, r, TOP + f * h, tint=1.08)
    elif t == 'tvtower':
        bpy.ops.mesh.primitive_cylinder_add(vertices=24, radius=sz, depth=h * 0.9, location=(x, y, TOP + h * 0.45))
        bpy.context.active_object.data.materials.append(M['bridge']); smooth(bpy.context.active_object)
        for zz, rr in ((0.32, 34), (0.68, 26), (0.83, 12)):
            bpy.ops.mesh.primitive_uv_sphere_add(segments=32, ring_count=16, radius=rr, location=(x, y, TOP + h * zz))
            bpy.context.active_object.data.materials.append(M['glassp']); smooth(bpy.context.active_object)
        for k in range(3):
            a = math.radians(k * 120)
            bpy.ops.mesh.primitive_cylinder_add(vertices=12, radius=sz * 0.6, depth=h * 0.36, location=(x + math.cos(a) * 30, y + math.sin(a) * 30, TOP + h * 0.16))
            ob = bpy.context.active_object; ob.rotation_euler = (math.sin(a) * 0.28, -math.cos(a) * 0.28, 0); ob.data.materials.append(M['bridge'])
        bpy.ops.mesh.primitive_cylinder_add(vertices=8, radius=1.6, depth=h * 0.2, location=(x, y, TOP + h * 1.0))
        bpy.context.active_object.data.materials.append(M['white'])
    elif t == 'stadium':
        bpy.ops.mesh.primitive_torus_add(major_radius=sz, minor_radius=26, major_segments=64, minor_segments=16, location=(x, y, TOP + 14))
        ob = bpy.context.active_object; ob.scale = (1, 0.74, 0.62); ob.rotation_euler = (0, 0, math.radians(r)); ob.data.materials.append(M['white']); smooth(ob)
        bpy.ops.mesh.primitive_cylinder_add(vertices=48, radius=sz * 0.78, depth=1.2, location=(x, y, TOP + 0.8))
        ob = bpy.context.active_object; ob.scale = (1, 0.7, 1); ob.rotation_euler = (0, 0, math.radians(r)); ob.data.materials.append(M['park'])
    elif t == 'dome':
        bpy.ops.mesh.primitive_uv_sphere_add(segments=48, ring_count=24, radius=sz, location=(x, y, TOP - sz * 0.1))
        ob = bpy.context.active_object; ob.scale = (1, 1, 0.62); ob.data.materials.append(M['glassp']); smooth(ob)
        bpy.ops.mesh.primitive_cylinder_add(vertices=48, radius=sz * 1.12, depth=6, location=(x, y, TOP + 3))
        bpy.context.active_object.data.materials.append(M['white'])
if lm_glass.v: objs['landmark_glass'] = lm_glass.build()
if lm_white.v: objs['landmark_white'] = lm_white.build()

# sea
bpy.ops.mesh.primitive_plane_add(size=120000, location=(0, 0, 0))
sea = bpy.context.active_object; sea.data.materials.append(M['water'])

# clouds
for x, y, z, sx, sy, sz, r in (D.get('clouds', []) if os.environ.get('FF_CLOUDS') else []):
    bpy.ops.mesh.primitive_cube_add(size=2, location=(x, y, z))
    cl = bpy.context.active_object; cl.scale = (sx, sy, sz); cl.rotation_euler = (0, 0, math.radians(r))
    cl.data.materials.append(M['cloud'])

# ------------------------------------------------------------------ light, world, camera

cam = D['cam']
f = Vector(cam['fwd']).normalized(); rgt = f.cross(Vector((0, 0, 1))).normalized(); up = rgt.cross(f)
yaw = math.degrees(math.atan2(f.x, f.y))
sun_az = math.radians(yaw - 35); sun_el = math.radians(24)
to_sun = Vector((math.sin(sun_az) * math.cos(sun_el), math.cos(sun_az) * math.cos(sun_el), math.sin(sun_el)))
sd = bpy.data.lights.new('sun', 'SUN'); sd.energy = 4.6; sd.angle = math.radians(2.5); sd.color = (1.0, 0.985, 0.965)
so = bpy.data.objects.new('sun', sd); scn.collection.objects.link(so)
so.rotation_euler = to_sun.to_track_quat('Z', 'Y').to_euler()
world = bpy.data.worlds.new('w'); scn.world = world; world.use_nodes = True
WN = world.node_tree.nodes; bg = WN['Background']; bg.inputs['Strength'].default_value = 1.0
# sky gradient: bright-ish haze at the horizon, dark zenith -> the sea reflects a soft gradient
wtc = WN.new('ShaderNodeTexCoord'); wsep = WN.new('ShaderNodeSeparateXYZ')
world.node_tree.links.new(wtc.outputs['Generated'], wsep.inputs[0])
wmr = WN.new('ShaderNodeMapRange'); wmr.inputs['From Min'].default_value = 0.0; wmr.inputs['From Max'].default_value = 0.6
world.node_tree.links.new(wsep.outputs['Z'], wmr.inputs['Value'])
wmix = WN.new('ShaderNodeMixRGB'); wmix.inputs['Color1'].default_value = (0.2, 0.21, 0.23, 1); wmix.inputs['Color2'].default_value = (0.05, 0.055, 0.065, 1)
world.node_tree.links.new(wmr.outputs['Result'], wmix.inputs['Fac']); world.node_tree.links.new(wmix.outputs['Color'], bg.inputs['Color'])

def make_camera(name, pos, fwd, fov_v, focus, aperture_k):
    f = Vector(fwd).normalized(); r = f.cross(Vector((0, 0, 1))).normalized(); u = r.cross(f)
    cd = bpy.data.cameras.new(name); cd.sensor_fit = 'VERTICAL'; cd.sensor_height = 24.0
    cd.lens = 12.0 / math.tan(math.radians(fov_v) / 2)
    cd.clip_start = 10; cd.clip_end = 200000
    cd.dof.use_dof = True; cd.dof.focus_distance = focus
    diam = focus * aperture_k
    cd.dof.aperture_fstop = max((cd.lens / 1000.0) / diam, 1e-4)
    print('camera', name, 'lens', cd.lens, 'fstop', cd.dof.aperture_fstop)
    co = bpy.data.objects.new(name, cd); scn.collection.objects.link(co)
    mtx = Matrix(((r.x, u.x, -f.x, pos[0]), (r.y, u.y, -f.y, pos[1]), (r.z, u.z, -f.z, pos[2]), (0, 0, 0, 1)))
    co.matrix_world = mtx
    return co

main_cam = make_camera('cam', cam['pos'], cam['fwd'], cam['fov_v'], cam['focus'], 0.0024)

# ------------------------------------------------------------------ render

scn.render.engine = 'CYCLES'
cy = scn.cycles
cy.device = 'CPU'; cy.samples = SAMPLES; cy.use_adaptive_sampling = True; cy.adaptive_threshold = 0.015
cy.use_denoising = True
try: cy.denoiser = 'OPENIMAGEDENOISE'
except Exception: pass
cy.max_bounces = 6; cy.diffuse_bounces = 3; cy.glossy_bounces = 3; cy.volume_bounces = 1; cy.transparent_max_bounces = 4
cy.volume_step_rate = 4.0
scn.render.film_transparent = False
vs = scn.view_settings
for vt, look in (('AgX', 'AgX - Medium High Contrast'), ('AgX', 'Medium High Contrast'), ('Filmic', 'High Contrast')):
    try:
        vs.view_transform = vt; vs.look = look; break
    except Exception as e: print('look', vt, look, e)
vs.exposure = 0.0
scn.render.image_settings.file_format = 'PNG'; scn.render.image_settings.color_mode = 'RGB'

def render(camobj, w, h, path, samples):
    scn.camera = camobj
    scn.render.resolution_x = int(w); scn.render.resolution_y = int(h); scn.render.resolution_percentage = 100
    cy.samples = samples
    scn.render.filepath = path
    bpy.ops.render.render(write_still=True)
    print('wrote', path)

W, H = D['resolution']
render(main_cam, W * SCALE, H * SCALE, os.path.join(OUT, f'{NAME}.png'), SAMPLES)

# window view: high oblique over the densest CBD, looking along the camera yaw
bx = sorted(D['buildings'], key=lambda b: -b[4])[:40]
tx = sum(b[0] for b in bx) / len(bx); ty = sum(b[1] for b in bx) / len(bx)
pitch = math.radians(62)
wf = Vector((math.sin(math.radians(yaw)) * math.cos(pitch), math.cos(math.radians(yaw)) * math.cos(pitch), -math.sin(pitch)))
wpos = Vector((tx, ty, 0)) - wf * 5200
win_cam = make_camera('wcam', tuple(wpos), tuple(wf), 46, 5200, 0.0006)
render(win_cam, 900 * SCALE, 1200 * SCALE, os.path.join(OUT, f'{NAME}_window.png'), max(32, SAMPLES * 2 // 3))

# ------------------------------------------------------------------ GLB for the real-time path

bpy.ops.object.select_all(action='DESELECT')
for k, ob in objs.items():
    if ob is not None and k not in ('parks',):
        ob.select_set(True)
if os.environ.get('FF_GLB'):
  try:
    bpy.ops.export_scene.gltf(filepath=os.path.join(OUT, f'{NAME}.glb'), export_format='GLB', use_selection=True,
                              export_apply=False, export_yup=True, export_texcoords=False, export_normals=True,
                              export_materials='EXPORT', export_cameras=False, export_lights=False)
  except Exception as e:
    print('glb export failed', e)

meta = dict(name=NAME, cam=D['cam'], screen=D['screen'], route3d=D['route3d'], airport=D['airport'], resolution=D['resolution'],
            sun=list(to_sun), window=dict(pos=list(wpos), fwd=list(wf), fov_v=46))
json.dump(meta, open(os.path.join(OUT, f'{NAME}_meta.json'), 'w'))
print('done', NAME)
