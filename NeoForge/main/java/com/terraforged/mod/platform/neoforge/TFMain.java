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

import net.minecraft.world.level.biome.Biome;
import com.terraforged.mod.CommonAPI;
import com.terraforged.mod.Environment;
import com.terraforged.mod.TerraForged;
import com.terraforged.mod.command.TFCommands;
import com.terraforged.mod.worldgen.Generator;
import com.terraforged.mod.worldgen.biome.Source;
import com.terraforged.mod.worldgen.datapack.DataPackExporter;
import net.minecraft.core.registries.Registries;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.network.chat.Component;
import java.util.Optional;
import net.neoforged.neoforge.resource.ResourcePackLoader;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import com.terraforged.mod.compat.dh.DhBridge;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.FMLLoader;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;

@Mod(TerraForged.MODID)
public class TFMain extends TerraForged implements CommonAPI {
    static IEventBus EVENT_BUS;

    public TFMain(IEventBus eventBus) {
        super(TFMain::getRootPath);

        EVENT_BUS = eventBus;
        eventBus.addListener(this::onInit);
        eventBus.addListener(this::onRegister);

        NeoForge.EVENT_BUS.addListener(this::onRegisterCommands);

        if (Environment.DATA_GEN) {
            TFData.STAGE.run();
        }

        if (FMLLoader.getCurrent().getDist().isClient()) {
            TFClient.STAGE.run();
        }
    }

    void onInit(FMLCommonSetupEvent event) {
        if (!Environment.DATA_GEN) {
            event.enqueueWork(DataPackExporter::extractDefaultPack);
            event.enqueueWork(DhBridge::init);
        }
    }

    void onRegister(RegisterEvent event) {
        event.register(Registries.BIOME_SOURCE, TerraForged.location("climate"), () -> Source.CODEC);
        event.register(Registries.CHUNK_GENERATOR, TerraForged.location("generator"), () -> Generator.CODEC);
    }

    void onRegisterCommands(RegisterCommandsEvent event) {
        TFCommands.register(event.getDispatcher());
    }

    @Override
    public void collectDataPacks(Consumer<PackResources> consumer) {
        for (var file : ModList.get().getModFiles()) {
            var name = file.getFile().getFileName();
            var location = new PackLocationInfo(name, Component.literal(name), PackSource.DEFAULT, Optional.empty());
            consumer.accept(ResourcePackLoader.createPackForMod(file).openPrimary(location));
        }
    }

    @Override
    public float getDownfall(Biome biome) {
        return biome.getModifiedClimateSettings().downfall();
    }

    private static Path getRootPath() {
        var contents = ModList.get().getModContainerById(MODID).orElseThrow().getModInfo().getOwningFile().getFile().getContents();
        try {
            for (var root : contents.getContentRoots()) {
                if (Files.isDirectory(root)) {
                    if (Files.exists(root.resolve("default"))) return root;
                } else {
                    // The mod's jar: opened as a file system of its own, and left open for as long as the game runs.
                    return FileSystems.newFileSystem(root).getPath("/");
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        throw new IllegalStateException("No default datapack among " + contents.getContentRoots());
    }
}
