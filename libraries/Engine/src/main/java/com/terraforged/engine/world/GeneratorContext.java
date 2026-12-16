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

package com.terraforged.engine.world;

import com.terraforged.engine.Seed;
import com.terraforged.engine.concurrent.task.LazySupplier;
import com.terraforged.engine.concurrent.thread.ThreadPools;
import com.terraforged.engine.settings.Settings;
import com.terraforged.engine.tile.api.TileProvider;
import com.terraforged.engine.tile.gen.TileGenerator;
import com.terraforged.engine.world.heightmap.Levels;
import com.terraforged.engine.world.terrain.provider.StandardTerrainProvider;
import com.terraforged.engine.world.terrain.provider.TerrainProviderFactory;

import java.util.function.Function;

public class GeneratorContext {

    public final Seed seed;
    public final Levels levels;
    public final Settings settings;
    public final LazySupplier<TileProvider> cache;
    public final TerrainProviderFactory terrainFactory;
    public final LazySupplier<WorldGeneratorFactory> worldGenerator;

    public GeneratorContext(Settings settings) {
        this(settings, StandardTerrainProvider::new, GeneratorContext::createCache);
    }

    public <V>LazySupplier<V> then(Function<GeneratorContext, V> function) {
        return LazySupplier.factory(copy(), function);
    }

    public <T extends Settings> GeneratorContext(T settings, TerrainProviderFactory terrainFactory, Function<WorldGeneratorFactory, TileProvider> cache) {
        this.settings = settings;
        this.seed = new Seed(settings.world.seed);
        this.levels = new Levels(settings.world);
        this.terrainFactory = terrainFactory;
        this.worldGenerator = createFactory(this);
        this.cache = LazySupplier.supplied(worldGenerator, cache);
    }

    protected GeneratorContext(GeneratorContext src) {
        this(src, 0);
    }

    protected GeneratorContext(GeneratorContext src, int seedOffset) {
        seed = src.seed.offset(seedOffset);
        cache = src.cache;
        levels = src.levels;
        settings = src.settings;
        terrainFactory = src.terrainFactory;
        worldGenerator = src.worldGenerator;
    }

    public GeneratorContext copy() {
        return new GeneratorContext(this);
    }

    public GeneratorContext split(int offset) {
        return new GeneratorContext(this, offset);
    }

    public Seed seed() {
        return seed.split();
    }

    public Seed seed(int offset) {
        return seed.offset(offset);
    }

    protected LazySupplier<WorldGeneratorFactory> createFactory(GeneratorContext context) {
        return LazySupplier.factory(context.copy(), WorldGeneratorFactory::new);
    }

    public static GeneratorContext createNoCache(Settings settings) {
        return new GeneratorContext(settings, StandardTerrainProvider::new, s -> null);
    }

    protected static TileProvider createCache(WorldGeneratorFactory factory) {
         return TileGenerator.builder()
                 .pool(ThreadPools.createDefault())
                .factory(factory)
                .size(3, 1)
                .build()
                .cached();
    }
}
