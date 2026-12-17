package com.terraforged.strathfall.world;

/**
 * Ice on the cold sea, graded by how far the water lies below the temperature it freezes at. From the open sea
 * toward the pole: icebergs drifting free; loose floes and brash closing up into a sheet of floes split by cracks;
 * broken pieces of the cap, and nearer it whole slabs calved off it, drifting apart across water that widens the
 * further they have gone; and the cap itself, a massive sheet ending in a cliff along the line of slabs about to
 * break away. Slabs, pieces and floes are cells of three jittered grids, each standing up from the cracks between
 * them; everything is a function of the seed and the column's position.
 */
final class SeaIce {
    private static final int SALT = 0x1ce5ea;
    /** How far the coldness wanders, in degrees, so the zones' edges run ragged, and over how many blocks. */
    private static final double WANDER = 0.55;
    private static final double WANDER_SCALE = 300.0;
    /** Floes start to appear at this coldness and cover the sea, close or loose, from the next. */
    private static final double FLOES_FROM = -1.2;
    private static final double FLOES_FULL = 1.0;
    /** Loose floes close up into a cracked sheet between these. */
    private static final double CLOSE_FROM = 0.4;
    private static final double CLOSE_FULL = 2.4;
    /** Floes are about this many blocks across, their edges bent this far over this many blocks. */
    private static final double FLOE = 13.0;
    private static final double FLOE_BEND = 2.6;
    private static final double FLOE_BEND_SCALE = 9.0;
    /** Below each block of a floe's freeboard, this many blocks of keel, and as many again by its age. */
    private static final double FLOE_KEEL = 4.0;
    /** A berg's keel against its freeboard, and the cap's against its height. */
    private static final double BERG_KEEL = 4.5;
    private static final double CAP_KEEL = 5.0;
    /** The cap's front lies where the coldness, wandering CAP_WANDER more over CAP_WANDER_SCALE, passes CAP_COLD. */
    private static final double CAP_COLD = 4.4;
    private static final double CAP_WANDER = 0.7;
    private static final double CAP_WANDER_SCALE = 650.0;
    /** Height of the cap at its front, and how much it rises inland of it, in blocks. */
    private static final double CAP_HEIGHT = 15.0;
    private static final double CAP_RISE = 11.0;
    /**
     * The cap breaks along the edges of cells SLAB blocks across, which drift as slabs out to SLAB_REACH degrees of
     * coldness beyond its front; there they have broken into pieces PIECE blocks across, which drift out to
     * PIECE_REACH.
     */
    private static final double SLAB = 58.0;
    private static final double SLAB_REACH = 1.1;
    private static final double PIECE = 22.0;
    private static final double PIECE_REACH = 2.4;
    /** How much the reach at a cell's point may differ from a column's in the cell, in degrees. */
    private static final double CELL_SPREAD = 0.5;
    /** Within this much coldness of the front, cracks open down to the sea along RIFTED of the edges of its slabs. */
    private static final double RIFT_BAND = 0.55;
    private static final double RIFTED = 0.6;
    /**
     * Crevasses run along the edges of cells CREVASSE_SPACING blocks apart across the front and CREVASSE_LENGTH times
     * that along it, CREVASSED of the edges.
     */
    private static final double CREVASSE_SPACING = 11.0;
    private static final double CREVASSE_LENGTH = 4.0;
    private static final double CREVASSED = 0.3;
    /**
     * Slabs and floes lean down a way that turns across LEAN_SCALE blocks, so neighbours lean nearly alike, each turned
     * up to half LEAN_JITTER radians further its own way.
     */
    private static final double LEAN_SCALE = 420.0;
    private static final double LEAN_JITTER = 1.1;
    /** Free-drifting bergs stand one to a cell of this size, on up to BERG_SHARE of the cells. */
    private static final double BERG_CELL = 84.0;
    private static final double BERG_SHARE = 0.16;
    /** The coldness at which bergs drift, from the temperature {@link Planner#ICEBERG_TEMPERATURE}. */
    private static final double BERG_COLD = Planner.SEA_ICE_TEMPERATURE - Planner.ICEBERG_TEMPERATURE;

    private final int seed;
    private final Settings settings;

    SeaIce(final int seed, final Settings settings) {
        this.seed = seed;
        this.settings = settings;
    }

    /** Working state for one thread. */
    static final class Probe {
        final Cells slab = new Cells();
        final Cells piece = new Cells();
        final Cells floe = new Cells();
        final Cells crack = new Cells();
        final Reaches slabs = new Reaches();
        final Reaches pieces = new Reaches();
        int above;
        int keel;
        /** Blocks between the water and the underside of ice overhanging it, or zero. */
        int lift;
        byte frost;
        boolean frozen;
    }

    /** The reach of the last few cells' points, since a chunk's columns ask after the same ones. */
    static final class Reaches {
        final long[] cells = {Long.MIN_VALUE, Long.MIN_VALUE, Long.MIN_VALUE, Long.MIN_VALUE};
        final double[] reaches = new double[4];
        int next;
    }

    /**
     * The nearest point of a jittered grid to a position, the next nearest, and how far the position lies from the
     * edge between their cells. Points lie in the middle {@code spread} of their cells; at 0.9 or less the three by
     * three cells round a position hold both.
     */
    static final class Cells {
        int x;
        int z;
        int otherX;
        int otherZ;
        int hash;
        int otherHash;
        /** Blocks from the edge with the next cell, and from the cell's own point along each axis. */
        double edge;
        double dx;
        double dz;
        /** Where the two points lie, in the space the cells were found in. */
        double pointX;
        double pointZ;
        double otherPointX;
        double otherPointZ;

        void find(final int salt, final double px, final double pz, final double size, final double spread) {
            final double gx = px / size;
            final double gz = pz / size;
            final int cellX = Noise.floor(gx);
            final int cellZ = Noise.floor(gz);
            final double margin = 0.5 - 0.5 * spread;
            double first = Double.MAX_VALUE;
            double second = Double.MAX_VALUE;
            double firstX = 0.0;
            double firstZ = 0.0;
            double secondX = 0.0;
            double secondZ = 0.0;

            for (int j = cellZ - 1; j <= cellZ + 1; j++) {
                for (int i = cellX - 1; i <= cellX + 1; i++) {
                    final int h = Noise.hash(salt, i, j);
                    final double ox = i + margin + spread * ((h & 0xffff) * (1.0 / 65536.0));
                    final double oz = j + margin + spread * ((h >>> 16) * (1.0 / 65536.0));
                    final double ex = gx - ox;
                    final double ez = gz - oz;
                    final double distance = ex * ex + ez * ez;
                    if (distance < first) {
                        second = first;
                        secondX = firstX;
                        secondZ = firstZ;
                        otherX = x;
                        otherZ = z;
                        otherHash = hash;
                        first = distance;
                        firstX = ox;
                        firstZ = oz;
                        x = i;
                        z = j;
                        hash = h;
                    } else if (distance < second) {
                        second = distance;
                        secondX = ox;
                        secondZ = oz;
                        otherX = i;
                        otherZ = j;
                        otherHash = h;
                    }
                }
            }

            // The edge is the line midway between the two points, square to the line joining them.
            final double apartX = secondX - firstX;
            final double apartZ = secondZ - firstZ;
            edge = (second - first) / (2.0 * Math.sqrt(apartX * apartX + apartZ * apartZ)) * size;
            dx = (gx - firstX) * size;
            dz = (gz - firstZ) * size;
            pointX = firstX * size;
            pointZ = firstZ * size;
            otherPointX = secondX * size;
            otherPointZ = secondZ * size;
        }

        /** A roll in [0, 1) of the nearest cell's own, one of several told apart by {@code k}. */
        double roll(final int k) {
            return Noise.hash01(hash + k, x, z);
        }

        /** A roll in [0, 1) that the nearest cell and the next share, the same from either side of their edge. */
        double pair(final int salt) {
            final boolean ordered = x < otherX || x == otherX && z < otherZ;
            final int from = ordered ? Noise.hash(salt, x, z) : Noise.hash(salt, otherX, otherZ);

            return ordered ? Noise.hash01(from, otherX, otherZ) : Noise.hash01(from, x, z);
        }
    }

    /**
     * Freezes a column of sea, setting its ice in the plan: how far it stands above the water and reaches below, and
     * its top.
     *
     * @param cold     degrees below the temperature the sea freezes at, negative where it is warmer
     * @param offshore blocks from the shore
     * @param icebergs whether bergs may drift here
     * @param keelRoom blocks of water to keep over the bed, as over a wreck, or zero
     */
    void freeze(final ChunkPlan plan, final int index, final int x, final int z, final double cold,
                final int waterDepth, final double offshore, final boolean icebergs, final int keelRoom,
                final Probe probe) {
        if (cold < BERG_COLD) return;

        probe.frozen = false;
        probe.above = 0;
        probe.keel = 0;
        probe.lift = 0;
        probe.frost = ChunkPlan.ICE;
        final double c = coldness(cold, x, z);

        // 1. The cap, and the slabs and pieces broken from it, in the coldest water. A cell's point lies a little
        // further on than the column, so the column's reach is asked for with room to spare.
        boolean settled = false;
        if (c > CAP_COLD - CAP_WANDER - PIECE_REACH - CELL_SPREAD) {
            final double reach = reach(c, x, z);
            if (reach > -PIECE_REACH - CELL_SPREAD) {
                settled = cap(probe, x, z, reach, offshore);
            }
        }

        // 2. Floes, among the pieces and further out, where the cap has not settled the column.
        if (!settled && c > FLOES_FROM) {
            floes(probe, x, z, c);
        }

        // 3. Bergs drifting free, in open water and among the floes.
        if (!settled && icebergs && waterDepth >= Planner.ICEBERG_KEEL) {
            berg(probe, x, z, cold);
        }

        if (!probe.frozen) return;

        // 4. The keel reaches down at most to a block above the bed, so water lies under all but the shallowest ice.
        // Ice notched at the waterline stands clear of the water there, with no keel.
        final int water = plan.water[index];
        if (probe.lift > 0) {
            plan.iceBelow[index] = (byte) -probe.lift;
        } else {
            final int floor = waterDepth >= 3 ? waterDepth - 1 : waterDepth;
            final int room = keelRoom > 0 ? Math.max(1, waterDepth - keelRoom) : floor;
            plan.iceBelow[index] = (byte) Math.max(1, Math.min(Math.min(floor, room), Math.min(127, probe.keel)));
        }

        plan.iceAbove[index] = (byte) Math.min(127, probe.above);
        plan.frost[index] = probe.frost;
        plan.maxSurface = Math.max(plan.maxSurface, water + plan.iceAbove[index]);
    }

    /** The column's degrees below freezing, wandering so the zones' edges run ragged. */
    private double coldness(final double cold, final double x, final double z) {
        return cold + WANDER * Noise.simplex(seed + SALT, x / WANDER_SCALE, z / WANDER_SCALE);
    }

    /** How far past the cap's front a place lies, in degrees of coldness: negative out to sea of it. */
    private double reach(final double c, final double x, final double z) {
        return c - CAP_COLD + CAP_WANDER * Noise.simplex(seed + SALT + 1, x / CAP_WANDER_SCALE, z / CAP_WANDER_SCALE);
    }

    /**
     * The reach at a cell's point, so every column of the cell agrees on it. Out at sea a column's temperature is
     * the sea level's, which {@link Climate} gives anywhere.
     */
    private double pointReach(final Reaches cache, final int cellX, final int cellZ, final double x, final double z) {
        final long key = ((long) cellX << 32) | (cellZ & 0xffffffffL);
        for (int i = 0; i < cache.cells.length; i++) {
            if (cache.cells[i] == key) return cache.reaches[i];
        }

        final double cold = Planner.SEA_ICE_TEMPERATURE - Climate.temperature(settings, seed, x, z, 0.0);
        final double reach = reach(coldness(cold, x, z), x, z);
        final int slot = cache.next;
        cache.cells[slot] = key;
        cache.reaches[slot] = reach;
        cache.next = (slot + 1) & 3;

        return reach;
    }

    /**
     * Height of the cap's top at a reach, before it runs down to the shore: long swells, warped so they wander and
     * bunch, with drifts of snow on them.
     */
    private double capHeight(final double reach, final double x, final double z) {
        final double warpX = 45.0 * Noise.fbm(seed + SALT + 34, x / 320.0, z / 320.0, 2, 0.5);
        final double warpZ = 45.0 * Noise.fbm(seed + SALT + 35, x / 320.0, z / 320.0, 2, 0.5);
        final double swells = Noise.fbm(seed + SALT + 5, (x + warpX) / 170.0, (z + warpZ) / 170.0, 4, 0.55);
        final double drifts = Noise.fbm(seed + SALT + 36, (x + 0.3 * warpX) / 26.0, (z + 0.3 * warpZ) / 26.0, 2, 0.5);

        return CAP_HEIGHT + CAP_RISE * Noise.smoothstep(0.0, 2.5, reach) + 3.0 * swells + 0.9 * drifts;
    }

    /**
     * The cap and what has broken from it. Each slab of the grid whose point lies past the front is part of the cap;
     * out to SLAB_REACH beyond it a slab drifts whole, apart from its neighbours; further out the pieces of a finer
     * grid drift, and beyond them the sea is the floes'.
     *
     * @param reach the column's own reach, which the cap's height goes by
     * @return true where the cap, a slab, a piece or the water between them settles the column, which then has
     * nothing else
     */
    private boolean cap(final Probe probe, final int x, final int z, final double reach, final double offshore) {
        final double warpX = 12.0 * Noise.simplex(seed + SALT + 2, x / 110.0, z / 110.0)
                + 2.5 * Noise.simplex(seed + SALT + 30, x / 13.0, z / 13.0);
        final double warpZ = 12.0 * Noise.simplex(seed + SALT + 3, x / 110.0, z / 110.0)
                + 2.5 * Noise.simplex(seed + SALT + 31, x / 13.0, z / 13.0);
        final Cells slab = probe.slab;
        slab.find(seed + SALT + 4, x + warpX, z + warpZ, SLAB, 0.85);
        final double own = pointReach(probe.slabs, slab.x, slab.z, slab.pointX, slab.pointZ);
        final double other = pointReach(probe.slabs, slab.otherX, slab.otherZ, slab.otherPointX, slab.otherPointZ);

        // 1. The cap itself, and slabs drifting free of it.
        if (own >= 0.0) return capTop(probe, x, z, reach, offshore, own, other);
        if (own >= -SLAB_REACH) return slab(probe, own);

        // Beyond the slabs, open water along the edge of one.
        if (other >= -SLAB_REACH && slab.edge < 1.5 + 2.0 * slab.pair(seed + SALT + 6)) return true;

        // 2. The pieces they have broken into, further out.
        final double finerX = 1.5 * Noise.simplex(seed + SALT + 32, x / 7.0, z / 7.0);
        final double finerZ = 1.5 * Noise.simplex(seed + SALT + 33, x / 7.0, z / 7.0);
        final Cells piece = probe.piece;
        piece.find(seed + SALT + 7, x + 0.5 * warpX + finerX, z + 0.5 * warpZ + finerZ, PIECE, 0.85);
        final double ownPiece = pointReach(probe.pieces, piece.x, piece.z, piece.pointX, piece.pointZ);
        if (ownPiece >= -PIECE_REACH) return piece(probe, ownPiece);

        final double otherPiece = pointReach(probe.pieces, piece.otherX, piece.otherZ, piece.otherPointX,
                piece.otherPointZ);

        return otherPiece >= -PIECE_REACH && piece.edge < 1.2;
    }

    /**
     * The top of the cap: rising inland in long swells, running down to the shore, and near the front split by
     * cracks into the slabs that will break away next, with a notch cut along the waterline of its cliff.
     */
    private boolean capTop(final Probe probe, final int x, final int z, final double reach, final double offshore,
                           final double own, final double other) {
        final Cells slab = probe.slab;

        // 1. Near the front, cracks open down to the sea along some of the edges between its slabs.
        if (other >= 0.0) {
            final double front = 1.0 - Noise.smoothstep(0.0, RIFT_BAND, Math.min(own, other));
            final double width = (0.6 + 1.6 * slab.pair(seed + SALT + 8)) * front;
            if (slab.pair(seed + SALT + 9) < RIFTED && slab.edge < width) return true;
        }

        // 2. Its height, which falls a little toward the cliff so its edge is worn round, not sharp.
        double height = capHeight(reach, x, z);
        height = Noise.lerp(2.0, height, Noise.smoothstep(10.0, 120.0, offshore));
        final boolean cliff = other < 0.0;
        if (cliff) {
            height -= 1.5 * (1.0 - Noise.smoothstep(0.0, 3.0, slab.edge));
        }

        // 3. Crevasses in fields where the cap is under strain, more of them toward the front: cracks cut into the
        // top, running with the front, that never reach the sea.
        final double strain = Noise.simplex(seed + SALT + 19, x / 260.0, z / 260.0)
                + 0.6 * (1.0 - Noise.smoothstep(0.0, 1.5, own));
        if (strain > 0.3) {
            final double curveX = 14.0 * Noise.simplex(seed + SALT + 20, x / 150.0, z / 150.0);
            final double curveZ = 14.0 * Noise.simplex(seed + SALT + 21, x / 150.0, z / 150.0);
            final Cells crack = probe.crack;
            crack.find(seed + SALT + 22, (x + curveX) / CREVASSE_LENGTH, z + curveZ, CREVASSE_SPACING, 0.9);
            if (crack.pair(seed + SALT + 23) < CREVASSED) {
                final double width = (0.5 + 0.8 * crack.roll(1)) * Noise.smoothstep(0.3, 0.7, strain);
                if (crack.edge < width) {
                    height -= (3.0 + 6.0 * crack.roll(2)) * (1.0 - crack.edge / width);
                    glacial(probe, Math.max(3.0, height), CAP_KEEL);
                    probe.frost = ChunkPlan.ICE_CLEAR;

                    return true;
                }
            }
        }

        glacial(probe, height, CAP_KEEL);
        if (cliff && slab.edge < 1.0) {
            notch(probe);
        }

        return true;
    }

    /**
     * A slab calved from the cap, drifting apart from the others across water that widens the further it has gone,
     * lower and leaning as it melts; some have broken up, leaving their water to the floes.
     *
     * @param own the reach at the slab's point, between -SLAB_REACH and zero
     */
    private boolean slab(final Probe probe, final double own) {
        final Cells slab = probe.slab;
        final double drift = -own / SLAB_REACH;
        if (slab.roll(1) < 0.08 + 0.4 * drift) return false;

        final double gap = 0.7 + 1.3 * slab.roll(2) + 5.0 * drift;
        if (slab.edge < gap) return true;

        final double height = capHeight(0.0, slab.pointX, slab.pointZ) * (0.75 + 0.25 * slab.roll(3)) - 4.0 * drift
                + lean(slab, 4, 0.02 + 0.06 * drift);
        shoulder(probe, height, slab.edge - gap, 1.0 + 1.5 * slab.roll(5));

        return true;
    }

    /**
     * A piece of a slab that has broken up: smaller, lower, leaning more steeply and drifting further apart the
     * further out it lies; some have gone, leaving their water to the floes.
     *
     * @param own the reach at the piece's point, from -PIECE_REACH up
     */
    private boolean piece(final Probe probe, final double own) {
        final Cells piece = probe.piece;
        final double drift = Noise.clamp((-own - SLAB_REACH) / (PIECE_REACH - SLAB_REACH), 0.0, 1.0);
        if (piece.roll(1) < 0.2 + 0.45 * drift) return false;

        final double gap = 0.8 + 1.2 * piece.roll(2) + 3.0 * drift;
        if (piece.edge < gap) return true;

        final double height = (2.5 + 7.0 * piece.roll(3)) * (1.0 - 0.55 * drift) + lean(piece, 4, 0.06 + 0.1 * drift);
        shoulder(probe, height, piece.edge - gap, 0.8 + piece.roll(5));

        return true;
    }

    /**
     * Glacial ice standing {@code height} above the sea at {@code in} blocks inside its edge, worn round over the
     * outer couple of blocks, and notched at the waterline at the edge itself where it is tall enough.
     */
    private static void shoulder(final Probe probe, final double height, final double in, final double wear) {
        final double worn = height - wear * Math.max(0.0, 2.0 - in);
        glacial(probe, Math.max(1.0, worn), BERG_KEEL);
        if (in < 1.0) {
            notch(probe);
        }
    }

    /** Cuts the waves' notch into a tall edge of ice: a block of air between the water and the ice above. */
    private static void notch(final Probe probe) {
        if (probe.above < 5) return;

        probe.lift = 1;
        probe.keel = 1;
    }

    /**
     * Floes: loose and few where the water is barely cold enough, in streaks, with slush and broken ice between;
     * colder, they close up into a sheet of floes split by narrow cracks, leaning a little each its own way.
     */
    private void floes(final Probe probe, final int x, final int z, final double c) {
        final double bendX = 9.0 * Noise.simplex(seed + SALT + 10, x / 90.0, z / 90.0)
                + FLOE_BEND * Noise.simplex(seed + SALT + 24, x / FLOE_BEND_SCALE, z / FLOE_BEND_SCALE);
        final double bendZ = 9.0 * Noise.simplex(seed + SALT + 11, x / 90.0, z / 90.0)
                + FLOE_BEND * Noise.simplex(seed + SALT + 25, x / FLOE_BEND_SCALE, z / FLOE_BEND_SCALE);
        final Cells floe = probe.floe;
        floe.find(seed + SALT + 12, x + bendX, z + bendZ, FLOE, 0.9);
        final double closeness = Noise.smoothstep(CLOSE_FROM, CLOSE_FULL, c);
        final double cover = Noise.smoothstep(FLOES_FROM, FLOES_FULL, c);
        final double loose = 1.0 - closeness;

        // 1. Loose floes go in streaks, each shrunk back from its edges so water shows between; close floes are
        // split by cracks a block wide.
        final double streak = 0.6 * Noise.simplex(seed + SALT + 13, x / 70.0, z / 70.0);
        final boolean present = floe.roll(0) < cover + streak * loose;
        final double gap = 0.45 + loose * (0.4 + 2.4 * floe.roll(1));
        if (!present || floe.edge < gap) {
            brash(probe, x, z, cover * loose);
            return;
        }

        // 2. Each floe its own thickness, the older thicker, leaning a little, its edge worn a block lower.
        final double age = floe.roll(2);
        int above = Math.max(0, (int) Math.floor(closeness * (0.3 + 2.0 * age) + 0.5 * Noise.smoothstep(2.5, 4.0, c)
                + lean(floe, 3, 0.06 * closeness)));
        if (above > 1 && floe.edge - gap < 1.0) {
            above--;
        }

        // Snow lies over most of the close floes, the more the older; loose floes are mostly bare.
        final byte frost = floe.roll(4) < 0.1 + 0.75 * closeness * (0.6 + 0.4 * age) ? ChunkPlan.ICE_SNOWY
                : floe.roll(5) < 0.25 ? ChunkPlan.ICE_CLEAR : ChunkPlan.ICE;
        final int keel = above == 0 ? 1 + (int) (2.0 * age) : (int) Math.round(above * (FLOE_KEEL + 2.0 * age));
        set(probe, above, keel, frost);
    }

    /**
     * How far a column stands above its cell's point on a plane leaning up to {@code steepest} blocks per block. The
     * way down follows a broad field, so neighbouring cells lean nearly alike, turned a little by the cell's roll
     * {@code k}.
     */
    private double lean(final Cells cells, final int k, final double steepest) {
        final double turn = Noise.simplex(seed + SALT + 28, cells.pointX / LEAN_SCALE, cells.pointZ / LEAN_SCALE);
        final double angle = 2.0 * Math.PI * turn + LEAN_JITTER * (cells.roll(k) - 0.5);
        final double slope = steepest * (0.3 + 0.7 * cells.roll(k + 1));

        return slope * (cells.dx * Math.cos(angle) + cells.dz * Math.sin(angle));
    }

    /** A block of slush or broken ice here and there in the open water among loose floes. */
    private void brash(final Probe probe, final int x, final int z, final double share) {
        if (share <= 0.0) return;

        if (Noise.hash01(seed + SALT + 16, x, z) < 0.07 * share) {
            set(probe, 0, 1, ChunkPlan.ICE);
        }
    }

    /**
     * A berg in the column's cell, if it has one: tabular, a dome stepped into terraces with a spire, or a wedge
     * tilted as it rolled. Each keeps inside its cell, so no other cell's berg reaches the column.
     */
    private void berg(final Probe probe, final int x, final int z, final double cold) {
        final int cellX = Noise.floor(x / BERG_CELL);
        final int cellZ = Noise.floor(z / BERG_CELL);
        final int hash = Noise.hash(seed + SALT + 17, cellX, cellZ);
        final double share = BERG_SHARE * Noise.smoothstep(BERG_COLD, BERG_COLD + 1.0, cold);
        if ((hash >>> 8) * (1.0 / (1 << 24)) >= share) return;

        // 1. Where it lies in its cell, how big it is and which way it faces.
        final double centreX = (cellX + 0.3 + 0.4 * Noise.hash01(hash + 1, cellX, cellZ)) * BERG_CELL;
        final double centreZ = (cellZ + 0.3 + 0.4 * Noise.hash01(hash + 2, cellX, cellZ)) * BERG_CELL;
        final double radius = 6.0 + 12.0 * Noise.hash01(hash + 3, cellX, cellZ);
        final double dx = x - centreX;
        final double dz = z - centreZ;
        if (dx * dx + dz * dz > radius * radius * 1.6) return;

        final double angle = Noise.hash01(hash + 4, cellX, cellZ) * Math.PI;
        final double cos = Math.cos(angle);
        final double sin = Math.sin(angle);
        final double u = (dx * cos + dz * sin) / radius;
        final double v = (dz * cos - dx * sin) / radius;
        final double rough = 0.14 * Noise.simplex(seed + SALT + 18, x / 6.0, z / 6.0);
        final double kind = Noise.hash01(hash + 5, cellX, cellZ);
        final double size = Noise.hash01(hash + 6, cellX, cellZ);

        // 2. Its height over the column.
        double height;
        if (kind < 0.35) {
            final double width = 0.5 + 0.4 * Noise.hash01(hash + 7, cellX, cellZ);
            if (Math.max(Math.abs(u), Math.abs(v) / width) + rough >= 1.0) return;

            height = 5.0 + 6.0 * size + 3.0 * u * (Noise.hash01(hash + 8, cellX, cellZ) - 0.5);
        } else if (kind < 0.75) {
            final double d = Math.sqrt(u * u + v * v / 0.5) + rough;
            if (d >= 1.0) return;

            final double top = 7.0 + 10.0 * size;
            final double spireU = u - 0.35;
            final double spire = Math.max(0.0, 1.0 - Math.sqrt(spireU * spireU + v * v) / 0.35);
            height = Math.floor(top * (1.0 - d * d) / 3.0) * 3.0 + 1.0 + 0.4 * top * spire;
        } else {
            if (Math.max(Math.abs(u), Math.abs(v) / 0.6) + rough >= 1.0) return;

            height = (8.0 + 7.0 * size) * (0.25 + 0.375 * (u + 1.0));
        }

        if (height >= probe.above + 1.0) {
            glacial(probe, height, BERG_KEEL);
        }
    }

    /** Glacial ice standing {@code height} above the sea, with a keel {@code keel} times as deep. */
    private static void glacial(final Probe probe, final double height, final double keel) {
        final int above = Math.max(1, (int) height);
        set(probe, above, (int) Math.round(above * keel), ChunkPlan.ICE_GLACIAL);
    }

    private static void set(final Probe probe, final int above, final int keel, final byte frost) {
        probe.frozen = true;
        probe.above = above;
        probe.keel = Math.max(1, keel);
        probe.lift = 0;
        probe.frost = frost;
    }
}
