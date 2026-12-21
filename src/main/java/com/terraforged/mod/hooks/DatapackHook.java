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

package com.terraforged.mod.hooks;

import com.terraforged.mod.TerraForged;
import com.terraforged.mod.worldgen.datapack.DataPackExporter;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.server.packs.repository.PackRepository;

import java.nio.file.Path;
import java.util.ArrayList;

public class DatapackHook {
    private static final String PACK_FILE_ID = "file/" + DataPackExporter.PACK_FILE_NAME;

    public static void injectDatapack(PackRepository repository, Path dir) {
        if (!repository.isAvailable(PACK_FILE_ID)) {
            // Copy default datapack to world's temp-dir
            DataPackExporter.createWorldDatapack(dir);

            // Scan temp-dir and insert pack entry into repository
            repository.reload();
            if (!repository.isAvailable(PACK_FILE_ID)) {
                throw new IllegalStateException("World datapack was not discovered: " + PACK_FILE_ID);
            }

            TerraForged.LOG.info("Injected datapack {}", PACK_FILE_ID);
        }

        var selected = repository.getSelectedIds();
        if (!selected.contains(PACK_FILE_ID)) {
            // Make mutable & add the TF datapack id
            selected = new ArrayList<>(selected);
            selected.add(PACK_FILE_ID);

            // Update the repository with new selection
            repository.setSelected(selected);

            TerraForged.LOG.info("Selected datapack {}", PACK_FILE_ID);
        }
    }

    public static void selectPreset(Object object) {
        if (object instanceof CreateWorldScreen screen) {
            var state = screen.getUiState();
            for (var entry : state.getNormalPresetList()) {
                var preset = entry.preset();
                if (preset != null && preset.unwrapKey().map(key -> key.identifier().getNamespace().equals(TerraForged.MODID)).orElse(false)) {
                    state.setWorldType(entry);
                    return;
                }
            }
        }
    }

}
