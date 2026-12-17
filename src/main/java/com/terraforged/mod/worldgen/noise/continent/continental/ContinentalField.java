package com.terraforged.mod.worldgen.noise.continent.continental;

import com.terraforged.noise.Module;
import com.terraforged.noise.Source;

public final class ContinentalField {
    public static final float SEA_LEVEL = 63;
    public static final double SCALE = 8192;

    private final Module continents = Source.builder().seed(1376312589).frequency(0.38).octaves(2).simplex();
    private final Module regions = Source.builder().seed(19349663).frequency(1.3).octaves(2).simplex();
    private final Module coast = Source.builder().seed(83492791).frequency(5.2).octaves(2).simplex();
    private final Module warpX = Source.builder().seed(73428767).frequency(0.65).octaves(2).simplex();
    private final Module warpZ = Source.builder().seed(912931).frequency(0.65).octaves(2).simplex();
    private final Module relief = Source.builder().seed(472882049).frequency(3.7).octaves(3).simplex();

    public float continentalness(int seed, double x, double z) {
        return clamp(0.5f + land(seed, x, z) * 3.0f);
    }

    public float elevation(int seed, double x, double z) {
        float land = land(seed, x, z);
        if (land <= 0) return SEA_LEVEL - Math.min(48, -land * 240);
        float inland = clamp(land * 5);
        float mountain = relief.getValue(seed, (float) (x / SCALE), (float) (z / SCALE));
        return SEA_LEVEL + land * 180 + inland * inland * mountain * 125;
    }

    private float land(int seed, double x, double z) {
        float nx = (float) (x / SCALE);
        float nz = (float) (z / SCALE);
        float px = nx + (warpX.getValue(seed, nx, nz) - 0.5f) * 0.8f;
        float pz = nz + (warpZ.getValue(seed, nx, nz) - 0.5f) * 0.8f;
        float parent = continents.getValue(seed, px, pz);
        float region = regions.getValue(seed, px, pz);
        float detail = coast.getValue(seed, px, pz);
        return parent * 0.62f + region * 0.30f + detail * 0.08f - 0.485f;
    }

    private static float clamp(float value) {
        return Math.max(0, Math.min(1, value));
    }
}
