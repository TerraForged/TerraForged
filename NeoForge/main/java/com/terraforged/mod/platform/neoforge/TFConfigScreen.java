package com.terraforged.mod.platform.neoforge;

import com.terraforged.mod.compat.FarBackend;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * The mod's page of options as the list of mods shows it. It is the game's own page, but for the far terrain
 * distance, which is set with a slider in steps of blocks and not typed in as a number, and the far terrain mod,
 * whose choices are shown by name.
 */
public class TFConfigScreen extends ConfigurationScreen.ConfigurationSectionScreen {
    /** Blocks that one step of the far terrain slider stands for. */
    private static final int FAR_STEP = 512;

    public TFConfigScreen(Screen parent, ModConfig.Type type, ModConfig config, Component title) {
        super(parent, type, config, title);
    }

    @Override
    protected <T extends Enum<T>> Element createEnumValue(String key, ModConfigSpec.ValueSpec spec, Supplier<T> source, Consumer<T> target) {
        if (!key.equals(TFClient.FAR_BACKEND_KEY)) return super.createEnumValue(key, spec, source, target);

        // As the game's own, but each choice shown by its name in the player's language.
        return new Element(getTranslationComponent(key), getTooltipComponent(key, null),
                new OptionInstance<>(getTranslationKey(key), getTooltip(key, null),
                        (caption, value) -> Component.translatable(((FarBackend) value).translationKey()),
                        new Custom<>(List.of(FarBackend.values())), (FarBackend) source.get(), value -> {
                            @SuppressWarnings("unchecked") T chosen = (T) value;
                            T old = source.get();
                            undoManager.add(v -> {
                                target.accept(v);
                                onChanged(key);
                            }, chosen, v -> {
                                target.accept(v);
                                onChanged(key);
                            }, old);
                        }));
    }

    @Override
    protected Element createIntegerValue(String key, ModConfigSpec.ValueSpec spec, Supplier<Integer> source, Consumer<Integer> target) {
        if (!key.equals(TFClient.FAR_TERRAIN_KEY)) return super.createIntegerValue(key, spec, source, target);

        ModConfigSpec.Range<Integer> range = spec.getRange();
        int steps = (range != null ? range.getMax() : FAR_STEP) / FAR_STEP;
        // A number typed into the file that is no whole step shows as the step nearest it, and is kept until moved.
        Supplier<Integer> step = () -> Math.max(0, Math.min(steps, Math.round(source.get() / (float) FAR_STEP)));

        return new Element(getTranslationComponent(key), getTooltipComponent(key, null),
                new OptionInstance<>(getTranslationKey(key), getTooltip(key, null),
                        (caption, value) -> value == 0
                                ? Component.translatable("terraforged.configuration.farTerrainDistance.off")
                                : Component.translatable("terraforged.configuration.farTerrainDistance.blocks", value * FAR_STEP),
                        new OptionInstance.IntRange(0, steps), null, step.get(), value -> {
                            int old = source.get();
                            if (!value.equals(step.get())) {
                                undoManager.add(v -> {
                                    target.accept(v);
                                    onChanged(key);
                                }, value * FAR_STEP, v -> {
                                    target.accept(v);
                                    onChanged(key);
                                }, old);
                            }
                        }));
    }
}
