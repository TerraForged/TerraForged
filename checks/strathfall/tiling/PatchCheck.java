import com.terraforged.strathfall.tiles.Tiles;
import com.terraforged.strathfall.world.Settings;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Checks that patches of the finest level come out the same whatever order they, and the tiles and seams under
 * them, are made in: {@code PatchCheck <seed>}. The patches are the 4 by 4 round the corner where four tiles meet.
 */
public final class PatchCheck {
    public static void main(final String[] args) {
        final int seed = Integer.parseInt(args[0]);
        final Settings settings = TileRender.settings();
        final Map<Long, Long> first = run(seed, settings, 0);
        boolean same = true;
        for (int order = 1; order <= 2; order++) {
            final Map<Long, Long> again = run(seed, settings, order);
            int differ = 0;
            for (final Map.Entry<Long, Long> entry : first.entrySet()) {
                if (!entry.getValue().equals(again.get(entry.getKey()))) {
                    differ++;
                }
            }
            System.out.printf("order %d against order 0: %d of %d patches differ%n", order, differ, first.size());
            same &= differ == 0;
        }
        System.out.println(same ? "identical" : "DIFFERENT");
    }

    static Map<Long, Long> run(final int seed, final Settings settings, final int order) {
        final Tiles tiles = new Tiles(seed, settings);
        TileRender.configure(tiles);
        try {
            TileRender.calibrate(tiles, seed);
        } catch (final Exception e) {
            throw new RuntimeException(e);
        }
        tiles.seamLevel = 1;
        final Tiles.World world = world(tiles);
        final int each = tiles.size / tiles.patch;

        final List<int[]> wanted = new ArrayList<>();
        for (int z = each - 2; z < each + 2; z++) {
            for (int x = each - 2; x < each + 2; x++) {
                wanted.add(new int[] {x, z});
            }
        }
        if (order == 1) {
            Collections.reverse(wanted);
        } else if (order == 2) {
            Collections.shuffle(wanted, new Random(7));
        }

        final Map<Long, Long> hashes = new HashMap<>();
        for (final int[] at : wanted) {
            final Tiles.Piece patch = tiles.patch(world, at[0], at[1]);
            hashes.put(((long) at[0] << 32) | at[1], TileCheck.hash(patch.grid.h) ^ TileCheck.hash(patch.discharge));
        }

        return hashes;
    }

    static Tiles.World world(final Tiles tiles) {
        final Map<String, Object> made = new HashMap<>();
        final Tiles.World[] self = new Tiles.World[1];
        final Tiles.Source source = (tx, tz) -> {
            Object tile = made.get("j" + tx + "," + tz);
            if (tile == null) {
                tile = tiles.joinable(self[0].coarse(tx, tz));
                made.put("j" + tx + "," + tz, tile);
            }
            return (Tiles.Tile) tile;
        };
        self[0] = new Tiles.World() {
            public Tiles.Coarse coarse(final int tx, final int tz) {
                Object tile = made.get("t" + tx + "," + tz);
                if (tile == null) {
                    tile = tiles.coarse(tx, tz);
                    made.put("t" + tx + "," + tz, tile);
                }
                return (Tiles.Coarse) tile;
            }

            public Tiles.Piece west(final int tx, final int tz) {
                Object piece = made.get("w" + tx + "," + tz);
                if (piece == null) {
                    piece = tiles.west(source, tx, tz);
                    made.put("w" + tx + "," + tz, piece);
                }
                return (Tiles.Piece) piece;
            }

            public Tiles.Piece north(final int tx, final int tz) {
                Object piece = made.get("n" + tx + "," + tz);
                if (piece == null) {
                    piece = tiles.north(source, tx, tz);
                    made.put("n" + tx + "," + tz, piece);
                }
                return (Tiles.Piece) piece;
            }

            public Tiles.Piece corner(final int bx, final int bz) {
                Object piece = made.get("c" + bx + "," + bz);
                if (piece == null) {
                    piece = tiles.corner(source, bx, bz, west(bx, bz - 1), west(bx, bz), north(bx - 1, bz), north(bx, bz));
                    made.put("c" + bx + "," + bz, piece);
                }
                return (Tiles.Piece) piece;
            }
        };

        return self[0];
    }
}
