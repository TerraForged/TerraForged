import argparse
from collections import Counter
import gzip
import hashlib
import io
import json
from pathlib import Path
import struct
import zlib


class Nbt:
    def __init__(self, data):
        self.input = io.BytesIO(data)

    def read(self, size):
        if size < 0:
            raise ValueError("Negative NBT length")
        value = self.input.read(size)
        if len(value) != size:
            raise ValueError("Truncated NBT")
        return value

    def number(self, fmt):
        return struct.unpack(">" + fmt, self.read(struct.calcsize(fmt)))[0]

    def string(self):
        return self.read(self.number("H")).decode("utf-8", errors="replace")

    def value(self, kind):
        if 1 <= kind <= 6:
            return self.number({1: "b", 2: "h", 3: "i", 4: "q", 5: "f", 6: "d"}[kind])
        if kind == 7:
            return self.read(self.number("i"))
        if kind == 8:
            return self.string()
        if kind == 9:
            subtype, count = self.number("B"), self.number("i")
            if count < 0:
                raise ValueError("Negative NBT list length")
            return [self.value(subtype) for _ in range(count)]
        if kind == 10:
            result = {}
            while True:
                subtype = self.number("B")
                if subtype == 0:
                    return result
                name = self.string()
                result[name] = self.value(subtype)
        if kind in (11, 12):
            count = self.number("i")
            if count < 0:
                raise ValueError("Negative NBT array length")
            fmt = "i" if kind == 11 else "q"
            return list(struct.unpack(">" + str(count) + fmt, self.read(count * struct.calcsize(fmt))))
        raise ValueError("Unsupported NBT tag: " + str(kind))

    def root(self):
        kind = self.number("B")
        self.string()
        return self.value(kind)


def chunks(region):
    with region.open("rb") as source:
        offsets = source.read(4096)
        if not offsets:
            return
        if len(offsets) != 4096:
            raise ValueError("Truncated region header: " + str(region))
        rx, rz = map(int, region.stem.split(".")[1:])
        for index in range(1024):
            sector = int.from_bytes(offsets[index * 4:index * 4 + 3], "big")
            if sector == 0:
                continue
            source.seek(sector * 4096)
            length = struct.unpack(">I", source.read(4))[0]
            compression = source.read(1)[0]
            if compression & 128:
                cx, cz = rx * 32 + index % 32, rz * 32 + index // 32
                payload = region.with_name(f"c.{cx}.{cz}.mcc").read_bytes()
                compression &= 127
            else:
                payload = source.read(length - 1)
            if compression == 1:
                payload = gzip.decompress(payload)
            elif compression == 2:
                payload = zlib.decompress(payload)
            elif compression != 3:
                raise ValueError("Unsupported region compression: " + str(compression))
            yield Nbt(payload).root()


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("world", type=Path)
    parser.add_argument("--hashes", type=Path)
    args = parser.parse_args()
    metadata = Nbt(gzip.decompress((args.world / "level.dat").read_bytes())).root()["Data"]
    settings = metadata["WorldGenSettings"]
    report = {"world": {"seed": settings["seed"],
                        "overworld_generator": settings["dimensions"]["minecraft:overworld"]["generator"]["type"]}}
    hashes = {}
    for dimension, region_dir in (("overworld", args.world / "region"),
                                  ("nether", args.world / "DIM-1/region"),
                                  ("end", args.world / "DIM1/region")):
        statuses, biomes, structures = Counter(), Counter(), Counter()
        for region in sorted(region_dir.glob("r.*.*.mca")):
            for chunk in chunks(region):
                statuses[chunk.get("Status", "unknown")] += 1
                if chunk.get("Status") == "minecraft:full":
                    for section in chunk.get("sections", []):
                        biomes.update(section.get("biomes", {}).get("palette", []))
                    for name, start in chunk.get("structures", {}).get("starts", {}).items():
                        if start.get("id", "INVALID") != "INVALID":
                            structures[name] += 1
                if args.hashes and chunk.get("Status") == "minecraft:full":
                    sections = [{key: section[key] for key in ("Y", "block_states", "biomes") if key in section}
                                for section in chunk.get("sections", [])]
                    payload = json.dumps(sections, sort_keys=True, separators=(",", ":")).encode()
                    key = f"{dimension}:{chunk['xPos']}:{chunk['zPos']}"
                    hashes[key] = hashlib.sha256(payload).hexdigest()
        report[dimension] = {"chunk_statuses": dict(statuses), "full_chunk_biome_palette_occurrences": dict(biomes),
                             "full_chunk_structure_starts": dict(structures)}
    if args.hashes:
        args.hashes.write_text(json.dumps(hashes, sort_keys=True, indent=2) + "\n")
    print(json.dumps(report, sort_keys=True, indent=2))


if __name__ == "__main__":
    main()
