package com.terraforged.mod.compat.dh;

import com.terraforged.mod.TerraForged;

/**
 * Whether Distant Horizons is installed, and the hook that hands it TerraForged's far ground. Nothing of its API is
 * touched here, so that this class loads without it.
 */
public final class DhBridge {
    private static final boolean PRESENT;

    static {
        boolean found;
        try {
            Class.forName("com.seibel.distanthorizons.api.DhApi", false, DhBridge.class.getClassLoader());
            found = true;
        } catch (ClassNotFoundException | LinkageError absent) {
            found = false;
        }
        PRESENT = found;
    }

    private DhBridge() {}

    public static boolean present() {
        return PRESENT;
    }

    /** Listens for the levels Distant Horizons loads, where it is installed. */
    public static void init() {
        if (!PRESENT) return;

        try {
            DhHooks.register();
            TerraForged.LOG.info("Distant Horizons found: distant ground can be made for it from the simulation");
        } catch (Throwable changed) {
            TerraForged.LOG.warn("Distant Horizons is installed but not as expected, so no distant ground is made for it: {}", changed.toString());
        }
    }
}
