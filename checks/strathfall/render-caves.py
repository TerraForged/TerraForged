"""Draws the caves of a saved world: level slices and upright sections, a pixel a block.

Usage: python3 checks/strathfall/render-caves.py <world> <out-prefix> <y,y,...> <z,z,...> [x,x,...] [minX,minZ,maxX,maxZ]

Writes <out-prefix>-y<Y>.png for each height and <out-prefix>-z<Z>.png for each line of constant z (and -x<X>.png for each line of constant x), and prints how
much of the ground under the surface is cave.
"""
import importlib.util
import struct
import sys
from pathlib import Path

import numpy as np
from PIL import Image

spec = importlib.util.spec_from_file_location("inspect_world", Path(__file__).resolve().parents[2] / "tools" / "inspect-world.py")
inspect_world = importlib.util.module_from_spec(spec)
spec.loader.exec_module(inspect_world)

AIR, ROCK, WATER, LAVA, SOIL, DEEP, GROWTH, ORE, CAVE = range(9)
SHOWN = np.array([(18, 18, 24), (118, 118, 118), (52, 95, 180), (230, 110, 20), (120, 92, 62), (72, 72, 76),
                  (90, 170, 70), (220, 200, 90), (18, 18, 24)], dtype=np.uint8)
SOILS = ("dirt", "grass_block", "sand", "gravel", "mud", "clay", "podzol", "snow", "ice", "terracotta", "moss_block")
GROWTHS = ("leaves", "log", "vine", "lichen", "dripleaf", "azalea", "moss_carpet", "spore", "roots", "dripstone",
           "amethyst", "sculk", "grass", "fern", "mushroom", "flower", "bush", "kelp", "seagrass")


def kind(name):
    name = name.split(":")[-1]
    if name == "cave_air":
        return CAVE
    if name in ("air", "void_air"):
        return AIR
    if name in ("water", "bubble_column"):
        return WATER
    if name == "lava":
        return LAVA
    if name.endswith("_ore"):
        return ORE
    if any(part in name for part in GROWTHS) and name not in ("grass_block", "dripstone_block"):
        return GROWTH
    if name in SOILS or name.endswith("terracotta") or name.endswith("sand"):
        return SOIL
    if "deepslate" in name or name == "bedrock":
        return DEEP
    return ROCK


def main():
    world, prefix = Path(sys.argv[1]), sys.argv[2]
    levels = [int(v) for v in sys.argv[3].split(",") if v]
    lines = [int(v) for v in sys.argv[4].split(",") if v]
    across = [int(v) for v in sys.argv[5].split(",") if v] if len(sys.argv) > 5 else []
    bounds = [int(v) for v in sys.argv[6].split(",")] if len(sys.argv) > 6 else None
    loaded = {}
    for region in sorted((world / "region").glob("r.*.mca")):
        for chunk in inspect_world.chunks(region):
            if bounds and not (bounds[0] <= chunk["xPos"] * 16 <= bounds[2] and bounds[1] <= chunk["zPos"] * 16 <= bounds[3]):
                continue
            if chunk.get("Status") == "minecraft:full":
                loaded[(chunk["xPos"], chunk["zPos"])] = chunk

    xs = [x for x, _ in loaded]
    zs = [z for _, z in loaded]
    min_x, min_z = min(xs) * 16, min(zs) * 16
    width, depth = (max(xs) + 1) * 16 - min_x, (max(zs) + 1) * 16 - min_z
    low, high = -64, 384
    blocks = np.zeros((high - low, depth, width), dtype=np.uint8)
    for (cx, cz), chunk in loaded.items():
        ox, oz = cx * 16 - min_x, cz * 16 - min_z
        for section in chunk.get("sections", []):
            states = section.get("block_states")
            base = section["Y"] * 16 - low
            if not states or base < 0 or base >= high - low:
                continue
            kinds = np.array([kind(entry["Name"]) for entry in states["palette"]], dtype=np.uint8)
            if len(kinds) == 1:
                blocks[base:base + 16, oz:oz + 16, ox:ox + 16] = kinds[0]
                continue
            raw = states["data"]
            longs = np.frombuffer(raw, dtype=">u8") if isinstance(raw, (bytes, bytearray)) else np.array(raw, dtype=np.int64).astype(np.uint64)
            bits = max(4, (len(kinds) - 1).bit_length())
            per = 64 // bits
            at = np.arange(4096)
            index = (longs[at // per] >> ((at % per) * bits).astype(np.uint64)) & np.uint64((1 << bits) - 1)
            blocks[base:base + 16, oz:oz + 16, ox:ox + 16] = kinds[index.astype(np.int64)].reshape(16, 16, 16)

    # The ground of each column: its highest block of rock or soil.
    solid = (blocks == ROCK) | (blocks == SOIL) | (blocks == DEEP) | (blocks == ORE)
    ground = (high - low - 1) - np.argmax(solid[::-1], axis=0)
    under = np.arange(high - low)[:, None, None] < ground[None]
    under &= (blocks != AIR).any(axis=0)[None]
    open_ = under & ((blocks == AIR) | (blocks == CAVE) | (blocks == LAVA) | (blocks == WATER))
    print("columns %d, under the ground: %.2f%% open, of it %.1f%% lava, %.1f%% water" % (
        width * depth, 100.0 * open_.sum() / max(1, under.sum()),
        100.0 * (open_ & (blocks == LAVA)).sum() / max(1, open_.sum()),
        100.0 * (open_ & (blocks == WATER)).sum() / max(1, open_.sum())))
    print("x %d..%d, z %d..%d" % (min_x, min_x + width - 1, min_z, min_z + depth - 1))

    # Mouths: columns whose highest block of cave has nothing solid over it.
    caved = blocks == CAVE
    highest = (high - low - 1) - np.argmax(caved[::-1], axis=0)
    mouth = caved.any(axis=0) & (highest > ground)
    cells = {}
    for z, x in zip(*np.nonzero(mouth)):
        key = ((x + min_x) >> 6, (z + min_z) >> 6)
        cells.setdefault(key, []).append((x + min_x, highest[z, x] + low, z + min_z))
    print("open to the sky: %d columns in %d places" % (mouth.sum(), len(cells)))
    for key, found in sorted(cells.items())[:12]:
        print("  mouth near x %d y %d z %d (%d columns)" % (*found[len(found) // 2], len(found)))

    for y in levels:
        Image.fromarray(SHOWN[blocks[y - low]]).save("%s-y%d.png" % (prefix, y))
    for z in lines:
        top = int(ground[z - min_z].max()) + 12
        Image.fromarray(SHOWN[blocks[:top, z - min_z][::-1]]).save("%s-z%d.png" % (prefix, z))
    for x in across:
        top = int(ground[:, x - min_x].max()) + 12
        Image.fromarray(SHOWN[blocks[:top, :, x - min_x][::-1]]).save("%s-x%d.png" % (prefix, x))


if __name__ == "__main__":
    main()
