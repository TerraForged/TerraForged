import com.terraforged.mod.data.ModTerrains;
import com.terraforged.mod.worldgen.noise.*;
import com.terraforged.mod.worldgen.terrain.TerrainLevels;
import java.util.*;

public class CoarseMetrics {
    public static void main(String[] args) throws Exception {
        TerrainLevels levels = new TerrainLevels();
        var field = TerrainLevels.class.getDeclaredField("noiseLevels");
        field.setAccessible(true);
        field.set(levels, new NoiseLevels(true, 1, 62, 22, 480, 128));
        NoiseGenerator generator = new NoiseGenerator(levels, ModTerrains.Factory.getDefault(null), ContinentMode.valueOf(System.getProperty("continental.mode", "WATERSHED_V2")));
        int size = 256;
        int span = 100000;
        for (int seed : new int[]{846731092, -17359241, 0}) {
            boolean[] land = new boolean[size * size];
            int count = 0, dry = 0, water = 0;
            NoiseSample sample = new NoiseSample();
            for (int z = 0; z < size; z++) for (int x = 0; x < size; x++) {
                int px = (int) Math.round(-span / 2.0 + (x + .5) * span / size);
                int pz = (int) Math.round(-span / 2.0 + (z + .5) * span / size);
                generator.sample(seed, px, pz, sample);
                float height = sample.heightNoise * levels.maxY;
                boolean inland = (sample.terrainType.isLake() || sample.terrainType.isRiver()) && sample.baseNoise * levels.baseHeight > 0;
                land[z * size + x] = height >= levels.seaLevel || inland;
                if (land[z * size + x]) count++;
                if (height >= levels.seaLevel && !sample.terrainType.isLake() && !sample.terrainType.isRiver()) dry++;
                if (inland) water++;
            }
            System.out.println("{\"seed\":" + seed + ",\"span_blocks\":" + span + ",\"raster_size\":" + size + ",\"land_cells\":" + count + ",\"land_fraction\":" + count / (double) land.length + ",\"dry_fraction\":" + dry / (double) land.length + ",\"inland_water_cells\":" + water + ",\"components4\":" + components(land,size,false) + ",\"components8\":" + components(land,size,true) + "}");
        }
    }

    private static List<Integer> components(boolean[] land, int size, boolean diagonals) {
        boolean[] seen = new boolean[land.length];
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        List<Integer> areas = new ArrayList<>();
        for (int i = 0; i < land.length; i++) {
            if (!land[i] || seen[i]) continue;
            seen[i] = true;
            queue.add(i);
            int count = 0;
            while (!queue.isEmpty()) {
                int cell = queue.remove();
                count++;
                for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++) {
                    if (!diagonals && Math.abs(dx) + Math.abs(dz) != 1) continue;
                    int x = cell % size + dx, z = cell / size + dz;
                    if (x < 0 || z < 0 || x >= size || z >= size) continue;
                    int next = z * size + x;
                    if (land[next] && !seen[next]) { seen[next] = true; queue.add(next); }
                }
            }
            areas.add(count);
        }
        areas.sort(Collections.reverseOrder());
        return areas;
    }
}
