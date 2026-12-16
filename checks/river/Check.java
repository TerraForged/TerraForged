import com.terraforged.mod.worldgen.noise.NoiseLevels;
import com.terraforged.mod.worldgen.noise.NoiseSample;
import com.terraforged.mod.worldgen.noise.continent.config.ContinentConfig;
import com.terraforged.mod.worldgen.noise.continent.river.CarverSample;
import com.terraforged.mod.worldgen.noise.continent.river.NodeSample;
import com.terraforged.mod.worldgen.noise.continent.river.RiverCarver;

public class Check {
    public static void main(String[] args) {
        var carver = new RiverCarver(new NoiseLevels(false, 1, 62, 22, 480, 128), new ContinentConfig());
        int cases = 0;
        for (int mask = 0; mask < 4; mask++) {
            for (float distance : new float[]{0, 0.15F}) {
                for (float stale : new float[]{0, 0.125F, 0.5F, 1}) {
                    var fresh = new NoiseSample();
                    fresh.continentNoise = 1;
                    fresh.baseNoise = 0.5F;
                    fresh.heightNoise = 0.75F;
                    var reused = new NoiseSample(fresh);
                    reused.riverNoise = stale;
                    var nodes = new CarverSample();
                    prepare(nodes.river, (mask & 1) != 0, distance);
                    prepare(nodes.lake, (mask & 2) != 0, distance);
                    carver.carve(123, 12, -34, fresh, nodes);
                    carver.carve(123, 12, -34, reused, nodes);
                    if (Float.floatToRawIntBits(fresh.riverNoise) != Float.floatToRawIntBits(reused.riverNoise)
                            || Float.floatToRawIntBits(fresh.heightNoise) != Float.floatToRawIntBits(reused.heightNoise)
                            || Float.floatToRawIntBits(fresh.baseNoise) != Float.floatToRawIntBits(reused.baseNoise)
                            || fresh.terrainType != reused.terrainType) {
                        throw new AssertionError("Reused sample differs: mask=" + mask + " distance=" + distance + " stale=" + stale);
                    }
                    if (mask != 0 && fresh.riverNoise == 1) throw new AssertionError("Fixture did not carve river mask");
                    cases++;
                }
            }
        }
        System.out.println("River carving reused and fresh samples match across " + cases + " cases");
    }

    private static void prepare(NodeSample sample, boolean valid, float distance) {
        if (!valid) {
            sample.invalidate();
            return;
        }
        sample.distance = distance;
        sample.position = 0.5F;
        sample.level = 0.5F;
    }
}
