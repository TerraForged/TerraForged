"""Draws a saved world from above, a pixel a block: the top block of every column, shaded by height.

Usage: python3 checks/strathfall/render-world.py <world> <out.png> [biomes.png]

With a third argument the biome of every column's surface is drawn too, shaded the same way, and a key is printed.
"""
import importlib.util
import struct
import sys
from pathlib import Path

from PIL import Image

spec = importlib.util.spec_from_file_location("inspect_world", Path(__file__).resolve().parents[2] / "tools" / "inspect-world.py")
inspect_world = importlib.util.module_from_spec(spec)
spec.loader.exec_module(inspect_world)

COLOURS = {
    "grass_block": (106, 150, 72), "dirt": (134, 96, 67), "coarse_dirt": (119, 85, 59), "podzol": (106, 80, 40),
    "mud": (60, 57, 61), "packed_mud": (142, 107, 80), "sand": (219, 207, 163), "red_sand": (190, 102, 33),
    "gravel": (131, 127, 126), "mossy_cobblestone": (110, 118, 94), "cobblestone": (127, 127, 127),
    "snow_block": (249, 254, 254), "snow": (249, 254, 254), "powder_snow": (240, 248, 250), "clay": (160, 166, 179),
    "tuff": (108, 109, 102), "blackstone": (42, 36, 41), "magma_block": (142, 63, 31), "lava": (207, 92, 15),
    "packed_ice": (141, 180, 250), "blue_ice": (116, 167, 253), "ice": (145, 183, 253), "calcite": (223, 224, 220),
    "diorite": (188, 188, 188), "moss_block": (89, 109, 45), "smooth_basalt": (72, 72, 78), "basalt": (80, 81, 86),
    "stone": (125, 125, 125), "deepslate": (80, 80, 82), "sandstone": (216, 203, 155), "red_sandstone": (181, 97, 31),
    "smooth_sandstone": (223, 214, 170), "andesite": (136, 136, 136), "granite": (149, 103, 85),
    "terracotta": (152, 94, 67), "red_terracotta": (143, 61, 46), "orange_terracotta": (161, 83, 37),
    "yellow_terracotta": (186, 133, 35), "white_terracotta": (209, 178, 161), "light_gray_terracotta": (135, 106, 97),
    "purple_terracotta": (118, 70, 86), "brown_terracotta": (77, 51, 35), "water": (52, 95, 180),
    "fire_coral_block": (163, 35, 46), "horn_coral_block": (216, 199, 66), "brain_coral_block": (207, 91, 159),
    "bubble_coral_block": (165, 26, 162), "tube_coral_block": (49, 87, 206), "dead_brain_coral_block": (124, 117, 114),
}
PLANTS = ("leaves", "log", "grass", "fern", "flower", "bush", "vine", "bamboo", "cactus", "sugar_cane", "mushroom",
          "tulip", "dandelion", "poppy", "kelp", "seagrass", "lily", "orchid", "allium", "bluet", "daisy", "cornflower")


def colour(name):
    name = name.split(":", 1)[1]
    if name in COLOURS:
        return COLOURS[name]
    if "leaves" in name:
        return (56, 104, 40)
    if "log" in name or "wood" in name:
        return (86, 66, 40)
    return None


BIOMES = {
    "ocean": (48, 86, 160), "deep_ocean": (30, 56, 120), "cold_ocean": (60, 100, 160), "deep_cold_ocean": (40, 70, 125),
    "frozen_ocean": (150, 180, 215), "deep_frozen_ocean": (120, 150, 195), "lukewarm_ocean": (40, 120, 180),
    "deep_lukewarm_ocean": (28, 84, 140), "warm_ocean": (40, 160, 190), "river": (70, 120, 220),
    "frozen_river": (170, 200, 240), "beach": (240, 226, 160), "snowy_beach": (245, 240, 215),
    "stony_shore": (150, 150, 160), "plains": (141, 190, 90), "sunflower_plains": (190, 210, 80),
    "meadow": (130, 205, 140), "forest": (50, 130, 50), "flower_forest": (90, 160, 90), "birch_forest": (110, 160, 90),
    "dark_forest": (30, 80, 40), "taiga": (40, 100, 80), "old_growth_spruce_taiga": (60, 90, 70),
    "old_growth_pine_taiga": (80, 100, 60), "snowy_taiga": (130, 170, 160), "snowy_plains": (240, 240, 245),
    "ice_spikes": (180, 220, 245), "frozen_peaks": (200, 210, 235), "jagged_peaks": (220, 220, 230),
    "stony_peaks": (130, 130, 130), "grove": (170, 200, 190), "snowy_slopes": (215, 225, 235),
    "windswept_hills": (110, 130, 110), "windswept_gravelly_hills": (140, 140, 130),
    "windswept_forest": (80, 120, 90), "windswept_savanna": (200, 170, 90), "jungle": (40, 170, 40),
    "bamboo_jungle": (100, 190, 40), "sparse_jungle": (110, 180, 70), "swamp": (70, 110, 90),
    "mangrove_swamp": (90, 120, 70), "desert": (245, 215, 120), "badlands": (200, 100, 50),
    "eroded_badlands": (220, 120, 60), "wooded_badlands": (170, 110, 70), "savanna": (190, 180, 90),
    "savanna_plateau": (170, 165, 100), "tundra": (160, 150, 110), "marsh": (90, 140, 120),
    "cold_marsh": (120, 150, 150), "steppe": (200, 195, 120), "scrubland": (170, 150, 90),
    "volcanic_wastes": (70, 60, 65), "old_growth_birch_forest": (143, 190, 104),
}
# The biomes of mods are drawn in these, in the order of their names, so that they stand out from ours.
LOUD = [(255, 45, 85), (255, 149, 0), (255, 230, 0), (0, 229, 255), (191, 90, 242), (255, 102, 196), (0, 255, 136),
        (255, 59, 0), (125, 92, 255), (198, 255, 0), (0, 162, 255), (255, 0, 144), (255, 179, 167), (138, 255, 193),
        (208, 160, 255), (255, 243, 176), (64, 255, 208), (255, 122, 122), (150, 60, 20), (20, 110, 110),
        (120, 0, 80), (0, 60, 200), (200, 200, 0), (90, 255, 255)]


def biomes(chunk, top):
    """The biome at the surface of each of a chunk's columns."""
    cells = {}
    for section in chunk.get("sections", []):
        held = section.get("biomes")
        if not held:
            continue
        palette = held["palette"]
        if len(palette) == 1:
            cells[section["Y"]] = (palette, None, 0, 0)
            continue
        raw = held["data"]
        longs = struct.unpack(">%dQ" % (len(raw) // 8), raw) if isinstance(raw, (bytes, bytearray)) else [v & (2 ** 64 - 1) for v in raw]
        bits = max(1, (len(palette) - 1).bit_length())
        cells[section["Y"]] = (palette, longs, bits, 64 // bits)
    out = [None] * 256
    for column, entry in enumerate(top):
        if entry is None:
            continue
        y = entry[1]
        held = cells.get(y >> 4)
        if held is None:
            continue
        palette, longs, bits, per = held
        if longs is None:
            out[column] = palette[0]
            continue
        at = (((y & 15) >> 2) << 4) | (((column >> 4) >> 2) << 2) | ((column & 15) >> 2)
        out[column] = palette[(longs[at // per] >> ((at % per) * bits)) & ((1 << bits) - 1)]
    return out


def columns(chunk):
    """Top visible block and its height for each of a chunk's 256 columns."""
    top = [None] * 256
    sections = sorted(chunk.get("sections", []), key=lambda s: -s["Y"])
    left = 256
    for section in sections:
        states = section.get("block_states")
        if not states:
            continue
        palette = [entry["Name"] for entry in states["palette"]]
        if len(palette) == 1:
            if palette[0] == "minecraft:air":
                continue
            longs = None
        else:
            raw = states["data"]
            longs = struct.unpack(">%dQ" % (len(raw) // 8), raw) if isinstance(raw, (bytes, bytearray)) else [v & (2 ** 64 - 1) for v in raw]
            bits = max(4, (len(palette) - 1).bit_length())
            per = 64 // bits
            mask = (1 << bits) - 1
        shown = [colour(name) for name in palette]
        base = section["Y"] * 16
        for column in range(256):
            if top[column] is not None:
                continue
            for y in range(15, -1, -1):
                if longs is None:
                    index = 0
                else:
                    at = y * 256 + column
                    index = (longs[at // per] >> ((at % per) * bits)) & mask
                if shown[index] is not None:
                    top[column] = (shown[index], base + y, palette[index])
                    left -= 1
                    break
        if left == 0:
            break
    return top


def main():
    world, out = Path(sys.argv[1]), sys.argv[2]
    found = {}
    named = {}
    for region in sorted((world / "region").glob("r.*.mca")):
        for chunk in inspect_world.chunks(region):
            if chunk.get("Status") != "minecraft:full":
                continue
            top = columns(chunk)
            found[(chunk["xPos"], chunk["zPos"])] = top
            if len(sys.argv) > 3:
                named[(chunk["xPos"], chunk["zPos"])] = biomes(chunk, top)

    xs = [x for x, _ in found]
    zs = [z for _, z in found]
    min_x, min_z = min(xs), min(zs)
    width, height = (max(xs) - min_x + 1) * 16, (max(zs) - min_z + 1) * 16
    image = Image.new("RGB", (width, height), (20, 20, 24))
    heights = {}
    pixels = image.load()
    for (cx, cz), top in found.items():
        for column, entry in enumerate(top):
            if entry is None:
                continue
            heights[((cx - min_x) * 16 + column % 16, (cz - min_z) * 16 + column // 16)] = entry

    for (px, pz), (rgb, y, name) in heights.items():
        north = heights.get((px, pz - 1))
        west = heights.get((px - 1, pz))
        shade = 1.0
        if not name.endswith("water"):
            slope = (y - north[1] if north else 0) + (y - west[1] if west else 0)
            shade = max(0.62, min(1.3, 1.0 + slope * 0.09))
        pixels[px, pz] = tuple(min(255, int(c * shade)) for c in rgb)

    if named:
        counts = {}
        drawn = Image.new("RGB", (width, height), (20, 20, 24))
        marks = drawn.load()
        foreign = sorted({name for names in named.values() for name in names
                          if name is not None and name.split(":", 1)[0] not in ("minecraft", "terraforged")})
        colours = dict(BIOMES)
        for i, name in enumerate(foreign):
            colours[name] = LOUD[i % len(LOUD)]
        for (cx, cz), names in named.items():
            for column, name in enumerate(names):
                if name is None:
                    continue
                px, pz = (cx - min_x) * 16 + column % 16, (cz - min_z) * 16 + column // 16
                short = name if name in colours else name.split(":", 1)[1]
                counts[short] = counts.get(short, 0) + 1
                rgb = colours.get(short, (255, 0, 255))
                y = heights[(px, pz)][1]
                north = heights.get((px, pz - 1))
                west = heights.get((px - 1, pz))
                slope = (y - north[1] if north else 0) + (y - west[1] if west else 0)
                shade = max(0.75, min(1.2, 1.0 + slope * 0.05))
                marks[px, pz] = tuple(min(255, int(c * shade)) for c in rgb)
        drawn.save(sys.argv[3])
        total = sum(counts.values())
        for short, count in sorted(counts.items(), key=lambda item: -item[1]):
            print("%-28s %5.1f%%  #%02x%02x%02x" % ((short, 100.0 * count / total) + colours.get(short, (255, 0, 255))))

    scale = max(1, 1536 // max(width, height))
    image.resize((width * scale, height * scale), Image.NEAREST).save(out)
    print(out, width, height, len(found), "chunks")


if __name__ == "__main__":
    main()
