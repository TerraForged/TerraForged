package com.terraforged.strathfall.world;

/** Loose surface materials. {@link #SCREE} and {@link #ROCK} take their appearance from the bedrock beneath. */
public enum Soil {
    GRASS(0x5f9a3c, true),
    GRASS_DRY(0x9aa05a, true),
    GRASS_SUNNY(0x7fae3e, true),
    GRASS_COLD(0x6f8f6a, true),
    GRASS_WET(0x4f8f4a, true),
    GRASS_DEEP(0x2f7f34, true),
    DIRT(0x7a5a3c, false),
    DIRT_DRY(0x9a7a52, false),
    DIRT_COLD(0x6a5a4c, false),
    MUD(0x5a4a38, false),
    MUD_DRY(0x8a7458, false),
    SAND(0xdccf9a, false),
    SAND_RED(0xc98a5a, false),
    SAND_WHITE(0xf0ead2, false),
    GRAVEL(0x8d8a84, false),
    GRAVEL_SAND(0xb8ad8c, false),
    PEBBLES(0x9c9a94, false),
    /** Stony ground grown over with moss, as lies between the heath of cold open country. */
    GRAVEL_MOSSY(0x6f7147, false),
    SNOW(0xf6f8fb, false),
    NEEDLES(0x6a5a34, false),
    CLAY_OCEAN(0x7f8f96, false),
    ASH(0x4b4747, false),
    SAND_ASH(0x3d3a3c, false),
    /** Cooled lava, and lava still glowing through its cracked crust. */
    MAGMA(0x2a2326, false),
    LAVA_CRUST(0xb8431c, false),
    ICE(0xb9dcef, false),
    /** Dense blue ice, as shows in the walls of a crevasse. */
    ICE_CLEAR(0x87c6e3, false),
    SCREE(0x8a8a8a, false),
    ROCK(0x808080, false),
    /** The crust of a salt flat. */
    SALT(0xe9e6df, false),
    /** The rim of a polygon in the crust of a salt flat, level with the rest and a shade greyer. */
    SALT_RIM(0xcfcfcf, false),

    // The sea floor's own materials. They come last so that every soil before them keeps its number.
    /** Live coral in the colours its colonies grow in, and the dead coral rock a reef is built of. */
    CORAL_RED(0xac2f31, false),
    CORAL_ORANGE(0xe97026, false),
    CORAL_YELLOW(0xe8c65d, false),
    CORAL_PINK(0xcf6981, false),
    CORAL_PURPLE(0xa17aca, false),
    CORAL_VIOLET(0xcc79d0, false),
    CORAL_BLUE(0x4d7bb8, false),
    CORAL_CYAN(0x5cc4e7, false),
    CORAL_GREEN(0x61bd4d, false),
    CORAL_LIME(0x96c469, false),
    CORAL_WHITE(0xc6cfd4, false),
    CORAL_DEAD(0xd9d3cc, false),
    /** Coral sand with broken coral washed into it, as in a lagoon. */
    GRAVEL_SAND_WHITE(0xc8ac64, false),
    /** A green mat over the sand of temperate shallows. */
    MOSS(0x5c7d27, false),
    PEBBLES_FROZEN(0x444948, false),
    /** Gravel of the dark rock of volcanic seas, and the stone of a vent's chimney. */
    GRAVEL_BASALT(0x49412f, false),
    GRAVEL_VOLCANIC(0x3c3231, false),
    BASALT(0x484533, false),
    /** The pale ooze of the warm abyss, made of the shells of plankton. */
    OOZE(0xc7c2b5, false);

    public static final Soil[] VALUES = values();

    public final int color;
    /** Grass blocks are recoloured by the climate tint. */
    public final boolean tinted;

    Soil(final int color, final boolean tinted) {
        this.color = color;
        this.tinted = tinted;
    }
}
