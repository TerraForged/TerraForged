# Terralith overlay for Minecraft 1.21.11

This optional datapack targets TerraForged for Minecraft 1.21.11 and Terralith 2.6.1. It is the [1.21.1 overlay](../terralith-1.21.1/README.md) with its pack format raised to 1.21.11; it has not yet been checked against Terralith 2.6.1 in a running game.

Like the 1.21.1 overlay, it replaces Terralith's `data/minecraft/dimension/overworld.json` with TerraForged's bundled preset, leaving Terralith's biome and structure resources available. It does not reproduce Terralith terrain shapes or combine two terrain generators.

For a new disposable world, copy Terralith's datapack and this directory into the world's `datapacks`, named `terraforged-terralith-1.21.11`, with this overlay above Terralith in pack order. Do not apply it to an existing world: changing its generator can create seams.
