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

package com.terraforged.engine.world.heightmap;

import com.terraforged.engine.Seed;
import com.terraforged.engine.cell.Cell;
import com.terraforged.engine.cell.Populator;
import com.terraforged.engine.module.Blender;
import com.terraforged.engine.settings.Settings;
import com.terraforged.engine.settings.TerrainSettings;
import com.terraforged.engine.settings.WorldSettings;
import com.terraforged.engine.world.GeneratorContext;
import com.terraforged.engine.world.climate.Climate;
import com.terraforged.engine.world.continent.Continent;
import com.terraforged.engine.world.continent.ContinentLerper2;
import com.terraforged.engine.world.continent.ContinentLerper3;
import com.terraforged.engine.world.rivermap.Rivermap;
import com.terraforged.engine.world.terrain.Terrain;
import com.terraforged.engine.world.terrain.TerrainType;
import com.terraforged.engine.world.terrain.populator.TerrainPopulator;
import com.terraforged.engine.world.terrain.provider.TerrainProvider;
import com.terraforged.engine.world.terrain.region.RegionLerper;
import com.terraforged.engine.world.terrain.region.RegionModule;
import com.terraforged.engine.world.terrain.region.RegionSelector;
import com.terraforged.engine.world.terrain.special.VolcanoPopulator;
import com.terraforged.noise.Module;
import com.terraforged.noise.Source;
import com.terraforged.noise.func.EdgeFunc;
import com.terraforged.noise.func.Interpolation;

public class Heightmap implements Populator {

    public static final int MOUNTAIN_SCALE = 1000;
    public static final float DEEP_OCEAN_VALUE = 0.1F;
    public static final float SHALLOW_OCEAN_VALUE = 0.25F;
    public static final float BEACH_VALUE = 0.327F;
    public static final float COAST_VALUE = 0.448F;
    public static final float INLAND_VALUE = 0.502F;

    private static final int REGION_SEED_OFFSET = 789124;
    private static final int WARP_SEED_OFFSET = 8934;

    protected final Continent continentGenerator;
    protected final Populator regionModule;

    private final Levels levels;
    private final Climate climate;
    private final Populator root;
    private final TerrainProvider terrainProvider;

    private final float terrainFrequency;

    public Heightmap(GeneratorContext context) {
        Settings settings = context.settings;

        WorldSettings world = context.settings.world;
        ControlPoints controlPoints = new ControlPoints(world.controlPoints);

        Seed regionSeed = context.seed.offset(REGION_SEED_OFFSET);
        Seed regionWarp = context.seed.offset(WARP_SEED_OFFSET);

        int regionWarpScale = 400;
        int regionWarpStrength = 200;
        RegionConfig regionConfig = new RegionConfig(
                regionSeed.get(),
                context.settings.terrain.general.terrainRegionSize,
                Source.simplex(regionWarp.next(), regionWarpScale, 1),
                Source.simplex(regionWarp.next(), regionWarpScale, 1),
                regionWarpStrength
        );

        levels = context.levels;

        terrainFrequency = 1F / settings.terrain.general.globalHorizontalScale;

        regionModule = new RegionModule(regionConfig);

        // controls where mountain chains form in the world
        Seed mountainSeed = context.seed.offset(context.settings.terrain.general.terrainSeedOffset);
        Module mountainShapeBase = Source.cellEdge(mountainSeed.next(), MOUNTAIN_SCALE, EdgeFunc.DISTANCE_2_ADD)
                .warp(mountainSeed.next(), MOUNTAIN_SCALE / 3, 2, MOUNTAIN_SCALE / 4D);

        // sharpens the transition to create steeper mountains
        Module mountainShape = mountainShapeBase
                .curve(Interpolation.CURVE3)
                .clamp(0, 0.9)
                .map(0, 1);

        terrainProvider = context.terrainFactory.create(context, regionConfig, this);

        // the voronoi controlled terrain regions
        Populator terrainRegions = new RegionSelector(terrainProvider.getPopulators());
        // the terrain type at region edges
        Populator terrainRegionBorders = TerrainPopulator.of(
                TerrainType.FLATS,
                terrainProvider.getLandforms().getLandBase(),
                terrainProvider.getLandforms().plains(context.seed),
                settings.terrain.steppe
        );

        // transitions between the unique terrain regions and the common border terrain
        Populator terrain = new RegionLerper(terrainRegionBorders, terrainRegions);

        // mountain populator
        Populator mountains = register(
                TerrainType.MOUNTAIN_CHAIN,
                terrainProvider.getLandforms().getLandBase(),
                terrainProvider.getLandforms().mountains(mountainSeed),
                settings.terrain.mountains
        );

        // controls what's ocean and what's land
        continentGenerator = world.continent.continentType.create(context.seed, context);
        climate = new Climate(continentGenerator, context);

        // blends between normal terrain and mountain chains
        Populator land = new Blender(
                mountainShape,
                terrain,
                mountains,
                0.3F,
                0.8F,
                0.575F
        );

        // uses the continent noise to blend between deep ocean, to ocean, to coast
        ContinentLerper3 oceans = new ContinentLerper3(
                register(TerrainType.DEEP_OCEAN, terrainProvider.getLandforms().deepOcean(context.seed.next())),
                register(TerrainType.SHALLOW_OCEAN, Source.constant(context.levels.water(-7))),
                register(TerrainType.COAST, Source.constant(context.levels.water)),
                controlPoints.deepOcean, // below == deep, above == transition to shallow
                controlPoints.shallowOcean,  // below == transition to deep, above == transition to coast
                controlPoints.coast   // below == transition to shallow, above == beach
        );

        // blends between the ocean/coast terrain and land terrains
        root = new ContinentLerper2(
                oceans,
                land,
                controlPoints.shallowOcean, // below == pure ocean
                controlPoints.inland // above == pure land
        );
    }

    public TerrainProvider getTerrainProvider() {
        return terrainProvider;
    }

    public Populator getRegionModule() {
        return regionModule;
    }

    public Levels getLevels() {
        return levels;
    }

    @Override
    public void apply(Cell cell, float x, float z) {
        applyBase(cell, x, z);
        applyRivers(cell, x, z);
        applyClimate(cell, x, z);
    }

    public void applyBase(Cell cell, float x, float z) {
        // initial type
        cell.terrain = TerrainType.FLATS;
        // basic shapes
        continentGenerator.apply(cell, x, z);
        regionModule.apply(cell, x, z);
        // apply horizontal terrain scaling
        x *= terrainFrequency;
        z *= terrainFrequency;
        // apply actual heightmap
        root.apply(cell, x, z);
    }

    public void applyRivers(Cell cell, float x, float z, Rivermap rivermap) {
        rivermap.apply(cell, x, z);

        VolcanoPopulator.modifyVolcanoType(cell, levels);
    }

    public void applyClimate(Cell cell, float x, float z) {
        // apply climate data
        climate.apply(cell, x, z);
    }

    public Climate getClimate() {
        return climate;
    }

    public Continent getContinent() {
        return continentGenerator;
    }

    public Rivermap getRivermap(int x, int z) {
        return continentGenerator.getRivermap(x, z);
    }

    public Populator getPopulator(Terrain terrain, int id) {
        return terrainProvider.getPopulator(terrain, id);
    }

    private void applyRivers(Cell cell, float x, float z) {
        applyRivers(cell, x, z, continentGenerator.getRivermap(cell));
    }

    private TerrainPopulator register(Terrain terrain, Module variance) {
        TerrainPopulator populator = TerrainPopulator.of(terrain, variance);
        terrainProvider.registerMixable(populator);
        return populator;
    }

    private TerrainPopulator register(Terrain terrain, Module base, Module variance, TerrainSettings.Terrain settings) {
        TerrainPopulator populator = TerrainPopulator.of(terrain, base, variance, settings);
        terrainProvider.registerMixable(populator);
        return populator;
    }
}
