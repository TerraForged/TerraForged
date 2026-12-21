package com.terraforged.mod.platform.fabric.client;

import com.terraforged.mod.compat.voxy.FarTerrain;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.network.chat.Component;

/** The mod's page of options, opened from the list of mods: how far out Voxy is shown the ground. */
public class TFConfigScreen extends OptionsSubScreen {
    /** Blocks that one step of the far terrain slider stands for. */
    private static final int FAR_STEP = 512;
    private static final String KEY = "terraforged.configuration.";

    public TFConfigScreen(Screen parent) {
        super(parent, Minecraft.getInstance().options, Component.translatable(KEY + "title"));
    }

    @Override
    protected void addOptions() {
        // A number typed into the file that is no whole step shows as the step nearest it, and is kept until moved.
        int steps = FarTerrain.MAX_DISTANCE / FAR_STEP;
        int step = Math.max(0, Math.min(steps, Math.round(TFClientConfig.distance / (float) FAR_STEP)));
        var distance = new OptionInstance<>(KEY + "farTerrainDistance",
                OptionInstance.cachedConstantTooltip(Component.translatable(KEY + "farTerrainDistance.tooltip")),
                (caption, value) -> value == 0
                        ? Component.translatable(KEY + "farTerrainDistance.off")
                        : Component.translatable(KEY + "farTerrainDistance.blocks", value * FAR_STEP),
                new OptionInstance.IntRange(0, steps), step, value -> TFClientConfig.distance = value * FAR_STEP);

        list.addBig(distance);
    }

    @Override
    public void removed() {
        super.removed();
        TFClientConfig.save();
    }
}
