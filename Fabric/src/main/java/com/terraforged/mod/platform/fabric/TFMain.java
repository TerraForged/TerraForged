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

package com.terraforged.mod.platform.fabric;

import net.minecraft.world.level.biome.Biome;
import com.mojang.brigadier.CommandDispatcher;
import com.terraforged.mod.TerraForged;
import com.terraforged.mod.command.TFCommands;
import com.terraforged.mod.lifecycle.CommonSetup;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.PathPackResources;

import java.nio.file.Path;
import java.util.Optional;
import java.util.function.Consumer;

public class TFMain extends TerraForged implements ModInitializer, CommandRegistrationCallback {
    public TFMain() {
        super(TFMain::getRootPath);
    }

    @Override
    public void onInitialize() {
        CommonSetup.STAGE.run();
        CommandRegistrationCallback.EVENT.register(this);
    }

    @Override
    public void register(CommandDispatcher<CommandSourceStack> dispatcher, CommandBuildContext context, Commands.CommandSelection environment) {
        TFCommands.register(dispatcher);
    }

    @Override
    public void collectDataPacks(Consumer<PackResources> consumer) {
        for (var mod : FabricLoader.getInstance().getAllMods()) {
            for (var root : mod.getRootPaths()) {
                var location = new PackLocationInfo(mod.getMetadata().getId(), Component.literal(mod.getMetadata().getName()), PackSource.DEFAULT, Optional.empty());
                consumer.accept(new PathPackResources(location, root));
            }
        }
    }

    @Override
    public float getDownfall(Biome biome) {
        return biome.climateSettings.downfall();
    }

    private static Path getRootPath() {
        return FabricLoader.getInstance().getModContainer(MODID).orElseThrow().findPath("default").orElseThrow().getParent();
    }
}
