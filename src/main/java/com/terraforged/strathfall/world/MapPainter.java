package com.terraforged.strathfall.world;

import com.terraforged.strathfall.world.ChunkPlan.Feature;
import com.terraforged.strathfall.world.ChunkPlan.Habitat;

import java.util.Arrays;

/**
 * Paints the world from above, a pixel to a block, straight from the chunk plans, in the manner of a printed atlas:
 * flat colours by the kind of country and the height of the ground, stepped like the layers of a relief map, with
 * the sea in bands by its depth, a dark line along the coast that the rivers run into, rivers and lakes in blue and
 * a thin line at each step of the land. Snow is drawn white, its slopes turned from the light shaded in a pale
 * violet, as the snowfields of mountain maps are. Nothing of the game is needed and no chunk is generated, so a
 * whole world can be painted in the time it takes to plan it.
 *
 * <p>The plans are noisy from one block to the next, and a map of regions needs clean edges. So what decides a
 * colour is gathered into cells of {@link #CELL} blocks, smoothed over the cells round each, and read back between
 * the cells' centres; only water, lava and the coast are drawn block for block.
 *
 * <p>A painter works on one square of chunks at a time and reuses its buffers from one square to the next. It
 * plans a ring of chunks round the square as well, for the smoothing to reach across its edge: every pixel comes
 * out the same whichever square it is painted in. Not for sharing between threads; one painter to a thread.
 *
 * <p>A {@link Style} may paint several blocks to a pixel, each pixel taking the tone of the block at its middle
 * unless the coast or a river crosses it, with the lines drawn between the pixels so they stay one pixel wide; and it
 * may draw contours, thin and pale, between the steps of the land.
 */
public final class MapPainter {
    /**
     * @param blocksPerPixel blocks along each side of a pixel: 1, 2, 4 or 8
     * @param contours       whether contours are drawn over the land between the steps of height
     */
    public record Style(int blocksPerPixel, boolean contours) {
        /** A pixel to a block and no contours: the atlas as MapGen exports it. */
        public static final Style ATLAS = new Style(1, false);

        public Style {
            if (blocksPerPixel != 1 && blocksPerPixel != 2 && blocksPerPixel != 4 && blocksPerPixel != 8) {
                throw new IllegalArgumentException("Blocks per pixel must be 1, 2, 4 or 8, not " + blocksPerPixel);
            }
        }
    }

    /** Blocks along a cell of the smoothed fields. Chunks are a whole number of cells. */
    private static final int CELL = 4;
    private static final int CELL_AREA = CELL * CELL;
    /** Blocks planned round the square. The smoothing reaches no further than this. */
    private static final int RING = ChunkPlan.SIZE;

    // The kinds of country, each with colours of its own.
    private static final int DESERT = 0;
    private static final int DRY = 1;
    private static final int PLAINS = 2;
    private static final int FOREST = 3;
    private static final int TAIGA = 4;
    private static final int TUNDRA = 5;
    private static final int ICE = 6;
    private static final int VOLCANIC = 7;
    private static final int JUNGLE = 8;
    private static final int SWAMP = 9;
    private static final int SAND = 10;
    private static final int COLD_STEPPE = 11;
    private static final int ZONES = 12;
    /** The colours of each kind of country: its three lowest steps of height, then its highest ground. */
    private static final int[][] LAND = {
            {0xeeddb2, 0xe0c08c, 0xc79b66, 0x9c7550},
            {0xdcc58c, 0xc8a56c, 0xa9825a, 0x86664a},
            {0xcbd39a, 0xa9b985, 0x8a9970, 0x76705a},
            {0x9fb57e, 0x839c6c, 0x6c8260, 0x6b6550},
            {0x93ae9f, 0x7d9a8f, 0x6a8580, 0x5c766e},
            {0xccd5b9, 0xb2c0a1, 0x99aa8a, 0x8a977e},
            {0xebf0f5, 0xf0f4f7, 0xf5f7fa, 0xfafbfc},
            {0x7a6058, 0x644c45, 0x4f3c38, 0x3a2d2a},
            {0x86aa72, 0x6e9364, 0x5a7c59, 0x5c5f4c},
            {0xa9ad80, 0x91966e, 0x79805e, 0x6b6550},
            {0xf1e8c8, 0xe4d3a6, 0xcbb07e, 0x9c7550},
            {0xd6d5aa, 0xbdbd92, 0xa2a47c, 0x86826a},
    };
    /**
     * Sea-level warmth, in degrees, over which dry open country turns from the cool palette of the steppe to the
     * warm one of the scrub and savanna.
     */
    private static final double COOL_DRY = 13.0;
    private static final double WARM_DRY = 17.0;
    /**
     * Height above the sea of each step of the land, in a world of {@link #STEP_RELIEF}. The first of them part a
     * country's colours; the steps above those are all its highest ground, with only a line between them.
     */
    private static final double[] STEPS = {28.0, 62.0, 105.0, 150.0, 200.0, 255.0};
    private static final double STEP_RELIEF = 320.0;
    /** Room for the steps of one country among the tones. */
    private static final int STEPS_PER_ZONE = 8;
    /** Depth of the sea where its colour steps down, in a world whose ocean is {@link #BAND_DEPTH} deep. */
    private static final double[] BANDS = {22.0, 52.0};
    private static final double BAND_DEPTH = 72.0;
    /** The share of the sea floor that must be coral, over the cells round a column, for it to be drawn as reef. */
    private static final float REEF_SHARE = 0.15f;
    /** The share of the water round a column that must be frozen for it to be drawn as loose ice, and as pack ice. */
    private static final float LOOSE_ICE = 0.3f;
    private static final float PACK_ICE = 0.7f;
    /** How wide the coast's line is drawn on the land, in blocks. */
    private static final double COAST_WIDTH = 3.0;
    /** How far a line at a step, and a tree's mark, are darkened from the tone they lie on. */
    private static final double LAND_LINE = 0.26;
    private static final double SEA_LINE = 0.14;
    private static final double TREE_MARK = 0.3;
    /** How far a line at a step of snow is drawn towards {@link #SNOW_LINE}, and its shadow towards its own. */
    private static final double SNOW_LINE_SHARE = 0.32;
    private static final double SNOW_SHADOW_SHARE = 0.32;
    private static final int SNOW_LINE = 0x55759a;
    private static final int SNOW_SHADOW = 0x9aa2cc;
    /** Height between contours, in a world of {@link #STEP_RELIEF}, and every how many of them is an index contour. */
    private static final double CONTOUR = 12.0;
    private static final int INDEX_EVERY = 5;
    /** How far a contour is drawn towards {@link #CONTOUR_INK}, or towards {@link #SNOW_LINE} on snow. */
    private static final double MINOR_CONTOUR = 0.12;
    private static final double INDEX_CONTOUR = 0.24;
    private static final double MINOR_SNOW_CONTOUR = 0.14;
    private static final double INDEX_SNOW_CONTOUR = 0.28;
    private static final int CONTOUR_INK = 0x7a4a24;
    /** How steeply snow must fall away from a light in the north-west, in blocks down a block along, to be shaded. */
    private static final double SHADOW_SLOPE = 0.25;
    /** That slope as a fall across the cells either side of a pixel, as {@link #read} gives it. */
    private static final double SHADOW_FALL = SHADOW_SLOPE * 2 * CELL * Math.sqrt(2.0) * 64 * CELL_AREA * span(1);
    /**
     * Blocks past the coast's line over which a river darkens into it, in as many steps as there are tones for its
     * mouth.
     */
    private static final double MOUTH_FADE = 3.0;
    /**
     * Blocks round a river at the level of the sea within which land and sea are counted, to tell which it is in, and
     * within which they are counted again close by.
     */
    private static final int MOUTH_REACH = 8;
    private static final int MOUTH_NEAR = 3;

    // What a column is drawn as. Land and mire are coloured by their country; the rest have colours of their own.
    private static final byte GROUND = 0;
    private static final byte SEA = 1;
    private static final byte LAKE = 2;
    /** A puddle at the level of the sea, cut off from it or all but: drawn as a lake, so the coast's line passes by. */
    private static final byte POND = 3;
    private static final byte RIVER = 4;
    private static final byte RAPIDS = 5;
    private static final byte MOLTEN = 6;
    /**
     * A river at the level of the sea with more sea than land about it: past its mouth, where the plan carries it
     * on across the sea's floor. Drawn as the sea.
     */
    private static final byte OFFSHORE = 7;
    /** Sea with no more columns of it than this in the {@link #POND_REACH} blocks round it each way is a pond. */
    private static final int POND_COLUMNS = 9;
    private static final int POND_REACH = 4;

    // Tones: the flat colours of the picture. The land's come first, by country and step.
    private static final int LAND_TONES = ZONES * STEPS_PER_ZONE;
    private static final int SHELF = LAND_TONES;
    private static final int MID_SEA = SHELF + 1;
    private static final int DEEP_SEA = SHELF + 2;
    private static final int REEF = SHELF + 3;
    private static final int FLOES = SHELF + 4;
    private static final int SEA_ICE = SHELF + 5;
    private static final int LAKE_WATER = SHELF + 6;
    private static final int LAKE_ICE = SHELF + 7;
    private static final int LAKE_SHORE = SHELF + 8;
    private static final int RIVER_WATER = SHELF + 9;
    private static final int WHITE_WATER = SHELF + 10;
    private static final int LAVA = SHELF + 11;
    private static final int COAST = SHELF + 12;
    /** A river's last blocks before the coast's line, darkening into it: the nearer, then the further. */
    private static final int MOUTH = SHELF + 13;
    private static final int MOUTHS = 2;
    private static final int TONES = MOUTH + MOUTHS;
    private static final int[] COLOURS = new int[TONES];
    /** The colour of the thin line drawn where a tone meets the next step up or down. */
    private static final int[] LINES = new int[TONES];
    /** The colour of a tree standing on a tone. */
    private static final int[] TREES = new int[TONES];
    /** The colour of a tone of snow in the shadow of its slope, and zero for a tone that is never shaded. */
    private static final int[] SHADOWS = new int[TONES];
    private static final int INK = 0x2b2622;

    static {
        for (int zone = 0; zone < ZONES; zone++) {
            for (int step = 0; step < STEPS_PER_ZONE; step++) {
                COLOURS[zone * STEPS_PER_ZONE + step] = LAND[zone][Math.min(step, LAND[zone].length - 1)];
            }
        }

        COLOURS[SHELF] = 0x9cc2d2;
        COLOURS[MID_SEA] = 0x5788a5;
        COLOURS[DEEP_SEA] = 0x3a6684;
        COLOURS[REEF] = 0xbfe0d8;
        COLOURS[FLOES] = 0xc4dbe5;
        COLOURS[SEA_ICE] = 0xe6eef1;
        COLOURS[LAKE_WATER] = 0x4f7f9e;
        COLOURS[LAKE_ICE] = 0xe6eef1;
        COLOURS[LAKE_SHORE] = 0x3a6684;
        COLOURS[COAST] = INK;
        COLOURS[RIVER_WATER] = 0x4f7f9e;
        COLOURS[WHITE_WATER] = 0xd4e4ea;
        COLOURS[LAVA] = 0xd0613c;
        for (int mouth = 0; mouth < MOUTHS; mouth++) {
            COLOURS[MOUTH + mouth] = mix(INK, COLOURS[RIVER_WATER], (mouth + 1.0) / (MOUTHS + 1.0));
        }

        for (int tone = 0; tone < TONES; tone++) {
            LINES[tone] = mix(COLOURS[tone], INK, tone < LAND_TONES ? LAND_LINE : SEA_LINE);
            TREES[tone] = mix(COLOURS[tone], 0x34503a, TREE_MARK);
        }

        // Snow is stepped in pale blues whitening upwards, lined in a deeper blue and shaded on the slopes turned from
        // the light, as the snowfields of a mountain map are, so that its ranges stand out from snowy plains.
        for (int step = 0; step < STEPS_PER_ZONE; step++) {
            final int tone = ICE * STEPS_PER_ZONE + step;
            LINES[tone] = mix(COLOURS[tone], SNOW_LINE, SNOW_LINE_SHARE);
            SHADOWS[tone] = mix(COLOURS[tone], SNOW_SHADOW, SNOW_SHADOW_SHARE);
        }
    }

    private final Planner planner;
    private final Settings settings;
    private final int seed;
    private final int chunks;
    private final Style style;
    private final float contour;
    private final int seaLevel;
    private final float[] steps = new float[STEPS.length];
    private final float[] bands = new float[BANDS.length];
    /** Blocks along the planned area, and cells along it. */
    private final int width;
    private final int cells;
    private final byte[] kind;
    /** Where the columns within the coast's line of one lie from it in the buffers. */
    private final int[] coast;
    /**
     * Where the columns within a river's fade into the coast's line lie from it, nearest first, and the tone of the
     * river where the nearest sea lies at each.
     */
    private final int[] fade;
    private final int[] fadeTones;
    private final byte[] tone;
    /** True where a pixel of snow lies on a slope turned from the light. */
    private final boolean[] shaded;
    /** Each cell's fall in smoothed height from the cell north-west of it to the cell south-east of it. */
    private final int[] fall;
    /** How much warmer or colder than its latitude the country runs at each corner of the planned chunks. */
    private final float[] regional;
    /** How strongly each cell's columns speak for each kind of country. */
    private final int[][] votes = new int[ZONES][];
    private final byte[] country;
    /** Sums over each cell: the land's height above the sea, the sea's depth, and counts of columns. */
    private final int[] rise;
    private final int[] depth;
    private final int[] open;
    private final int[] frozen;
    private final int[] coral;
    private final int[] scratch;
    private int[] trees = new int[1024];
    private int treeCount;
    /**
     * Each pixel's tone, shade and height above the sea, with a pixel more all round for the lines and contours to be
     * drawn against: rows of {@link #size()} and two.
     */
    private final byte[] pixelTone;
    private final boolean[] pixelShaded;
    private final float[] pixelHeight;
    /** The block at the lowest corner of the planned area. */
    private int originX;
    private int originZ;

    /**
     * @param chunks chunks along each side of the squares to be painted
     */
    public MapPainter(final World world, final int chunks) {
        this(world, chunks, Style.ATLAS);
    }

    /**
     * @param chunks chunks along each side of the squares to be painted
     */
    public MapPainter(final World world, final int chunks, final Style style) {
        this.planner = world.planner;
        this.settings = world.settings;
        this.seed = world.seed;
        this.chunks = chunks;
        this.style = style;
        this.contour = (float) (CONTOUR * world.settings.relief() / STEP_RELIEF);
        final int side = chunks * ChunkPlan.SIZE / style.blocksPerPixel() + 2;
        this.pixelTone = new byte[side * side];
        this.pixelShaded = new boolean[side * side];
        this.pixelHeight = new float[side * side];
        this.seaLevel = world.settings.seaLevel;
        this.width = chunks * ChunkPlan.SIZE + 2 * RING;
        this.cells = width / CELL;
        this.kind = new byte[width * width];
        this.coast = within(COAST_WIDTH, width);
        this.fade = within(COAST_WIDTH + MOUTH_FADE, width);
        this.fadeTones = new int[fade.length];
        for (int i = 0; i < fade.length; i++) {
            final int dz = Math.round((float) fade[i] / width);
            final int dx = fade[i] - dz * width;
            final double past = Math.sqrt(dx * dx + dz * dz) - COAST_WIDTH;
            fadeTones[i] = past <= 0.0 ? COAST : MOUTH + Math.min(MOUTHS - 1, (int) (past * MOUTHS / MOUTH_FADE));
        }

        this.tone = new byte[width * width];
        this.shaded = new boolean[width * width];
        this.fall = new int[cells * cells];
        final int corners = width / ChunkPlan.SIZE + 1;
        this.regional = new float[corners * corners];
        this.country = new byte[cells * cells];
        this.rise = new int[cells * cells];
        this.depth = new int[cells * cells];
        this.open = new int[cells * cells];
        this.frozen = new int[cells * cells];
        this.coral = new int[cells * cells];
        this.scratch = new int[cells * cells];
        for (int zone = 0; zone < ZONES; zone++) {
            votes[zone] = new int[cells * cells];
        }

        for (int step = 0; step < STEPS.length; step++) {
            steps[step] = (float) (STEPS[step] * world.settings.relief() / STEP_RELIEF);
        }

        for (int band = 0; band < BANDS.length; band++) {
            bands[band] = (float) (BANDS[band] * world.settings.oceanDepth / BAND_DEPTH);
        }
    }

    /** Pixels along each side of a painted square. */
    public int size() {
        return chunks * ChunkPlan.SIZE / style.blocksPerPixel();
    }

    /**
     * Paints the square of chunks whose lowest corner is the given chunk.
     *
     * @param out {@link #size()} squared pixels as RGB, row by row from the lowest z
     */
    public void paint(final int chunkX, final int chunkZ, final int[] out) {
        // 1. What each column is, and each cell's share of everything that is smoothed.
        for (final int[] field : votes) {
            Arrays.fill(field, 0);
        }

        Arrays.fill(rise, 0);
        Arrays.fill(depth, 0);
        Arrays.fill(open, 0);
        Arrays.fill(frozen, 0);
        Arrays.fill(coral, 0);
        treeCount = 0;

        final int ring = RING / ChunkPlan.SIZE;
        originX = (chunkX - ring) * ChunkPlan.SIZE;
        originZ = (chunkZ - ring) * ChunkPlan.SIZE;
        final int corners = width / ChunkPlan.SIZE + 1;
        for (int j = 0; j < corners; j++) {
            for (int i = 0; i < corners; i++) {
                regional[j * corners + i] = (float) Climate.regional(seed, originX + i * ChunkPlan.SIZE,
                        originZ + j * ChunkPlan.SIZE);
            }
        }

        for (int cz = -ring; cz < chunks + ring; cz++) {
            for (int cx = -ring; cx < chunks + ring; cx++) {
                final ChunkPlan plan = planner.plan(chunkX + cx, chunkZ + cz);
                gather(plan, (cx + ring) * ChunkPlan.SIZE, (cz + ring) * ChunkPlan.SIZE);
            }
        }

        // 2. Rivers at the level of the sea that are still between their banks, then puddles of the sea, wherever the
        // coast's line or a river's fade into it could reach them from the square.
        for (int z = MOUTH_REACH; z < width - MOUTH_REACH; z++) {
            for (int x = MOUTH_REACH; x < width - MOUTH_REACH; x++) {
                final int at = z * width + x;
                if (kind[at] == OFFSHORE && isAshore(at)) {
                    kind[at] = RIVER;
                }
            }
        }

        final int blocks = chunks * ChunkPlan.SIZE;
        final int scale = style.blocksPerPixel();
        final int margin = (int) (COAST_WIDTH + MOUTH_FADE) + scale;
        for (int z = RING - margin; z < RING + blocks + margin; z++) {
            for (int x = RING - margin; x < RING + blocks + margin; x++) {
                final int at = z * width + x;
                if (kind[at] == SEA && isPond(at)) {
                    kind[at] = POND;
                }
            }
        }

        // 3. Smoothed over the cells round each. The widest of these reaches three cells twice over, and a pixel
        // reads one cell further still, which together must stay within the ring.
        for (final int[] field : votes) {
            smooth(field, 3);
        }

        smooth(rise, 1);
        for (int z = 1; z < cells - 1; z++) {
            for (int x = 1; x < cells - 1; x++) {
                final int cell = z * cells + x;
                fall[cell] = rise[cell - cells - 1] - rise[cell + cells + 1];
            }
        }

        smooth(depth, 2);
        smooth(open, 3);
        smooth(frozen, 3);
        smooth(coral, 3);

        for (int cell = 0; cell < country.length; cell++) {
            int best = 0;
            for (int zone = 1; zone < ZONES; zone++) {
                if (votes[zone][cell] > votes[best][cell]) {
                    best = zone;
                }
            }

            country[cell] = (byte) best;
        }

        // 4. The tone of every block of the square and of the blocks beside it, which the lines are drawn against.
        for (int z = RING - scale; z < RING + blocks + scale; z++) {
            for (int x = RING - scale; x < RING + blocks + scale; x++) {
                tone[z * width + x] = (byte) tone(x, z);
            }
        }

        // 5. One tone to each pixel: the block at its middle, unless the coast or a river crosses it.
        final int size = size();
        final int side = size + 2;
        for (int pz = -1; pz <= size; pz++) {
            for (int px = -1; px <= size; px++) {
                final int pixel = (pz + 1) * side + px + 1;
                final int x = RING + px * scale;
                final int z = RING + pz * scale;
                final int middle = (z + scale / 2) * width + x + scale / 2;
                final int chosen = scale == 1 ? tone[middle] : strongest(x, z, scale, tone[middle]);
                pixelTone[pixel] = (byte) chosen;
                pixelShaded[pixel] = shaded[middle];
                if (style.contours() && chosen < LAND_TONES) {
                    pixelHeight[pixel] = height(x + scale / 2, z + scale / 2);
                }
            }
        }

        // 6. Colours, with a thin line wherever the land or the sea steps from one to the next, snow in shadow where it
        // falls away from the light, and contours between the steps.
        for (int z = 0; z < size; z++) {
            for (int x = 0; x < size; x++) {
                final int pixel = (z + 1) * side + x + 1;
                final int here = pixelTone[pixel];
                final boolean stepped = steps(here, pixelTone[pixel + 1]) || steps(here, pixelTone[pixel + side]);
                if (stepped) {
                    out[z * size + x] = LINES[here];
                    continue;
                }

                final int colour = SHADOWS[here] != 0 && pixelShaded[pixel] ? SHADOWS[here] : COLOURS[here];
                out[z * size + x] = style.contours() && here < LAND_TONES ? contour(pixel, side, here, colour) : colour;
            }
        }

        // 7. Trees, each a mark on the land in a deeper tone of it; only the tall ones where a pixel takes in four
        // blocks, and none where it takes in more.
        if (scale > 2) return;

        for (int i = 0; i < treeCount; i += 2) {
            final int at = trees[i];
            final int x = at % width - RING;
            final int z = at / width - RING;
            if (scale == 2) {
                if (trees[i + 1] == 0 || x < 0 || z < 0 || x >= blocks || z >= blocks || tone[at] >= LAND_TONES) continue;

                if (pixelTone[(z / 2 + 1) * side + x / 2 + 1] == tone[at]) {
                    out[z / 2 * size + x / 2] = TREES[tone[at]];
                }
                continue;
            }

            if (x < -1 || z < -1 || x >= size || z >= size || tone[at] >= LAND_TONES) continue;

            mark(out, size, x, z, tone[at]);
            if (trees[i + 1] != 0) {
                mark(out, size, x + 1, z, tone[at]);
                mark(out, size, x, z + 1, tone[at]);
                mark(out, size, x + 1, z + 1, tone[at]);
            }
        }
    }

    /**
     * The tone of a pixel taking in more than one block: the coast's, a river mouth's or a river's if any of its
     * blocks are, in that order, so thin lines of them carry on unbroken; else the tone of the block at its middle.
     */
    private int strongest(final int x, final int z, final int scale, final int middle) {
        int best = middle;
        int rank = rank(middle);
        for (int dz = 0; dz < scale; dz++) {
            for (int dx = 0; dx < scale; dx++) {
                final int candidate = tone[(z + dz) * width + x + dx];
                final int candidateRank = rank(candidate);
                if (candidateRank > rank) {
                    best = candidate;
                    rank = candidateRank;
                }
            }
        }

        return best;
    }

    private static int rank(final int tone) {
        if (tone == COAST) return 4;
        if (tone >= MOUTH) return 3;
        if (tone == RIVER_WATER || tone == WHITE_WATER) return 2;

        return tone == LAKE_SHORE ? 1 : 0;
    }

    /**
     * A pixel of land with a contour across it where its height and the next pixel's along or down lie either side
     * of one. Where the contours would stand closer than two pixels apart only the index contours are drawn, and where
     * those would, none: so a cliff is not filled in.
     */
    private int contour(final int pixel, final int side, final int here, final int colour) {
        final float height = pixelHeight[pixel];
        final int level = (int) (height / contour);
        final int right = (int) (landHeight(pixel + 1, height) / contour);
        final int below = (int) (landHeight(pixel + side, height) / contour);
        final int low = Math.min(level, Math.min(right, below));
        final int high = Math.max(level, Math.max(right, below));
        if (low == high) return colour;

        final float along = Math.abs(landHeight(pixel + 1, height) - landHeight(pixel - 1, height));
        final float down = Math.abs(landHeight(pixel + side, height) - landHeight(pixel - side, height));
        final float slope = Math.max(along, down) / 2;
        final boolean index = high / INDEX_EVERY * INDEX_EVERY > low;
        final boolean snow = here / STEPS_PER_ZONE == ICE;
        if (slope <= contour / 2) {
            if (snow) return mix(colour, SNOW_LINE, index ? INDEX_SNOW_CONTOUR : MINOR_SNOW_CONTOUR);

            return mix(colour, CONTOUR_INK, index ? INDEX_CONTOUR : MINOR_CONTOUR);
        }

        if (!index || slope > contour * INDEX_EVERY / 2) return colour;

        return mix(colour, snow ? SNOW_LINE : CONTOUR_INK, snow ? INDEX_SNOW_CONTOUR : INDEX_CONTOUR);
    }

    /** A pixel's height, or the given one where the pixel is not land, so contours stop at the water's edge. */
    private float landHeight(final int pixel, final float otherwise) {
        return pixelTone[pixel] < LAND_TONES ? pixelHeight[pixel] : otherwise;
    }

    private void mark(final int[] out, final int size, final int x, final int z, final int ground) {
        if (x < 0 || z < 0 || x >= size || z >= size || tone[(z + RING) * width + x + RING] != ground) return;

        out[z * size + x] = TREES[ground];
    }

    private void gather(final ChunkPlan plan, final int offsetX, final int offsetZ) {
        for (int index = 0; index < ChunkPlan.AREA; index++) {
            final int x = offsetX + (index & 31);
            final int z = offsetZ + (index >> 5);
            final int cell = (z / CELL) * cells + x / CELL;
            final int ground = plan.ground[index];
            final int water = plan.water[index];
            final Habitat habitat = Habitat.VALUES[plan.habitat[index]];
            final boolean ice = plan.iceBelow[index] != 0 || plan.iceAbove[index] > 0;
            final byte what;
            if (plan.lava[index] != Terrain.NO_WATER) {
                what = MOLTEN;
            } else if (water == Terrain.NO_WATER) {
                what = GROUND;
            } else if (plan.river[index] && (plan.rapids[index] || plan.foot[index])) {
                what = RAPIDS;
            } else if (plan.river[index]) {
                what = water == seaLevel ? OFFSHORE : RIVER;
            } else if (habitat == Habitat.SWAMP || habitat == Habitat.TUNDRA) {
                what = GROUND;
            } else if (habitat == Habitat.OCEAN || habitat == Habitat.OPEN_OCEAN || water == seaLevel) {
                what = SEA;
            } else {
                what = LAKE;
            }

            kind[z * width + x] = what;
            if (what == SEA) {
                depth[cell] += water - ground;
                if (isCoral(plan.top[index])) {
                    coral[cell]++;
                }
            } else {
                final int surface = what == MOLTEN ? plan.lava[index] : water == Terrain.NO_WATER ? ground : water;
                rise[cell] += Math.max(0, surface - seaLevel);
            }

            if (what == SEA || what == LAKE) {
                open[cell]++;
                if (ice) {
                    frozen[cell]++;
                }
            } else if (what == GROUND) {
                vote(plan, index, habitat, cell, x, z);
            } else if (what == MOLTEN) {
                votes[VOLCANIC][cell] += 4;
            }
        }

        for (final Feature feature : plan.features) {
            final Plant plant = feature.plant();
            final int x = feature.x() - plan.chunkX * ChunkPlan.SIZE + offsetX;
            final int z = feature.z() - plan.chunkZ * ChunkPlan.SIZE + offsetZ;
            if (plant == null || plant.form != Plant.Form.TREE || x < 0 || z < 0 || x >= width || z >= width) continue;

            if (treeCount == trees.length) {
                trees = Arrays.copyOf(trees, trees.length * 2);
            }

            trees[treeCount++] = z * width + x;
            trees[treeCount++] = feature.maturity() > 0.5f ? 1 : 0;
        }
    }

    /**
     * A column of land speaks for the country its habitat belongs to, and snow and ice for the snowfields wherever
     * they lie outside the woods, twice as loudly, so that snowy ridges narrower than the smoothing keep their snow.
     * Mountains and bare shores belong to none of their own: they speak quietly for the climate they lie in, so that
     * they take after the country beside them where there is any. Dry country and arid climates speak for the warm
     * palette or the cool one by the warmth of the country, from one to the other across a few degrees.
     */
    private void vote(final ChunkPlan plan, final int index, final Habitat habitat, final int cell, final int x,
                      final int z) {
        final Soil top = Soil.VALUES[plan.top[index]];
        final boolean wooded = habitat == Habitat.FOREST || habitat == Habitat.TAIGA || habitat == Habitat.JUNGLE;
        if (!wooded && (top == Soil.SNOW || top == Soil.ICE || top == Soil.ICE_CLEAR)) {
            votes[ICE][cell] += 8;
            return;
        }

        int zone;
        int weight = 4;
        switch (habitat) {
            case DESERT -> zone = DESERT;
            case SAVANNA, STEPPE, SCRUB -> {
                final int warm = (int) Math.round(4 * warmth(x, z));
                votes[DRY][cell] += warm;
                votes[COLD_STEPPE][cell] += 4 - warm;
                return;
            }
            case FOREST -> zone = FOREST;
            case TAIGA -> zone = TAIGA;
            case TUNDRA -> zone = TUNDRA;
            case GLACIER -> zone = ICE;
            case VOLCANO, WASTES -> zone = VOLCANIC;
            case JUNGLE, ISLAND_FOREST -> zone = JUNGLE;
            case SWAMP -> zone = SWAMP;
            case PLAINS -> zone = PLAINS;
            default -> {
                final boolean sandy = top == Soil.SAND || top == Soil.SAND_WHITE || top == Soil.SAND_RED
                        || top == Soil.GRAVEL_SAND;
                final boolean shore = habitat == Habitat.SHORE || habitat == Habitat.ISLAND_SHORE;
                if (shore && sandy) {
                    zone = SAND;
                } else {
                    zone = switch (plan.zone[index]) {
                        case ChunkPlan.HOT -> warmth(x, z) >= 0.5 ? DRY : COLD_STEPPE;
                        case ChunkPlan.COLD -> TUNDRA;
                        case ChunkPlan.VOLCANIC -> JUNGLE;
                        default -> PLAINS;
                    };
                    weight = 1;
                }
            }
        }

        votes[zone][cell] += weight;
    }

    /**
     * How warm the country of a column of the planned area is at the level of the sea, from zero at
     * {@link #COOL_DRY} degrees or colder to one at {@link #WARM_DRY} or warmer. Its latitude is read exactly and
     * its region between the corners of the chunk it lies in.
     */
    private double warmth(final int x, final int z) {
        final int corners = width / ChunkPlan.SIZE + 1;
        final int i = x / ChunkPlan.SIZE;
        final int j = z / ChunkPlan.SIZE;
        final double u = (x % ChunkPlan.SIZE + 0.5) / ChunkPlan.SIZE;
        final double v = (z % ChunkPlan.SIZE + 0.5) / ChunkPlan.SIZE;
        final int corner = j * corners + i;
        final double north = Noise.lerp(regional[corner], regional[corner + 1], u);
        final double south = Noise.lerp(regional[corner + corners], regional[corner + corners + 1], u);
        final double degrees = Climate.seaLevelTemperature(settings, originZ + z) + Noise.lerp(north, south, v);

        return Noise.clamp((degrees - COOL_DRY) / (WARM_DRY - COOL_DRY), 0.0, 1.0);
    }

    /**
     * True where a column of sea has little other sea about it. Ponds found before count as the sea they were, so
     * that the answer does not hang on the order of asking.
     */
    private boolean isPond(final int at) {
        final boolean open = isSea(at - POND_REACH) && isSea(at + POND_REACH) && isSea(at - POND_REACH * width)
                && isSea(at + POND_REACH * width);
        if (open) return false;

        int columns = 0;
        for (int dz = -POND_REACH; dz <= POND_REACH; dz++) {
            for (int dx = -POND_REACH; dx <= POND_REACH; dx++) {
                if (isSea(at + dz * width + dx)) {
                    columns++;
                }
            }
        }

        return columns <= POND_COLUMNS;
    }

    private boolean isSea(final int at) {
        return kind[at] == SEA || kind[at] == POND || kind[at] == OFFSHORE;
    }

    private static boolean isOpenSea(final byte what) {
        return what == SEA || what == OFFSHORE;
    }

    /** True where a river has the open sea on two opposite sides: a spit of it out past the shore, drawn as sea. */
    private boolean isSpit(final int at) {
        final boolean across = isOpenSea(kind[at - 1]) && isOpenSea(kind[at + 1]);

        return across || isOpenSea(kind[at - width]) && isOpenSea(kind[at + width]);
    }

    /**
     * True where a river at the level of the sea has more land about it than sea, and no more sea than land close
     * by: the second keeps a mouth's corners from standing out past the shore beside it.
     */
    private boolean isAshore(final int at) {
        int balance = 0;
        int near = 0;
        for (int dz = -MOUTH_REACH; dz <= MOUTH_REACH; dz++) {
            for (int dx = -MOUTH_REACH; dx <= MOUTH_REACH; dx++) {
                final byte what = kind[at + dz * width + dx];
                final int side = what == GROUND ? 1 : what == SEA ? -1 : 0;
                balance += side;
                if (Math.abs(dx) <= MOUTH_NEAR && Math.abs(dz) <= MOUTH_NEAR) {
                    near += side;
                }
            }
        }

        return balance > 0 && near >= 0;
    }

    private static boolean isCoral(final int soil) {
        return soil >= Soil.CORAL_RED.ordinal() && soil <= Soil.GRAVEL_SAND_WHITE.ordinal();
    }

    /** Replaces each cell's sum with the sum over the cells within {@code reach} of it each way, twice over. */
    private void smooth(final int[] field, final int reach) {
        for (int pass = 0; pass < 2; pass++) {
            // 1. Along the rows, into the scratch.
            for (int row = 0; row < cells; row++) {
                final int start = row * cells;
                int sum = 0;
                for (int i = 0; i < reach && i < cells; i++) {
                    sum += field[start + i];
                }

                for (int i = 0; i < cells; i++) {
                    if (i + reach < cells) {
                        sum += field[start + i + reach];
                    }
                    if (i - reach - 1 >= 0) {
                        sum -= field[start + i - reach - 1];
                    }

                    scratch[start + i] = sum;
                }
            }

            // 2. Down the columns, back into the field.
            for (int column = 0; column < cells; column++) {
                int sum = 0;
                for (int i = 0; i < reach && i < cells; i++) {
                    sum += scratch[i * cells + column];
                }

                for (int i = 0; i < cells; i++) {
                    if (i + reach < cells) {
                        sum += scratch[(i + reach) * cells + column];
                    }
                    if (i - reach - 1 >= 0) {
                        sum -= scratch[(i - reach - 1) * cells + column];
                    }

                    field[i * cells + column] = sum;
                }
            }
        }
    }

    /** How many cells a field smoothed to the given reach adds up at each of its own, for taking its mean. */
    private static float span(final int reach) {
        final int side = 2 * reach + 1;

        return side * side * side * side;
    }

    /** The smoothed height of the land above the sea at a block of the planned area, as the steps are read. */
    private float height(final int x, final int z) {
        final int cellX = (x - CELL / 2) / CELL;
        final int cellZ = (z - CELL / 2) / CELL;
        final int nearX = 2 * ((x - CELL / 2) % CELL) + 1;
        final int nearZ = 2 * ((z - CELL / 2) % CELL) + 1;
        final long sum = read(rise, cellZ * cells + cellX, (8 - nearX) * (8 - nearZ), nearX * (8 - nearZ),
                (8 - nearX) * nearZ, nearX * nearZ);

        return sum / (64 * CELL_AREA * span(1));
    }

    /** The tone of a pixel of the planned area, marking snow as shaded where its slope is turned from the light. */
    private int tone(final int x, final int z) {
        // 1. The four cells whose centres stand round the pixel, and its nearness to the further two in eighths.
        final int cellX = (x - CELL / 2) / CELL;
        final int cellZ = (z - CELL / 2) / CELL;
        final int cell = cellZ * cells + cellX;
        final int nearX = 2 * ((x - CELL / 2) % CELL) + 1;
        final int nearZ = 2 * ((z - CELL / 2) % CELL) + 1;
        final int w00 = (8 - nearX) * (8 - nearZ);
        final int w10 = nearX * (8 - nearZ);
        final int w01 = (8 - nearX) * nearZ;
        final int w11 = nearX * nearZ;

        // 2. Water, by its depth and what lies on it.
        final int at = z * width + x;
        final byte what = kind[at];
        if (what == MOLTEN) return LAVA;

        final long water = read(open, cell, w00, w10, w01, w11);
        if (what == RIVER || what == RAPIDS) {
            final int flowing = what == RIVER ? RIVER_WATER : WHITE_WATER;
            if (water == 0) return flowing;
            if (!isSpit(at)) return river(at, flowing);
        }

        if (what != GROUND) {
            final long ice = read(frozen, cell, w00, w10, w01, w11);
            if (what == LAKE || what == POND) {
                final boolean shore = kind[at - 1] == GROUND || kind[at + 1] == GROUND || kind[at - width] == GROUND
                        || kind[at + width] == GROUND;
                if (shore) return LAKE_SHORE;

                return ice > LOOSE_ICE * water ? LAKE_ICE : LAKE_WATER;
            }

            if (ice > PACK_ICE * water) return SEA_ICE;
            if (ice > LOOSE_ICE * water) return FLOES;
            if (read(coral, cell, w00, w10, w01, w11) > REEF_SHARE * 64 * CELL_AREA * span(3)) return REEF;

            final float deep = read(depth, cell, w00, w10, w01, w11) / (64 * CELL_AREA * span(2));
            if (deep < bands[0]) return SHELF;

            return deep < bands[1] ? MID_SEA : DEEP_SEA;
        }

        // 3. Land: the coast in ink, and the rest by its country and the step its height comes to.
        if (water > 0 && nearSea(at)) return COAST;

        int zone = country[cell];
        if (country[cell + 1] != zone || country[cell + cells] != zone || country[cell + cells + 1] != zone) {
            long most = Long.MIN_VALUE;
            for (int candidate = 0; candidate < ZONES; candidate++) {
                final long share = read(votes[candidate], cell, w00, w10, w01, w11);
                if (share > most) {
                    most = share;
                    zone = candidate;
                }
            }
        }

        final float height = read(rise, cell, w00, w10, w01, w11) / (64 * CELL_AREA * span(1));
        int step = 0;
        while (step < steps.length && height >= steps[step]) {
            step++;
        }

        if (zone == ICE) {
            shaded[at] = read(fall, cell, w00, w10, w01, w11) > SHADOW_FALL;
        }

        return zone * STEPS_PER_ZONE + step;
    }

    /**
     * A river's tone: the coast's own within the width of its line from the sea, so that the line runs on unbroken
     * across the mouth, and darkening into it over the blocks before.
     */
    private int river(final int at, final int water) {
        for (int i = 0; i < fade.length; i++) {
            if (isOpenSea(kind[at + fade[i]])) return fadeTones[i];
        }

        return water;
    }

    /** A smoothed field between the centres of four cells, sixty-four times over. */
    private long read(final int[] field, final int cell, final int w00, final int w10, final int w01, final int w11) {
        return (long) field[cell] * w00 + (long) field[cell + 1] * w10 + (long) field[cell + cells] * w01
                + (long) field[cell + cells + 1] * w11;
    }

    /** True where two tones side by side are land at different steps of height, or sea of different kinds. */
    private static boolean steps(final int tone, final int beside) {
        if (tone < LAND_TONES) return beside < LAND_TONES && beside % STEPS_PER_ZONE != tone % STEPS_PER_ZONE;

        return tone <= SEA_ICE && beside >= SHELF && beside <= SEA_ICE && beside != tone;
    }

    /** True where the sea lies within the width of the coast's line. */
    private boolean nearSea(final int at) {
        for (final int offset : coast) {
            if (isOpenSea(kind[at + offset])) return true;
        }

        return false;
    }

    /** Where the columns within a distance of one lie from it in the buffers, nearest first, leaving out its own. */
    private static int[] within(final double distance, final int width) {
        final int reach = (int) distance;
        final int[] offsets = new int[(2 * reach + 1) * (2 * reach + 1)];
        int count = 0;
        for (int squared = 1; squared <= distance * distance; squared++) {
            for (int dz = -reach; dz <= reach; dz++) {
                for (int dx = -reach; dx <= reach; dx++) {
                    if (dx * dx + dz * dz == squared) {
                        offsets[count++] = dz * width + dx;
                    }
                }
            }
        }

        return Arrays.copyOf(offsets, count);
    }

    private static int mix(final int from, final int to, final double share) {
        final int r = (int) Math.round(Noise.lerp((from >> 16) & 255, (to >> 16) & 255, share));
        final int g = (int) Math.round(Noise.lerp((from >> 8) & 255, (to >> 8) & 255, share));
        final int b = (int) Math.round(Noise.lerp(from & 255, to & 255, share));

        return (r << 16) | (g << 8) | b;
    }
}
