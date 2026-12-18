import com.terraforged.mod.worldgen.noise.strathfall.StrathfallOptions;
import com.terraforged.strathfall.preview.WorldPreview;
import com.terraforged.strathfall.world.Settings;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;

/**
 * Draws the settings screen's map of a world to files, and says how long the preview took:
 * {@code PreviewRender <out.png> <seed> <pixels> [key=value ...] [cell=N]}. Every layer is written to a file of its
 * own. Options are given by their keys in a preset, as land_fraction=0.5; cell sets the blocks to a cell of the map
 * that is drawn, to set a preview beside the map a world is generated from (cell=16).
 */
public final class PreviewRender {
    public static void main(final String[] args) throws Exception {
        final File out = new File(args[0]);
        final int seed = Integer.parseInt(args[1]);
        final int pixels = Integer.parseInt(args[2]);
        // An endless world starts from its own usual settings, as the settings screen does.
        final StrathfallOptions options = StrathfallOptions.defaults(java.util.Arrays.asList(args).contains("endless=1"));
        int cell = WorldPreview.CELL;

        for (int i = 3; i < args.length; i++) {
            final String[] pair = args[i].split("=");
            if (pair[0].equals("cell")) {
                cell = Integer.parseInt(pair[1]);
                continue;
            }
            for (final StrathfallOptions.Option option : StrathfallOptions.OPTIONS) {
                if (option.key().equals(pair[0])) options.set(option, Double.parseDouble(pair[1]));
            }
        }

        final Settings settings = options.settings(BlockRender.levels());
        final boolean endless = options.endless();
        final int tiles = endless ? 3 : 1;
        WorldPreview preview = null;
        if (endless) {
            // An endless world: three tiles a side round the origin, each worked out as the drawing asks for it.
            long start = System.nanoTime();
            preview = com.terraforged.strathfall.preview.TilePreview.build(seed, settings);
            System.out.printf("endless preview set up in %d ms%n", (System.nanoTime() - start) / 1_000_000);
            final int[] scratch = new int[64 * 64];
            do {
                start = System.nanoTime();
                preview.render(WorldPreview.Layer.WORLD, -settings.worldSize * 1.5, -settings.worldSize * 1.5, settings.worldSize * 3 / 64.0, 64, 64, scratch);
            } while (preview.extend() && System.out.printf("tile in %d ms%n", (System.nanoTime() - start) / 1_000_000) != null);
        } else {
            for (int run = 0; run < 3; run++) {
                final WorldPreview.Finite finite = (WorldPreview.Finite) WorldPreview.build(seed, settings, cell);
                System.out.printf("preview of %d cells a side in %d ms%n", finite.map.size, finite.millis);
                preview = finite;
            }
        }

        final int[] image = new int[pixels * pixels];
        final double step = (double) settings.worldSize * tiles / pixels;
        for (final WorldPreview.Layer layer : WorldPreview.Layer.values()) {
            final long start = System.nanoTime();
            preview.render(layer, -settings.worldSize * 0.5 * tiles, -settings.worldSize * 0.5 * tiles, step, pixels, pixels, image);
            final long drawn = (System.nanoTime() - start) / 1_000_000;

            final BufferedImage result = new BufferedImage(pixels, pixels, BufferedImage.TYPE_INT_RGB);
            result.setRGB(0, 0, pixels, pixels, image, 0, pixels);
            final File file = new File(out.getPath().replace(".png", "-" + layer.name().toLowerCase() + ".png"));
            file.getAbsoluteFile().getParentFile().mkdirs();
            ImageIO.write(result, "png", file);
            System.out.printf("%s drawn in %d ms: %s%n", layer, drawn, file);
        }
    }
}
