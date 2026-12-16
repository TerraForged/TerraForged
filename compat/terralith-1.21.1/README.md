# Terralith overlay for Minecraft 1.21.1

This optional datapack targets TerraForged for Minecraft 1.21.1 and Terralith 2.5.8. A bounded Fabric check verified the TerraForged generator, 337 full chunks, actual Terralith lavender-forest biomes, and clean save/shutdown. It does not certify every Terralith feature or structure.

Terralith 2.5.8 includes `data/minecraft/dimension/overworld.json`, replacing the selected world preset's Overworld generator. This overlay replaces that definition with TerraForged's bundled preset while leaving Terralith's biome and structure resources available. It does not reproduce Terralith terrain shapes or combine two terrain generators.

For a new disposable world, copy `Terralith_1.21_v2.5.8.zip` and this directory into the world's `datapacks`; name this directory `terraforged-terralith-1.21.1`. Set `level-type=terraforged:normal` and `initial-enabled-packs=vanilla,file/Terralith_1.21_v2.5.8.zip,file/terraforged-terralith-1.21.1` on a dedicated server. The overlay must have higher priority than Terralith. Verify enabled pack order, world loading, chunk generation, and the saved Overworld generator before treating the combination as compatible.

Do not apply this overlay to an existing world: changing its generator can create seams. Nether and End definitions remain supplied by the chosen world preset and other packs. The separate `compat/terralith` directory documents the earlier Minecraft 1.20.1 fixture and must not substitute for this pack.
