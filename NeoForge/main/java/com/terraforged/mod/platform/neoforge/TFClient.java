/*
 * MIT License
 *
 * Copyright (c) 2021 TerraForged
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

package com.terraforged.mod.platform.neoforge;

import com.terraforged.mod.lifecycle.ClientSetup;
import com.terraforged.mod.lifecycle.Stage;
import com.terraforged.mod.compat.FarBackend;
import com.terraforged.mod.compat.voxy.FarTerrain;
import net.neoforged.fml.ModLoadingContext;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.ModConfigSpec;

public class TFClient extends Stage {
    public static final TFClient STAGE = new TFClient();

    static final String FAR_TERRAIN_KEY = "farTerrainDistance";
    static final String FAR_BACKEND_KEY = "farTerrainBackend";
    private static final ModConfigSpec SPEC;
    private static final ModConfigSpec.EnumValue<FarBackend> FAR_BACKEND;
    private static final ModConfigSpec.IntValue FAR_TERRAIN;
    private static volatile boolean loaded;

    static {
        var builder = new ModConfigSpec.Builder();
        FAR_BACKEND = builder
                .comment("Which mod is handed the ground seen from far off: AUTO for Voxy where it is installed, else Distant Horizons. A change to or from Distant Horizons takes effect when a world is next opened.")
                .translation("terraforged.configuration.farTerrainBackend")
                .defineEnum(FAR_BACKEND_KEY, FarBackend.AUTO);
        FAR_TERRAIN = builder
                .comment("How many blocks out from the player Voxy is handed ground from far off. 0 turns it off. Distant Horizons uses its own distance.")
                .translation("terraforged.configuration.farTerrainDistance")
                .defineInRange(FAR_TERRAIN_KEY, FarTerrain.DEFAULT_DISTANCE, 0, FarTerrain.MAX_DISTANCE);
        SPEC = builder.build();
    }

    @Override
    protected void doInit() {
        TFMain.EVENT_BUS.addListener(this::onClientInit);

        // The player's own options, kept apart from any world and shown on the mod's entry in the list of mods.
        var container = ModLoadingContext.get().getActiveContainer();
        container.registerConfig(ModConfig.Type.CLIENT, SPEC);
        container.registerExtensionPoint(IConfigScreenFactory.class,
                (mod, parent) -> new ConfigurationScreen(mod, parent, TFConfigScreen::new));
        TFMain.EVENT_BUS.addListener((ModConfigEvent.Loading event) -> loaded = event.getConfig().getSpec() == SPEC || loaded);
        TFMain.EVENT_BUS.addListener((ModConfigEvent.Unloading event) -> loaded = event.getConfig().getSpec() != SPEC && loaded);
        FarTerrain.distance = () -> loaded ? FAR_TERRAIN.getAsInt() : FarTerrain.DEFAULT_DISTANCE;
        FarBackend.chosen = () -> loaded ? FAR_BACKEND.get() : FarBackend.AUTO;
    }

    void onClientInit(FMLClientSetupEvent event) {
        event.enqueueWork(ClientSetup.STAGE::run);
    }
}
