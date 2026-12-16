import com.terraforged.noise.Module;
import com.terraforged.noise.modifier.Cache;
public class NoiseCheck {
    public static void main(String[] args) {
        Module source = (seed, x, y) -> seed;
        var cached = new Cache(source);
        float first = cached.getValue(1, 12.5f, 39.5f);
        float second = cached.getValue(2, 12.5f, 39.5f);
        if (first == second) throw new AssertionError("fixture seed variation");
        if (second != source.getValue(2, 12.5f, 39.5f)) throw new AssertionError("seed isolation");
        System.out.println("Noise cache seed isolation passed");
    }
}
