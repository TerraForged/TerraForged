"""Fails when the biomes a world could have place features in orders that disagree, which makes Minecraft refuse
the world with "Feature order cycle found". Reads the vanilla biomes from the Minecraft jar, TerraForged's from its
generated data, and any other mod jars or datapack folders given after them."""
import glob, json, os, sys, zipfile
from collections import defaultdict

BIOME = "/worldgen/biome/"


def biomes_in(path):
    if zipfile.is_zipfile(path):
        with zipfile.ZipFile(path) as jar:
            for name in jar.namelist():
                if name.startswith("data/") and BIOME in name and name.endswith(".json"):
                    yield name, json.loads(jar.read(name))
    else:
        for name in glob.glob(os.path.join(path, "**", "*.json"), recursive=True):
            name = name.replace(os.sep, "/")
            if BIOME in name:
                with open(name, encoding="utf-8") as file:
                    yield name, json.load(file)


def biome_id(name):
    namespace = name.split("data/", 1)[1].split("/", 1)[0]
    return namespace + ":" + name.split(BIOME, 1)[1][:-5]


def main(sources):
    # 1. Each biome's features in turn, steps run together, as Minecraft's FeatureSorter reads them.
    biomes = {}
    for source in sources:
        for name, biome in biomes_in(source):
            biomes[biome_id(name)] = biome.get("features", [])
    after = defaultdict(set)
    placed_by = defaultdict(set)
    for biome, steps in biomes.items():
        previous = None
        for step, features in enumerate(steps):
            for feature in features:
                node = (step, feature)
                if previous is not None:
                    if previous == node:
                        print(f"{biome} places {feature} twice in a row")
                    after[previous].add(node)
                    placed_by[previous, node].add(biome)
                previous = node

    # 2. A pair placed one way round is in a cycle when the second can lead back to the first.
    def leads_to(start, goal):
        seen, stack = {start}, [start]
        while stack:
            node = stack.pop()
            if node == goal:
                return True
            for next_node in after[node] - seen:
                seen.add(next_node)
                stack.append(next_node)
        return False

    print(f"{len(biomes)} biomes from {len(sources)} sources")
    bad = sorted((pair, placed_by[pair]) for pair in placed_by if leads_to(pair[1], pair[0]))
    for (first, second), by in bad:
        print(f"step {first[0]}: {first[1]} before {second[1]} in {', '.join(sorted(by))}")
    print("feature order cycle found" if bad else "no feature order cycle")
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
