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

package com.terraforged.engine.serialization.io;

import com.terraforged.engine.concurrent.Disposable;
import com.terraforged.engine.tile.Tile;
import com.terraforged.engine.tile.gen.TileResources;
import com.terraforged.engine.util.pos.PosUtil;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInput;
import java.io.DataInputStream;
import java.io.DataOutput;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

public class TileIO {

    public static DataInputStream getInput(Path dir, int x, int z) throws IOException {
        if (!Files.exists(dir)) {
            Files.createDirectories(dir);
        }
        Path path = dir.resolve(getFileName(x, z));
        return new DataInputStream(new GZIPInputStream(new BufferedInputStream(Files.newInputStream(path))));
    }

    public static DataOutputStream getOutput(Path dir, Tile tile) throws IOException {
        if (!Files.exists(dir)) {
            Files.createDirectories(dir);
        }
        Path path = dir.resolve(getFileName(tile));
        return new DataOutputStream(new GZIPOutputStream(new BufferedOutputStream(Files.newOutputStream(path))));
    }

    public static String getFileName(Tile tile) {
        return getFileName(tile.getRegionX(), tile.getRegionZ());
    }

    public static String getFileName(int rx, int rz) {
        return PosUtil.pack(rx, rz) + ".tile";
    }

    public static void writeTo(Tile tile, DataOutput out) throws IOException {
        out.writeInt(tile.getRegionX());
        out.writeInt(tile.getRegionZ());
        out.writeInt(tile.getGenerationSize());
        writeCells(tile, out);
    }

    public static Tile readFrom(DataInput in, TileResources resources, Disposable.Listener<Tile> listener) throws IOException {
        int x = in.readInt();
        int z = in.readInt();
        int size = in.readInt();
        Tile tile = new Tile(x, z, size, 0, resources, listener);
        readCells(in, tile);
        return tile;
    }

    private static void writeCells(Tile tile, DataOutput out) throws IOException {
        try {
            tile.iterate((cell, dx, dz) -> {
                try {
                    CellIO.writeTo(cell, out);
                } catch (IOException e) {
                    throw new RuntimeIOException(e);
                }
            });
        } catch (RuntimeIOException e) {
            throw e.getCause();
        }
    }

    private static void readCells(DataInput in, Tile tile) throws IOException {
        try {
            tile.generate((cell, dx, dz) -> {
                try {
                    CellIO.readTo(in, cell);
                } catch (IOException e) {
                    throw new RuntimeIOException(e);
                }
            });
        } catch (RuntimeIOException e) {
            throw e.getCause();
        }
    }
}
