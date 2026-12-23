import com.terraforged.strathfall.tiles.Erosion;
import com.terraforged.strathfall.tiles.Tiles;

/** Lists the island volcanoes and trenches of the tiles round the origin: {@code IslandFind <seed> <tilesEachWay>}. */
public final class IslandFind {
    public static void main(final String[] args) {
        final Tiles tiles = new Tiles(Integer.parseInt(args[0]), TileRender.settings());
        final int reach = Integer.parseInt(args[1]);
        final double size = tiles.size * tiles.erosion.cell(0);
        for (final var site : tiles.erosion.islands(-reach * size, -reach * size, (reach + 1) * size, (reach + 1) * size)) {
            System.out.printf("%.0f, %.0f radius %.0f rise %.0f active %b%n", site.x(), site.z(), site.radius(), site.rise(), site.active());
        }
        final double arc = Erosion.ARC_CELL;
        for (int cz = (int) Math.floor(-reach * size / arc) - 1; cz <= (int) Math.floor((reach + 1) * size / arc) + 1; cz++) {
            for (int cx = (int) Math.floor(-reach * size / arc) - 1; cx <= (int) Math.floor((reach + 1) * size / arc) + 1; cx++) {
                for (final double[] hold : tiles.erosion.holds(cx, cz)) {
                    System.out.printf("hold %.0f, %.0f radius %.0f height %.0f%n", hold[0], hold[1], hold[2], hold[3]);
                }
            }
        }
        for (final var trench : tiles.erosion.trenches(-reach * size, -reach * size, (reach + 1) * size, (reach + 1) * size)) {
            System.out.printf("trench %.0f, %.0f to %.0f, %.0f%n", trench.x(0), trench.z(0), trench.x(trench.size() - 1), trench.z(trench.size() - 1));
        }
    }
}
