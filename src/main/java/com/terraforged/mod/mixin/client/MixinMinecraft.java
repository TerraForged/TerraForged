package com.terraforged.mod.mixin.client;

import com.terraforged.mod.compat.voxy.FarTerrain;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Gives the maker of distant ground its turn each tick, on either loader. */
@Mixin(Minecraft.class)
public class MixinMinecraft {
    @Inject(method = "tick", at = @At("TAIL"))
    private void terraforged$farTerrain(CallbackInfo ci) {
        if (!FarTerrain.due()) return;

        var minecraft = (Minecraft) (Object) this;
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
