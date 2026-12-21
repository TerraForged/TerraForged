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

package com.terraforged.mod.mixin.client;

import com.mojang.datafixers.util.Pair;
import com.terraforged.mod.TerraForged;
import com.terraforged.mod.hooks.DatapackHook;
import com.terraforged.mod.hooks.SettingsPackHost;
import com.terraforged.mod.worldgen.datapack.SettingsPack;
import com.terraforged.mod.worldgen.noise.strathfall.StrathfallOptions;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.world.level.DataPackConfig;
import net.minecraft.world.level.WorldDataConfiguration;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Desc;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

@Mixin(CreateWorldScreen.class)
public abstract class MixinCreateWorldScreen implements SettingsPackHost {
    @Unique
    private boolean terraforged$initialized;

    @Shadow
    @Final
    WorldCreationUiState uiState;

    @Shadow
    protected abstract Path getOrCreateTempDataPackDir();

    @Shadow
    protected abstract Pair<Path, PackRepository> getDataPackSelectionSettings(WorldDataConfiguration configuration);

    @Shadow
    protected abstract void applyNewPackConfig(PackRepository repository, WorldDataConfiguration configuration, Consumer<WorldDataConfiguration> onFailure);

    @Shadow
    abstract void openDataPackSelectionScreen(WorldDataConfiguration configuration);

    @Inject(target = @Desc(value = "init"), at = @At("RETURN"))
    private void onInit(CallbackInfo ci) {
        if (terraforged$initialized) return;
        terraforged$initialized = true;

        // Only picks the world type the screen opens on, so a failure leaves the screen as the game made it.
        try {
            DatapackHook.selectPreset(this);
        } catch (Exception e) {
            TerraForged.LOG.error("Failed to select the TerraForged world type", e);
        }
    }

    @Inject(target = @Desc(value = "tryApplyNewDataPacks", args = {PackRepository.class, boolean.class, Consumer.class}), at = @At("HEAD"))
    private void onTryApplyNewDataPacks(PackRepository repository, boolean apply, Consumer<WorldDataConfiguration> consumer, CallbackInfo ci) {
        DatapackHook.injectDatapack(repository, getOrCreateTempDataPackDir());
    }

    @Override
    public void terraforged$applySettingsPack(StrathfallOptions options) {
        var screen = (Screen) (Object) this;
        var current = uiState.getSettings().dataConfiguration();
        var selection = getDataPackSelectionSettings(current);
        if (selection == null) {
            Minecraft.getInstance().setScreen(screen);
            return;
        }

        try {
            SettingsPack.write(selection.getFirst(), options);
        } catch (Exception e) {
            // The world still takes the settings, which are saved with it; only the pack that records them is lost.
            TerraForged.LOG.error("Failed to write the world settings datapack", e);
            Minecraft.getInstance().setScreen(screen);
            return;
        }

        var repository = selection.getSecond();
        repository.reload();
        if (!repository.isAvailable(SettingsPack.ID)) {
            TerraForged.LOG.error("The world settings datapack was not discovered: {}", SettingsPack.ID);
            Minecraft.getInstance().setScreen(screen);
            return;
        }

        // Last among the packs turned on, so that it is read over the defaults in the mod.
        var enabled = new ArrayList<>(current.dataPacks().getEnabled());
        enabled.remove(SettingsPack.ID);
        enabled.add(SettingsPack.ID);
        repository.setSelected(enabled);

        List<String> selected = List.copyOf(repository.getSelectedIds());
        List<String> others = repository.getAvailableIds().stream().filter(id -> !selected.contains(id)).toList();
        var configuration = new WorldDataConfiguration(new DataPackConfig(selected, others), current.enabledFeatures());

        // Always loaded again, even where the pack was on already, since what it holds has changed.
        applyNewPackConfig(repository, configuration, this::openDataPackSelectionScreen);
    }
}
