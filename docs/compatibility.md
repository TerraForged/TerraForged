# Compatibility review

Reviewed against the legacy 1.19 source during the 1.20.1 port. These are source findings and a manual verification plan, not certification of other mods.

## Findings

- Fixed structure placement being skipped when a biome has no feature list for that decoration stage. `FeatureDecorator.getStageFeatures` returns null for stages beyond the biome feature-list length; structure stages are independent of that length. `VanillaDecorator.decorate` now places structures before conditionally placing features. Verify with a structure assigned to a late decoration stage and a biome with no features at that stage. This is a source-confirmed defect, not a claimed reproduction of historical Mowzie's Mobs reports.

- Fixed the bundled dimension type overriding `minecraft:overworld`; the TerraForged preset now uses `terraforged:overworld`. Vanilla and other presets retain their own dimension type.
- Fixed terrain resource directories not matching their registry keys, preventing normal loading of the bundled terrain definitions.
- `VegetationFeatures.create` classifies features by path fragments including `tree`, `oak` and `grass`, ignoring namespace. Custom vegetation removes placement modifiers such as biome filters and counts from classified trees. Applying that heuristic to another mod's registered feature changes its placement contract. The port preserves third-party features in the ordinary feature path rather than reinterpreting their names.
- `BiomeUtil.getOverworldBiomes` selects `minecraft:is_overworld` holders. Biome mods and datapacks must populate this tag or explicitly configure TerraForged climate entries. Do not indiscriminately import every biome: this would allow Nether, End and custom-dimension biomes into the Overworld.
- Removed the global `BoatHook`/`MixinBoat` movement override. Vanilla boat physics now apply consistently on client and server, including other generators and dimensions. This removes the legacy assistance that prevented player-ridden boats sinking in flowing water; navigating flowing rivers can therefore behave differently. `Surface.smoothWater` creates level-2 water near smoothable edges, so those locations specifically need navigation checks. Terrain generation does not depend on this hook.
- Other terrain generators cannot simultaneously own the same dimension's chunk generator. Support for biome additions does not imply support for another generator's density functions or terrain presets.

Historical reports: [Mowzie's Mobs structure crash #301](https://github.com/TerraForged/TerraForged/pull/301) describes a 2021 Barakoa village crash; it does not establish a 1.20.1 defect. [Nether/End biome question #300](https://github.com/TerraForged/TerraForged/pull/300) is a question, not a reproduced incompatibility. [Fabric startup fix #302](https://github.com/TerraForged/TerraForged/pull/302) has no explanatory body. Do not label these as fixed without reproduction.

## Manual validation

Run separately from ordinary builds, for each loader:

1. Create a fresh TerraForged world and a vanilla control with the same seed. Generate chunks, restart, and visit existing and new chunks; inspect logs for registry, feature-order and structure failures.
2. Add a datapack with a tagged Overworld biome and a uniquely named placed feature. Confirm the biome is selectable and the feature's biome and count constraints remain effective.
3. Add compatible releases of Biomes O' Plenty or another biome mod, plus its required dependencies. Check biome inclusion, vegetation, custom surface blocks and structures. Verify Nether and End behavior separately.
4. Add a structure mod and locate/generate its structures across chunk boundaries. Reproduce the historical Mowzie's Mobs report only if that mod has a compatible release.
5. Test current loader-compatible performance mods individually, then together. Record exact versions, seed, dimensions, chunk coordinates, errors, generation throughput, allocation profile and peak heap. No Sodium, Lithium, C2ME or equivalent compatibility is claimed without this run.
6. Compare player-ridden boats in TerraForged and vanilla dimensions, including flowing water and underwater transitions, on client and dedicated server.

## Pinned manual fixtures

`python tools/fetch-compatibility-artifacts.py /workspace/scratch/compatibility-artifacts` downloads and checks SHA-512 hashes from `tools/compatibility-artifacts.json`. This command is independent of Gradle and CI. The manifest records official Modrinth version IDs, CDN URLs, current project license metadata and required dependency metadata. Third-party artifacts remain outside the repository; license metadata is not a redistribution grant.

| Fixture | Version | Target | Purpose |
| --- | --- | --- | --- |
| Terralith | 2.5.4 | Datapack, either loader | Biome registry/feature constraints; its terrain functions are not promised to control TerraForged terrain |
| Lithium | mc1.20.1-0.11.4-fabric | Fabric | Server world-generation and optimization smoke |
| Sodium | mc1.20.1-0.5.13-fabric | Fabric client only | Rendering smoke; do not put in dedicated server mods |
| Biomes O' Plenty | 18.0.0.592 | Forge | Biome, feature and surface integration |
| TerraBlender | 3.0.1.11, beta | Forge | Required Biomes O' Plenty dependency; upstream lists this version as beta |

The downloader was run successfully and verified all five hashes. No server or client compatibility outcome follows from successful downloads. Use separate fresh run directories for baseline, Terralith, Lithium, and Biomes O' Plenty plus TerraBlender. Install Terralith under the world's `datapacks`, loader-specific jars under `mods`, and retain the TerraForged preset when creating the world. Verify the selected preset after datapacks load, since another pack may replace world presets. Run each setup with the same seed and save logs; do not combine all fixtures for the initial check.
