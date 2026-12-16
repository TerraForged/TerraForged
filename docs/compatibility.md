# Minecraft 1.21.1 compatibility

Target: NeoForge and Fabric. The table records bounded runtime checks and remaining fixtures. The [1.20.1 compatibility record](compatibility-1.20.1.md) preserves earlier findings and executed checks; its third-party versions and outcomes do not apply automatically to 1.21.1.

Shared fixes preserve third-party feature placement, separate structure stages from feature lists, scope the TerraForged dimension type, and avoid global boat-physics changes. Use the separate [1.21.1 Terralith overlay](../compat/terralith-1.21.1/README.md) to retain TerraForged terrain with Terralith 2.5.8. The historical overlay remains scoped to 1.20.1.

## Pinned fixtures

`python tools/fetch-compatibility-artifacts.py /absolute/output/path` downloads these official artifacts and verifies the SHA-512 hashes recorded in `tools/compatibility-artifacts.json`. Downloads and extended runtime checks remain outside Gradle and CI.

| Fixture | Version | Loader | Status |
| --- | --- | --- | --- |
| Biomes O’ Plenty | 21.1.0.14 | NeoForge | 436 full chunks; actual BOP palettes and structure starts |
| TerraBlender | 4.1.0.8 | NeoForge, BOP dependency | Passed with BOP |
| GlitchCore | 2.1.0.2 | NeoForge, BOP dependency | Passed with BOP |
| Lithium | 0.15.4 | Fabric | Fresh generation, 64 loaded checks, locate, save and shutdown passed |
| Sodium | 0.8.15 | Fabric and NeoForge clients | Login, registry synchronization and terrain rendering passed on both loaders |
| Terralith | 2.5.8 | Datapack on Fabric | Overlay verified; 337 full chunks, actual lavender-forest palettes, mineshafts and trial chamber |

Initial checks use one fixture at a time, fresh TerraForged worlds, and verified saved generator metadata. Biome inclusion does not imply that another datapack’s terrain algorithm controls TerraForged generation.

Terralith’s dimension definition still replaces the selected world preset. The optional overlay explicitly selects TerraForged generation. The bounded selection did not produce a Terralith-specific structure, so no such structure-generation claim is made for 1.21.1.

The NeoForge BOP fixture contained lavender-field, redwood-forest, Mediterranean-forest and woodland palettes, plus a plains village, mineshaft, ruined portal and two trial-chamber starts. Both baseline and fixture passed 64 requested loaded-chunk checks and clean saves/shutdowns. These are bounded checks, not full modpack certification.
