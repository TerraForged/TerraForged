/*
 * MIT License
 *
 * Copyright (c) 2021 TerraForged
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

package com.terraforged.mod.worldgen.biome;

import com.mojang.serialization.MapCodec;
import com.terraforged.mod.data.codec.WorldGenCodec;
import com.terraforged.engine.util.pos.PosUtil;
import com.terraforged.mod.util.storage.LongCache;
import com.terraforged.mod.util.storage.LossyCache;
import com.terraforged.mod.worldgen.biome.util.BiomeMapManager;
import com.terraforged.mod.worldgen.cave.CaveType;
import com.terraforged.mod.worldgen.noise.INoiseGenerator;
import com.terraforged.mod.worldgen.noise.strathfall.StrathfallNoise;
import it.unimi.dsi.fastutil.objects.ObjectLinkedOpenHashSet;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;

import java.util.Set;

public class Source extends BiomeSource {
    public static final MapCodec<Source> CODEC = WorldGenCodec.CODEC.xmap(access -> new Source(null, access), Source::getRegistries);
    public static final Climate.Sampler NOOP_CLIMATE_SAMPLER = Climate.empty();

    protected int seed;
    protected final INoiseGenerator noise;
    protected final RegistryAccess registries;
    protected final Set<Holder<Biome>> possibleBiomes;
    protected BiomeSampler biomeSampler;
    protected BiomeMapManager biomeMapManager;
    protected CaveBiomeSampler caveBiomeSampler;
    protected final LongCache<Holder<Biome>> cache = LossyCache.concurrent(2048, i -> (Holder<Biome>[]) new Holder[i]);

    public Source(INoiseGenerator noise, RegistryAccess access) {
        super();
        this.registries = access;
        this.noise = noise;
        this.biomeMapManager = new BiomeMapManager(access);
        this.possibleBiomes = new ObjectLinkedOpenHashSet<>(biomeMapManager.getOverworldBiomes());
        this.biomeSampler = createSampler(noise, biomeMapManager);
        this.caveBiomeSampler = new CaveBiomeSampler(800, biomeMapManager);
    }

    private static BiomeSampler createSampler(INoiseGenerator noise, BiomeMapManager biomeMapManager) {
        if (noise instanceof StrathfallNoise strathfall) {
            return new StrathfallBiomeSampler(strathfall, biomeMapManager);
        }
        return new BiomeSampler(noise, biomeMapManager);
    }

    public void withSeed(long seed) {
        this.seed = (int) seed;
        this.biomeMapManager = new BiomeMapManager(registries);
        this.possibleBiomes.clear();
        this.possibleBiomes.addAll(biomeMapManager.getOverworldBiomes());
        this.biomeSampler = createSampler(noise, biomeMapManager);
        this.caveBiomeSampler = new CaveBiomeSampler(800, biomeMapManager);
    }

    @Override
    public Set<Holder<Biome>> possibleBiomes() {
        return possibleBiomes;
    }

    @Override
    protected java.util.stream.Stream<Holder<Biome>> collectPossibleBiomes() {
        return possibleBiomes.stream();
    }

    @Override
    protected MapCodec<? extends BiomeSource> codec() {
        return CODEC;
    }

    /**
     * Searches for a biome, as the placing of strongholds and the locate command do. A search that starts in a
     * region not yet simulated finds nothing, since simulating regions far from any player just to answer it would
     * hold up the chunks players are waiting for.
     */
    @Override
    public com.mojang.datafixers.util.Pair<net.minecraft.core.BlockPos, Holder<Biome>> findBiomeHorizontal(
            int x, int y, int z, int radius, int interval, java.util.function.Predicate<Holder<Biome>> predicate,
            net.minecraft.util.RandomSource random, boolean closest, Climate.Sampler sampler) {
        if (noise instanceof StrathfallNoise strathfall && !strathfall.ready(seed, x, z)) return null;

        return super.findBiomeHorizontal(x, y, z, radius, interval, predicate, random, closest, sampler);
    }

    @Override
    public Holder<Biome> getNoiseBiome(int x, int y, int z, Climate.Sampler sampler) {
        return cache.computeIfAbsent(seed, PosUtil.pack(x, z), this::compute);
    }

    public RegistryAccess getRegistries() {
        return registries;
    }

    public BiomeSampler getBiomeSampler() {
        return biomeSampler;
    }

    public CaveBiomeSampler getCaveBiomeSampler() {
        return caveBiomeSampler;
    }

    public Holder<Biome> getUnderGroundBiome(int seed, int x, int z, CaveType type) {
        return caveBiomeSampler.getUnderGroundBiome(this.seed + seed, x, z, type);
    }

    public Registry<Biome> getRegistry() {
        return biomeMapManager.getBiomes();
    }

    protected Holder<Biome> compute(int seed, long index) {
        int x = PosUtil.unpackLeft(index) << 2;
        int z = PosUtil.unpackRight(index) << 2;
        return biomeSampler.sampleBiome(seed, x, z);
    }
}
