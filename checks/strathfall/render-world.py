"""Draws a saved world from above, a pixel a block: the top block of every column, shaded by height.

Usage: python3 checks/strathfall/render-world.py <world> <out.png>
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
    for region in sorted((world / "region").glob("r.*.mca")):
        for chunk in inspect_world.chunks(region):
            if chunk.get("Status") != "minecraft:full":
                continue
            found[(chunk["xPos"], chunk["zPos"])] = columns(chunk)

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

    scale = max(1, 1536 // max(width, height))
    image.resize((width * scale, height * scale), Image.NEAREST).save(out)
    print(out, width, height, len(found), "chunks")


if __name__ == "__main__":
    main()
