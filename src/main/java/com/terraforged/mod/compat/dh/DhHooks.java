package com.terraforged.mod.compat.dh;

import com.seibel.distanthorizons.api.DhApi;
import com.seibel.distanthorizons.api.enums.worldGeneration.EDhApiLevelType;
import com.seibel.distanthorizons.api.interfaces.world.IDhApiLevelWrapper;
import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiLevelLoadEvent;
import com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.DhApiEventParam;
import com.terraforged.mod.TerraForged;
import com.terraforged.mod.compat.voxy.FarGround;
import com.terraforged.mod.compat.voxy.VoxyBridge;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

/**
 * Binds a generator of TerraForged's far ground to each overworld that Distant Horizons loads on the server, but
 * for a player's own world where Voxy is installed as well.
 */
final class DhHooks {
    private DhHooks() {}

    static void register() {
        DhApi.events.bind(DhApiLevelLoadEvent.class, new DhApiLevelLoadEvent() {
            @Override
            public void onLevelLoad(DhApiEventParam<EventParam> event) {
                load(event.value.levelWrapper);
            }
        });
    }

    private static void load(IDhApiLevelWrapper wrapper) {
        if (wrapper.getLevelType() != EDhApiLevelType.SERVER_LEVEL) return;
        if (!(wrapper.getWrappedMcObject() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD) return;
        // Where Voxy is installed too, it is the one handed far ground. A server of its own has no Voxy to hand it to.
        if (!level.getServer().isDedicatedServer() && VoxyBridge.present()) return;

        var ground = FarGround.of(level);
        if (ground == null) return;

        var result = DhApi.worldGenOverrides.registerWorldGeneratorOverride(wrapper, new DhGenerator(ground, level, wrapper));
        if (result.success) {
            TerraForged.LOG.info("Distant ground: Distant Horizons is handed the simulation's ground for {}", level.dimension().identifier());
        } else {
            TerraForged.LOG.warn("Distant ground: Distant Horizons would not take the simulation's ground: {}", result.message);
        }
    }
}
