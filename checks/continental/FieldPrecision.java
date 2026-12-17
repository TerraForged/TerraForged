import com.terraforged.mod.worldgen.noise.continent.continental.ContinentalField;
import com.terraforged.noise.Module;
import com.terraforged.noise.Source;
import java.util.Locale;

/**
 * Compares the double-precision elevation field with the single-precision library modules it replaced, and
 * measures how finely each resolves terrain far from the origin.
 */
public class FieldPrecision {
    private static final Module continents = Source.builder().seed(1376312589).frequency(0.38).octaves(2).simplex();
    private static final Module regions = Source.builder().seed(19349663).frequency(1.3).octaves(2).simplex();
    private static final Module coast = Source.builder().seed(83492791).frequency(5.2).octaves(2).simplex();
    private static final Module warpX = Source.builder().seed(73428767).frequency(0.65).octaves(2).simplex();
    private static final Module warpZ = Source.builder().seed(912931).frequency(0.65).octaves(2).simplex();
    private static final Module relief = Source.builder().seed(472882049).frequency(3.7).octaves(3).simplex();

    static float reference(int seed, double x, double z) {
        float nx = (float) (x / 8192), nz = (float) (z / 8192);
        float px = nx + (warpX.getValue(seed, nx, nz) - 0.5f) * 0.8f;
        float pz = nz + (warpZ.getValue(seed, nx, nz) - 0.5f) * 0.8f;
        float land = continents.getValue(seed, px, pz) * 0.62f + regions.getValue(seed, px, pz) * 0.30f + coast.getValue(seed, px, pz) * 0.08f - 0.485f;
        if (land <= 0) return 63 - Math.min(48, -land * 240);
        float inland = Math.max(0, Math.min(1, land * 5));
        return 63 + land * 180 + inland * inland * relief.getValue(seed, nx, nz) * 125;
    }

    public static void main(String[] args) {
        ContinentalField field = new ContinentalField();
        double frequency = 0.46411484;
        for (int seed : new int[]{846731092, -17359241, 0}) {
            double worst = 0;
            int samples = 0;
            for (int z = -60; z <= 60; z++) for (int x = -60; x <= 60; x++) {
                double nx = x * 397.3, nz = z * 401.9;
                worst = Math.max(worst, Math.abs(field.elevation(seed, nx, nz) - reference(seed, nx, nz)));
                samples++;
            }
            System.out.printf(Locale.ROOT, "seed=%d nearOriginSamples=%d largestDifferenceBlocks=%.4f%n", seed, samples, worst);
            if (worst > 0.25) throw new AssertionError("Double-precision field differs from the reference near the origin");
        }
        // Walk one block at a time along a line. A field that resolves individual blocks changes a little at
        // every step; one that has collapsed onto the float grid repeats values and then jumps.
        for (long origin : new long[]{0, 1_000_000, 10_000_000, 29_000_000}) {
            int repeated = 0, repeatedReference = 0;
            double largest = 0, largestReference = 0;
            float previous = 0, previousReference = 0;
            for (int step = 0; step < 4000; step++) {
                double x = (origin + step) * frequency, z = (origin * 0.37 + 1234) * frequency;
                float value = field.elevation(846731092, x, z), ref = reference(846731092, x, z);
                if (step > 0) {
                    if (value == previous) repeated++;
                    if (ref == previousReference) repeatedReference++;
                    largest = Math.max(largest, Math.abs(value - previous));
                    largestReference = Math.max(largestReference, Math.abs(ref - previousReference));
                }
                previous = value;
                previousReference = ref;
            }
            System.out.printf(Locale.ROOT, "worldX=%d doubleField: repeatedSteps=%d largestStep=%.4f | floatReference: repeatedSteps=%d largestStep=%.4f%n", origin, repeated, largest, repeatedReference, largestReference);
            if (largest > 1.5) throw new AssertionError("Elevation jumps between neighbouring blocks far from the origin");
        }
    }
}
