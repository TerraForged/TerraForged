package com.terraforged.strathfall.world;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * Where players start, how it was found, how far it lies from the nearest volcano and from the nearest volcanic
 * ground, and the region it stands in.
 *
 * <p>Spawn is safe, gentle country: mild, temperate, low and level land a little way inland, well away from
 * volcanoes and lava fields, with temperate ground and room for a structure all round. A map node is chosen by score
 * among those that pass, and the best few are checked on the ground itself; the rules relax step by step until one
 * passes.
 */
public record Spawn(int x, int z, Step step, double volcanoDistance, double fieldDistance,
                    Structures.Region region) {
    /** How far spawn had to relax its rules, from none at all to the last resort. */
    public enum Step {
        /** Every rule held, with volcanoes the full SpawnVolcanoDistance away. */
        FULL_DISTANCE,
        /** As above, with volcanoes three quarters as far. */
        THREE_QUARTER_DISTANCE,
        /** As above, with volcanoes half as far. */
        HALF_DISTANCE,
        /** Half the distance, with a mild climate only preferred, not required. */
        ANY_CLIMATE,
        /** As above, with volcanoes a quarter as far, then an eighth and so on, down to 250 blocks. */
        LESS_DISTANCE,
        /** As above, with no distance from volcanoes kept. */
        NO_DISTANCE,
        /**
         * Gentle land as far from volcanoes and volcanic ground as there is: the farthest temperate that passes on the
         * ground, or else the farthest temperate; with no temperate land at all, the farthest unchecked.
         */
        FARTHEST,
        /**
         * The gentlest temperate land, passing on the ground where any does; with no temperate land nor gentle node
         * at all, the gentlest land.
         */
        GENTLEST,
        /** No land at all: the world's centre. */
        NONE,
    }

    /** The height above sea level, in blocks, spawn's node may stand at. */
    private static final float LOWEST = 4f;
    private static final float HIGHEST = 60f;
    /** How far inland spawn's node lies at least, in blocks. */
    private static final float INLAND = 80f;
    /** The steepest map slope and the largest river spawn's node may have. */
    private static final float STEEPEST = 0.12f;
    private static final float LARGEST_RIVER = 20000f;
    /** The sea-level warmth, in deg C, and moisture of mild, temperate country. */
    private static final double COOLEST = 6.0;
    private static final double WARMEST = 14.0;
    private static final double DRIEST = 0.35;
    private static final double WETTEST = 0.8;
    /**
     * Share of the distance kept from volcanoes that spawn keeps from volcanic ground: lava fields and cone flanks
     * are scattered so widely that few gentle nodes lie much more than 500 blocks from any.
     */
    private static final double FIELD_SHARE = 0.25;
    /** An island volcano's shelf and stacks reach this many radii out from its centre. */
    private static final double ISLAND_REACH = 3.0;
    /** Volcanoes further off than this, in blocks, earn spawn no more of its score. */
    private static final double FAR_VOLCANO = 4000.0;
    /** The least distance from volcanoes, in blocks, kept before spawn keeps none. */
    private static final double LEAST_DISTANCE = 250.0;
    /** How many of the best nodes are checked on the ground, in turn, before the rules relax. */
    private static final int CHECKED = 32;
    /**
     * How far round spawn the ground must be dry, clear of marsh and well off any stream, for spawn's own structure,
     * and how far off a stream's bank, in blocks.
     */
    private static final int DRY_RING = 24;
    private static final double DRY_BANK = 8.0;
    /** Radii of the rings of columns checked round a node, and the columns on each. */
    private static final int[] RINGS = {64, 160, 300};
    private static final int RING_POINTS = 16;
    /** Share of the columns checked that must be temperate. */
    private static final double TEMPERATE_SHARE = 0.75;
    /** The rings beyond this radius are where a structure near spawn stands; this many of their columns must suit. */
    private static final int BUILDING_RING = 100;
    private static final int BUILDABLE = 6;
    /** The steepest country, by broad slope, a structure near spawn may stand in. */
    private static final double BUILDABLE_SLOPE = 0.18;

    /** Finds where players start in a world; deterministic for its seed and settings. */
    static Spawn find(final int seed, final Settings settings, final MacroMap map, final Terrain terrain) {
        // 1. Every node of gentle, low land a little way inland, with its score and how far it lies from volcanoes
        // and from volcanic ground. Nearness counts from the map's middle: a window of an endless world lies far
        // from the world's origin, and counting from there would pull spawn to the window's edge.
        final double reach = settings.worldSize * 0.3;
        final float[] fields = fieldDistances(map);
        final int[] nodes = new int[map.height.length];
        final double[] scores = new double[map.height.length];
        final double[] volcanoes = new double[map.height.length];
        final boolean[] mild = new boolean[map.height.length];
        int count = 0;
        for (int index = 0; index < map.height.length; index++) {
            final float height = map.height[index];
            if (height < LOWEST || height > HIGHEST || map.coast[index] < INLAND || map.volcanic[index] > 0f) continue;
            if (map.slope[index] > STEEPEST || map.discharge[index] > LARGEST_RIVER) continue;
            if (map.glacial[index] > 0f || map.broadVolcanic[index] > 0f) continue;

            final double x = map.positionX(index % map.size);
            final double z = map.positionZ(index / map.size);
            if (!within(settings, x, z)) continue;
            final double volcano = volcanoDistance(map, x, z);
            final double temperature = Climate.temperature(settings, seed, x, z, height);
            final double warmth = Climate.seaLevelTemperature(settings, z) + Climate.regional(settings, seed, x, z);
            nodes[count] = index;
            volcanoes[count] = volcano;
            mild[count] = warmth >= COOLEST && warmth <= WARMEST && map.moisture[index] >= DRIEST
                    && map.moisture[index] <= WETTEST;
            scores[count] = -Math.abs(temperature - 13.0) / 6.0
                    - Math.abs(map.moisture[index] - 0.65) / 0.3
                    - Math.hypot(x - settings.originX, z - settings.originZ) / reach
                    - map.slope[index] * 8.0
                    + 0.5 * Math.min(1.0, volcano / FAR_VOLCANO);
            count++;
        }

        // 2. The best node that keeps the distance and passes on the ground, the distance, then the climate, then
        // the distance again relaxing in turn, down to none.
        final Terrain.Column column = new Terrain.Column();
        Relaxed last = null;
        for (final Relaxed relaxed : relaxations(settings.spawnVolcanoDistance)) {
            final boolean repeats = last != null && relaxed.distance() == last.distance()
                    && relaxed.anyClimate() == last.anyClimate();
            last = relaxed;
            if (repeats) continue;

            final int[] order = order(count, nodes, candidate -> volcanoes[candidate] >= relaxed.distance()
                    && fields[nodes[candidate]] >= relaxed.distance() * FIELD_SHARE
                    && (relaxed.anyClimate() || mild[candidate]), (a, b) -> Double.compare(scores[b], scores[a]));
            for (int i = 0; i < Math.min(CHECKED, order.length); i++) {
                final int candidate = order[i];
                final int x = (int) map.positionX(nodes[candidate] % map.size);
                final int z = (int) map.positionZ(nodes[candidate] / map.size);
                if (suits(x, z, terrain, column)) {
                    return spawn(x, z, relaxed.step(), volcanoes[candidate], fields[nodes[candidate]], terrain,
                            column);
                }
            }
        }

        // 3. Failing that, the node farthest from volcanoes and volcanic ground, the better scored on a tie: the
        // first of those that is temperate and passes on the ground, or else the first temperate.
        final int[] farthest = order(count, nodes, candidate -> true, (a, b) -> {
            final double far = Math.min(volcanoes[a], fields[nodes[a]]);
            final double farther = Math.min(volcanoes[b], fields[nodes[b]]);
            return far != farther ? Double.compare(farther, far) : Double.compare(scores[b], scores[a]);
        });
        final int[] farthestNodes = new int[farthest.length];
        for (int i = 0; i < farthest.length; i++) {
            farthestNodes[i] = nodes[farthest[i]];
        }

        final int far = temperate(farthestNodes, map, terrain, column);
        if (far >= 0) return farthestSpawn(farthest[far], nodes, volcanoes, fields, map, terrain, column);

        // 4. Failing any, the gentlest land that is temperate, passing on the ground where any does.
        final int[] gentlest = gentlest(settings, map);
        final int gentle = temperate(gentlest, map, terrain, column);
        if (gentle >= 0) return gentlestSpawn(gentlest[gentle], fields, map, terrain, column);

        // 5. With no temperate land at all, the farthest node unchecked, then the gentlest land, then the centre.
        if (farthest.length > 0) return farthestSpawn(farthest[0], nodes, volcanoes, fields, map, terrain, column);
        if (gentlest.length > 0) return gentlestSpawn(gentlest[0], fields, map, terrain, column);

        return spawn(0, 0, Step.NONE, volcanoDistance(map, 0, 0), Double.NaN, terrain, column);
    }

    private static Spawn farthestSpawn(final int candidate, final int[] nodes, final double[] volcanoes,
                                       final float[] fields, final MacroMap map, final Terrain terrain,
                                       final Terrain.Column column) {
        final int x = (int) map.positionX(nodes[candidate] % map.size);
        final int z = (int) map.positionZ(nodes[candidate] / map.size);
        return spawn(x, z, Step.FARTHEST, volcanoes[candidate], fields[nodes[candidate]], terrain, column);
    }

    private static Spawn gentlestSpawn(final int index, final float[] fields, final MacroMap map,
                                       final Terrain terrain, final Terrain.Column column) {
        final int x = (int) map.positionX(index % map.size);
        final int z = (int) map.positionZ(index / map.size);
        return spawn(x, z, Step.GENTLEST, volcanoDistance(map, x, z), fields[index], terrain, column);
    }

    /** One step of the rules relaxing: the distance kept from volcanoes, and whether any climate will do. */
    private record Relaxed(Step step, double distance, boolean anyClimate) {}

    /** The steps the rules relax in, for the distance from volcanoes wanted. */
    private static List<Relaxed> relaxations(final double wanted) {
        final List<Relaxed> steps = new ArrayList<>();
        steps.add(new Relaxed(Step.FULL_DISTANCE, wanted, false));
        steps.add(new Relaxed(Step.THREE_QUARTER_DISTANCE, wanted * 0.75, false));
        steps.add(new Relaxed(Step.HALF_DISTANCE, wanted * 0.5, false));
        steps.add(new Relaxed(Step.ANY_CLIMATE, wanted * 0.5, true));
        for (double distance = wanted * 0.25; distance >= LEAST_DISTANCE; distance *= 0.5) {
            steps.add(new Relaxed(Step.LESS_DISTANCE, distance, true));
        }
        steps.add(new Relaxed(Step.NO_DISTANCE, 0.0, true));

        return steps;
    }

    /**
     * Where among the nodes given, in order, spawn goes when the scored steps found none: the first that passes on
     * the ground among the first {@link #CHECKED} temperate ones, or else the first temperate one; -1 when none is.
     */
    private static int temperate(final int[] order, final MacroMap map, final Terrain terrain,
                                 final Terrain.Column column) {
        int first = -1;
        int checked = 0;
        for (int i = 0; i < order.length && checked < CHECKED; i++) {
            final int x = (int) map.positionX(order[i] % map.size);
            final int z = (int) map.positionZ(order[i] / map.size);
            terrain.sample(x, z, column, false);
            if (Structures.region(column) != Structures.Region.TEMPERATE) continue;

            if (first < 0) {
                first = i;
            }
            checked++;
            if (suits(x, z, terrain, column)) return i;
        }

        return first;
    }

    /** Every node of land, the gentlest first, the lower node first on a tie. */
    private static int[] gentlest(final Settings settings, final MacroMap map) {
        final long[] keyed = new long[map.height.length];
        int size = 0;
        for (int index = 0; index < map.height.length; index++) {
            if (map.height[index] > 2f && within(settings, map.positionX(index % map.size), map.positionZ(index / map.size))) {
                keyed[size++] = (long) Float.floatToIntBits(Math.max(0f, map.slope[index])) << 32 | index;
            }
        }

        Arrays.sort(keyed, 0, size);
        final int[] order = new int[size];
        for (int i = 0; i < size; i++) {
            order[i] = (int) keyed[i];
        }

        return order;
    }

    /** Whether spawn may lie at (x, z): see {@link Settings#spawnReach}. */
    private static boolean within(final Settings settings, final double x, final double z) {
        return settings.spawnReach <= 0.0 || Math.abs(x - settings.originX) < settings.spawnReach
                && Math.abs(z - settings.originZ) < settings.spawnReach;
    }

    private static Spawn spawn(final int x, final int z, final Step step, final double volcano, final double field,
                               final Terrain terrain, final Terrain.Column column) {
        terrain.sample(x, z, column, false);
        return new Spawn(x, z, step, volcano, field, Structures.region(column));
    }

    private interface Filter {
        boolean keeps(int candidate);
    }

    /** The candidates the filter keeps, the better first, the lower node first on a tie. */
    private static int[] order(final int count, final int[] nodes, final Filter filter,
                               final Comparator<Integer> better) {
        Integer[] kept = new Integer[count];
        int size = 0;
        for (int candidate = 0; candidate < count; candidate++) {
            if (filter.keeps(candidate)) {
                kept[size++] = candidate;
            }
        }

        kept = Arrays.copyOf(kept, size);
        Arrays.sort(kept, better.thenComparingInt(candidate -> nodes[candidate]));
        final int[] order = new int[size];
        for (int i = 0; i < size; i++) {
            order[i] = kept[i];
        }

        return order;
    }

    /**
     * True when the ground round (x, z) suits spawn: the column itself and a ring close round it dry, temperate
     * land; no lava, volcano or volcanic shelf on rings out to the furthest; most of them temperate; and on the outer
     * rings enough dry, gentle land for a structure near spawn to stand on.
     */
    private static boolean suits(final int x, final int z, final Terrain terrain, final Terrain.Column c) {
        terrain.sample(x, z, c, false);
        if (!dry(c) || Structures.region(c) != Structures.Region.TEMPERATE) return false;

        for (int k = 0; k < RING_POINTS; k++) {
            final double angle = k * (2.0 * Math.PI / RING_POINTS);
            terrain.sample(x + (int) Math.round(Math.cos(angle) * DRY_RING),
                    z + (int) Math.round(Math.sin(angle) * DRY_RING), c, false);
            if (!dry(c)) return false;
        }

        int points = 0;
        int temperate = 0;
        int buildable = 0;
        for (int ring = 0; ring < RINGS.length; ring++) {
            for (int k = 0; k < RING_POINTS; k++) {
                final double angle = (k + 0.5 * ring) * (2.0 * Math.PI / RING_POINTS);
                terrain.sample(x + (int) Math.round(Math.cos(angle) * RINGS[ring]),
                        z + (int) Math.round(Math.sin(angle) * RINGS[ring]), c, false);
                if (c.lava != Terrain.NO_WATER || c.lavaGround || c.volcano != null || c.isle != null) return false;

                points++;
                if (Structures.region(c) == Structures.Region.TEMPERATE) {
                    temperate++;
                }
                if (RINGS[ring] > BUILDING_RING && c.water == Terrain.NO_WATER && !c.river && !c.lake
                        && c.surface > 1.0 && c.broadSlope < BUILDABLE_SLOPE && c.salt <= 0.1 && c.ice == 0.0) {
                    buildable++;
                }
            }
        }

        return temperate >= TEMPERATE_SHARE * points && buildable >= BUILDABLE;
    }

    /** True for dry land with no lava, marsh or swamp, well off any river or stream. */
    private static boolean dry(final Terrain.Column c) {
        return c.water == Terrain.NO_WATER && c.lava == Terrain.NO_WATER && !c.river && !c.lake
                && c.riverEdge > DRY_BANK && c.marsh < 0.2 && c.swamp < 0.2;
    }

    /**
     * How far (x, z) lies beyond the reach of the nearest volcano, in blocks: a cone's foot, or an island's shelf
     * and the stacks round it. Infinite in a world without volcanoes.
     */
    static double volcanoDistance(final MacroMap map, final double x, final double z) {
        double nearest = Double.POSITIVE_INFINITY;
        for (final MacroMap.Volcano volcano : map.volcanoes) {
            final double reach = volcano.island() ? ISLAND_REACH * volcano.radius() : volcano.radius();
            nearest = Math.min(nearest, Math.max(0.0, Math.hypot(x - volcano.x(), z - volcano.z()) - reach));
        }

        return nearest;
    }

    /**
     * How far each node lies from the nearest node of volcanic ground, lava fields and cone flanks alike, in blocks:
     * a two-pass chamfer distance over the map. Infinite in a world with none.
     */
    private static float[] fieldDistances(final MacroMap map) {
        final int size = map.size;
        final float[] distance = new float[size * size];
        for (int index = 0; index < distance.length; index++) {
            distance[index] = map.volcanic[index] > 0f ? 0f : Float.POSITIVE_INFINITY;
        }

        final float side = (float) map.cell;
        final float diagonal = (float) (map.cell * Math.sqrt(2.0));
        for (int j = 0; j < size; j++) {
            for (int i = 0; i < size; i++) {
                final int index = j * size + i;
                float best = distance[index];
                if (i > 0) {
                    best = Math.min(best, distance[index - 1] + side);
                }
                if (j > 0) {
                    best = Math.min(best, distance[index - size] + side);
                    if (i > 0) {
                        best = Math.min(best, distance[index - size - 1] + diagonal);
                    }
                    if (i < size - 1) {
                        best = Math.min(best, distance[index - size + 1] + diagonal);
                    }
                }
                distance[index] = best;
            }
        }

        for (int j = size - 1; j >= 0; j--) {
            for (int i = size - 1; i >= 0; i--) {
                final int index = j * size + i;
                float best = distance[index];
                if (i < size - 1) {
                    best = Math.min(best, distance[index + 1] + side);
                }
                if (j < size - 1) {
                    best = Math.min(best, distance[index + size] + side);
                    if (i < size - 1) {
                        best = Math.min(best, distance[index + size + 1] + diagonal);
                    }
                    if (i > 0) {
                        best = Math.min(best, distance[index + size - 1] + diagonal);
                    }
                }
                distance[index] = best;
            }
        }

        return distance;
    }
}
