import com.terraforged.mod.worldgen.noise.continent.continental.DrainageTile;

/** Channel centreline used to choose check positions. Assertions always go through the production sampler. */
final class Curves {
    static double[] point(DrainageTile tile, int i, int p, double t) {
        double ax = tile.riverX(i), az = tile.riverZ(i), bx = tile.riverX(p), bz = tile.riverZ(p);
        double tx0 = tile.tangentX(i), tz0 = tile.tangentZ(i), tx1 = tile.tangentX(p), tz1 = tile.tangentZ(p);
        if (tx0 * (bx - ax) + tz0 * (bz - az) < 0) { tx0 = 0; tz0 = 0; }
        if (!tile.mainTributary(i) || tx1 * (bx - ax) + tz1 * (bz - az) < 0) { tx1 = 0; tz1 = 0; }
        double t2 = t * t, t3 = t2 * t;
        return new double[]{(2*t3-3*t2+1)*ax+(t3-2*t2+t)*tx0+(-2*t3+3*t2)*bx+(t3-t2)*tx1, (2*t3-3*t2+1)*az+(t3-2*t2+t)*tz0+(-2*t3+3*t2)*bz+(t3-t2)*tz1};
    }
}
