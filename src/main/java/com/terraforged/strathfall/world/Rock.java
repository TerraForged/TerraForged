package com.terraforged.strathfall.world;

/** Bedrock lithologies. Hardness in [0, 1] drives erodibility, cliff steepness and soil cover. */
public enum Rock {
    STONE(0.74, 0x8a8d8f),
    QUARTZITE(0.92, 0xd9d3c7),
    MARBLE(0.66, 0xe6e2dc),
    SLATE(0.60, 0x7c7f80),
    BASALT(0.70, 0x3b3d42),
    VOLCANIC(0.50, 0x5a4744),
    CALCITE(0.50, 0xcfc8ae),
    SANDSTONE(0.40, 0xcaa86a),
    SANDSTONE_RED(0.42, 0xb5603c),
    SANDSTONE_WHITE(0.38, 0xe3d9bd),
    SHALE(0.30, 0x6f6a5c),
    CHALK(0.24, 0xeeeee6),
    CLAY_RED(0.18, 0x693a29),
    CLAY_SCARLET(0.18, 0xad523f),
    CLAY_ORANGE(0.18, 0xad7c40),
    CLAY_YELLOW(0.18, 0xcca055),
    CLAY_BEIGE(0.18, 0xbea97d),
    CLAY_WHITE(0.18, 0xc9c6c1),
    CLAY_GREY(0.18, 0x96a4ab),
    CLAY_PURPLE(0.18, 0x60414b);

    public static final Rock[] VALUES = values();

    /** True for the rock of lava: basalt and the volcanic rock bedded with it. */
    public boolean volcanic() {
        return this == BASALT || this == VOLCANIC;
    }

    public final double hardness;
    public final int color;

    Rock(final double hardness, final int color) {
        this.hardness = hardness;
        this.color = color;
    }
}
