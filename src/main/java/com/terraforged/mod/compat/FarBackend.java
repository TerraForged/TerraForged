package com.terraforged.mod.compat;

import com.terraforged.mod.compat.dh.DhBridge;
import com.terraforged.mod.compat.voxy.VoxyBridge;

import java.util.function.Supplier;

/**
 * Which mod is handed TerraForged's far ground, the player's to choose. Where the one chosen is not installed, the
 * other is used. Voxy draws only for the player who has it, while Distant Horizons makes its far ground on the
 * server, so a server of its own always hands its ground to Distant Horizons.
 */
public enum FarBackend {
    /** Voxy where it is installed, else Distant Horizons. */
    AUTO("auto"),
    VOXY("voxy"),
    DISTANT_HORIZONS("distantHorizons");

    public static volatile Supplier<FarBackend> chosen = () -> AUTO;

    public final String key;

    FarBackend(String key) {
        this.key = key;
    }

    public String translationKey() {
        return "terraforged.configuration.farTerrainBackend." + key;
    }

    /** The mod that is handed far ground now, or null for neither. */
    public static FarBackend active() {
        boolean voxy = VoxyBridge.present();
        boolean dh = DhBridge.present();
        boolean wantsDh = chosen.get() == DISTANT_HORIZONS;
        if (wantsDh ? dh : voxy) return wantsDh ? DISTANT_HORIZONS : VOXY;
        if (wantsDh ? voxy : dh) return wantsDh ? VOXY : DISTANT_HORIZONS;
        return null;
    }
}
