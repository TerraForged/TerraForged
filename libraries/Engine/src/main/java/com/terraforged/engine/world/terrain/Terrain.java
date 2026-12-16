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

package com.terraforged.engine.world.terrain;

import com.terraforged.noise.util.NoiseUtil;

public class Terrain implements ITerrain.Delegate {

    private final int id;
    private final String name;
    private final TerrainCategory type;
    private final ITerrain delegate;

    Terrain(int id, String name, Terrain terrain) {
        this(id, name, terrain.getCategory(), terrain);
    }

    Terrain(int id, String name, TerrainCategory type) {
        this(id, name, type, type);
    }

    Terrain(int id, String name, TerrainCategory type, ITerrain delegate) {
        this.id = id;
        this.name = name;
        this.type = type;
        this.delegate = delegate;
    }

    public int getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public TerrainCategory getCategory() {
        return type;
    }

    public float getRenderHue() {
        return NoiseUtil.valCoord2D(name.hashCode(), 0, 0);
    }

    @Override
    public ITerrain getDelegate() {
        return delegate;
    }

    @Override
    public String toString() {
        return getName();
    }

    public Terrain withId(int id) {
        ITerrain delegate = this.delegate instanceof Terrain ? this.delegate : this;
        return new Terrain(id, name, type, delegate);
    }
}
