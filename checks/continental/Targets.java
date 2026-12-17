import com.terraforged.mod.worldgen.noise.*;
import com.terraforged.mod.worldgen.noise.continent.continental.*;
import java.util.*;

public class Targets {
    public static void main(String[] args) throws Exception {
        var generator = SamplerCheck.create();
        var levels = generator.getTerrainLevels();
        var planner = new DrainagePlanner(new ContinentalField());
        var tile = planner.get(846731092,-5,-32);
        int index = tile.index(-5,-32);
        int[][] coordinates = {{(int)Math.round(tile.riverX(index)/levels.noiseLevels.frequency),(int)Math.round(tile.riverZ(index)/levels.noiseLevels.frequency)}, {-6826,-2689}, {-2494,-20771}, {2392,28878}, {2406,28866}};
        for (int[] point : coordinates) {
            NoiseSample sample = new NoiseSample();
            generator.sample(846731092,point[0],point[1],sample);
            System.out.printf(Locale.ROOT,"world=%d,%d terrain=%s ground=%.4f water=%.4f%n",point[0],point[1],sample.terrainType.getName(),sample.heightNoise*levels.maxY,levels.seaLevel+sample.baseNoise*levels.baseHeight);
        }
    }
}
