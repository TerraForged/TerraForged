import com.terraforged.strathfall.tiles.Tiles;

/** Lists where volcanoes may stand in the tiles round the origin: {@code VolcanoFind <seed> <tilesEachWay>}. */
public final class VolcanoFind {
    public static void main(final String[] args) {
        final Tiles tiles = new Tiles(Integer.parseInt(args[0]), TileRender.settings());
        final int reach = Integer.parseInt(args[1]);
        final double size = tiles.size * tiles.erosion.cell(0);
        for (final var site : tiles.erosion.sites(-reach * size, -reach * size, (reach + 1) * size, (reach + 1) * size)) {
            System.out.printf("%.0f, %.0f radius %.0f rise %.0f active %b%n", site.x(), site.z(), site.radius(), site.rise(), site.active());
        }
    }
}
