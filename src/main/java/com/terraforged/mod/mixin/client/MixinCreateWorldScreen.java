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

import com.terraforged.mod.hooks.DatapackHook;
import java.nio.file.Path;
import java.util.function.Consumer;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Desc;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(CreateWorldScreen.class)

public abstract class MixinCreateWorldScreen {
    @Unique
    private boolean terraforged$initialized;

    @Shadow
    protected abstract Path getTempDataPackDir();

    @Inject(target = @Desc(value = "init"), at = @At("RETURN"))
    private void onInit(CallbackInfo ci) {
        if (!terraforged$initialized) {
            terraforged$initialized = true;
            DatapackHook.selectPreset(this);
        }
    }

    @Inject(target = @Desc(value = "tryApplyNewDataPacks", args = {PackRepository.class, boolean.class, Consumer.class}), at = @At("HEAD"))
    private void onTryApplyNewDataPacks(PackRepository repository, boolean apply, Consumer<WorldDataConfiguration> consumer, CallbackInfo ci) {
        DatapackHook.injectDatapack(repository, getTempDataPackDir());
    }
}
