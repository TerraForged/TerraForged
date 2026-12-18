"""
Writes a data pack of made-up biomes that stand in for a mod's, to try the placing of modded biomes without the mod.

Usage: python3 checks/strathfall/standin/make-pack.py <minecraft-resources.jar> <out-dir>

Each stand-in is a copy of one of the game's biomes under the "standin" namespace, with its own temperature and
downfall and the tags a mod would give it. The list below is all there is to it; ModdedBiomeRender reads the pack
this writes, so the check and a real server see the same biomes.
"""
import json
import sys
import zipfile
from pathlib import Path

# name: (biome copied, temperature, downfall, tags)
STANDINS = {
    "redwood_forest": ("old_growth_pine_taiga", 0.3, 0.8, ["minecraft:is_taiga"]),
    "maple_woods": ("forest", 0.6, 0.7, ["minecraft:is_forest"]),
    "snowy_maple_woods": ("forest", -0.2, 0.5, ["minecraft:is_forest", "c:is_snowy"]),
    "mystic_grove": ("flower_forest", 0.7, 0.8, ["minecraft:is_forest", "terraforged:rare"]),
    "lavender_field": ("meadow", 0.8, 0.5, ["c:is_plains", "c:is_rare"]),
    "pasture": ("plains", 0.8, 0.5, ["c:is_plains"]),
    "prairie": ("plains", 0.9, 0.25, []),
    "moor": ("plains", 0.4, 0.6, []),
    "bayou": ("swamp", 0.9, 0.9, ["c:is_swamp"]),
    "tundra_bog": ("swamp", 0.2, 0.8, ["c:is_swamp", "c:is_sparse_vegetation/overworld"]),
    "coral_shallows": ("warm_ocean", 0.9, 0.5, ["minecraft:is_ocean"]),
    "highland": ("stony_peaks", 0.4, 0.4, ["c:is_mountain/slope"]),
    "crag": ("stony_peaks", 0.3, 0.3, ["terraforged:habitat/mountain"]),
    "wasteland": ("badlands", 2.0, 0.0, ["c:is_wasteland"]),
    "lush_desert": ("desert", 2.0, 0.1, ["c:is_desert"]),
    "tropics": ("jungle", 0.95, 0.9, ["minecraft:is_jungle"]),
    "lush_savanna": ("savanna", 1.8, 0.2, ["minecraft:is_savanna"]),
    "dune_beach": ("beach", 0.8, 0.4, ["minecraft:is_beach"]),
    "glowing_grotto": ("lush_caves", 0.5, 0.5, ["c:is_cave"]),
    "shunned_fen": ("swamp", 0.8, 0.9, ["c:is_swamp", "terraforged:excluded"]),
}


def main():
    jar, out = zipfile.ZipFile(sys.argv[1]), Path(sys.argv[2])
    (out / "pack.mcmeta").parent.mkdir(parents=True, exist_ok=True)
    (out / "pack.mcmeta").write_text(json.dumps({"pack": {"pack_format": 48, "description": "Stand-ins for modded biomes"}}, indent=2))

    tags = {"minecraft:is_overworld": []}
    for name, (source, temperature, downfall, named) in STANDINS.items():
        biome = json.loads(jar.read("data/minecraft/worldgen/biome/%s.json" % source))
        biome["temperature"] = temperature
        biome["downfall"] = downfall
        path = out / "data/standin/worldgen/biome" / (name + ".json")
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(json.dumps(biome, indent=2))
        for tag in ["minecraft:is_overworld"] + named:
            tags.setdefault(tag, []).append("standin:" + name)

    for tag, values in tags.items():
        namespace, name = tag.split(":")
        path = out / "data" / namespace / "tags/worldgen/biome" / (name + ".json")
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(json.dumps({"replace": False, "values": values}, indent=2))


main()
