package com.terraforged.mod.client;

import com.terraforged.mod.compat.voxy.FarTerrain;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.Level;

/** Gives the maker of distant ground its turn at the end of each client tick, called by each loader's tick event. */
public final class FarTerrainTicker {
    private FarTerrainTicker() {}

    public static void tick(Minecraft minecraft) {
        if (!FarTerrain.due()) return;

        var level = minecraft.level;
        var server = minecraft.getSingleplayerServer();
        var player = minecraft.player;
        if (level == null || server == null || player == null || level.dimension() != Level.OVERWORLD) {
            FarTerrain.stop();
            return;
        }

        FarTerrain.drive(level, server.overworld(), player.getBlockX(), player.getBlockZ(), minecraft.options.getEffectiveRenderDistance());
    }
}
