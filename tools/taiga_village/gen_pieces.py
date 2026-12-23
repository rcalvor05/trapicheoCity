#!/usr/bin/env python3
"""Genera las plantillas NBT de la villa de taiga y su catálogo pieces.json.

Uso (desde la raíz del repo):  python3 -I tools/taiga_village/gen_pieces.py

Convenciones de todas las piezas:
  * x = este, y = arriba, z = sur. El origen de la plantilla es la esquina noroeste.
  * y=0 es la capa del suelo de la meseta (se coloca sobre el bloque de superficie, y=71).
  * La entrada (puerta / hueco de valla) mira al SUR (+z): "authored facing" = SOUTH.
    La celda justo delante de la puerta es (frontX, d-1), dentro de la caja de la pieza.
  * La caja incluye el alero del tejado (1 bloque por cada lado).
Salida: determinista (gzip con mtime=0), así que regenerar no ensucia git.
"""
import json
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import nbtlite as n  # noqa: E402

DATA_VERSION = 5023  # SharedConstants.WORLD_VERSION de 26.3 (claves de paleta nuevas: id / properties)
ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
OUT = os.path.join(ROOT, "src/main/resources/data/trapicheocity/structure/city/taiga")
META = os.path.join(ROOT, "src/main/resources/data/trapicheocity/city/taiga/pieces.json")

# Profesión de los aldeanos que genera la villa: pazguato = aldeano verde, sin puesto de trabajo (los Dealers de
# Trapicheo son solo algunos aldeanos verdes). Cambiar aquí y regenerar, o editar "villager_profession" en pieces.json.
VILLAGER_PROFESSION = "minecraft:nitwit"

N, E_, S, W = "north", "east", "south", "west"
OPP = {N: S, S: N, E_: W, W: E_}
DIRV = {N: (0, -1), S: (0, 1), E_: (1, 0), W: (-1, 0)}


def parse(spec):
    if "[" not in spec:
        return spec, {}
    name, rest = spec.split("[", 1)
    props = dict(kv.split("=") for kv in rest.rstrip("]").split(","))
    return name, props


class Vox:
    def __init__(self, w, h, d):
        self.w, self.h, self.d = w, h, d
        self.b = {}

    def set(self, x, y, z, spec):
        assert 0 <= x < self.w and 0 <= y < self.h and 0 <= z < self.d, (x, y, z, spec, self.w, self.h, self.d)
        self.b[(x, y, z)] = parse(spec)

    def get(self, x, y, z):
        return self.b.get((x, y, z))

    def fill(self, x0, y0, z0, x1, y1, z1, spec):
        for x in range(x0, x1 + 1):
            for y in range(y0, y1 + 1):
                for z in range(z0, z1 + 1):
                    self.set(x, y, z, spec)

    def connect(self):
        """Fija las conexiones de vallas y paneles (la plantilla se coloca sin actualizar formas)."""
        solid = ("planks", "log", "cobblestone", "stone", "bricks", "hay_block", "barrel", "composter")
        for (x, y, z), (name, props) in list(self.b.items()):
            fam = None
            if name.endswith("_fence"):
                fam = "fence"
            elif name.endswith("glass_pane"):
                fam = "pane"
            if not fam:
                continue
            for dname, (dx, dz) in DIRV.items():
                o = self.b.get((x + dx, y, z + dz))
                ok = False
                if o:
                    on = o[0]
                    if fam == "fence":
                        ok = on.endswith("_fence") or on.endswith("_fence_gate") or any(k in on for k in solid) and "slab" not in on and "stairs" not in on
                    else:
                        ok = on.endswith("glass_pane") or any(k in on for k in solid) and "slab" not in on and "stairs" not in on
                if ok:
                    props[dname] = "true"

    def write(self, name):
        self.connect()
        pal, idx, blocks = [], {}, []
        for (x, y, z), (nm, pr) in sorted(self.b.items(), key=lambda kv: (kv[0][1], kv[0][2], kv[0][0])):
            key = (nm, tuple(sorted(pr.items())))
            if key not in idx:
                idx[key] = len(pal)
                e = {"id": n.s("minecraft:" + nm)}
                if pr:
                    e["properties"] = n.comp({k: n.s(v) for k, v in sorted(pr.items())})
                pal.append(n.comp(e))
            blocks.append(n.comp({"state": n.i(idx[key]), "pos": n.lst(n.INT, [n.i(x), n.i(y), n.i(z)])}))
        root = {
            "DataVersion": n.i(DATA_VERSION),
            "size": n.lst(n.INT, [n.i(self.w), n.i(self.h), n.i(self.d)]),
            "palette": n.lst(n.COMPOUND, pal),
            "blocks": n.lst(n.COMPOUND, blocks),
            "entities": n.lst(n.COMPOUND, []),
        }
        os.makedirs(OUT, exist_ok=True)
        n.write_gz(os.path.join(OUT, name + ".nbt"), root)


# ----------------------------------------------------------------------------- casas

def stair(kind, facing, half="bottom"):
    return f"{kind}_stairs[facing={facing},half={half}]"


def house_shell(core_w, core_d, door_x, windows=True, wall_h=3):
    """Casco de casa de taiga. Caja = núcleo + alero de 1 bloque. Devuelve (Vox, interior x0,x1,z0,z1)."""
    W, D = core_w + 2, core_d + 2
    roof_layers = 0
    zl, zr = 0, core_d + 1
    while zl <= zr:
        roof_layers += 1
        zl, zr = zl + 1, zr - 1
    H = wall_h + roof_layers + 1
    v = Vox(W, H, D)
    x0, x1, z0, z1 = 1, core_w, 1, core_d  # paredes
    # suelo y=0: borde de adoquín, interior de tablones
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            edge = x in (x0, x1) or z in (z0, z1)
            v.set(x, 0, z, "cobblestone" if edge else "spruce_planks")
    # paredes
    for y in range(1, wall_h + 1):
        for x in range(x0, x1 + 1):
            for z in range(z0, z1 + 1):
                if not (x in (x0, x1) or z in (z0, z1)):
                    continue
                corner = x in (x0, x1) and z in (z0, z1)
                if corner:
                    v.set(x, y, z, "spruce_log[axis=y]")
                elif y == 1:
                    v.set(x, y, z, "cobblestone")
                else:
                    v.set(x, y, z, "spruce_planks")
    # ventanas (y=2)
    if windows:
        mid_x = (x0 + x1) // 2
        mid_z = (z0 + z1) // 2
        for (x, z) in [(mid_x, z0), (mid_x + 1, z0), (x0, mid_z), (x1, mid_z)]:
            v.set(x, 2, z, "glass_pane")
        for dx in (-2, 2):
            wx = door_x + dx
            if x0 + 1 < wx < x1 - 1:
                v.set(wx, 2, z1, "glass_pane")
    # puerta
    v.set(door_x, 1, z1, f"spruce_door[facing=south,half=lower,hinge=left]")
    v.set(door_x, 2, z1, f"spruce_door[facing=south,half=upper,hinge=left]")
    # antorchas junto a la puerta (fuera)
    for dx in (-1, 1):
        px = door_x + dx
        if x0 < px < x1:
            v.set(px, 2, z1 + 1, "wall_torch[facing=south]")
    # tejado a dos aguas (cumbrera a lo largo de x)
    zl, zr, j = 0, core_d + 1, 0
    while zl <= zr:
        y = wall_h + j
        for x in range(0, core_w + 2):
            if zl == zr:
                v.set(x, y, zl, "spruce_planks")
            else:
                # `facing` de una escalera = hacia donde mira el jugador al colocarla, y ahí queda
                # el lado ALTO. El alero norte sube hacia el sur (facing=south) y viceversa.
                v.set(x, y, zl, stair("spruce", "south"))
                v.set(x, y, zr, stair("spruce", "north"))
        if j >= 1:
            for z in range(zl + 1, zr):
                for x in (x0, x1):
                    v.set(x, y, z, "spruce_planks")
        zl, zr, j = zl + 1, zr - 1, j + 1
    # hastiales con viga de tronco bajo el alero
    for x in (x0, x1):
        v.set(x, wall_h, z0, "spruce_log[axis=y]")
        v.set(x, wall_h, z1, "spruce_log[axis=y]")
    return v, (x0 + 1, x1 - 1, z0 + 1, z1 - 1)


def spawn_cells(v, ix0, ix1, iz0, iz1, door_x, count):
    """Celdas interiores libres (sin bloque a 1 y 2 de altura) más cercanas a la puerta."""
    free = [(x, z) for x in range(ix0, ix1 + 1) for z in range(iz0, iz1 + 1)
            if v.get(x, 1, z) is None and v.get(x, 2, z) is None and v.get(x, 0, z) is not None]
    free.sort(key=lambda c: (abs(c[0] - door_x) + abs(c[1] - iz1), c))
    return [[x, z] for x, z in free[:count]]


def bed(v, x, z, color="red", facing="north"):
    """Cama en y=1 con la cabeza pegada a la pared del lado `facing`."""
    dx, dz = DIRV[facing]
    v.set(x, 1, z, f"{color}_bed[facing={facing},part=head]")
    v.set(x - dx, 1, z - dz, f"{color}_bed[facing={facing},part=foot]")


def lantern_in(v, x, y, z):
    v.set(x, y, z, "lantern[hanging=true]")


def make_house(name, core_w, core_d, beds, extras):
    door_x = 1 + core_w // 2
    v, (ix0, ix1, iz0, iz1) = house_shell(core_w, core_d, door_x)
    colors = ["red", "white", "blue", "green", "orange"]
    for k in range(beds):
        bed(v, ix0 + 2 * k, iz0, colors[k % len(colors)], "north")
    extras(v, ix0, ix1, iz0, iz1, door_x, core_w, core_d)
    v.set(ix0, 2, iz1, "wall_torch[facing=north]")
    v.write(name)
    spawn = spawn_cells(v, ix0, ix1, iz0, iz1, door_x, min(beds, 2))
    return dict(id=name, kind="house", w=v.w, d=v.d, h=v.h, frontX=door_x, beds=beds,
                villagers=spawn, singleChunk=True)


def small_extras(v, ix0, ix1, iz0, iz1, door_x, cw, cd):
    v.set(ix1, 1, iz0, "crafting_table")
    v.set(ix1, 1, iz0 + 1, "furnace[facing=west]")
    v.set(ix1, 1, iz1, "chest[facing=west]")


def medium_extras(v, ix0, ix1, iz0, iz1, door_x, cw, cd):
    v.set(ix1, 1, iz0, "crafting_table")
    v.set(ix1, 1, iz0 + 1, "furnace[facing=west]")
    v.set(ix1, 1, iz0 + 2, "chest[facing=west]")
    v.set(ix0, 1, iz1 - 1, "bookshelf")
    v.set(ix0, 2, iz1 - 1, "bookshelf")
    v.set(ix1, 2, iz0 + 3, "wall_torch[facing=west]")
    for x in range(ix0 + 1, ix1):
        v.set(x, 1, iz1, "white_carpet") if x != door_x and x % 2 == 0 else None


def large_extras(v, ix0, ix1, iz0, iz1, door_x, cw, cd):
    medium_extras(v, ix0, ix1, iz0, iz1, door_x, cw, cd)
    # mesa con taburetes en el centro
    mx = (ix0 + ix1) // 2
    v.set(mx, 1, iz1 - 2, "spruce_fence")
    v.set(mx, 2, iz1 - 2, "spruce_pressure_plate")
    # taburetes: el respaldo (lado alto) queda lejos de la mesa
    v.set(mx - 1, 1, iz1 - 2, stair("spruce", "west"))
    v.set(mx + 1, 1, iz1 - 2, stair("spruce", "east"))
    v.set(ix0, 1, iz0 + 2, "barrel[facing=up]")


# ------------------------------------------------------------------- puestos de trabajo

def make_workshop(name, core_w, core_d, extras, villagers=1):
    door_x = 1 + core_w // 2
    v, (ix0, ix1, iz0, iz1) = house_shell(core_w, core_d, door_x)
    bed(v, ix0, iz0, "blue", "north")
    extras(v, ix0, ix1, iz0, iz1, door_x, core_w, core_d)
    v.set(ix0, 2, iz1, "wall_torch[facing=north]")
    v.write(name)
    spawn = spawn_cells(v, ix0, ix1, iz0, iz1, door_x, villagers)
    return dict(id=name, kind="workshop", w=v.w, d=v.d, h=v.h, frontX=door_x, beds=1,
                villagers=spawn, singleChunk=True)


def library_extras(v, ix0, ix1, iz0, iz1, door_x, cw, cd):
    for z in range(iz0 + 1, iz1 - 1):
        for y in (1, 2):
            v.set(ix1, y, z, "bookshelf")
    for x in range(ix0 + 2, ix1 - 1):
        v.set(x, 1, iz0, "bookshelf")
        v.set(x, 2, iz0, "bookshelf")
    v.set(ix0 + 1, 1, iz0 + 2, "lectern[facing=east]")
    v.set(ix0 + 1, 1, iz0 + 3, "lectern[facing=east]")
    v.set(ix1 - 1, 1, iz1 - 1, "spruce_fence")
    v.set(ix1 - 1, 2, iz1 - 1, "spruce_pressure_plate")


def smithy_extras(v, ix0, ix1, iz0, iz1, door_x, cw, cd):
    v.set(ix1, 1, iz0, "blast_furnace[facing=west]")
    v.set(ix1, 1, iz0 + 1, "smithing_table")
    v.set(ix1, 1, iz0 + 2, "grindstone[face=floor,facing=west]")
    v.set(ix1 - 1, 1, iz1, "anvil[facing=north]")
    v.set(ix0 + 3, 1, iz0, "cauldron")
    v.set(ix1, 1, iz1, "chest[facing=west]")
    v.set(ix1, 2, iz0 + 3, "wall_torch[facing=west]")


def storehouse_extras(v, ix0, ix1, iz0, iz1, door_x, cw, cd):
    for z in range(iz0 + 1, iz1):
        v.set(ix1, 1, z, "barrel[facing=up]")
    v.set(ix1, 2, iz0 + 1, "barrel[facing=up]")
    for x in range(ix0 + 2, ix1 - 1):
        v.set(x, 1, iz0, "hay_block[axis=y]")
    v.set(ix0 + 2, 2, iz0, "hay_block[axis=y]")
    v.set(ix0, 1, iz1 - 1, "composter[level=3]")
    v.set(ix0, 1, iz1 - 2, "chest[facing=east]")


# ----------------------------------------------------------------------------- granjas

def make_farm(name, crops, w=11, d=9):
    v = Vox(w, 3, d)
    gx = w // 2
    for x in range(w):
        for z in range(d):
            edge = x in (0, w - 1) or z in (0, d - 1)
            if edge and not (z == d - 1 and x == gx):
                v.set(x, 0, z, "podzol" if (x + z) % 3 else "coarse_dirt")
    for x in range(1, w - 1):
        for z in range(1, d - 1):
            if z in (3, 6) and 1 < x < w - 2:
                v.set(x, 0, z, "water[level=0]")
            elif z in (3, 6):
                v.set(x, 0, z, "spruce_planks")
            else:
                v.set(x, 0, z, "farmland[moisture=7]")
                crop = crops[(z // 3 + x // 4) % len(crops)] if len(crops) > 1 else crops[0]
                v.set(x, 1, z, f"{crop}[age=7]")
    # valla perimetral con hueco al sur
    for x in range(w):
        for z in range(d):
            if x in (0, w - 1) or z in (0, d - 1):
                if z == d - 1 and abs(x - gx) <= 0:
                    continue
                v.set(x, 1, z, "spruce_fence")
    v.set(1, 1, 1, "composter[level=4]")
    v.set(1, 2, 0, "lantern[hanging=false]")
    v.set(0, 2, 0, "lantern[hanging=false]")
    v.set(w - 1, 2, 0, "lantern[hanging=false]")
    v.write(name)
    return dict(id=name, kind="farm", w=w, d=d, h=v.h, frontX=gx, beds=0, villagers=[], singleChunk=False)


def make_paddock(name, w=11, d=9):
    v = Vox(w, 3, d)
    gx = w // 2
    for x in range(w):
        for z in range(d):
            if not (z == d - 1 and x == gx):
                v.set(x, 0, z, "podzol" if (x * 3 + z) % 4 else "coarse_dirt")
    for x in range(w):
        for z in range(d):
            if x in (0, w - 1) or z in (0, d - 1):
                if z == d - 1 and x == gx:
                    v.set(x, 1, z, "spruce_fence_gate[facing=south,open=false]")
                else:
                    v.set(x, 1, z, "spruce_fence")
    for (x, z) in [(2, 2), (3, 2), (2, 3)]:
        v.set(x, 1, z, "hay_block[axis=y]")
    v.set(3, 2, 2, "hay_block[axis=y]")
    v.set(w - 3, 1, 2, "carved_pumpkin[facing=south]")
    v.set(w - 4, 1, 3, "pumpkin")
    v.set(w - 3, 1, 3, "pumpkin")
    for (x, z) in [(w - 3, d - 3), (w - 4, d - 3)]:
        v.set(x, 1, z, "spruce_slab[type=bottom]")
    v.set(2, 1, d - 3, "barrel[facing=up]")
    v.set(0, 2, 0, "lantern[hanging=false]")
    v.set(w - 1, 2, 0, "lantern[hanging=false]")
    v.write(name)
    return dict(id=name, kind="garden", w=w, d=d, h=v.h, frontX=gx, beds=0, villagers=[], singleChunk=True)


# ----------------------------------------------------------------------------- plaza

def make_well(name="well"):
    w = d = 6
    v = Vox(w, 6, d)
    for x in range(w):
        for z in range(d):
            ring = 1 <= x <= 4 and 1 <= z <= 4
            if ring:
                v.set(x, 0, z, "cobblestone")
            else:
                v.set(x, 0, z, "gravel" if (x + z) % 2 else "cobblestone" if (x * z) % 3 == 0 else "coarse_dirt")
    for (x, z) in [(2, 2), (3, 2), (2, 3), (3, 3)]:
        v.set(x, 0, z, "water[level=0]")
    for (x, z) in [(1, 1), (4, 1), (1, 4), (4, 4)]:
        for y in (1, 2, 3):
            v.set(x, y, z, "spruce_fence")
    for x in range(1, 5):
        for z in range(1, 5):
            v.set(x, 4, z, "spruce_planks")
    v.set(2, 3, 2, "bell[attachment=ceiling,facing=north]")
    # farolas en las esquinas de la plaza
    for (x, z) in [(0, 0), (5, 0), (0, 5), (5, 5)]:
        for y in (1, 2, 3):
            v.set(x, y, z, "spruce_fence")
        v.set(x, 4, z, "lantern[hanging=false]")
    v.write(name)
    return dict(id=name, kind="plaza", w=w, d=d, h=v.h, frontX=None, beds=0, villagers=[[2, 4], [3, 1]],
                singleChunk=False)


# ----------------------------------------------------------------------------- decorado

def make_lamp(name="lamp_post"):
    v = Vox(1, 5, 1)
    v.set(0, 0, 0, "cobblestone")
    for y in (1, 2, 3):
        v.set(0, y, 0, "spruce_fence")
    v.set(0, 4, 0, "lantern[hanging=false]")
    v.write(name)
    return dict(id=name, kind="lamp", w=1, d=1, h=5, frontX=None, beds=0, villagers=[], singleChunk=False)


def make_tree(name, r, height):
    """Abeto cónico: tronco de `height` y capas de hojas que se ensanchan hacia abajo."""
    size = 2 * r + 1
    top = height + 1
    v = Vox(size, top + 1, size)
    c = r
    v.set(c, 0, c, "podzol")
    for y in range(1, height + 1):
        v.set(c, y, c, "spruce_log[axis=y]")
    for y in range(top, 2, -1):
        k = top - y
        rr = min(r, (k + 1) // 2)
        for x in range(c - rr, c + rr + 1):
            for z in range(c - rr, c + rr + 1):
                if rr >= 2 and abs(x - c) == rr and abs(z - c) == rr:
                    continue
                if (x, y, z) not in v.b:
                    v.set(x, y, z, "spruce_leaves[persistent=true,distance=1]")
    v.write(name)
    return dict(id=name, kind="tree", w=size, d=size, h=v.h, frontX=None, beds=0, villagers=[], singleChunk=False)


def make_haystack(name="haystack"):
    v = Vox(3, 3, 2)
    for x in range(3):
        for z in range(2):
            v.set(x, 0, z, "coarse_dirt")
    v.fill(0, 1, 0, 2, 1, 1, "hay_block[axis=x]")
    v.fill(1, 2, 0, 1, 2, 1, "hay_block[axis=x]")
    v.write(name)
    return dict(id=name, kind="decor", w=3, d=2, h=3, frontX=None, beds=0, villagers=[], singleChunk=False)


def make_woodpile(name="woodpile"):
    v = Vox(4, 3, 2)
    for x in range(4):
        for z in range(2):
            v.set(x, 0, z, "podzol")
    v.fill(0, 1, 0, 3, 1, 1, "spruce_log[axis=x]")
    v.fill(1, 2, 0, 2, 2, 1, "spruce_log[axis=x]")
    v.set(3, 1, 0, "spruce_log[axis=x]")
    v.write(name)
    return dict(id=name, kind="decor", w=4, d=2, h=3, frontX=None, beds=0, villagers=[], singleChunk=False)


def main():
    pieces = [
        make_well(),
        make_house("house_small", 6, 6, 1, small_extras),
        make_house("house_medium", 8, 6, 2, medium_extras),
        make_house("house_large", 10, 7, 3, large_extras),
        make_workshop("library", 8, 6, library_extras),
        make_workshop("smithy", 8, 6, smithy_extras),
        make_workshop("storehouse", 8, 6, storehouse_extras),
        make_farm("farm_wheat", ["wheat"]),
        make_farm("farm_veg", ["carrots", "potatoes", "beetroots"]),
        make_paddock("paddock"),
        make_lamp(),
        make_tree("tree_small", 2, 7),
        make_tree("tree_tall", 3, 10),
        make_haystack(),
        make_woodpile(),
    ]
    os.makedirs(os.path.dirname(META), exist_ok=True)
    with open(META, "w") as f:
        json.dump({"style": "taiga_village", "villager_profession": VILLAGER_PROFESSION, "pieces": pieces}, f, indent=2)
        f.write("\n")
    print("piezas:", ", ".join(p["id"] for p in pieces))


if __name__ == "__main__":
    main()
