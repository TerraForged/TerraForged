import argparse
from collections import Counter
import importlib.util
import json
from pathlib import Path

module_path = Path(__file__).with_name("inspect-world.py")
spec = importlib.util.spec_from_file_location("world_reader", module_path)
reader = importlib.util.module_from_spec(spec)
spec.loader.exec_module(reader)


def values(container, count, minimum_bits, default):
    palette = container.get("palette", [default])
    if not palette:
        raise ValueError("Empty palette")
    if len(palette) == 1:
        return [palette[0]] * count
    bits = max(minimum_bits, (len(palette) - 1).bit_length())
    per_long = 64 // bits
    mask = (1 << bits) - 1
    data = container["data"]
    return [palette[(data[index // per_long] >> ((index % per_long) * bits)) & mask]
            for index in range(count)]


def compare(before, after, key, count, minimum_bits, default, changes):
    old, new = before.get(key, {}), after.get(key, {})
    if old == new:
        return False
    different = False
    for a, b in zip(values(old, count, minimum_bits, default), values(new, count, minimum_bits, default)):
        if a != b:
            changes[json.dumps(a, sort_keys=True) + " -> " + json.dumps(b, sort_keys=True)] += 1
            different = True
    return different


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("before", type=Path)
    parser.add_argument("after", type=Path)
    args = parser.parse_args()
    if not args.before.is_dir() or not args.after.is_dir():
        parser.error("Both inputs must be region directories")
    common = encoded = logical = 0
    blocks, biomes = Counter(), Counter()
    for region in sorted(args.before.glob("r.*.*.mca")):
        counterpart = args.after / region.name
        if not counterpart.exists():
            continue
        previous = {(chunk["xPos"], chunk["zPos"]): chunk for chunk in reader.chunks(region)
                    if chunk.get("Status") == "minecraft:full"}
        for chunk in reader.chunks(counterpart):
            old = previous.get((chunk["xPos"], chunk["zPos"]))
            if old is None or chunk.get("Status") != "minecraft:full":
                continue
            common += 1
            old_sections = {section["Y"]: section for section in old.get("sections", [])}
            new_sections = {section["Y"]: section for section in chunk.get("sections", [])}
            encoded_change = logical_change = False
            for y in old_sections.keys() | new_sections.keys():
                a, b = old_sections.get(y, {}), new_sections.get(y, {})
                encoded_change |= a.get("block_states") != b.get("block_states") or a.get("biomes") != b.get("biomes")
                logical_change |= compare(a, b, "block_states", 4096, 4, {"Name": "minecraft:air"}, blocks)
                logical_change |= compare(a, b, "biomes", 64, 1, "minecraft:plains", biomes)
            encoded += encoded_change
            logical += logical_change
    if common == 0:
        parser.error("No common full chunks; comparison cannot establish equivalence")
    print(json.dumps({"common_full_chunks": common, "encoding_changed_chunks": encoded,
                      "logical_changed_chunks": logical, "block_transitions": dict(blocks),
                      "biome_cell_transitions": dict(biomes)}, sort_keys=True, indent=2))


if __name__ == "__main__":
    main()
