# Terralith overlay for Minecraft 1.20.1

This optional datapack selects TerraForged for the Overworld while retaining Terralith's biome and structure resources. It requires TerraForged and Terralith. It does not combine the two terrain generators or reproduce Terralith's terrain shapes.

Terralith 2.5.4 supplies `data/minecraft/dimension/overworld.json`, which replaces the selected world preset's Overworld generator. Selecting the TerraForged preset alone therefore does not retain TerraForged terrain. This overlay explicitly replaces that dimension definition using the bundled TerraForged preset.

For a **new world**, put the Terralith zip and this directory under the world's `datapacks`. Enable this overlay after Terralith, at higher priority, and select the TerraForged preset. On a dedicated server set `level-type=terraforged:normal` and `initial-enabled-packs=vanilla,file/Terralith_1.20_v2.5.4.zip,file/terraforged-terralith`, naming the copied overlay directory `terraforged-terralith`. Verify enabled pack order and use `tools/inspect-world.py` after saving to confirm `overworld_generator` is `terraforged:generator`.

Do not add this overlay to an existing world: changing its generator can create terrain seams. Do not enable it for a vanilla or another generator's world. The overlay deliberately owns the Overworld dimension definition; Nether and End definitions remain supplied by the selected preset and other packs.
