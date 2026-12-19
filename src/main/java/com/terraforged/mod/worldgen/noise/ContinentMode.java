package com.terraforged.mod.worldgen.noise;

import com.mojang.serialization.Codec;
import net.minecraft.util.StringRepresentable;

public enum ContinentMode implements StringRepresentable {
    /** Terrain, rivers and climate from simulated regions, see StrathfallNoise. */
    STRATHFALL("strathfall");

    public static final Codec<ContinentMode> CODEC = StringRepresentable.fromEnum(ContinentMode::values);
    private final String name;

    ContinentMode(String name) {
        this.name = name;
    }

    @Override
    public String getSerializedName() {
        return name;
    }
}
