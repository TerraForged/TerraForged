package com.terraforged.mod.platform.fabric.client;

import com.terraforged.mod.TerraForged;
import com.terraforged.mod.compat.FarBackend;
import com.terraforged.mod.compat.voxy.FarTerrain;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** The player's own options on Fabric, kept apart from any world in a file of the game's config folder. */
public final class TFClientConfig {
    private static final String DISTANCE = "farTerrainDistance";
    private static final String BACKEND = "farTerrainBackend";

    static volatile int distance = FarTerrain.DEFAULT_DISTANCE;
    static volatile FarBackend backend = FarBackend.AUTO;

    private TFClientConfig() {}

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("terraforged-client.properties");
    }

    static void load() {
        FarTerrain.distance = () -> distance;
        FarBackend.chosen = () -> backend;

        var file = file();
        if (!Files.exists(file)) {
            save();
            return;
        }

        var properties = new Properties();
        try (Reader reader = Files.newBufferedReader(file)) {
            properties.load(reader);
            distance = Math.max(0, Math.min(FarTerrain.MAX_DISTANCE,
                    Integer.parseInt(properties.getProperty(DISTANCE, String.valueOf(FarTerrain.DEFAULT_DISTANCE)).trim())));
            backend = FarBackend.valueOf(properties.getProperty(BACKEND, FarBackend.AUTO.name()).trim());
        } catch (IOException | IllegalArgumentException failed) {
            TerraForged.LOG.warn("Could not read {}, so its defaults are used: {}", file, failed.toString());
        }
    }

    static void save() {
        var properties = new Properties();
        properties.setProperty(DISTANCE, String.valueOf(distance));
        properties.setProperty(BACKEND, backend.name());
        try (Writer writer = Files.newBufferedWriter(file())) {
            properties.store(writer, "TerraForged client options. " + BACKEND + ": AUTO, VOXY or DISTANT_HORIZONS. "
                    + DISTANCE + ": blocks out from the player that Voxy is handed ground, 0 to " + FarTerrain.MAX_DISTANCE + ".");
        } catch (IOException failed) {
            TerraForged.LOG.warn("Could not write {}: {}", file(), failed.toString());
        }
    }
}
