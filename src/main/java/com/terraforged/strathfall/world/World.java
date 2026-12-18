package com.terraforged.strathfall.world;

/** Everything derived from one seed and one {@link Settings}. Immutable and safe to share between threads. */
public final class World {
    public final int seed;
    public final Settings settings;
    public final Tectonics tectonics;
    public final Geology geology;
    public final MacroMap map;
    public final RiverNetwork rivers;
    public final Glaciers glaciers;
    public final Terrain terrain;
    /** Where players start, roughly: the middle of the map cell chosen for spawn, and how it was chosen. */
    public final Spawn spawn;
    public final int spawnX;
    public final int spawnZ;
    public final Structures structures;
    public final Caves caves;
    public final Planner planner;

    private World(final int seed, final Settings settings, final MacroBuilder.Progress progress) {
        this.seed = seed;
        this.settings = settings.validate();
        this.tectonics = new Tectonics(seed, settings);
        this.geology = new Geology(seed, settings, tectonics);
        this.map = MacroBuilder.build(seed, settings, tectonics, geology, progress);

        progress.stage("rivers");
        this.rivers = new RiverNetwork(map);
        this.glaciers = new Glaciers(map, rivers);
        this.terrain = new Terrain(seed, settings, map, rivers, glaciers);

        this.spawn = Spawn.find(seed, this.settings, map, terrain);
        this.spawnX = spawn.x();
        this.spawnZ = spawn.z();
        this.structures = new Structures(seed, settings, terrain, map, spawnX, spawnZ);
        terrain.structures = structures;
        this.caves = new Caves(seed, settings, terrain, structures, map);
        this.planner = new Planner(this);
    }

    /**
     * One window of an endless world, round a map that was put together from ground simulated elsewhere. The
     * tectonics and geology are the whole world's; the map's settings say where the window lies.
     */
    private World(final int seed, final Tectonics tectonics, final Geology geology, final MacroMap map) {
        this.seed = seed;
        this.settings = map.settings;
        this.tectonics = tectonics;
        this.geology = geology;
        this.map = map;
        this.rivers = new RiverNetwork(map);
        this.glaciers = new Glaciers(map, rivers);
        this.terrain = new Terrain(seed, settings, map, rivers, glaciers);
        this.spawn = null;
        this.spawnX = (int) settings.originX;
        this.spawnZ = (int) settings.originZ;
        this.structures = new Structures(seed, settings, terrain, map, spawnX, spawnZ);
        terrain.structures = structures;
        this.caves = new Caves(seed, settings, terrain, structures, map);
        this.planner = new Planner(this);
    }

    /** Where players would best start within this world's map: for a window, which has no spawn of its own. */
    public Spawn findSpawn() {
        return Spawn.find(seed, settings, map, terrain);
    }

    public static World window(final int seed, final Tectonics tectonics, final Geology geology, final MacroMap map) {
        return new World(seed, tectonics, geology, map);
    }

    public static World create(final int seed, final Settings settings, final MacroBuilder.Progress progress) {
        return new World(seed, settings, progress);
    }
}
